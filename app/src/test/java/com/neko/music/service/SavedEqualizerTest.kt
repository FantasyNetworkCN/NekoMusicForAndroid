package com.neko.music.service

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SavedEqualizerTest {
    private val gains = List(10) { it - 4.25f }
    private val first = SavedEqualizer("夜晚, 🎧", -3.75f, gains)

    @Test
    fun namesOrderAndAllGainsSurviveReload() {
        val saved = listOf(first, SavedEqualizer("人声", 2f, gains.reversed()))
        val restored = SavedEqualizer.decode(Json.encodeToString(saved))
        assertEquals(saved, restored)
        assertEquals(EqualizerState(true, -3.75f, gains, first.key), restored.first().applied())
    }

    @Test
    fun invalidOrDuplicatePresetsCannotReachProcessor() {
        val saved = listOf(
            first, first.copy(preampDb = 1f), first.copy(name = " "),
            first.copy(name = "短", bandGainsDb = gains.take(9)),
            first.copy(name = "超限", preampDb = -13f),
            first.copy(name = "超限频段", bandGainsDb = List(10) { 13f }),
        )
        assertEquals(listOf(first), SavedEqualizer.decode(Json.encodeToString(saved)))
        assertTrue(SavedEqualizer.decode("[").isEmpty())
    }
}
