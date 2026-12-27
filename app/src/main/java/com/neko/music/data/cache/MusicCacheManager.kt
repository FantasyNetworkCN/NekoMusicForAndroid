package com.neko.music.data.cache

import android.content.Context
import com.neko.music.debug.NekoLog as Log
import com.neko.music.util.MusicUrlResolver
import com.neko.music.util.applyNekoClientHeaders
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/**
 * 音乐缓存管理器
 * 负责缓存音乐文件、封面、歌词等数据
 */
class MusicCacheManager private constructor(private val context: Context) {

    companion object {
        private const val TAG = "MusicCacheManager"
        private const val CACHE_DIR_NAME = "music_cache"
        private const val MUSIC_DIR = "music"
        private const val COVER_DIR = "cover"
        private const val LYRICS_DIR = "lyrics"

        @Volatile
        private var instance: MusicCacheManager? = null

        fun getInstance(context: Context): MusicCacheManager {
            return instance ?: synchronized(this) {
                instance ?: MusicCacheManager(context.applicationContext).also { instance = it }
            }
        }
    }

    private val cacheDir: File by lazy {
    File(context.cacheDir, CACHE_DIR_NAME)
}

private val musicDir: File by lazy {
    File(cacheDir, MUSIC_DIR)
}

private val coverDir: File by lazy {
    File(cacheDir, COVER_DIR)
}

private val lyricsDir: File by lazy {
    File(cacheDir, LYRICS_DIR)
}

private val serverStemDir: File by lazy {
        File(context.cacheDir, "server-stem-chunks-v4")
}

// 创建缓存目录（仅在缓存启用时调用）
private fun ensureCacheDirs() {
    if (!cacheDir.exists()) {
        cacheDir.mkdirs()
    }
    if (!musicDir.exists()) {
        musicDir.mkdirs()
    }
    if (!coverDir.exists()) {
        coverDir.mkdirs()
    }
    if (!lyricsDir.exists()) {
        lyricsDir.mkdirs()
    }
}

    private val downloadLocks = Array(32) { Mutex() }

    private val prefs by lazy {
        context.getSharedPreferences("music_cache", Context.MODE_PRIVATE)
    }

    /**
     * 检查缓存是否启用
     */
    fun isCacheEnabled(): Boolean {
        return prefs.getBoolean("cache_enabled", true)
    }

    /**
     * 获取音乐文件缓存路径
     */
    fun getCachedMusicFile(musicId: Int, quality: String = "hq"): File? {
        if (!isCacheEnabled()) return null

        // 从 SharedPreferences 获取该音乐的扩展名
        val normalizedQuality = quality.trim().lowercase().ifEmpty { "hq" }
        val extension = prefs.getString("music_${musicId}_${normalizedQuality}_ext", "mp3") ?: "mp3"
        val fileName = "music_${musicId}_${normalizedQuality}.$extension"
        val file = File(musicDir, fileName)
        val expectedSize = prefs.getLong("music_${musicId}_${normalizedQuality}_size", 0)

        // 检查文件是否存在且大小合理（至少 1KB）
        if (file.isFile && file.length() > 1024 && (expectedSize <= 0 || file.length() == expectedSize)) {
            return file
        }

        return null
    }

    /**
     * 获取封面缓存路径
     */
    fun getCachedCoverFile(musicId: Int): File? {
        if (!isCacheEnabled()) return null
        val fileName = "cover_$musicId.jpg"
        val file = File(coverDir, fileName)
        return if (file.exists()) file else null
    }

    /**
     * 与 [getCachedCoverFile] 相同的磁盘路径（`cache/music_cache/cover/cover_{id}.jpg`），
     * 若文件已存在则返回，**不**检查 [isCacheEnabled]；用于播放器等在「缓存开关关闭」后仍读取历史已下载封面。
     */
    fun getExistingCoverCacheFile(musicId: Int): File? {
        val file = File(coverDir, "cover_$musicId.jpg")
        return if (file.exists() && file.length() > 0L) file else null
    }

