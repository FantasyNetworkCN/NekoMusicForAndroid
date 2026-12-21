package com.neko.music.data.api

import com.neko.music.debug.NekoLog as Log
import com.neko.music.util.UrlConfig
import com.neko.music.util.installNekoClientHeader
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import io.ktor.serialization.kotlinx.json.json
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json

@Serializable
data class LegalDocumentsEnvelope(
    val success: Boolean = false,
    val message: String = "",
    val data: LegalDocumentsData? = null,
)

@Serializable
data class LegalDocumentsData(
    val schema: String = "",
    val revision: String = "",
    val privacyPolicy: LegalDocumentPayload? = null,
    val userAgreement: LegalDocumentPayload? = null,
)

@Serializable
data class LegalDocumentPayload(
    val type: String = "",
    val publishedAt: String = "",
    val updatedAt: String = "",
    val effectiveAt: String = "",
    val modifiedAt: String = "",
    val translations: Map<String, LegalTranslation> = emptyMap(),
)

@Serializable
data class LegalTranslation(
    val title: String = "",
    val summary: String = "",
    val content: String = "",
    val contentHash: String = "",
)

sealed interface LegalFetchResult {
    data class Ok(val rawJson: String, val data: LegalDocumentsData) : LegalFetchResult
    data class Err(val message: String) : LegalFetchResult
}

/**
 * 全端统一法律文档接口：`GET /api/legal/documents`。
 * 服务端按 CDN 公共缓存返回，客户端拿到后按当前语言选择译文并写入本地缓存。
 */
object LegalApi {
    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        coerceInputValues = true
    }

    private val client = HttpClient(OkHttp) {
        installNekoClientHeader()
        install(ContentNegotiation) { json(json) }
        install(HttpTimeout) {
            requestTimeoutMillis = 8_000
            connectTimeoutMillis = 5_000
            socketTimeoutMillis = 8_000
        }
    }

    suspend fun fetchDocuments(): LegalFetchResult {
        return try {
            val raw = client.get(UrlConfig.getApiUrl("/api/legal/documents")).bodyAsText()
            val envelope = json.decodeFromString<LegalDocumentsEnvelope>(raw)
            val data = envelope.data
            if (envelope.success && data != null) {
                LegalFetchResult.Ok(raw, data)
            } else {
                LegalFetchResult.Err(envelope.message.ifBlank { "法律文档暂时不可用" })
            }
        } catch (e: Exception) {
            Log.e("LegalApi", "获取法律文档失败", e)
            LegalFetchResult.Err("网络错误: ${e.message ?: "未知错误"}")
        }
    }
}
