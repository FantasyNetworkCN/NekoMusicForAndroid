package com.neko.music.data.api

import org.junit.Assert.assertEquals
import org.junit.Test

class UploadLanguageTest {
    @Test
    fun uploadValuesMatchServerOptions() {
        val expected = listOf(
            "zh", "yue", "wuu", "nan", "en", "ja", "ko",
            "fr", "de", "ru", "es", "pt", "it", "zxx"
        )
        assertEquals(expected.size, UploadLanguage.entries.size)
        assertEquals(expected, UploadLanguage.entries.map { it.apiValue })
        assertEquals("yue", UploadLanguage.CANTONESE.apiValue)
        assertEquals("nan", UploadLanguage.HOKKIEN.apiValue)
        assertEquals("zxx", UploadLanguage.INSTRUMENTAL.apiValue)
    }
}