    suspend fun saveLocalCover(musicId: Int, bytes: ByteArray): Result<File> = withContext(Dispatchers.IO) {
        try {
            ensureCacheDirs()
            val file = File(coverDir, "cover_$musicId.jpg")
            FileOutputStream(file).use { output ->
                output.write(bytes)
            }
            Result.success(file)
        } catch (e: Exception) {
            Log.e(TAG, "保存本地封面失败: $musicId", e)
            Result.failure(e)
        }
    }

    /**
     * 获取歌词缓存路径
     */
    fun getCachedLyricsFile(musicId: Int): File? {
        if (!isCacheEnabled()) return null
        val fileName = "lyrics_$musicId.lrc"
        val file = File(lyricsDir, fileName)
        return if (file.exists() && file.length() > 0L) file else null
    }

    fun getCachedRichLyricsFile(musicId: Int): File? {
        if (!isCacheEnabled()) return null
        val file = File(lyricsDir, "lyrics_$musicId.neko.json")
        return if (file.exists() && file.length() > 0L) file else null
    }

    /**
     * 缓存音乐文件
     */
    suspend fun cacheMusicFile(musicId: Int, url: String, title: String = "", artist: String = "", quality: String = "hq"): Result<File> = withContext(Dispatchers.IO) {
        if (!isCacheEnabled()) {
            return@withContext Result.failure(Exception("缓存未启用"))
        }

        val lock = downloadLocks[(musicId.hashCode() and Int.MAX_VALUE) % downloadLocks.size]
        lock.withLock {
            getCachedMusicFile(musicId, quality)?.let { return@withLock Result.success(it) }
            try {
                // 确保缓存目录存在
                ensureCacheDirs()

                // 标记正在缓存
                prefs.edit()
                    .putBoolean("music_${musicId}_caching", true)
                    .apply()

                // 下载文件并获取扩展名；音质接口返回 JSON，需先解析成固定媒体地址
                val normalizedQuality = quality.trim().lowercase().ifEmpty { "hq" }
                val resolvedUrl = MusicUrlResolver.resolveBlocking(url)
                val (extension, file) = downloadFileWithExtension(resolvedUrl, musicId, normalizedQuality)

                // 记录缓存信息
                prefs.edit()
                    .putLong("music_${musicId}_${normalizedQuality}_time", System.currentTimeMillis())
                    .putLong("music_${musicId}_${normalizedQuality}_size", file.length())
                    .putString("music_${musicId}_${normalizedQuality}_title", title)
                    .putString("music_${musicId}_${normalizedQuality}_artist", artist)
                    .putString("music_${musicId}_${normalizedQuality}_ext", extension)
                    .putBoolean("music_${musicId}_caching", false)
                    .apply()

                Log.d(TAG, "音乐文件缓存成功: $musicId ($extension)")
                Result.success(file)
            } catch (e: Exception) {
                // 缓存失败，移除标记并删除不完整的文件
                prefs.edit()
                    .putBoolean("music_${musicId}_caching", false)
                    .apply()
                // 下载先写暂存文件；失败不能删除已经存在的其他音质缓存。
                if (e is CancellationException) throw e
                Log.e(TAG, "缓存音乐文件失败: $musicId", e)
                Result.failure(e)
            }
        }
    }

    /**
     * 缓存封面
     */
    suspend fun cacheCover(musicId: Int, url: String): Result<File> = withContext(Dispatchers.IO) {
        if (!isCacheEnabled()) {
            return@withContext Result.failure(Exception("缓存未启用"))
        }

        try {
            // 确保缓存目录存在
            ensureCacheDirs()

            val fileName = "cover_$musicId.jpg"
            val file = File(coverDir, fileName)

            // 下载文件
            downloadFile(url, file)

            // 记录缓存信息
            prefs.edit()
                .putLong("cover_${musicId}_time", System.currentTimeMillis())
                .putLong("cover_${musicId}_size", file.length())
                .apply()

            Log.d(TAG, "封面缓存成功: $musicId")
            Result.success(file)
        } catch (e: Exception) {
            Log.e(TAG, "缓存封面失败: $musicId", e)
            Result.failure(e)
        }
    }

