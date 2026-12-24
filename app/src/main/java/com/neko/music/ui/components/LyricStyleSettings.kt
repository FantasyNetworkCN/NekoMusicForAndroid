package com.neko.music.ui.components

import android.content.SharedPreferences
import com.neko.music.config.AppConfig

data class LyricStyleSettings(
    val fontSizeSp: Float,
    val lineSpacingDp: Float,
    val activeAlpha: Float,
    val inactiveAlpha: Float,
    val scaleCurrentLine: Boolean,
    val glowEnabled: Boolean,
    val karaokeEnabled: Boolean,
    val smoothScrollEnabled: Boolean,
    val centerText: Boolean,
    val showTranslation: Boolean,
    val showRomanization: Boolean,
    val wordFadeWidth: Float,
    val hidePassedLines: Boolean,
    val backgroundAlwaysBelow: Boolean,
    val obsceneMaskMode: AmllObsceneMaskMode,
    val alignPosition: Float,
    val distanceBlurEnabled: Boolean,
    val springStrength: Float,
    val springDamping: Float,
    val staticLyricBackgroundEnabled: Boolean,
) {
    fun resolvedFontSizeSp(isWideLayout: Boolean): Float =
        if (fontSizeSp > 0f) fontSizeSp else 34f
}

object LyricStylePreferences {
    const val FONT_SIZE_MIN = 18f
    const val FONT_SIZE_MAX = 36f
    const val LINE_SPACING_MIN = 8f
    const val LINE_SPACING_MAX = 32f
    const val ACTIVE_ALPHA_MIN = 0.50f
    const val ACTIVE_ALPHA_MAX = 1.00f
    const val INACTIVE_ALPHA_MIN = 0.08f
    const val INACTIVE_ALPHA_MAX = 0.50f
    const val WORD_FADE_WIDTH_MIN = 0.1f
    const val WORD_FADE_WIDTH_MAX = 1.0f
    const val ALIGN_POSITION_MIN = 0.25f
    const val ALIGN_POSITION_MAX = 0.65f
    const val SPRING_SCALE_MIN = 0.5f
    const val SPRING_SCALE_MAX = 1.5f

    const val DEFAULT_FONT_SIZE = 0f
    const val DEFAULT_LINE_SPACING = 14f
    const val DEFAULT_ACTIVE_ALPHA = 1.00f
    const val DEFAULT_INACTIVE_ALPHA = 0.28f
    const val DEFAULT_SCALE_CURRENT = true
    const val DEFAULT_GLOW = true
    const val DEFAULT_KARAOKE = true
    const val DEFAULT_SMOOTH_SCROLL = true
    const val DEFAULT_CENTER_TEXT = false
    const val DEFAULT_SHOW_TRANSLATION = true
    const val DEFAULT_SHOW_ROMANIZATION = true
    const val DEFAULT_WORD_FADE_WIDTH = 0.5f
    const val DEFAULT_HIDE_PASSED_LINES = false
    const val DEFAULT_BACKGROUND_ALWAYS_BELOW = true
    val DEFAULT_OBSCENE_MASK_MODE = AmllObsceneMaskMode.Disabled
    const val DEFAULT_ALIGN_POSITION = 0.34f
    const val DEFAULT_DISTANCE_BLUR = true
    const val DEFAULT_SPRING_STRENGTH = 1f
    const val DEFAULT_SPRING_DAMPING = 1f
    const val DEFAULT_STATIC_LYRIC_BACKGROUND = false

