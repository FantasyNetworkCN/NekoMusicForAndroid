@file:Suppress("DEPRECATION")

package com.neko.music.service

import android.content.Context
import android.net.Uri
import com.google.android.exoplayer2.C
import com.google.android.exoplayer2.extractor.Extractor
import com.google.android.exoplayer2.extractor.ExtractorInput
import com.google.android.exoplayer2.extractor.ExtractorOutput
import com.google.android.exoplayer2.extractor.PositionHolder
import com.google.android.exoplayer2.extractor.SeekMap
import com.google.android.exoplayer2.extractor.SeekPoint
import com.google.android.exoplayer2.extractor.TrackOutput
import com.google.android.exoplayer2.extractor.mp4.FragmentedMp4Extractor
import com.neko.music.debug.NekoLog as Log
import com.neko.music.util.MusicUrlResolver
import com.neko.music.util.NEKO_REQUEST_HEADERS
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.Closeable
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.TimeUnit

/**
 * 无 sidx/mfra 索引的分片 MP4（如服务端下发的 ALAC m4a）在 ExoPlayer 中会被
 * [FragmentedMp4Extractor] 判成不可 seek，导致拖动进度条、点击歌词后位置被强制拉回 0。
 *
 * 这里通过随机读取文件头/尾的 moof + tfdt 自行建立跳转索引，再在解封装器输出
 * `SeekMap.Unseekable` 时替换成可用的 SeekMap。只影响真正缺少索引的分片 MP4，
 * 普通 MP4/FLAC/MP3 等仍然走 ExoPlayer 原有逻辑。
 */
internal data class Fmp4SeekPoint(
    val timeUs: Long,
    val position: Long,
)

internal class Fmp4SeekIndex(
    val points: List<Fmp4SeekPoint>,
) {
    init {
        require(points.isNotEmpty()) { "fMP4 跳转索引不能为空" }
    }

    /** 返回目标时间之前最近的分片，以及尚未超过目标时间的下一个分片。 */
    fun find(timeUs: Long): Pair<Fmp4SeekPoint, Fmp4SeekPoint?> {
        val target = timeUs.coerceAtLeast(0L)
        val first = points.first()
        if (target <= first.timeUs) return first to null
        val last = points.last()
        if (target >= last.timeUs) return last to null
        var lo = 0
        var hi = points.lastIndex
        var best = 0
        while (lo <= hi) {
            val mid = (lo + hi) ushr 1
            if (points[mid].timeUs <= target) {
                best = mid
                lo = mid + 1
            } else {
                hi = mid - 1
            }
        }
        val previous = points[best]
        val next = points.getOrNull(best + 1)?.takeIf { it.timeUs > target }
        return previous to next
    }
}

internal object Fmp4SeekIndexParser {
    internal interface RangeReader : Closeable {
        /** 读取从 [position] 开始的最多 [length] 字节；读取失败返回 null。 */
        fun read(position: Long, length: Int): ByteArray?
    }

    private data class Box(
        val offset: Long,
        val size: Long,
        val type: String,
        val headerSize: Int,
    ) {
        val payloadOffset: Long get() = offset + headerSize
        val payloadSize: Long get() = size - headerSize
        val endOffset: Long get() = offset + size
    }

    private data class BoxSlice(
        val start: Int,
        val end: Int,
        val payloadStart: Int,
        val type: String,
    )

    private data class AudioTrack(
        val id: Int,
        val timescale: Int,
    )

    private data class TrakInfo(
        val track: AudioTrack,
        val isAudio: Boolean,
    )

    private const val MAX_MOOV_BYTES = 16L * 1024 * 1024
    private const val MAX_MOOF_BYTES = 4L * 1024 * 1024
    private const val MAX_TOP_LEVEL_BOXES = 8192