    /**
     * 缓存歌词
     */
    suspend fun cacheLyrics(musicId: Int, content: String): Result<File> = withContext(Dispatchers.IO) {
        if (!isCacheEnabled()) {
            return@withContext Result.failure(Exception("缓存未启用"))
        }
        if (content.isBlank()) {
            return@withContext Result.failure(IllegalArgumentException("歌词内容为空"))
        }

        try {
            // 确保缓存目录存在
            ensureCacheDirs()

            val fileName = "lyrics_$musicId.lrc"
            val file = File(lyricsDir, fileName)

            // 写入文件
            FileOutputStream(file).use { output ->
                output.write(content.toByteArray(Charsets.UTF_8))
            }

            // 记录缓存信息
            prefs.edit()
                .putLong("lyrics_${musicId}_time", System.currentTimeMillis())
                .putLong("lyrics_${musicId}_size", file.length())
                .apply()

            Log.d(TAG, "歌词缓存成功: $musicId")
            Result.success(file)
        } catch (e: Exception) {
            Log.e(TAG, "缓存歌词失败: $musicId", e)
            Result.failure(e)
        }
    }

    suspend fun cacheRichLyrics(musicId: Int, content: String): Result<File> = withContext(Dispatchers.IO) {
        if (!isCacheEnabled()) {
            return@withContext Result.failure(Exception("缓存未启用"))
        }
        if (content.isBlank()) {
            return@withContext Result.failure(IllegalArgumentException("字级歌词内容为空"))
        }
        try {
            ensureCacheDirs()
            val file = File(lyricsDir, "lyrics_$musicId.neko.json")
            FileOutputStream(file).use { output ->
                output.write(content.toByteArray(Charsets.UTF_8))
            }
            prefs.edit()
                .putLong("lyrics_${musicId}_rich_time", System.currentTimeMillis())
                .putLong("lyrics_${musicId}_rich_size", file.length())
                .apply()
            Result.success(file)
        } catch (e: Exception) {
            Log.e(TAG, "缓存字级歌词失败: $musicId", e)
            Result.failure(e)
        }
    }

    /**
     * 获取缓存的歌词内容
     */
    fun getCachedLyricsContent(musicId: Int): String? {
        if (!isCacheEnabled()) return null
        val file = getCachedLyricsFile(musicId) ?: return null
        return try {
            file.readText(Charsets.UTF_8).takeIf { it.isNotBlank() }
        } catch (e: Exception) {
            Log.e(TAG, "读取缓存歌词失败: $musicId", e)
            null
        }
    }

    fun getCachedRichLyricsContent(musicId: Int): String? {
        if (!isCacheEnabled()) return null
        val file = getCachedRichLyricsFile(musicId) ?: return null
        return try {
            file.readText(Charsets.UTF_8).takeIf { it.isNotBlank() }
        } catch (e: Exception) {
            Log.e(TAG, "读取缓存字级歌词失败: $musicId", e)
            null
        }
    }

    fun getExistingLyricsContent(musicId: Int): String? {
        val file = File(lyricsDir, "lyrics_$musicId.lrc")
        if (!file.exists() || file.length() <= 0L) return null
        return try {
            file.readText(Charsets.UTF_8)
        } catch (e: Exception) {
            Log.e(TAG, "读取本地歌词失败: $musicId", e)
            null
        }
    }

    suspend fun saveLocalLyrics(musicId: Int, content: String): Result<File> = withContext(Dispatchers.IO) {
        try {
            ensureCacheDirs()
            val file = File(lyricsDir, "lyrics_$musicId.lrc")
            FileOutputStream(file).use { output ->
                output.write(content.toByteArray(Charsets.UTF_8))
            }
            prefs.edit()
                .putLong("lyrics_${musicId}_time", System.currentTimeMillis())
                .putLong("lyrics_${musicId}_size", file.length())
                .apply()
            Result.success(file)
        } catch (e: Exception) {
            Log.e(TAG, "保存本地歌词失败: $musicId", e)
            Result.failure(e)
        }
    }

