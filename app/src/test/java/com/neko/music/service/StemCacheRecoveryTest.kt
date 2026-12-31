package com.neko.music.service

import java.nio.file.Files
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import org.junit.Assert.*
import org.junit.Test

class StemCacheRecoveryTest {
    private fun samples(value: Short, frames: Int = 441) =
        StemCachedSamples.fromShorts(ShortArray(frames * 2) { value })

    @Test
    fun fullDecodeKeepsFastTrackUntilSlowerTrackArrives() {
        val published = mutableListOf<StemCachedChunk>()
        val assembler = StemPairAssembler { published += it }
        repeat(12) { assembler.put(it * 441L, samples(1000), vocal = true) }
        assertTrue(published.isEmpty())
        (0 until 12).reversed().forEach { assembler.put(it * 441L, samples(2000), vocal = false) }
        assertEquals(12, published.size)
        assertEquals(12, published.map { it.startFrame }.toSet().size)
        published.forEach {
            assertEquals(1000 / 32768f, it.vocals.sample(0, 0), 0f)
            assertEquals(2000 / 32768f, it.accompaniment.sample(0, 1), 0f)
        }
    }

    @Test
    fun concurrentDualTrackCompletionPublishesEveryPairOnce() {
        val published = mutableListOf<StemCachedChunk>()
        val assembler = StemPairAssembler { published += it }
        val pool = Executors.newFixedThreadPool(2)
        try {
            val voice = pool.submit { repeat(40) { assembler.put(it * 441L, samples(100), true) } }
            val backing = pool.submit { repeat(40) { assembler.put(it * 441L, samples(200), false) } }
            voice.get(5, TimeUnit.SECONDS)
            backing.get(5, TimeUnit.SECONDS)
            assertEquals(40, published.size)
        } finally { pool.shutdownNow() }
    }

    @Test
    fun completePcmCacheReopensOfflineAndDamagedChunkRemainsAHole() {
        val root = Files.createTempDirectory("stem-pcm-test").toFile()
        try {
            val cache = StemDiskCache(root)
            repeat(4) { cache.write(72, StemCachedChunk(it * 441L, samples(1000), samples(2000))) }
            cache.complete(72, (0..3).map { it * 441L })
            val track = StemTrackCache("offline")
            assertTrue(StemDiskCache(root).restore(72) { track.put(STEM_SAMPLE_RATE, it) })
            assertEquals(4, track.chunkCount)
            assertNotNull(track.chunkAt(48_000, 1_500))

            root.resolve("72/pcm-v4/441.pcm").writeBytes(byteArrayOf(1))
            val remaining = mutableListOf<StemCachedChunk>()
            assertFalse(cache.restore(72) { remaining += it })
            assertEquals(listOf(0L, 882L, 1323L), remaining.map { it.startFrame })
        } finally { root.deleteRecursively() }
    }

    @Test
    fun fullLengthChunkRestoresAndCanBePrefetchedThroughItsLastFrame() {
        val root = Files.createTempDirectory("stem-45s-test").toFile()
        try {
            val disk = StemDiskCache(root)
            val frames = 45 * STEM_SAMPLE_RATE
            val start = frames.toLong()
            disk.write(72, StemCachedChunk(start, samples(1000, frames), samples(2000, frames)))
            disk.complete(72, listOf(start))

            val reopened = StemDiskCache(root)
            assertTrue(reopened.restore(72) { assertEquals(frames, it.frames) })
            val track = StemTrackCache("seek")
            val last = start + frames - 1
            reopened.loadNear(72, last, needed = { true }) { track.put(STEM_SAMPLE_RATE, it) }
            val chunk = requireNotNull(track.chunkAt(STEM_SAMPLE_RATE, last))
            assertEquals(1000 / 32768f, chunk.vocals.sample(frames - 1, 0), 0f)
            assertEquals(2000 / 32768f, chunk.accompaniment.sample(frames - 1, 1), 0f)
            reopened.loadNear(72, last + 1, needed = { true }) { fail("已结束的分片不应再次预读") }
        } finally {
            root.deleteRecursively()
        }
    }

