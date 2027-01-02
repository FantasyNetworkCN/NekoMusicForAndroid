package com.neko.music.data.api

import org.junit.Assert.assertEquals
import org.junit.Test

class UploadLanguageTest {
    @Test
    fun uploadValuesMatchServerOptions() {
        val expected = setOf(
            "中文", "粤语", "上海语", "闽南语", "英文", "日语", "韩语",
            "法语", "德语", "俄语", "西班牙语", "葡萄牙语", "意大利语", "纯音乐"
        )
        assertEquals(expected.size, UploadLanguage.entries.size)
        assertEquals(expected, UploadLanguage.entries.map { it.apiValue }.toSet())
        assertEquals("纯音乐", UploadLanguage.INSTRUMENTAL.apiValue)
    }
}
