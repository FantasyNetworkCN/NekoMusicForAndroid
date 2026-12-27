package com.neko.music.service

import java.io.BufferedInputStream
import java.io.Closeable
import java.io.File
import java.io.FileInputStream
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.roundToInt

internal data class DecodedStemChunk(
    val startFrame: Long,
    val samples: StemCachedSamples,
)

/**
 * 读取 Harmony V4 服务端输出的双声道 44.1 kHz WAV（32-bit float，兼容 16-bit PCM）。
 *
 * <p>服务端完整音轨和 45 秒分片都是标准 RIFF/WAVE，不再经过 MP3 编码延迟和分片拼接路径。</p>
 */
internal object ServerStemDecoder {
    fun decode(
        file: File,
        targetRate: Int,
        checkActive: () -> Unit = {},
    ): StemCachedSamples {
        WavPcmReader(file).use { reader ->
            require(reader.sampleRate == targetRate) {
                "分离音轨采样率不匹配: ${reader.sampleRate} != $targetRate"
            }
            return reader.readFrames(reader.remainingFrames, checkActive)
        }
    }

    fun decodeFullChunks(
        file: File,
        targetRate: Int,
        chunkSeconds: Double,
        onChunk: ((DecodedStemChunk) -> Unit)? = null,
        checkActive: () -> Unit = {},
    ): List<DecodedStemChunk> {
        WavPcmReader(file).use { reader ->
            require(reader.sampleRate == targetRate) {
                "分离音轨采样率不匹配: ${reader.sampleRate} != $targetRate"
            }
            val chunkFrames = (chunkSeconds * targetRate).roundToInt().coerceAtLeast(1)
            val chunks = ArrayList<DecodedStemChunk>()
            var startFrame = 0L
            while (reader.remainingFrames > 0L) {
                checkActive()
                val count = minOf(chunkFrames.toLong(), reader.remainingFrames).toInt()
                val chunk = DecodedStemChunk(
                    startFrame = startFrame,
                    samples = reader.readFrames(count.toLong(), checkActive),
                )
                if (onChunk == null) chunks += chunk else onChunk(chunk)
                startFrame += count
            }
            return chunks
        }
    }
}

private data class WavFormat(
    val tag: Int,
    val channels: Int,
    val sampleRate: Int,
    val bytesPerSample: Int,
)

private class WavPcmReader(file: File) : Closeable {
    private val input: InputStream = BufferedInputStream(FileInputStream(file), 1 shl 20)
    val channels: Int
    val sampleRate: Int
    private val formatTag: Int
    private val bytesPerSample: Int
    private val frameBytes: Int
    var remainingFrames: Long = 0L
        private set

    init {
        require(readAscii(4) == "RIFF") { "分离音轨不是 WAV 文件" }
        skipFully(4)
        require(readAscii(4) == "WAVE") { "分离音轨不是 WAV 文件" }
        var format: WavFormat? = null
        var dataBytes = -1L
        while (true) {
            val chunkId = readAscii(4)
            val chunkSize = readUInt32LE()
            when (chunkId) {
                "fmt " -> {
                    format = parseFormat(readBytes(chunkSize))
                    if (chunkSize and 1L != 0L) skipFully(1)
                }
                "data" -> {
                    dataBytes = chunkSize
                    break
                }
                else -> skipFully(chunkSize + (chunkSize and 1L))
            }
        }
        val fmt = format ?: error("分离音轨缺少 fmt 块")
        channels = fmt.channels
        sampleRate = fmt.sampleRate
        formatTag = fmt.tag
        bytesPerSample = fmt.bytesPerSample
        frameBytes = channels * bytesPerSample
        require(channels == 2) { "分离音轨必须为双声道" }
        require(dataBytes >= 0L) { "分离音轨缺少 data 块" }
        remainingFrames = dataBytes / frameBytes
    }

    fun readFrames(requested: Long, checkActive: () -> Unit): StemCachedSamples {
        val frames = minOf(requested.coerceAtLeast(0L), remainingFrames)
        require(frames <= Int.MAX_VALUE / 2L) { "分离音轨过大" }
        val count = frames.toInt()
        val samples = ShortArray(count * 2)
        val raw = ByteArray(64 * 1024)
        var written = 0
        while (written < count) {
            checkActive()
            val batchFrames = minOf(count - written, raw.size / frameBytes)
            val bytes = batchFrames * frameBytes
            readFully(raw, 0, bytes)
            val buffer = ByteBuffer.wrap(raw, 0, bytes).order(ByteOrder.LITTLE_ENDIAN)
            if (formatTag == 3) {
                repeat(batchFrames) {
                    val left = buffer.float
                    val right = buffer.float
                    val index = (written + it) * 2
                    samples[index] = floatToShort(left)
                    samples[index + 1] = floatToShort(right)
                }
            } else {
                repeat(batchFrames) {
                    val left = buffer.short
                    val right = buffer.short
                    val index = (written + it) * 2
                    samples[index] = left
                    samples[index + 1] = right
                }
            }
            written += batchFrames
        }
        remainingFrames -= count
        return StemCachedSamples.fromShorts(samples)
    }

    override fun close() {
        input.close()
    }

    private fun parseFormat(bytes: ByteArray): WavFormat {
        require(bytes.size >= 16) { "WAV fmt 块无效" }
        val buffer = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        var tag = buffer.short.toInt() and 0xffff
        val channelCount = buffer.short.toInt() and 0xffff
        val rate = buffer.int
        buffer.int
        buffer.short
        val bits = buffer.short.toInt() and 0xffff
        if (tag == 0xfffe) {
            require(bytes.size >= 40) { "WAV extensible fmt 块无效" }
            buffer.position(24)
            tag = buffer.short.toInt() and 0xffff
        }
        val bytesPerSample = when {
            tag == 3 && bits == 32 -> 4
            tag == 1 && bits == 16 -> 2
            else -> error("不支持的 WAV 编码 tag=$tag bits=$bits")
        }
        return WavFormat(tag, channelCount, rate, bytesPerSample)
    }

    private fun readAscii(count: Int): String {
        val bytes = ByteArray(count)
        readFully(bytes, 0, count)
        return String(bytes, Charsets.US_ASCII)
    }

    private fun readUInt32LE(): Long {
        val bytes = ByteArray(4)
        readFully(bytes, 0, 4)
        return (bytes[0].toLong() and 0xff) or
            ((bytes[1].toLong() and 0xff) shl 8) or
            ((bytes[2].toLong() and 0xff) shl 16) or
            ((bytes[3].toLong() and 0xff) shl 24)
    }

    private fun readBytes(size: Long): ByteArray {
        require(size in 0..Int.MAX_VALUE) { "WAV 块过大" }
        val bytes = ByteArray(size.toInt())
        readFully(bytes, 0, bytes.size)
        return bytes
    }

    private fun readFully(target: ByteArray, offset: Int, length: Int) {
        var position = 0
        while (position < length) {
            val read = input.read(target, offset + position, length - position)
            check(read > 0) { "WAV 数据不完整" }
            position += read
        }
    }

    private fun skipFully(count: Long) {
        var remaining = count.coerceAtLeast(0L)
        while (remaining > 0L) {
            val skipped = input.skip(remaining)
            if (skipped > 0L) {
                remaining -= skipped
            } else {
                check(input.read() >= 0) { "WAV 数据不完整" }
                remaining--
            }
        }
    }

    private fun floatToShort(value: Float): Short =
        (value.coerceIn(-1f, 1f) * 32767f)
            .roundToInt()
            .coerceIn(-32768, 32767)
            .toShort()
}