    @Test
    fun canonicalPairsCoverSeekLoopAndSampleRateChangesWithoutReDecode() {
        val track = StemTrackCache("sample-rates")
        repeat(4) { track.put(STEM_SAMPLE_RATE,
            StemCachedChunk(it * 441L, samples(1000), samples(2000))) }
        for (rate in listOf(44_100, 48_000, 96_000, 192_000)) {
            val length = rate / 100 * 4
            for (frame in listOf(0, rate / 100 - 1, rate / 100, length - 1, 0)) {
                val chunk = track.chunkAt(rate, frame.toLong())
                assertNotNull("rate=$rate frame=$frame", chunk)
                assertEquals(1000 / 32768f, chunk!!.vocals.sample((frame - chunk.startFrame).toInt(), 0), 0f)
                assertEquals(2000 / 32768f, chunk.accompaniment.sample((frame - chunk.startFrame).toInt(), 1), 0f)
            }
            assertNull(track.chunkAt(rate, length.toLong()))
        }
        assertEquals(4, track.chunkCount)
        track.release()
        assertNull(track.chunkAt(48_000, 0))
    }

    @Test
    fun evictedPairsReloadForSeekAndLoopWithoutNetworkOrDecoder() {
        val root = Files.createTempDirectory("stem-seek-test").toFile()
        try {
            val disk = StemDiskCache(root)
            val track = StemTrackCache("seek")
            val step = 30L * STEM_SAMPLE_RATE
            repeat(12) { index ->
                val chunk = StemCachedChunk(index * step, samples(1000), samples(2000))
                disk.write(19, chunk)
                track.put(STEM_SAMPLE_RATE, chunk)
                track.retainAround(0)
            }
            assertTrue(track.chunkCount <= 4)
            assertNull(track.chunkAt(STEM_SAMPLE_RATE, step * 10))
            for (target in listOf(step * 10, 0L)) {
                track.retainAround(target)
                disk.loadNear(19, target,
                    needed = { track.chunkAt(STEM_SAMPLE_RATE, it) == null },
                    publish = { track.put(STEM_SAMPLE_RATE, it) })
                val pair = track.chunkAt(STEM_SAMPLE_RATE, target)
                assertNotNull(pair)
                assertEquals(2000 / 32768f, pair!!.accompaniment.sample(0, 0), 0f)
                assertEquals(1000 / 32768f, pair.vocals.sample(0, 1), 0f)
            }
        } finally { root.deleteRecursively() }
    }

    @Test
    fun decodesV4FloatWavAndSplitsFullTrackWithoutMp3Padding() {
        val root = Files.createTempDirectory("stem-wav-test").toFile()
        try {
            val file = root.resolve("track.wav")
            val frames = 88_200
            val dataBytes = frames * 2 * 4
            val buffer = java.nio.ByteBuffer.allocate(44 + dataBytes)
                .order(java.nio.ByteOrder.LITTLE_ENDIAN)
            buffer.put("RIFF".toByteArray()).putInt(36 + dataBytes).put("WAVE".toByteArray())
            buffer.put("fmt ".toByteArray()).putInt(16).putShort(3).putShort(2)
                .putInt(STEM_SAMPLE_RATE).putInt(STEM_SAMPLE_RATE * 8).putShort(8).putShort(32)
            buffer.put("data".toByteArray()).putInt(dataBytes)
            repeat(frames) {
                buffer.putFloat(0.25f)
                buffer.putFloat(-0.25f)
            }
            file.writeBytes(buffer.array())

            val chunks = ServerStemDecoder.decodeFullChunks(
                file,
                STEM_SAMPLE_RATE,
                1.0,
            )
            assertEquals(2, chunks.size)
            assertEquals(0L, chunks[0].startFrame)
            assertEquals(STEM_SAMPLE_RATE.toLong(), chunks[1].startFrame)
            assertEquals(0.25f, chunks[0].samples.sample(0, 0), 0.001f)
            assertEquals(-0.25f, chunks[0].samples.sample(0, 1), 0.001f)
        } finally {
            root.deleteRecursively()
        }
    }
}