    /**
     * 扫描分片 MP4 顶层 box，返回基于 moof/tfdt 的跳转索引。
     * 非分片 MP4 或已有 sidx 索引的文件返回 null。
     */
    fun parse(reader: RangeReader): Fmp4SeekIndex? {
        var offset = 0L
        var moov: Box? = null
        val moofs = ArrayList<Box>()
        var hasSidx = false
        var scanned = 0
        while (scanned++ < MAX_TOP_LEVEL_BOXES) {
            val box = readBox(reader, offset) ?: break
            when (box.type) {
                "moov" -> moov = box
                "sidx" -> hasSidx = true
                "moof" -> moofs += box
            }
            if (box.size <= 0L) break
            val next = box.endOffset
            if (next <= offset) break
            offset = next
        }
        if (hasSidx || moofs.isEmpty() || moov == null) return null

        val audioTrack = parseAudioTrack(reader, moov) ?: return null
        if (audioTrack.timescale <= 0) return null
        val rawPoints = ArrayList<Fmp4SeekPoint>(moofs.size + 1)
        for (moof in moofs) {
            val baseTime = readMoofAudioBaseTime(reader, moof, audioTrack.id) ?: continue
            val timeUs = baseTime * 1_000_000L / audioTrack.timescale
            rawPoints += Fmp4SeekPoint(timeUs, moof.offset)
        }
        if (rawPoints.isEmpty()) return null
        rawPoints.sortBy { it.timeUs }

        val points = ArrayList<Fmp4SeekPoint>(rawPoints.size + 1)
        if (rawPoints.first().timeUs > 0L) {
            points += Fmp4SeekPoint(0L, 0L)
        }
        for (point in rawPoints) {
            val last = points.lastOrNull()
            if (last != null && last.timeUs == point.timeUs) continue
            points += point
        }
        // 0 秒必须从文件开头开始，才能先完整解析 moov 里的轨道信息。
        if (points.first().timeUs == 0L && points.first().position != 0L) {
            points[0] = Fmp4SeekPoint(0L, 0L)
        }
        return Fmp4SeekIndex(points)
    }

    private fun readBox(reader: RangeReader, offset: Long): Box? {
        val header = reader.read(offset, 8) ?: return null
        if (header.size < 8) return null
        val buf = ByteBuffer.wrap(header)
        var size = buf.int.toLong() and 0xFFFFFFFFL
        val typeBytes = ByteArray(4)
        buf.get(typeBytes)
        val type = String(typeBytes, Charsets.US_ASCII)
        var headerSize = 8
        if (size == 1L) {
            val extended = reader.read(offset + 8, 8) ?: return null
            if (extended.size < 8) return null
            size = ByteBuffer.wrap(extended).long
            headerSize = 16
        } else if (size == 0L) {
            // size=0 表示延伸到文件末尾；保留类型用于结束扫描，但不解析内容。
            return Box(offset, -1L, type, headerSize)
        }
        if (size < headerSize) return null
        return Box(offset, size, type, headerSize)
    }

    private fun parseAudioTrack(reader: RangeReader, moov: Box): AudioTrack? {
        if (moov.payloadSize <= 0L || moov.payloadSize > MAX_MOOV_BYTES) return null
        val data = reader.read(moov.payloadOffset, moov.payloadSize.toInt()) ?: return null
        if (data.size < 8) return null
        var offset = 0
        var fallback: AudioTrack? = null
        while (offset + 8 <= data.size) {
            val box = readBoxSlice(data, offset, data.size) ?: break
            if (box.type == "trak") {
                val info = parseTrak(data, box)
                if (info != null) {
                    if (info.isAudio) return info.track
                    if (fallback == null) fallback = info.track
                }
            }
            if (box.end <= offset) break
            offset = box.end
        }
        return fallback
    }

