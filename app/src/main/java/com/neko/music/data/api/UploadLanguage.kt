package com.neko.music.data.api

import androidx.annotation.StringRes
import com.neko.music.R

/** 界面按当前语言显示，上传始终使用小写语种代码。 */
enum class UploadLanguage(@StringRes val label: Int, val apiValue: String) {
    CHINESE(R.string.language_chinese, "zh"),
    CANTONESE(R.string.language_cantonese, "yue"),
    SHANGHAINESE(R.string.language_shanghainese, "wuu"),
    HOKKIEN(R.string.language_hokkien, "nan"),
    ENGLISH(R.string.language_english, "en"),
    JAPANESE(R.string.language_japanese, "ja"),
    KOREAN(R.string.language_korean, "ko"),
    FRENCH(R.string.language_french, "fr"),
    GERMAN(R.string.language_german, "de"),
    RUSSIAN(R.string.language_russian, "ru"),
    SPANISH(R.string.language_spanish, "es"),
    PORTUGUESE(R.string.language_portuguese, "pt"),
    ITALIAN(R.string.language_italian, "it"),
    INSTRUMENTAL(R.string.language_instrumental, "zxx"),
}
