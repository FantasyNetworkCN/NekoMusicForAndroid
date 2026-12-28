package com.neko.music.service

import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class Fmp4SeekIndexTest {
    private class MemoryReader(
        private val data: ByteArray,
    ) : Fmp4SeekIndexParser.RangeReader {
        var bytesRead: Int = 0
            private set

        override fun read(position: Long, length: Int): ByteArray? {
            if (length <= 0) return ByteArray(0)
            if (position < 0 || position >= data.size) return null
            val start = position.toInt()
            val end = minOf(data.size, start + length)
            val bytes = data.copyOfRange(start, end)
            bytesRead += bytes.size
            return bytes
        }

        override fun close() = Unit
    }

    private fun box(type: String, payload: ByteArray): ByteArray {
        val out = ByteArray(8 + payload.size)
        ByteBuffer.wrap(out)
            .putInt(out.size)
            .put(type.toByteArray(Charsets.US_ASCII))
            .put(payload)
        return out
    }

    private fun fullBox(type: String, version: Int, payload: ByteArray): ByteArray {
        val body = ByteArray(4 + payload.size)
        body[0] = version.toByte()
        System.arraycopy(payload, 0, body, 4, payload.size)
        return box(type, body)
    }

    private fun u32(value: Int): ByteArray = ByteBuffer.allocate(4).putInt(value).array()

    private fun u64(value: Long): ByteArray = ByteBuffer.allocate(8).putLong(value).array()

    private fun bytes(value: String): ByteArray = value.toByteArray(Charsets.US_ASCII)

    private fun buildMoov(
        trackId: Int = 1,
        timescale: Int = 1000,
        handler: String = "soun",
    ): ByteArray {
        val tkhd = fullBox(
            "tkhd",
            0,
            u32(0) + u32(0) + u32(trackId) + u32(0) + u32(0),
        )
        val mdhd = fullBox(
            "mdhd",
            0,
            u32(0) + u32(0) + u32(timescale) + u32(0),
        )
        val hdlr = fullBox(
            "hdlr",
            0,
            u32(0) + bytes(handler) + ByteArray(12),
        )
        val mdia = box("mdia", mdhd + hdlr)
        val trak = box("trak", tkhd + mdia)
        val mvex = box("mvex", box("trex", u32(trackId) + u32(1) + u32(0) + u32(0) + u32(0)))
        return box("moov", trak + mvex)
    }

    private fun buildMoof(
        sequence: Int,
        trackId: Int,
        decodeTime: Long,
        tfdtVersion: Int = 0,
    ): ByteArray {
        val mfhd = fullBox("mfhd", 0, u32(sequence))
        val tfhd = fullBox("tfhd", 0, u32(trackId))
        val tfdtPayload = if (tfdtVersion == 1) u64(decodeTime) else u32(decodeTime.toInt())
        val tfdt = fullBox("tfdt", tfdtVersion, tfdtPayload)
        val traf = box("traf", tfhd + tfdt)
        return box("moof", mfhd + traf)
    }

    @Test
    fun parsesFragmentedMp4WithoutSidxAndMapsTargetToMoofOffset() {
        val out = ByteArrayOutputStream()
        out.write(box("ftyp", bytes("M4A ") + u32(0) + bytes("isom")))
        out.write(buildMoov())
        // 插入一个较大的 meta 盒，模拟封面数据；扫描器只应读头部并跳过内容。
        out.write(box("meta", ByteArray(200_000)))
        val moofOffsets = mutableListOf<Long>()
        val timesMs = listOf(0L, 1_000L, 2_000L)
        timesMs.forEachIndexed { index, timeMs ->
            moofOffsets += out.size().toLong()
            out.write(buildMoof(sequence = index + 1, trackId = 1, decodeTime = timeMs))
            // mdat 内容较大，验证扫描不会把分片数据全部读下来。
            out.write(box("mdat", ByteArray(50_000)))
        }
        val fileBytes = out.toByteArray()
        val reader = MemoryReader(fileBytes)

        val index = Fmp4SeekIndexParser.parse(reader)

        assertNotNull(index)
        val points = index!!.points
        assertEquals(3, points.size)
        assertEquals(Fmp4SeekPoint(0L, 0L), points[0])
        assertEquals(Fmp4SeekPoint(1_000_000L, moofOffsets[1]), points[1])
        assertEquals(Fmp4SeekPoint(2_000_000L, moofOffsets[2]), points[2])
        // 只读取头部和 moof，不应读取 meta/mdat 的大量负载。
        assertTrue("不应读取大块负载，实际读取=${reader.bytesRead}", reader.bytesRead < 10_000)

        val (before, after) = index.find(1_500_000L)
        assertEquals(Fmp4SeekPoint(1_000_000L, moofOffsets[1]), before)
        assertEquals(Fmp4SeekPoint(2_000_000L, moofOffsets[2]), after)

        val (exact, _) = index.find(2_000_000L)
        assertEquals(Fmp4SeekPoint(2_000_000L, moofOffsets[2]), exact)

        val (start, _) = index.find(0L)
        assertEquals(Fmp4SeekPoint(0L, 0L), start)
    }

    @Test
    fun supportsTfdtVersionOneAndPicksAudioTrafAmongMultipleTracks() {
        val out = ByteArrayOutputStream()
        out.write(box("ftyp", bytes("M4A ") + u32(0) + bytes("isom")))
        out.write(buildMoov(trackId = 2, timescale = 48000))
        val moofOffset = out.size().toLong()
        val mfhd = fullBox("mfhd", 0, u32(1))
        val videoTraf = box(
            "traf",
            fullBox("tfhd", 0, u32(1)) + fullBox("tfdt", 0, u32(0)),
        )
        val audioTraf = box(
            "traf",
            fullBox("tfhd", 0, u32(2)) + fullBox("tfdt", 1, u64(48_000L * 12)),
        )
        out.write(box("moof", mfhd + videoTraf + audioTraf))
        out.write(box("mdat", ByteArray(8)))

        val index = Fmp4SeekIndexParser.parse(MemoryReader(out.toByteArray()))

        assertNotNull(index)
        val points = index!!.points
        assertEquals(2, points.size)
        assertEquals(Fmp4SeekPoint(0L, 0L), points[0])
        assertEquals(Fmp4SeekPoint(12_000_000L, moofOffset), points[1])
    }

    @Test
    fun returnsNullWhenNotFragmentedOrAlreadyIndexed() {
        val nonFragmented = ByteArrayOutputStream().apply {
            write(box("ftyp", bytes("M4A ") + u32(0) + bytes("isom")))
            write(buildMoov())
            write(box("mdat", ByteArray(4096)))
        }.toByteArray()
        assertNull(Fmp4SeekIndexParser.parse(MemoryReader(nonFragmented)))

        val withSidx = ByteArrayOutputStream().apply {
            write(box("ftyp", bytes("M4A ") + u32(0) + bytes("isom")))
            write(buildMoov())
            write(box("sidx", ByteArray(32)))
            write(buildMoof(sequence = 1, trackId = 1, decodeTime = 0))
            write(box("mdat", ByteArray(1024)))
        }.toByteArray()
        assertNull(Fmp4SeekIndexParser.parse(MemoryReader(withSidx)))
    }

    @Test
    fun findClampsOutOfRangeTargets() {
        val index = Fmp4SeekIndex(
            listOf(
                Fmp4SeekPoint(0L, 0L),
                Fmp4SeekPoint(5_000_000L, 1000L),
            ),
        )

        assertEquals(Fmp4SeekPoint(0L, 0L), index.find(-100L).first)
        assertEquals(Fmp4SeekPoint(5_000_000L, 1000L), index.find(99_000_000L).first)
        assertNull(index.find(99_000_000L).second)
    }
}