    /**
     * 删除音乐缓存
     */
    fun deleteMusicCache(musicId: Int) {
        try {
            getCachedMusicFile(musicId)?.delete()
            getCachedCoverFile(musicId)?.delete()
            getCachedLyricsFile(musicId)?.delete()
            getCachedRichLyricsFile(musicId)?.delete()
            File(serverStemDir, musicId.toString()).deleteRecursively()

            // 清除缓存记录
            prefs.edit()
                .remove("music_${musicId}_time")
                .remove("music_${musicId}_size")
                .remove("music_${musicId}_title")
                .remove("music_${musicId}_artist")
                .remove("music_${musicId}_ext")
                .remove("music_${musicId}_caching")
                .remove("cover_${musicId}_time")
                .remove("cover_${musicId}_size")
                .remove("lyrics_${musicId}_time")
                .remove("lyrics_${musicId}_size")
                .remove("lyrics_${musicId}_rich_time")
                .remove("lyrics_${musicId}_rich_size")
                .apply()

            Log.d(TAG, "删除音乐缓存: $musicId")
        } catch (e: Exception) {
            Log.e(TAG, "删除音乐缓存失败: $musicId", e)
        }
    }

    /**
     * 禁播后只清播放相关缓存，保留封面与歌词，避免服务端状态变化连带破坏展示数据。
     */
    fun deletePlaybackCache(musicId: Int) {
        try {
            getCachedMusicFile(musicId)?.delete()
            File(serverStemDir, musicId.toString()).deleteRecursively()
            prefs.edit()
                .remove("music_${musicId}_time")
                .remove("music_${musicId}_size")
                .remove("music_${musicId}_title")
                .remove("music_${musicId}_artist")
                .remove("music_${musicId}_ext")
                .remove("music_${musicId}_caching")
                .apply()
            Log.d(TAG, "已清理禁播曲目播放缓存: $musicId")
        } catch (e: Exception) {
            Log.w(TAG, "清理禁播曲目播放缓存失败: $musicId", e)
        }
    }

    /**
     * 更新已缓存音乐的标题
     */
    fun updateMusicTitle(musicId: Int, title: String) {
        prefs.edit()
            .putString("music_${musicId}_title", title)
            .apply()
        Log.d(TAG, "更新音乐标题: $musicId -> $title")
    }

    /**
     * 更新已缓存音乐的演唱者
     */
    fun updateMusicArtist(musicId: Int, artist: String) {
        prefs.edit()
            .putString("music_${musicId}_artist", artist)
            .apply()
        Log.d(TAG, "更新音乐演唱者: $musicId -> $artist")
    }

    /**
     * 清空所有缓存
     */
    fun clearAllCache() {
        try {
            serverStemDir.deleteRecursively()
            if (!isCacheEnabled()) {
                Log.d(TAG, "缓存未启用，跳过清空缓存")
                return
            }
            
            if (cacheDir.exists()) {
                cacheDir.deleteRecursively()
                cacheDir.mkdirs()
                musicDir.mkdirs()
                coverDir.mkdirs()
                lyricsDir.mkdirs()
            }

            // 清除所有缓存记录
            prefs.edit().clear().apply()

            Log.d(TAG, "清空所有缓存")
        } catch (e: Exception) {
            Log.e(TAG, "清空缓存失败", e)
        }
    }

    /**
     * 获取缓存大小（字节）
     */
    fun getCacheSize(): Long {
        val musicBytes = if (cacheDir.exists()) cacheDir.walkTopDown()
            .filter { it.isFile }
            .map { it.length() }
            .sum() else 0L
        val stemBytes = if (serverStemDir.exists()) serverStemDir.walkTopDown()
            .filter { it.isFile }
            .map { it.length() }
            .sum() else 0L
        return musicBytes + stemBytes
    }

