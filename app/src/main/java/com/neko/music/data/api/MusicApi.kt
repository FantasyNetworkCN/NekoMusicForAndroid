package com.neko.music.data.api

import android.content.Context
import com.neko.music.debug.NekoLog as Log
import com.neko.music.data.cache.MusicCacheManager
import com.neko.music.data.model.BatchSearchRequest
import com.neko.music.data.model.LyricsPayload
import com.neko.music.data.model.Music
import com.neko.music.data.model.RichLyricLine
import com.neko.music.data.model.RichLyricRuby
import com.neko.music.data.model.RichLyricWord
import com.neko.music.data.model.SearchItem
import com.neko.music.data.model.SearchRequest
import com.neko.music.util.UrlConfig
import com.neko.music.util.installNekoClientHeader
import com.neko.music.util.preferHttp2AlpnOverHttp1
import com.neko.music.util.protocolLogSuffix
import com.neko.music.util.protocolLogSuffixOrEmpty
import com.neko.music.data.manager.TokenManager
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.plugins.websocket.WebSockets
import io.ktor.client.plugins.websocket.webSocket
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.http.ContentType.Application.Json
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import io.ktor.websocket.Frame
import io.ktor.websocket.readText
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.channels.ReceiveChannel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.SerializationException
import io.ktor.serialization.kotlinx.json.json
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.decodeFromJsonElement