    private fun parseTrak(data: ByteArray, trak: BoxSlice): TrakInfo? {
        var trackId = -1
        var timescale = 0
        var handler: String? = null
        var offset = trak.payloadStart
        while (offset + 8 <= trak.end) {
            val box = readBoxSlice(data, offset, trak.end) ?: break
            when (box.type) {
                "tkhd" -> trackId = readTkhdTrackId(data, box)
                "mdia" -> {
                    var childOffset = box.payloadStart
                    while (childOffset + 8 <= box.end) {
                        val child = readBoxSlice(data, childOffset, box.end) ?: break
                        when (child.type) {
                            "mdhd" -> timescale = readMdhdTimescale(data, child)
                            "hdlr" -> handler = readHdlrType(data, child)
                        }
                        if (child.end <= childOffset) break
                        childOffset = child.end
                    }
                }
            }
            if (box.end <= offset) break
            offset = box.end
        }
        if (trackId <= 0 || timescale <= 0) return null
        return TrakInfo(AudioTrack(trackId, timescale), handler == "soun")
    }

    private fun readTkhdTrackId(data: ByteArray, box: BoxSlice): Int {
        val p = box.payloadStart
        if (p + 4 > box.end) return -1
        val version = data[p].toInt() and 0xFF
        val fieldOffset = if (version == 1) p + 20 else p + 12
        if (fieldOffset + 4 > box.end) return -1
        return ByteBuffer.wrap(data, fieldOffset, 4).int
    }

    private fun readMdhdTimescale(data: ByteArray, box: BoxSlice): Int {
        val p = box.payloadStart
        if (p + 4 > box.end) return 0
        val version = data[p].toInt() and 0xFF
        val fieldOffset = if (version == 1) p + 20 else p + 12
        if (fieldOffset + 4 > box.end) return 0
        return ByteBuffer.wrap(data, fieldOffset, 4).int
    }

    private fun readHdlrType(data: ByteArray, box: BoxSlice): String {
        val fieldOffset = box.payloadStart + 8
        if (fieldOffset + 4 > box.end) return ""
        return String(data, fieldOffset, 4, Charsets.US_ASCII)
    }

    private fun readMoofAudioBaseTime(
        reader: RangeReader,
        moof: Box,
        audioTrackId: Int,
    ): Long? {
        if (moof.payloadSize <= 0L || moof.payloadSize > MAX_MOOF_BYTES) return null
        val data = reader.read(moof.payloadOffset, moof.payloadSize.toInt()) ?: return null
        var offset = 0
        while (offset + 8 <= data.size) {
            val box = readBoxSlice(data, offset, data.size) ?: break
            if (box.type == "traf") {
                var childOffset = box.payloadStart
                var trackId = -1
                var baseTime: Long? = null
                while (childOffset + 8 <= box.end) {
                    val child = readBoxSlice(data, childOffset, box.end) ?: break
                    when (child.type) {
                        "tfhd" -> trackId = readTfhdTrackId(data, child)
                        "tfdt" -> baseTime = readTfdtBaseTime(data, child)
                    }
                    if (child.end <= childOffset) break
                    childOffset = child.end
                }
                if (trackId == audioTrackId && baseTime != null) return baseTime
            }
            if (box.end <= offset) break
            offset = box.end
        }
        return null
    }

    private fun readTfhdTrackId(data: ByteArray, box: BoxSlice): Int {
        val fieldOffset = box.payloadStart + 4
        if (fieldOffset + 4 > box.end) return -1
        return ByteBuffer.wrap(data, fieldOffset, 4).int
    }

    private fun readTfdtBaseTime(data: ByteArray, box: BoxSlice): Long? {
        val p = box.payloadStart
        if (p + 4 > box.end) return null
        val version = data[p].toInt() and 0xFF
        return if (version == 1) {
            if (p + 12 > box.end) return null
            ByteBuffer.wrap(data, p + 4, 8).long
        } else {
            if (p + 8 > box.end) return null
            ByteBuffer.wrap(data, p + 4, 4).int.toLong() and 0xFFFFFFFFL
        }
    }