    val keys: Set<String> = setOf(
        AppConfig.PrefConfig.KEY_LYRIC_HIGHLIGHT_COLOR,
        AppConfig.PrefConfig.KEY_LYRIC_FONT_SIZE,
        AppConfig.PrefConfig.KEY_LYRIC_LINE_SPACING,
        AppConfig.PrefConfig.KEY_LYRIC_ACTIVE_ALPHA,
        AppConfig.PrefConfig.KEY_LYRIC_INACTIVE_ALPHA,
        AppConfig.PrefConfig.KEY_LYRIC_SCALE_CURRENT,
        AppConfig.PrefConfig.KEY_LYRIC_GLOW,
        AppConfig.PrefConfig.KEY_LYRIC_KARAOKE,
        AppConfig.PrefConfig.KEY_LYRIC_SMOOTH_SCROLL,
        AppConfig.PrefConfig.KEY_LYRIC_CENTER_TEXT,
        AppConfig.PrefConfig.KEY_LYRIC_SHOW_TRANSLATION,
        AppConfig.PrefConfig.KEY_LYRIC_SHOW_ROMANIZATION,
        AppConfig.PrefConfig.KEY_LYRIC_WORD_FADE_WIDTH,
        AppConfig.PrefConfig.KEY_LYRIC_HIDE_PASSED_LINES,
        AppConfig.PrefConfig.KEY_LYRIC_BACKGROUND_ALWAYS_BELOW,
        AppConfig.PrefConfig.KEY_LYRIC_OBSCENE_MASK_MODE,
        AppConfig.PrefConfig.KEY_LYRIC_ALIGN_POSITION,
        AppConfig.PrefConfig.KEY_LYRIC_DISTANCE_BLUR,
        AppConfig.PrefConfig.KEY_LYRIC_SPRING_STRENGTH,
        AppConfig.PrefConfig.KEY_LYRIC_SPRING_DAMPING,
        AppConfig.PrefConfig.KEY_LYRIC_STATIC_BACKGROUND,
    )

