package com.neko.music.data.api

import org.junit.Assert.assertFalse
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LyricsCachePolicyTest {
    @Test
    fun `纯 LRC 缓存与字级缓存都可直接命中`() {
        assertTrue(hasUsableLyricsCache("[00:01.00]歌词", null))
        assertTrue(hasUsableLyricsCache(null, """{"lines":[]}"""))
        assertTrue(hasUsableLyricsCache("[00:01.00]歌词", """{"lines":[]}"""))
    }

    @Test
    fun `空白或缺失缓存不能命中`() {
        assertFalse(hasUsableLyricsCache(null, null))
        assertFalse(hasUsableLyricsCache("", "  \n"))
    }

    @Test
    fun `播放权限轻量探测状态映射`() {
        assertEquals(PlayabilityProbeResult.BLOCKED, classifyPlayabilityProbeStatus(403))
        assertEquals(PlayabilityProbeResult.PLAYABLE, classifyPlayabilityProbeStatus(400))
        assertEquals(PlayabilityProbeResult.PLAYABLE, classifyPlayabilityProbeStatus(200))
        assertEquals(PlayabilityProbeResult.UNSUPPORTED, classifyPlayabilityProbeStatus(404))
        assertEquals(PlayabilityProbeResult.UNKNOWN, classifyPlayabilityProbeStatus(500))
    }
}
