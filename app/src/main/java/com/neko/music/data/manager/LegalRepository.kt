package com.neko.music.data.manager

import android.content.Context
import android.content.SharedPreferences
import com.neko.music.data.api.LegalApi
import com.neko.music.data.api.LegalDocumentPayload
import com.neko.music.data.api.LegalDocumentsData
import com.neko.music.data.api.LegalDocumentsEnvelope
import com.neko.music.data.api.LegalFetchResult
import com.neko.music.data.api.LegalTranslation
import com.neko.music.util.NekoAcceptLanguage
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json

data class SelectedLegalDocument(
    val translation: LegalTranslation,
    val locale: String,
    val document: LegalDocumentPayload,
) {
    val title: String get() = translation.title
    val summary: String get() = translation.summary
    val content: String get() = translation.content
}

/**
 * 法律文档仓库：网络优先、失败回退本地缓存；按 App 当前语言和回落链选择译文。
 */
object LegalRepository {
    private const val PREFS_NAME = "legal_documents_cache"
    private const val KEY_JSON = "response_json"

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        coerceInputValues = true
    }

    suspend fun load(context: Context): LegalDocumentsData {
        val prefs = context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return when (val result = LegalApi.fetchDocuments()) {
            is LegalFetchResult.Ok -> {
                prefs.edit().putString(KEY_JSON, result.rawJson).apply()
                result.data
            }

            is LegalFetchResult.Err -> {
                val cached = readCache(prefs)
                if (cached != null) cached else throw IllegalStateException(result.message)
            }
        }
    }

    fun select(document: LegalDocumentPayload?): SelectedLegalDocument? {
        if (document == null) return null
        val translations = document.translations
        for (tag in preferredLocales()) {
            val translation = translations[tag]
            if (translation != null && (translation.title.isNotBlank() || translation.content.isNotBlank())) {
                return SelectedLegalDocument(translation, tag, document)
            }
        }
        val fallback = translations.entries.firstOrNull {
            it.value.title.isNotBlank() || it.value.content.isNotBlank()
        } ?: return null
        return SelectedLegalDocument(fallback.value, fallback.key, document)
    }

    fun preferredLocales(): List<String> {
        val header = NekoAcceptLanguage.headerValue().lowercase()
        return when {
            header.startsWith("zh-hk") -> listOf("zh-HK", "zh-TW", "zh-CN")
            header.startsWith("zh-hant") || header.startsWith("zh-tw") -> listOf("zh-TW", "zh-HK", "zh-CN")
            header.startsWith("zh") -> listOf("zh-CN", "zh-TW", "zh-HK")
            header.startsWith("ja") -> listOf("ja", "en", "zh-CN")
            header.startsWith("ko") -> listOf("ko", "en", "zh-CN")
            header.startsWith("en") -> listOf("en", "zh-CN")
            else -> listOf("zh-CN", "en")
        }
    }

    fun formatDate(isoDate: String): String {
        val match = Regex("^(\\d{4})-(\\d{2})-(\\d{2})$").matchEntire(isoDate) ?: return isoDate
        val (year, month, day) = match.destructured
        val chinese = NekoAcceptLanguage.headerValue().startsWith("zh", ignoreCase = true)
        return if (chinese) {
            "${year}年${month.toInt()}月${day.toInt()}日"
        } else {
            "$year-$month-$day"
        }
    }

    private fun readCache(prefs: SharedPreferences): LegalDocumentsData? {
        val raw = prefs.getString(KEY_JSON, null)?.takeIf { it.isNotBlank() } ?: return null
        return runCatching {
            json.decodeFromString<LegalDocumentsEnvelope>(raw).data
        }.getOrNull()
    }
}