    private fun readBoxSlice(data: ByteArray, start: Int, limit: Int): BoxSlice? {
        if (start + 8 > limit) return null
        val buf = ByteBuffer.wrap(data, start, 8)
        var size = buf.int.toLong() and 0xFFFFFFFFL
        val typeBytes = ByteArray(4)
        buf.get(typeBytes)
        val type = String(typeBytes, Charsets.US_ASCII)
        var headerSize = 8
        if (size == 1L) {
            if (start + 16 > limit) return null
            size = ByteBuffer.wrap(data, start + 8, 8).long
            headerSize = 16
        } else if (size == 0L) {
            size = (limit - start).toLong()
        }
        if (size < headerSize) return null
        val end = start.toLong() + size
        if (end > limit) return null
        return BoxSlice(start, end.toInt(), start + headerSize, type)
    }
}

/** ExoPlayer 可用的 SeekMap：把跳转目标映射到对应 moof 的字节偏移。 */
internal class Fmp4SeekMap(
    private val index: Fmp4SeekIndex,
    private val durationUs: Long,
) : SeekMap {
    override fun isSeekable(): Boolean = true

    override fun getDurationUs(): Long = durationUs

    override fun getSeekPoints(timeUs: Long): SeekMap.SeekPoints {
        val (first, second) = index.find(timeUs)
        val firstPoint = SeekPoint(first.timeUs, first.position)
        return if (second != null) {
            SeekMap.SeekPoints(firstPoint, SeekPoint(second.timeUs, second.position))
        } else {
            SeekMap.SeekPoints(firstPoint)
        }
    }
}

/**
 * 绑定到单个媒体源的索引句柄：扫描完成后通知解封装器替换 SeekMap，
 * 同时允许播放器在索引就绪前暂存用户的跳转目标。
 */
internal class Fmp4SeekIndexHandle(val url: String) {
    @Volatile
    var index: Fmp4SeekIndex? = null
        private set

    @Volatile
    var isFinished: Boolean = false
        private set

    @Volatile
    var isApplied: Boolean = false
        private set

    /** 解封装器已经报告不可 seek，且索引仍在扫描中。 */
    @Volatile
    var isAwaitingIndex: Boolean = false
        private set

    private var attachedOutput: ExtractorOutput? = null
    private var durationUs: Long = C.TIME_UNSET
    private val appliedListeners = CopyOnWriteArrayList<() -> Unit>()
    private val failedListeners = CopyOnWriteArrayList<() -> Unit>()

    fun addOnAppliedListener(listener: () -> Unit) {
        val alreadyApplied: Boolean
        synchronized(this) {
            alreadyApplied = isApplied
            if (!alreadyApplied) appliedListeners.add(listener)
        }
        if (alreadyApplied) listener()
    }

    fun addOnFailedListener(listener: () -> Unit) {
        val alreadyFailed: Boolean
        synchronized(this) {
            alreadyFailed = isFinished && index == null
            if (!alreadyFailed) failedListeners.add(listener)
        }
        if (alreadyFailed) listener()
    }

    fun attachOutput(output: ExtractorOutput, unseekableMap: SeekMap.Unseekable) {
        var seekMapToEmit: SeekMap? = null
        var appliedNow = false
        synchronized(this) {
            if (attachedOutput != null) return
            attachedOutput = output
            durationUs = unseekableMap.durationUs
            val currentIndex = index
            if (currentIndex != null) {
                seekMapToEmit = Fmp4SeekMap(currentIndex, durationUs)
                isApplied = true
                isAwaitingIndex = false
                appliedNow = true
            } else {
                seekMapToEmit = unseekableMap
                isAwaitingIndex = !isFinished
            }
        }
        seekMapToEmit?.let(output::seekMap)
        if (appliedNow) notifyApplied()
    }

    fun complete(index: Fmp4SeekIndex?) {
        var output: ExtractorOutput? = null
        var seekMapToEmit: SeekMap? = null
        var appliedNow = false
        var failedNow = false
        synchronized(this) {
            if (isFinished) return
            this.index = index
            isFinished = true
            if (index == null) {
                isAwaitingIndex = false
                failedNow = true
            } else {
                output = attachedOutput
                if (output != null && !isApplied) {
                    seekMapToEmit = Fmp4SeekMap(index, durationUs)
                    isApplied = true
                    appliedNow = true
                }
                isAwaitingIndex = false
            }
        }
        if (output != null && seekMapToEmit != null) {
            output.seekMap(seekMapToEmit)
        }
        if (appliedNow) notifyApplied()
        if (failedNow) notifyFailed()
    }