class MusicApi(private val context: Context) {
    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        encodeDefaults = true
    }
    
    private val client = HttpClient(OkHttp) {
        installNekoClientHeader()
        engine {
            config { preferHttp2AlpnOverHttp1() }
        }
        install(HttpTimeout) {
            requestTimeoutMillis = BATCH_SEARCH_TIMEOUT_MS
            connectTimeoutMillis = BATCH_SEARCH_TIMEOUT_MS
            socketTimeoutMillis = BATCH_SEARCH_TIMEOUT_MS
        }
        install(ContentNegotiation) {
            json(json)
        }
        install(WebSockets)
    }
    
    private val baseUrl: String
        get() = UrlConfig.getBaseUrl()
    private val cacheManager = MusicCacheManager.getInstance(context)

    fun close() {
        client.close()
    }

    private companion object {
        const val BATCH_SEARCH_TIMEOUT_MS = 600_000L
        const val BATCH_SEARCH_CHUNK_SIZE = 40
        const val WS_RECOGNITION_TIMEOUT_MS = 45_000L
    }
    
    data class BatchSearchResult(
        val success: Boolean,
        val message: String,
        val results: List<Music?>,
    )

    data class RecognitionMatch(
        val music: Music,
        val confidence: Double,
        val offsetSeconds: Double,
        val sampleDurationSeconds: Double,
    )

    data class RecognitionResult(
        val message: String,
        val match: RecognitionMatch?,
    )

    /**
     * 实时识曲：边录音边发送 16 kHz / 单声道 / s16le PCM。
     * 服务端匹配成功会立即返回；录音结束后如果没有命中，也会返回 match=null。
     */
    suspend fun recognizeMusicStream(frames: ReceiveChannel<ByteArray>): Result<RecognitionResult> {
        return try {
            withTimeout(WS_RECOGNITION_TIMEOUT_MS) {
                val outcome = CompletableDeferred<Result<RecognitionResult>>()
                client.webSocket(urlString = UrlConfig.getMusicRecognitionWsUrl()) {
                    val ready = CompletableDeferred<Unit>()
                    val started = CompletableDeferred<Unit>()
                    val sender = launch {
                        ready.await()
                        send(
                            Frame.Text(
                                """{"type":"start","format":"pcm_s16le","sampleRate":16000,"channels":1}"""
                            )
                        )
                        started.await()
                        for (pcm in frames) {
                            if (pcm.isNotEmpty()) {
                                send(Frame.Binary(true, pcm))
                            }
                        }
                        send(Frame.Text("""{"type":"finish"}"""))
                    }

                    try {
                        for (frame in incoming) {
                            if (frame !is Frame.Text) continue
                            val root = json.parseToJsonElement(frame.readText()) as? JsonObject ?: continue
                            when ((root["type"] as? JsonPrimitive)?.content) {
                                "ready" -> ready.complete(Unit)
                                "started" -> started.complete(Unit)
                                "result" -> {
                                    outcome.complete(parseRecognitionResponse(root))
                                    break
                                }
                                "error" -> {
                                    val message = (root["message"] as? JsonPrimitive)?.content.orEmpty()
                                    outcome.complete(
                                        Result.failure(IOException(message.ifBlank { "识曲请求失败" }))
                                    )
                                    break
                                }
                            }
                        }
                        if (!outcome.isCompleted) {
                            outcome.complete(
                                Result.failure(IOException("识曲连接已关闭，未收到识别结果"))
                            )
                        }
                    } finally {
                        sender.cancel()
                    }
                }
                outcome.await()
            }
        } catch (e: TimeoutCancellationException) {
            Log.e("MusicApi", "Streaming music recognition timed out", e)
            Result.failure(IOException("识曲连接超时，请稍后重试", e))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e("MusicApi", "Streaming music recognition failed${e.protocolLogSuffixOrEmpty()}", e)
            Result.failure(e)
        }
    }

    private fun parseRecognitionResponse(root: JsonObject): Result<RecognitionResult> {
        val success = (root["success"] as? JsonPrimitive)?.content?.toBooleanStrictOrNull() ?: false
        val matched = (root["matched"] as? JsonPrimitive)?.content?.toBooleanStrictOrNull() ?: false
        val message = (root["message"] as? JsonPrimitive)?.content.orEmpty()
        if (!success) {
            return Result.failure(IOException(message.ifBlank { "识曲请求失败" }))
        }
        val data = root["data"] as? JsonObject
        if (!matched || data == null) {
            return Result.success(RecognitionResult(message = message, match = null))
        }
        val music = json.decodeFromJsonElement<Music>(data)
        return Result.success(
            RecognitionResult(
                message = message,
                match = RecognitionMatch(
                    music = music,
                    confidence = (data["confidence"] as? JsonPrimitive)?.content?.toDoubleOrNull() ?: 0.0,
                    offsetSeconds = (data["offsetSeconds"] as? JsonPrimitive)?.content?.toDoubleOrNull() ?: 0.0,
                    sampleDurationSeconds = (data["sampleDurationSeconds"] as? JsonPrimitive)?.content?.toDoubleOrNull() ?: 0.0,
                ),
            )
        )
    }

    suspend fun searchMusicBatch(items: List<SearchItem>): Result<BatchSearchResult> {
        if (items.isEmpty()) {
            return Result.success(BatchSearchResult(success = true, message = "无曲目", results = emptyList()))
        }
        if (items.size <= BATCH_SEARCH_CHUNK_SIZE) {
            return searchMusicBatchOnce(items)
        }
        val mergedResults = ArrayList<Music?>(items.size)
        var lastMessage = ""
        var anySuccess = false
        val chunks = items.chunked(BATCH_SEARCH_CHUNK_SIZE)
        chunks.forEachIndexed { index, chunk ->
            val chunkResult = searchMusicBatchOnce(chunk)
            chunkResult.fold(
                onSuccess = { batch ->
                    mergedResults.addAll(batch.results)
                    if (batch.message.isNotBlank()) lastMessage = batch.message
                    if (batch.success) anySuccess = true
                    Log.d(
                        "MusicApi",
                        "Batch search chunk ${index + 1}/${chunks.size} ok, ${chunk.size} items",
                    )
                },
                onFailure = { return Result.failure(it) },
            )
        }
        val foundCount = mergedResults.count { it != null }
        val message = lastMessage.ifBlank {
            if (foundCount > 0) "搜索成功（$foundCount/${items.size} 已找到）" else "未找到匹配的音乐"
        }
        return Result.success(
            BatchSearchResult(
                success = anySuccess || foundCount > 0,
                message = message,
                results = mergedResults,
            ),
        )
    }

    private suspend fun searchMusicBatchOnce(items: List<SearchItem>): Result<BatchSearchResult> {
        return try {
            val requestBody = json.encodeToString(BatchSearchRequest(items))
            val response = client.post("$baseUrl/api/music/search") {
                contentType(Json)
                setBody(requestBody)
            }
            if (!response.status.isSuccess()) {
                Log.e("MusicApi", "Batch search HTTP ${response.status.value}")
                return Result.failure(MusicSearchBusyException())
            }
            val responseText = response.body<String>().trim()
            if (responseText.isEmpty()) {
                Log.e("MusicApi", "Batch search empty response body")
                return Result.failure(MusicSearchBusyException())
            }
            val jsonResponse = try {
                json.parseToJsonElement(responseText) as JsonObject
            } catch (e: SerializationException) {
                Log.e("MusicApi", "Batch search invalid JSON, len=${responseText.length}", e)
                return Result.failure(MusicSearchBusyException(e))
            }
            val success = jsonResponse["success"]?.toString()?.toBoolean() ?: false
            val message = jsonResponse["message"]?.toString()?.removeSurrounding("\"") ?: ""
            val results = parseBatchSearchResults(jsonResponse["results"])
            if (results.size != items.size) {
                Log.w(
                    "MusicApi",
                    "Batch search result count mismatch: expected=${items.size}, got=${results.size}",
                )
            }
            Result.success(BatchSearchResult(success, message, results))
        } catch (e: MusicSearchBusyException) {
            Result.failure(e)
        } catch (e: Exception) {
            Log.e("MusicApi", "Batch search error${e.protocolLogSuffixOrEmpty()}", e)
            Result.failure(if (shouldTreatAsBusy(e)) MusicSearchBusyException(e) else e)
        }
    }

    private fun shouldTreatAsBusy(e: Throwable): Boolean {
        var current: Throwable? = e
        while (current != null) {
            if (current is SerializationException) return true
            if (current.message?.contains("unexpected end of the input", ignoreCase = true) == true) {
                return true
            }
            current = current.cause
        }
        return false
    }

    private fun parseBatchSearchResults(element: JsonElement?): List<Music?> {
        if (element == null || element is JsonNull) return emptyList()
        val array = element as? JsonArray ?: return emptyList()
        return array.map { el ->
            if (el is JsonNull) {
                null
            } else {
                try {
                    json.decodeFromJsonElement<Music>(el)
                } catch (e: Exception) {
                    Log.w("MusicApi", "Failed to parse batch search result item", e)
                    null
                }
            }
        }
    }

    suspend fun searchMusic(query: String): Result<List<Music>> {
        return try {
            Log.d("MusicApi", "Searching for: $query")
            val searchRequest = SearchRequest(query)
            val requestBody = json.encodeToString(searchRequest)
            Log.d("MusicApi", "Request body JSON: $requestBody")
            
            val response = client.post("$baseUrl/api/music/search") {
                contentType(Json)
                setBody(requestBody)
            }
            
            Log.d("MusicApi", "Response status: ${response.status}${response.protocolLogSuffix()}")
            val responseText = response.body<String>()
            Log.d("MusicApi", "Response raw text: $responseText${response.protocolLogSuffix()}")
            
            // 手动解析响应
            val jsonResponse = json.parseToJsonElement(responseText) as JsonObject
            val success = jsonResponse["success"]?.toString()?.toBoolean() ?: false
            val message = jsonResponse["message"]?.toString()?.removeSurrounding("\"") ?: ""
            val resultsArray = jsonResponse["results"]
            
            Log.d("MusicApi", "Parsed response - success: $success, message: $message, results: $resultsArray${response.protocolLogSuffix()}")
            
            if (success && resultsArray != null) {
                val results = json.decodeFromJsonElement<List<Music>>(resultsArray)
                Log.d("MusicApi", "Found ${results.size} results${response.protocolLogSuffix()}")
                Result.success(results)
            } else {
                Log.e("MusicApi", "Search failed: $message${response.protocolLogSuffix()}")
                Result.failure(Exception(message))
            }
        } catch (e: Exception) {
            Log.e("MusicApi", "Search error${e.protocolLogSuffixOrEmpty()}", e)
            Result.failure(e)
        }
    }
    
    suspend fun getMusicCoverUrl(music: Music): String {
        // 直接返回网络 URL，不使用本地缓存
        val url = UrlConfig.buildMusicCoverUrl(music.id, music.coverFilePath)
        Log.d("MusicApi", "使用网络URL: $url")
        return url
    }
    
    suspend fun getMusicFileUrl(music: Music): String {
        if (music.id < 0) {
            val localUrl = music.filePath.orEmpty()
            check(localUrl.isNotBlank()) { "本地音乐缺少播放路径: ${music.title}" }
            Log.d("MusicApi", "使用本地音频URI: $localUrl")
            return localUrl
        }
        music.filePath?.takeIf { UrlConfig.isLocalUri(it) }?.let { url ->
            Log.d("MusicApi", "使用本地音频URI: $url")
            return url
        }
        music.filePath?.takeIf { it.startsWith("/") || it.startsWith("http") }?.let { path ->
            val url = UrlConfig.buildFullUrl(path)
            Log.d("MusicApi", "使用音乐文件URL: $url")
            return url
        }
        // 直接返回网络 URL，不使用本地缓存
        val url = UrlConfig.getMusicFileUrl(music.id)
        Log.d("MusicApi", "使用网络URL: $url")
        return url
    }
    
    suspend fun getMusicLyricsPayload(music: Music): Result<LyricsPayload> {
        if (music.id < 0) {
            cacheManager.getExistingLyricsContent(music.id)?.let { lyrics ->
                Log.d("MusicApi", "使用本地歌词: ${music.id}")
                return Result.success(LyricsPayload(sanitizeLyricsJsonEscapes(lyrics)))
            }
            return Result.failure(Exception("No local lyrics"))
        }

        var cachedPlainFallback: String? = null
        var cachedRichFallback: String? = null
        if (cacheManager.isCacheEnabled()) {
            val cachedLyrics = cacheManager.getCachedLyricsContent(music.id)
            val cachedRichLyrics = cacheManager.getCachedRichLyricsContent(music.id)
            cachedPlainFallback = cachedLyrics
            cachedRichFallback = cachedRichLyrics
            if (hasUsableLyricsCache(cachedLyrics, cachedRichLyrics)) {
                Log.d("MusicApi", "使用缓存歌词: ${music.id}")
                return Result.success(
                    LyricsPayload(
                        lyrics = sanitizeLyricsJsonEscapes(cachedLyrics.orEmpty()),
                        richLines = parseRichLyricsJson(cachedRichLyrics),
                    )
                )
            }
        }

        // 没有缓存或缓存未启用，从服务器获取
        return try {
            Log.d("MusicApi", "Fetching lyrics for music: ${music.id}")
            val response = client.get("$baseUrl/api/music/info/${music.id}")
            Log.d("MusicApi", "Response status: ${response.status}${response.protocolLogSuffix()}")
            val responseText = response.body<String>()
            Log.d("MusicApi", "Response raw text: $responseText${response.protocolLogSuffix()}")

            val jsonResponse = json.parseToJsonElement(responseText) as JsonObject
            val success = jsonResponse["success"]?.toString()?.toBoolean() ?: false
            val message = jsonResponse["message"]?.toString()?.removeSurrounding("\"") ?: ""
            val dataObject = jsonResponse["data"] as? JsonObject
            val data = extractLyricsFromData(dataObject)
            val richJson = dataObject?.get("lyricsRich")?.takeUnless { it is JsonNull }?.toString()
            val payload = LyricsPayload(data, parseRichLyricsJson(richJson))

            Log.d(
                "MusicApi",
                "Parsed lyrics: lrc=${data.length}, richLines=${payload.richLines.size}" +
                    response.protocolLogSuffix()
            )

            if (success) {
                if (cacheManager.isCacheEnabled()) {
                    if (data.isNotBlank()) {
                        cacheManager.cacheLyrics(music.id, data)
                    }
                    if (!richJson.isNullOrBlank()) {
                        cacheManager.cacheRichLyrics(music.id, richJson)
                    }
                }
                Result.success(payload)
            } else {
                Result.failure(Exception(message))
            }
        } catch (e: Exception) {
            Log.e("MusicApi", "Fetch lyrics error${e.protocolLogSuffixOrEmpty()}", e)
            if (!cachedRichFallback.isNullOrBlank()) {
                return Result.success(
                    LyricsPayload(
                        lyrics = sanitizeLyricsJsonEscapes(cachedPlainFallback.orEmpty()),
                        richLines = parseRichLyricsJson(cachedRichFallback),
                    )
                )
            }
            if (!cachedPlainFallback.isNullOrBlank()) {
                return Result.success(
                    LyricsPayload(sanitizeLyricsJsonEscapes(cachedPlainFallback))
                )
            }
            Result.failure(e)
        }
    }

    suspend fun getMusicLyrics(music: Music): Result<String> =
        getMusicLyricsPayload(music).map { it.lyrics }

    fun getMusicDownloadUrl(music: Music): String {
        return "$baseUrl/api/music/file/${music.id}"
    }
    
    suspend fun getRanking(limit: Int = 8): Result<List<Music>> {
        return try {
            Log.d("MusicApi", "Fetching ranking with limit: $limit")
            val response = client.get("$baseUrl/api/music/ranking?limit=$limit")
            Log.d("MusicApi", "Response status: ${response.status}${response.protocolLogSuffix()}")
            val responseText = response.body<String>()
            Log.d("MusicApi", "Response raw text: $responseText${response.protocolLogSuffix()}")
            
            val jsonResponse = json.parseToJsonElement(responseText) as JsonObject
            val success = jsonResponse["success"]?.toString()?.toBoolean() ?: false
            val message = jsonResponse["message"]?.toString()?.removeSurrounding("\"") ?: ""
            val data = jsonResponse["data"]
            
            Log.d("MusicApi", "Parsed response - success: $success, message: $message, data: $data${response.protocolLogSuffix()}")
            
            if (success && data != null) {
                val results = json.decodeFromJsonElement<List<Music>>(data)
                Log.d("MusicApi", "Found ${results.size} ranking music${response.protocolLogSuffix()}")
                Result.success(results)
            } else {
                Log.e("MusicApi", "Ranking fetch failed: $message${response.protocolLogSuffix()}")
                Result.failure(Exception(message))
            }
        } catch (e: Exception) {
            Log.e("MusicApi", "Ranking fetch error${e.protocolLogSuffixOrEmpty()}", e)
            Result.failure(e)
        }
    }
    
    suspend fun getLatest(limit: Int = 300): Result<List<Music>> {
        return try {
            Log.d("MusicApi", "Fetching latest music with limit: $limit")
            val response = client.get("$baseUrl/api/music/latest?limit=$limit")
            Log.d("MusicApi", "Response status: ${response.status}${response.protocolLogSuffix()}")
            val responseText = response.body<String>()
            Log.d("MusicApi", "Response raw text: $responseText${response.protocolLogSuffix()}")
            
            val jsonResponse = json.parseToJsonElement(responseText) as JsonObject
            val success = jsonResponse["success"]?.toString()?.toBoolean() ?: false
            val message = jsonResponse["message"]?.toString()?.removeSurrounding("\"") ?: ""
            val data = jsonResponse["data"]
            
            Log.d("MusicApi", "Parsed response - success: $success, message: $message, data: $data${response.protocolLogSuffix()}")
            
            if (success && data != null) {
                val results = json.decodeFromJsonElement<List<Music>>(data)
                Log.d("MusicApi", "Found ${results.size} latest music${response.protocolLogSuffix()}")
                Result.success(results)
            } else {
                Log.e("MusicApi", "Latest music fetch failed: $message${response.protocolLogSuffix()}")
                Result.failure(Exception(message))
            }
        } catch (e: Exception) {
            Log.e("MusicApi", "Latest music fetch error${e.protocolLogSuffixOrEmpty()}", e)
            Result.failure(e)
        }
    }

    suspend fun getDailyRecommendations(token: String): Result<List<Music>> {
        if (token.isBlank()) return Result.success(emptyList())
        return try {
            val response = client.get("$baseUrl/api/user/recommendations/daily") {
                header("Authorization", token)
            }
            val responseText = response.body<String>()
            val jsonResponse = json.parseToJsonElement(responseText) as JsonObject
            val success = jsonResponse["success"]?.toString()?.toBoolean() ?: false
            val data = jsonResponse["data"]
            if (success && data is JsonArray) {
                val results = data.mapNotNull { item ->
                    val obj = item as? JsonObject ?: return@mapNotNull null
                    val musicId = (obj["musicId"] as? JsonPrimitive)?.content?.toIntOrNull() ?: return@mapNotNull null
                    Music(
                        id = musicId,
                        title = (obj["title"] as? JsonPrimitive)?.content ?: "未知歌曲",
                        artist = (obj["artist"] as? JsonPrimitive)?.content ?: "未知歌手",
                        album = (obj["album"] as? JsonPrimitive)?.content ?: "",
                        duration = 0,
                    )
                }
                Result.success(results)
            } else {
                Result.failure(Exception("获取每日推荐失败"))
            }
        } catch (e: Exception) {
            com.neko.music.util.AuthErrorHandler.handleApiError(context, e)
            Result.failure(e)
        }
    }

    /**
     * 根据音乐ID获取详情
     * 端点: GET /api/music/info/{id}
     * @param id 音乐ID
     */
    suspend fun getMusicInfo(id: Int): Result<Music> {
        return try {
            Log.d("MusicApi", "Fetching music info for id: $id")
            val response = client.get("$baseUrl/api/music/info/$id") {
                TokenManager.processToken()?.takeIf { it.isNotBlank() }?.let {
                    header("Authorization", it)
                }
            }
            Log.d("MusicApi", "Response status: ${response.status}${response.protocolLogSuffix()}")
            val responseText = response.body<String>()
            Log.d("MusicApi", "Response raw text: $responseText${response.protocolLogSuffix()}")

            val jsonResponse = json.parseToJsonElement(responseText) as JsonObject
            val success = jsonResponse["success"]?.toString()?.toBoolean() ?: false
            val message = jsonResponse["message"]?.toString()?.removeSurrounding("\"") ?: ""
            val data = jsonResponse["data"]

            if (success && data != null) {
                val music = json.decodeFromJsonElement<Music>(data)
                cacheLyricsFromMusicInfo(id, data)
                Log.d("MusicApi", "Music info loaded: ${music.title} - ${music.artist}${response.protocolLogSuffix()}")
                Result.success(music)
            } else {
                Log.e("MusicApi", "Failed to get music info: $message${response.protocolLogSuffix()}")
                Result.failure(Exception(message))
            }
        } catch (e: Exception) {
            Log.e("MusicApi", "Get music info error${e.protocolLogSuffixOrEmpty()}", e)
            Result.failure(e)
        }
    }

    /**
     * 轻量复核在线曲目是否可播放。
     *
     * `/api/music/file/{id}` 在解析音质与记录播放前会先校验播放权限：禁播返回 403；
     * 可播放时因 `separate=invalid` 直接返回 400，不触发音质解析、不计播放次数，
     * 也不会像 `/api/music/info/{id}` 那样重复下载整份歌词。
     * 返回 [PlayabilityProbeResult.UNSUPPORTED] 表示当前服务端不支持该探测方式，
     * 调用方应回退到完整详情接口。
     */
    internal suspend fun checkMusicPlayable(id: Int): PlayabilityProbeResult {
        if (id <= 0) return PlayabilityProbeResult.UNKNOWN
        return try {
            val response = client.get("$baseUrl/api/music/file/$id") {
                parameter("separate", "invalid")
                TokenManager.processToken()?.takeIf { it.isNotBlank() }?.let {
                    header("Authorization", it)
                }
            }
            classifyPlayabilityProbeStatus(response.status.value).also { result ->
                if (result == PlayabilityProbeResult.UNKNOWN) {
                    Log.d(
                        "MusicApi",
                        "轻量复核播放权限返回未知状态: id=$id, status=${response.status.value}" +
                            response.protocolLogSuffix(),
                    )
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("MusicApi", "轻量复核播放权限失败: $id", e)
            PlayabilityProbeResult.UNKNOWN
        }
    }

    private suspend fun cacheLyricsFromMusicInfo(musicId: Int, data: JsonElement) {
        if (!cacheManager.isCacheEnabled()) return
        val dataObject = data as? JsonObject ?: return
        val lyrics = extractLyricsFromData(dataObject)
        if (lyrics.isNotBlank()) {
            cacheManager.cacheLyrics(musicId, lyrics)
        }
        val richJson = dataObject["lyricsRich"]?.takeUnless { it is JsonNull }?.toString()
        if (!richJson.isNullOrBlank()) {
            cacheManager.cacheRichLyrics(musicId, richJson)
        }
    }

    /**
     * 从音乐详情接口 JSON 的 `data.lyrics` 字段取出歌词。
     * 必须使用 [JsonPrimitive.content] 解码，不能对 [JsonElement.toString] 再 `removeSurrounding("\"")`，
     * 否则 JSON 合法转义（如 `\/`、`\"`、`\n`）会残留在 LRC 正文中（下载到本地的 .lrc 亦同）。
     */
    private fun extractLyricsFromData(data: JsonObject?): String {
        if (data == null) return ""
        return when (val el = data["lyrics"]) {
            null, JsonNull -> ""
            is JsonPrimitive -> el.content
            else -> try {
                json.decodeFromJsonElement<String>(el)
            } catch (e: Exception) {
                Log.w("MusicApi", "Lyrics data is not a JSON string, using fallback", e)
                el.toString().removeSurrounding("\"")
                    .replace("\\n", "\n")
                    .replace("\\r", "\r")
                    .replace("\\t", "\t")
                    .replace("\\/", "/")
                    .replace("\\\"", "\"")
                    .replace("\\\\", "\\")
            }
        }
    }

    private fun parseRichLyricsJson(raw: String?): List<RichLyricLine> {
        if (raw.isNullOrBlank()) return emptyList()
        return try {
            val root = json.parseToJsonElement(raw) as? JsonObject ?: return emptyList()
            val rows = root["lines"] as? JsonArray ?: return emptyList()
            rows.mapNotNull { rowElement ->
                val row = rowElement as? JsonObject ?: return@mapNotNull null
                val text = jsonFirstText(row, "text", "word")
                val words = (row["words"] as? JsonArray).orEmpty().mapNotNull { wordElement ->
                    val word = wordElement as? JsonObject ?: return@mapNotNull null
                    val ruby = (word["ruby"] as? JsonArray).orEmpty().mapNotNull { rubyElement ->
                        val rubyRow = rubyElement as? JsonObject ?: return@mapNotNull null
                        RichLyricRuby(
                            startMs = jsonFirstLong(rubyRow, "startMs", "startTime"),
                            endMs = jsonFirstLong(rubyRow, "endMs", "endTime"),
                            text = jsonFirstText(rubyRow, "text", "word"),
                        )
                    }
                    RichLyricWord(
                        startMs = jsonFirstLong(word, "startMs", "startTime"),
                        endMs = jsonFirstLong(word, "endMs", "endTime"),
                        text = jsonFirstText(word, "text", "word"),
                        romanization = jsonFirstText(word, "romanWord", "romanization"),
                        obscene = jsonFirstBoolean(word, "obscene"),
                        ruby = ruby,
                    )
                }
                RichLyricLine(
                    startMs = jsonFirstLong(row, "startMs", "startTime"),
                    endMs = jsonFirstLong(row, "endMs", "endTime"),
                    text = text,
                    translation = jsonFirstText(row, "translation", "translatedLyric"),
                    romanization = jsonFirstText(row, "romanization", "romanLyric"),
                    background = jsonFirstBoolean(row, "background", "isBG"),
                    agent = jsonFirstText(row, "agent"),
                    agentType = jsonFirstText(row, "agentType"),
                    duet = jsonFirstBoolean(row, "duet", "isDuet"),
                    words = words,
                )
            }
        } catch (e: Exception) {
            Log.w("MusicApi", "解析字级歌词失败", e)
            emptyList()
        }
    }

    private fun jsonFirstLong(row: JsonObject, vararg keys: String): Long =
        keys.firstNotNullOfOrNull { key ->
            (row[key] as? JsonPrimitive)?.content?.toLongOrNull()
        } ?: 0L

    private fun jsonFirstBoolean(row: JsonObject, vararg keys: String): Boolean =
        keys.firstNotNullOfOrNull { key ->
            (row[key] as? JsonPrimitive)?.content?.toBooleanStrictOrNull()
        } ?: false

    private fun jsonFirstText(row: JsonObject, vararg keys: String): String =
        keys.firstNotNullOfOrNull { key ->
            row[key]?.let(::jsonLyricText)?.takeIf { it.isNotBlank() }
        }.orEmpty()

    /** 旧缓存中可能仍含 JSON 字面量 `\/`，读缓存时顺带规范化。 */
    private fun sanitizeLyricsJsonEscapes(text: String): String =
        text.replace("\\/", "/")
}

internal fun hasUsableLyricsCache(cachedLyrics: String?, cachedRichLyrics: String?): Boolean =
    !cachedLyrics.isNullOrBlank() || !cachedRichLyrics.isNullOrBlank()

internal enum class PlayabilityProbeResult {
    PLAYABLE,
    BLOCKED,
    UNSUPPORTED,
    UNKNOWN,
}

internal fun classifyPlayabilityProbeStatus(status: Int): PlayabilityProbeResult = when (status) {
    403 -> PlayabilityProbeResult.BLOCKED
    200, 400 -> PlayabilityProbeResult.PLAYABLE
    404, 405 -> PlayabilityProbeResult.UNSUPPORTED
    else -> PlayabilityProbeResult.UNKNOWN
}

/**
 * 歌词 JSON 中的可选字段可能是真正的 `null`。kotlinx.serialization 的 JsonNull 属于
 * JsonPrimitive，直接取 content 会得到字面量 "null"，最终被显示到播放页上。
 */
internal fun jsonLyricText(element: JsonElement?): String {
    if (element == null || element is JsonNull) return ""
    val value = (element as? JsonPrimitive)?.content ?: return ""
    return value.takeUnless { it.trim().equals("null", ignoreCase = true) }.orEmpty()
}