    fun load(prefs: SharedPreferences, isWideLayout: Boolean): LyricStyleSettings {
        val storedFontSize = prefs.getFloat(
            AppConfig.PrefConfig.KEY_LYRIC_FONT_SIZE,
            DEFAULT_FONT_SIZE,
        )
        val fontSize = when {
            storedFontSize <= 0f -> 34f
            else -> storedFontSize.coerceIn(FONT_SIZE_MIN, FONT_SIZE_MAX)
        }
        return LyricStyleSettings(
            fontSizeSp = fontSize,
            lineSpacingDp = prefs.getFloat(
                AppConfig.PrefConfig.KEY_LYRIC_LINE_SPACING,
                DEFAULT_LINE_SPACING,
            ).coerceIn(LINE_SPACING_MIN, LINE_SPACING_MAX),
            activeAlpha = prefs.getFloat(
                AppConfig.PrefConfig.KEY_LYRIC_ACTIVE_ALPHA,
                DEFAULT_ACTIVE_ALPHA,
            ).coerceIn(ACTIVE_ALPHA_MIN, ACTIVE_ALPHA_MAX),
            inactiveAlpha = prefs.getFloat(
                AppConfig.PrefConfig.KEY_LYRIC_INACTIVE_ALPHA,
                DEFAULT_INACTIVE_ALPHA,
            ).coerceIn(INACTIVE_ALPHA_MIN, INACTIVE_ALPHA_MAX),
            scaleCurrentLine = prefs.getBoolean(
                AppConfig.PrefConfig.KEY_LYRIC_SCALE_CURRENT,
                DEFAULT_SCALE_CURRENT,
            ),
            glowEnabled = prefs.getBoolean(
                AppConfig.PrefConfig.KEY_LYRIC_GLOW,
                DEFAULT_GLOW,
            ),
            karaokeEnabled = prefs.getBoolean(
                AppConfig.PrefConfig.KEY_LYRIC_KARAOKE,
                DEFAULT_KARAOKE,
            ),
            smoothScrollEnabled = prefs.getBoolean(
                AppConfig.PrefConfig.KEY_LYRIC_SMOOTH_SCROLL,
                DEFAULT_SMOOTH_SCROLL,
            ),
            centerText = prefs.getBoolean(
                AppConfig.PrefConfig.KEY_LYRIC_CENTER_TEXT,
                DEFAULT_CENTER_TEXT,
            ),
            showTranslation = prefs.getBoolean(
                AppConfig.PrefConfig.KEY_LYRIC_SHOW_TRANSLATION,
                DEFAULT_SHOW_TRANSLATION,
            ),
            showRomanization = prefs.getBoolean(
                AppConfig.PrefConfig.KEY_LYRIC_SHOW_ROMANIZATION,
                DEFAULT_SHOW_ROMANIZATION,
            ),
            wordFadeWidth = prefs.getFloat(
                AppConfig.PrefConfig.KEY_LYRIC_WORD_FADE_WIDTH,
                DEFAULT_WORD_FADE_WIDTH,
            ).coerceIn(WORD_FADE_WIDTH_MIN, WORD_FADE_WIDTH_MAX),
            hidePassedLines = prefs.getBoolean(
                AppConfig.PrefConfig.KEY_LYRIC_HIDE_PASSED_LINES,
                DEFAULT_HIDE_PASSED_LINES,
            ),
            backgroundAlwaysBelow = prefs.getBoolean(
                AppConfig.PrefConfig.KEY_LYRIC_BACKGROUND_ALWAYS_BELOW,
                DEFAULT_BACKGROUND_ALWAYS_BELOW,
            ),
            obsceneMaskMode = AmllObsceneMaskMode.fromPrefValue(
                prefs.getInt(
                    AppConfig.PrefConfig.KEY_LYRIC_OBSCENE_MASK_MODE,
                    DEFAULT_OBSCENE_MASK_MODE.prefValue,
                )
            ),
            alignPosition = prefs.getFloat(
                AppConfig.PrefConfig.KEY_LYRIC_ALIGN_POSITION,
                DEFAULT_ALIGN_POSITION,
            ).coerceIn(ALIGN_POSITION_MIN, ALIGN_POSITION_MAX),
            distanceBlurEnabled = prefs.getBoolean(
                AppConfig.PrefConfig.KEY_LYRIC_DISTANCE_BLUR,
                DEFAULT_DISTANCE_BLUR,
            ),
            springStrength = prefs.getFloat(
                AppConfig.PrefConfig.KEY_LYRIC_SPRING_STRENGTH,
                DEFAULT_SPRING_STRENGTH,
            ).coerceIn(SPRING_SCALE_MIN, SPRING_SCALE_MAX),
            springDamping = prefs.getFloat(
                AppConfig.PrefConfig.KEY_LYRIC_SPRING_DAMPING,
                DEFAULT_SPRING_DAMPING,
            ).coerceIn(SPRING_SCALE_MIN, SPRING_SCALE_MAX),
            staticLyricBackgroundEnabled = prefs.getBoolean(
                AppConfig.PrefConfig.KEY_LYRIC_STATIC_BACKGROUND,
                DEFAULT_STATIC_LYRIC_BACKGROUND,
            ),
        )
    }

