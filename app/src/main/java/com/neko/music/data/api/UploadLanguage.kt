package com.neko.music.data.api

import androidx.annotation.StringRes
import com.neko.music.R

/** 界面按当前语言显示，上传始终使用接口约定的固定值。 */
enum class UploadLanguage(@StringRes val label: Int, val apiValue: String) {
    CHINESE(R.string.language_chinese, "中文"),
    CANTONESE(R.string.language_cantonese, "粤语"),
    SHANGHAINESE(R.string.language_shanghainese, "上海语"),
    HOKKIEN(R.string.language_hokkien, "闽南语"),
    ENGLISH(R.string.language_english, "英文"),
    JAPANESE(R.string.language_japanese, "日语"),
    KOREAN(R.string.language_korean, "韩语"),
    FRENCH(R.string.language_french, "法语"),
    GERMAN(R.string.language_german, "德语"),
    RUSSIAN(R.string.language_russian, "俄语"),
    SPANISH(R.string.language_spanish, "西班牙语"),
    PORTUGUESE(R.string.language_portuguese, "葡萄牙语"),
    ITALIAN(R.string.language_italian, "意大利语"),
    INSTRUMENTAL(R.string.language_instrumental, "纯音乐"),
}
