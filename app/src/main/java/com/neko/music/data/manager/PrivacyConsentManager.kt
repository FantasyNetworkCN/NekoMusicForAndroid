package com.neko.music.data.manager

import android.content.Context

/**
 * 隐私政策 / 用户协议同意状态：保存用户已同意时对应法律文档的 revision。
 *
 * 旧版硬编码版本号不再兼容；升级到统一法律文档后需要重新同意一次。
 */
object PrivacyConsentManager {
    private const val PREFS_NAME = "privacy_consent"
    private const val KEY_ACCEPTED_REVISION = "accepted_revision"
    private const val KEY_ACCEPTED_AT = "accepted_at"

    fun acceptedRevision(context: Context): String? =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_ACCEPTED_REVISION, null)
            ?.takeIf { it.isNotBlank() }

    fun hasAccepted(context: Context): Boolean = acceptedRevision(context) != null

    fun accept(context: Context, revision: String) {
        if (revision.isBlank()) return
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_ACCEPTED_REVISION, revision)
            .putLong(KEY_ACCEPTED_AT, System.currentTimeMillis())
            .apply()
    }
}