    fun save(prefs: SharedPreferences, settings: LyricStyleSettings) {
        prefs.edit()
            .putFloat(AppConfig.PrefConfig.KEY_LYRIC_FONT_SIZE, settings.fontSizeSp)
            .putFloat(AppConfig.PrefConfig.KEY_LYRIC_LINE_SPACING, settings.lineSpacingDp)
            .putFloat(AppConfig.PrefConfig.KEY_LYRIC_ACTIVE_ALPHA, settings.activeAlpha)
            .putFloat(AppConfig.PrefConfig.KEY_LYRIC_INACTIVE_ALPHA, settings.inactiveAlpha)
            .putBoolean(AppConfig.PrefConfig.KEY_LYRIC_SCALE_CURRENT, settings.scaleCurrentLine)
            .putBoolean(AppConfig.PrefConfig.KEY_LYRIC_GLOW, settings.glowEnabled)
            .putBoolean(AppConfig.PrefConfig.KEY_LYRIC_KARAOKE, settings.karaokeEnabled)
            .putBoolean(AppConfig.PrefConfig.KEY_LYRIC_SMOOTH_SCROLL, settings.smoothScrollEnabled)
            .putBoolean(AppConfig.PrefConfig.KEY_LYRIC_CENTER_TEXT, settings.centerText)
            .putBoolean(AppConfig.PrefConfig.KEY_LYRIC_SHOW_TRANSLATION, settings.showTranslation)
            .putBoolean(AppConfig.PrefConfig.KEY_LYRIC_SHOW_ROMANIZATION, settings.showRomanization)
            .putFloat(AppConfig.PrefConfig.KEY_LYRIC_WORD_FADE_WIDTH, settings.wordFadeWidth)
            .putBoolean(AppConfig.PrefConfig.KEY_LYRIC_HIDE_PASSED_LINES, settings.hidePassedLines)
            .putBoolean(
                AppConfig.PrefConfig.KEY_LYRIC_BACKGROUND_ALWAYS_BELOW,
                settings.backgroundAlwaysBelow,
            )
            .putInt(AppConfig.PrefConfig.KEY_LYRIC_OBSCENE_MASK_MODE, settings.obsceneMaskMode.prefValue)
            .putFloat(AppConfig.PrefConfig.KEY_LYRIC_ALIGN_POSITION, settings.alignPosition)
            .putBoolean(AppConfig.PrefConfig.KEY_LYRIC_DISTANCE_BLUR, settings.distanceBlurEnabled)
            .putFloat(AppConfig.PrefConfig.KEY_LYRIC_SPRING_STRENGTH, settings.springStrength)
            .putFloat(AppConfig.PrefConfig.KEY_LYRIC_SPRING_DAMPING, settings.springDamping)
            .putBoolean(
                AppConfig.PrefConfig.KEY_LYRIC_STATIC_BACKGROUND,
                settings.staticLyricBackgroundEnabled,
            )
            .apply()
    }

    fun reset(prefs: SharedPreferences, isWideLayout: Boolean): LyricStyleSettings {
        prefs.edit()
            .remove(AppConfig.PrefConfig.KEY_LYRIC_FONT_SIZE)
            .remove(AppConfig.PrefConfig.KEY_LYRIC_LINE_SPACING)
            .remove(AppConfig.PrefConfig.KEY_LYRIC_ACTIVE_ALPHA)
            .remove(AppConfig.PrefConfig.KEY_LYRIC_INACTIVE_ALPHA)
            .remove(AppConfig.PrefConfig.KEY_LYRIC_SCALE_CURRENT)
            .remove(AppConfig.PrefConfig.KEY_LYRIC_GLOW)
            .remove(AppConfig.PrefConfig.KEY_LYRIC_KARAOKE)
            .remove(AppConfig.PrefConfig.KEY_LYRIC_SMOOTH_SCROLL)
            .remove(AppConfig.PrefConfig.KEY_LYRIC_CENTER_TEXT)
            .remove(AppConfig.PrefConfig.KEY_LYRIC_SHOW_TRANSLATION)
            .remove(AppConfig.PrefConfig.KEY_LYRIC_SHOW_ROMANIZATION)
            .remove(AppConfig.PrefConfig.KEY_LYRIC_WORD_FADE_WIDTH)
            .remove(AppConfig.PrefConfig.KEY_LYRIC_HIDE_PASSED_LINES)
            .remove(AppConfig.PrefConfig.KEY_LYRIC_BACKGROUND_ALWAYS_BELOW)
            .remove(AppConfig.PrefConfig.KEY_LYRIC_OBSCENE_MASK_MODE)
            .remove(AppConfig.PrefConfig.KEY_LYRIC_ALIGN_POSITION)
            .remove(AppConfig.PrefConfig.KEY_LYRIC_DISTANCE_BLUR)
            .remove(AppConfig.PrefConfig.KEY_LYRIC_SPRING_STRENGTH)
            .remove(AppConfig.PrefConfig.KEY_LYRIC_SPRING_DAMPING)
            .remove(AppConfig.PrefConfig.KEY_LYRIC_STATIC_BACKGROUND)
            .apply()
        return load(prefs, isWideLayout)
    }
}