    private fun notifyApplied() {
        appliedListeners.forEach { listener ->
            try {
                listener()
            } catch (_: Exception) {
            }
        }
        appliedListeners.clear()
    }

    private fun notifyFailed() {
        failedListeners.forEach { listener ->
            try {
                listener()
            } catch (_: Exception) {
            }
        }
        failedListeners.clear()
    }
}

/** 包装 FragmentedMp4Extractor，拦截它输出的 Unseekable 并换成自建 SeekMap。 */
internal class Fmp4SeekIndexExtractor(
    private val delegate: Extractor,
    private val handle: Fmp4SeekIndexHandle,
) : Extractor {
    override fun sniff(input: ExtractorInput): Boolean = delegate.sniff(input)

    override fun init(output: ExtractorOutput) {
        delegate.init(object : ExtractorOutput {
            override fun track(id: Int, type: Int): TrackOutput = output.track(id, type)

            override fun endTracks() = output.endTracks()

            override fun seekMap(seekMap: SeekMap) {
                if (seekMap is SeekMap.Unseekable) {
                    handle.attachOutput(output, seekMap)
                } else {
                    output.seekMap(seekMap)
                }
            }
        })
    }

    override fun read(input: ExtractorInput, seekPosition: PositionHolder): Int =
        delegate.read(input, seekPosition)

    override fun seek(position: Long, timeUs: Long) = delegate.seek(position, timeUs)

    override fun release() = delegate.release()
}

/**
 * 按媒体 URL 创建/复用 fMP4 索引扫描任务。
 * 本地缓存直接读文件；网络文件先用 [MusicUrlResolver] 解析真实地址，再用 Range 请求扫描。
 */
