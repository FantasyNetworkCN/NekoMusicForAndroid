package com.neko.music.ui.components

import android.content.Context
import android.graphics.Typeface
import android.os.Build
import androidx.annotation.RequiresApi
import android.util.Log
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.core.content.res.ResourcesCompat
import com.neko.music.R

/**
 * 歌词固定使用 iOS SF Pro 的拉丁字形，中文、日文等 SF Pro 不含的字形回退到
 * 仓库内置的开源 Noto Sans SC，不跟随用户自定义系统字体。
 */
internal data class LyricFontSet(
    val regularFamily: FontFamily,
    val semiboldFamily: FontFamily,
    val boldFamily: FontFamily,
    val regularTypeface: Typeface,
    val semiboldTypeface: Typeface,
    val boldTypeface: Typeface,
)

internal object LyricFontProvider {
    @Volatile
    private var cached: LyricFontSet? = null

    @Synchronized
    fun obtain(context: Context): LyricFontSet {
        cached?.let { return it }
        val appContext = context.applicationContext
        val regular = buildTypeface(appContext, R.font.sf_pro_lyric_regular)
        val semibold = buildTypeface(appContext, R.font.sf_pro_lyric_semibold)
        val bold = buildTypeface(appContext, R.font.sf_pro_lyric_bold)
        val set = LyricFontSet(
            regularFamily = androidx.compose.ui.text.font.FontFamily(regular),
            semiboldFamily = androidx.compose.ui.text.font.FontFamily(semibold),
            boldFamily = androidx.compose.ui.text.font.FontFamily(bold),
            regularTypeface = regular,
            semiboldTypeface = semibold,
            boldTypeface = bold,
        )
        cached = set
        return set
    }

    private fun buildTypeface(context: Context, sfProResource: Int): Typeface {
        val cjkFallback = runCatching {
            ResourcesCompat.getFont(context, R.font.noto_sans_sc_regular)
        }.onFailure {
            Log.w("LyricTypography", "加载 Noto Sans SC 回退字体失败", it)
        }.getOrNull()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            buildCompositeTypeface(context, sfProResource, R.font.noto_sans_sc_regular)
                ?.let { return it }
        }
        // Android 9 及以下没有 CustomFallbackBuilder，至少固定使用内置 CJK 字体，避免系统字体混入。
        return cjkFallback ?: Typeface.DEFAULT
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    private fun buildCompositeTypeface(
        context: Context,
        primaryResource: Int,
        fallbackResource: Int,
    ): Typeface? = runCatching {
        val primary = android.graphics.fonts.FontFamily.Builder(
            android.graphics.fonts.Font.Builder(context.resources, primaryResource).build(),
        ).build()
        val fallback = android.graphics.fonts.FontFamily.Builder(
            android.graphics.fonts.Font.Builder(context.resources, fallbackResource).build(),
        ).build()
        Typeface.CustomFallbackBuilder(primary)
            .addCustomFallback(fallback)
            .build()
    }.onFailure {
        Log.w("LyricTypography", "合并 SF Pro 与 CJK 回退字体失败", it)
    }.getOrNull()
}

@Composable
internal fun rememberLyricFontSet(): LyricFontSet {
    val context = LocalContext.current
    return remember(context) { LyricFontProvider.obtain(context) }
}