    /**
     * 获取缓存大小（格式化字符串）
     */
    fun getCacheSizeFormatted(): String {
        return AppStorageManager.format(getCacheSize())
    }

    /**
     * 获取缓存的音乐数量
     */
    fun getCachedMusicCount(): Int {
        return if (musicDir.exists()) {
            musicDir.listFiles()?.size ?: 0
        } else {
            0
        }
    }

    /**
     * 获取所有缓存的音乐项（音乐ID、标题和演唱者）
     */
    fun getAllCachedItems(): List<Triple<String, String, String>> {
        val items = mutableListOf<Triple<String, String, String>>()
        if (musicDir.exists()) {
            musicDir.listFiles()?.forEach { file ->
                val musicId = file.nameWithoutExtension.replace("music_", "")
                val title = prefs.getString("music_${musicId}_title", "未知歌曲") ?: "未知歌曲"
                val artist = prefs.getString("music_${musicId}_artist", "未知歌手") ?: "未知歌手"
                items.add(Triple(musicId, title, artist))
            }
        }
        return items
    }

    /**
     * 下载文件
     */
    private fun downloadFile(urlString: String, outputFile: File) {
        val url = URL(urlString)
        val connection = (url.openConnection() as HttpURLConnection).applyNekoClientHeaders()
        connection.connectTimeout = 30000
        connection.readTimeout = 30000
        connection.requestMethod = "GET"

        connection.inputStream.use { input ->
            FileOutputStream(outputFile).use { output ->
                input.copyTo(output)
            }
        }
    }

    /**
     * 下载文件并从 Content-Type 获取扩展名
     */
    private fun downloadFileWithExtension(urlString: String, musicId: Int, quality: String): Pair<String, File> {
        val url = URL(urlString)
        val connection = (url.openConnection() as HttpURLConnection).applyNekoClientHeaders()
        connection.connectTimeout = 30000
        connection.readTimeout = 30000
        connection.requestMethod = "GET"

        // 从 Content-Type 获取文件格式
        val contentType = connection.contentType ?: "audio/mpeg"
        val extension = mapContentTypeToExtension(contentType)
        
        Log.d(TAG, "Content-Type: $contentType, 扩展名: $extension")

        // 创建具有正确扩展名的文件
        val file = File(musicDir, "music_${musicId}_${quality}.$extension")

        val temporary = File.createTempFile("music-${musicId}-${quality}-", ".part", musicDir)
        try {
            check(connection.responseCode == HttpURLConnection.HTTP_OK) { "音乐下载失败 HTTP ${connection.responseCode}" }
            val expected = connection.contentLengthLong
            connection.inputStream.use { input ->
                FileOutputStream(temporary).use { output -> input.copyTo(output) }
            }
            check(temporary.length() > 1024 && (expected < 0 || temporary.length() == expected)) {
                "音乐缓存下载不完整"
            }
            check(temporary.renameTo(file)) { "音乐缓存原子替换失败" }
        } finally {
            temporary.delete()
            connection.disconnect()
        }

        return Pair(extension, file)
    }

    /**
     * 将 Content-Type 映射到文件扩展名
     */
    private fun mapContentTypeToExtension(contentType: String): String {
        return when {
            contentType.contains("flac") -> "flac"
            contentType.contains("wav") -> "wav"
            contentType.contains("ogg") -> "ogg"
            contentType.contains("aac") -> "aac"
            contentType.contains("m4a") || contentType.contains("mp4") -> "m4a"
            contentType.contains("wma") -> "wma"
            contentType.contains("ape") -> "ape"
            contentType.contains("eac3") -> "eac3"
            contentType.contains("ac3") -> "ac3"
            contentType.contains("truehd") || contentType.contains("mlp") -> "thd"
            contentType.contains("mpeg") || contentType.contains("mp3") -> "mp3"
            else -> {
                Log.w(TAG, "未知的 Content-Type: $contentType，使用 mp3")
                "mp3"
            }
        }
    }
}