internal object Fmp4SeekIndexLoader {
    private const val TAG = "Fmp4SeekIndex"
    private const val MAX_CACHED_HANDLES = 16
    private val MP4_EXTENSIONS = setOf("m4a", "mp4", "m4s", "mov", "3gp")
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val httpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .callTimeout(30, TimeUnit.SECONDS)
            .build()
    }
    private val handles = object : LinkedHashMap<String, Fmp4SeekIndexHandle>(
        MAX_CACHED_HANDLES,
        0.75f,
        true,
    ) {
        override fun removeEldestEntry(
            eldest: MutableMap.MutableEntry<String, Fmp4SeekIndexHandle>?,
        ): Boolean = size > MAX_CACHED_HANDLES
    }

    fun load(context: Context, url: String): Fmp4SeekIndexHandle? {
        if (!isCandidate(url)) return null
        val key = cacheKey(url)
        var shouldStart = false
        val handle = synchronized(handles) {
            val existing = handles[key]
            if (existing != null) {
                existing
            } else {
                Fmp4SeekIndexHandle(url).also {
                    handles[key] = it
                    shouldStart = true
                }
            }
        }
        if (shouldStart) {
            val appContext = context.applicationContext
            scope.launch { scan(appContext, url, handle) }
        }
        return handle
    }

    private fun cacheKey(url: String): String {
        val file = toLocalFile(url) ?: return url
        return "$url#${file.length()}:${file.lastModified()}"
    }

    private fun isCandidate(url: String): Boolean {
        if (url.isBlank()) return false
        if (url.startsWith("http://", ignoreCase = true) ||
            url.startsWith("https://", ignoreCase = true)
        ) {
            if (MusicUrlResolver.isMusicFileApiUrl(url)) return true
            return extensionOf(url) in MP4_EXTENSIONS
        }
        if (url.startsWith("content://", ignoreCase = true)) return false
        return extensionOf(url) in MP4_EXTENSIONS
    }

    private fun extensionOf(url: String): String {
        val path = url.substringBefore('?').substringBefore('#').substringAfterLast('/')
        return path.substringAfterLast('.', "").lowercase()
    }

    private fun toLocalFile(url: String): File? {
        if (url.startsWith("http://", ignoreCase = true) ||
            url.startsWith("https://", ignoreCase = true) ||
            url.startsWith("content://", ignoreCase = true)
        ) {
            return null
        }
        val path = if (url.startsWith("file://", ignoreCase = true)) {
            Uri.parse(url).path
        } else {
            url
        } ?: return null
        return File(path).takeIf { it.isFile }
    }

    private fun scan(context: Context, url: String, handle: Fmp4SeekIndexHandle) {
        var index: Fmp4SeekIndex? = null
        try {
            val localFile = toLocalFile(url)
            if (localFile != null) {
                FileRangeReader(localFile).use { reader ->
                    index = Fmp4SeekIndexParser.parse(reader)
                }
            } else {
                var mediaUrl = url
                if (MusicUrlResolver.isMusicFileApiUrl(mediaUrl)) {
                    mediaUrl = MusicUrlResolver.resolveBlocking(mediaUrl)
                }
                if (extensionOf(mediaUrl) in MP4_EXTENSIONS) {
                    HttpRangeReader(mediaUrl, httpClient).use { reader ->
                        index = Fmp4SeekIndexParser.parse(reader)
                    }
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "fMP4 索引扫描异常: $url", e)
        }
        val finalIndex = index
        if (finalIndex != null) {
            Log.d(TAG, "fMP4 跳转索引就绪: 分片=${finalIndex.points.size}, url=$url")
        } else {
            Log.d(TAG, "fMP4 无需索引或建立失败，沿用默认 seek 行为: url=$url")
        }
        handle.complete(finalIndex)
    }

    private class FileRangeReader(
        file: File,
    ) : Fmp4SeekIndexParser.RangeReader {
        private val raf = RandomAccessFile(file, "r")

        override fun read(position: Long, length: Int): ByteArray? {
            if (length <= 0) return ByteArray(0)
            return try {
                val size = raf.length()
                if (position < 0 || position >= size) return null
                val toRead = minOf(length.toLong(), size - position).toInt()
                if (toRead <= 0) return null
                val bytes = ByteArray(toRead)
                raf.seek(position)
                raf.readFully(bytes)
                bytes
            } catch (e: Exception) {
                Log.w(TAG, "读取本地文件范围失败: offset=$position, length=$length", e)
                null
            }
        }

        override fun close() {
            try {
                raf.close()
            } catch (_: Exception) {
            }
        }
    }

    private class HttpRangeReader(
        private val url: String,
        private val client: OkHttpClient,
    ) : Fmp4SeekIndexParser.RangeReader {
        override fun read(position: Long, length: Int): ByteArray? {
            if (length <= 0) return ByteArray(0)
            val builder = Request.Builder()
                .url(url)
                .header("Range", "bytes=$position-${position + length - 1}")
                .header("Accept-Encoding", "identity")
            NEKO_REQUEST_HEADERS.forEach { (name, value) -> builder.header(name, value) }
            return try {
                client.newCall(builder.build()).execute().use { response ->
                    if (!response.isSuccessful) return null
                    // 非 0 偏移必须拿到 206；若服务端忽略 Range 返回 200，说明不能按偏移读取。
                    if (position > 0L && response.code != 206) return null
                    val bytes = if (response.code == 206) {
                        response.body.bytes()
                    } else {
                        // 防止服务端忽略 Range 时把整首音频拉下来，只取请求的头部字节。
                        response.peekBody(length.toLong()).bytes()
                    }
                    bytes.takeIf { it.isNotEmpty() }
                }
            } catch (e: Exception) {
                Log.w(TAG, "HTTP 范围读取失败: offset=$position, length=$length, url=$url", e)
                null
            }
        }

        override fun close() = Unit
    }
}
