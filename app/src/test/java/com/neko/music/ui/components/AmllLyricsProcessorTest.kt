package com.neko.music.ui.components

import com.neko.music.ui.screens.LrcLine
import com.neko.music.ui.screens.LrcSyllable
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AmllLyricsProcessorTest {
    @Test
    fun keepsMultipleBackgroundLinesInOneParallelGroup() {
        val main = LrcLine(
            time = 1f,
            text = "主唱",
            endTime = 3f,
            syllables = listOf(LrcSyllable(1f, "主唱", endTime = 3f)),
        )
        val firstHarmony = LrcLine(
            time = 0.8f,
            text = "和声一",
            endTime = 2f,
            background = true,
            syllables = listOf(LrcSyllable(0.8f, "和声一", endTime = 2f)),
        )
        val secondHarmony = LrcLine(
            time = 1.2f,
            text = "和声二",
            endTime = 2.8f,
            background = true,
            syllables = listOf(LrcSyllable(1.2f, "和声二", endTime = 2.8f)),
        )

        val document = processAmllLyrics(
            listOf(main, firstHarmony, secondHarmony),
            options = AmllOptimizeOptions(tryAdvanceStartTime = false),
        )

        val group = document.groups.single()
        assertEquals(2, group.backgrounds.size)
        assertEquals(listOf("和声一", "和声二"), group.backgrounds.map { it.text })
        assertEquals(0.8f, group.startTime, 0.0001f)
        assertEquals(3f, group.endTime, 0.0001f)
        assertEquals(0.8f, group.main.time, 0.0001f)
        assertTrue(group.backgrounds.all { it.time == 0.8f && it.endTime == 3f })
    }

    @Test
    fun leadingBackgroundLinesAttachToFirstMainLine() {
        val harmony = LrcLine(
            time = 0.5f,
            text = "前奏和声",
            endTime = 1.5f,
            background = true,
        )
        val main = LrcLine(1f, "主唱", endTime = 2f)

        val document = processAmllLyrics(
            listOf(harmony, main),
            options = AmllOptimizeOptions(tryAdvanceStartTime = false),
        )

        val group = document.groups.single()
        assertTrue(!group.main.background)
        assertEquals("主唱", group.main.text)
        assertEquals(listOf("前奏和声"), group.backgrounds.map { it.text })
        assertTrue(group.backgrounds.single().background)
    }

    @Test
    fun backgroundOrderingCanKeepHarmonyBelowMain() {
        val main = LrcLine(
            time = 1f,
            text = "主唱",
            syllables = listOf(LrcSyllable(1f, "主唱", 3f)),
        )
        val earlyHarmony = LrcLine(
            time = 1f,
            text = "早和声",
            background = true,
            syllables = listOf(LrcSyllable(0.5f, "早和声", 2f)),
        )
        val lateHarmony = LrcLine(
            time = 1f,
            text = "晚和声",
            background = true,
            syllables = listOf(LrcSyllable(1.5f, "晚和声", 3.5f)),
        )
        val group = processAmllLyrics(
            listOf(main, earlyHarmony, lateHarmony),
            options = AmllOptimizeOptions(tryAdvanceStartTime = false),
        ).groups.single()

        assertEquals(
            listOf("早和声", "主唱", "晚和声"),
            group.linesInVisualOrder(alwaysPostpositionBackground = false).map { it.text },
        )
        assertEquals(
            listOf("主唱", "早和声", "晚和声"),
            group.linesInVisualOrder(alwaysPostpositionBackground = true).map { it.text },
        )
    }

    @Test
    fun cleansShortOverlapsAndPreservesIntentionalOnes() {
        val shortA = LrcLine(0f, "A", endTime = 1.2f)
        val shortB = LrcLine(1.1f, "B", endTime = 2f)
        val shortDocument = processAmllLyrics(
            listOf(shortA, shortB),
            options = AmllOptimizeOptions(tryAdvanceStartTime = false),
        )
        assertEquals(1.1f, shortDocument.groups[0].endTime, 0.0001f)
        assertEquals(1.1f, shortDocument.groups[0].main.endTime!!, 0.0001f)

        val overlapA = LrcLine(0f, "A", endTime = 2f)
        val overlapB = LrcLine(1.5f, "B", endTime = 2.6f)
        val overlapDocument = processAmllLyrics(
            listOf(overlapA, overlapB),
            options = AmllOptimizeOptions(tryAdvanceStartTime = false),
        )
        assertEquals(2f, overlapDocument.groups[0].endTime, 0.0001f)
    }

    @Test
    fun advancesNextLineLikeAmll() {
        val first = LrcLine(0f, "A", endTime = 1f)
        val second = LrcLine(2f, "B", endTime = 3f)

        val document = processAmllLyrics(listOf(first, second))

        assertEquals(1.4f, document.groups[1].startTime, 0.0001f)
        assertEquals(1.4f, document.groups[1].main.time, 0.0001f)
    }

    @Test
    fun masksObsceneWordsInFullAndPartialModes() {
        val line = LrcLine(
            time = 0f,
            text = "Fuck you",
            syllables = listOf(
                LrcSyllable(0f, "Fuck you", endTime = 1f, obscene = true),
            ),
        )

        val full = processAmllLyrics(
            listOf(line),
            maskMode = AmllObsceneMaskMode.Full,
            options = AmllOptimizeOptions(tryAdvanceStartTime = false),
        ).groups.single().main
        val partial = processAmllLyrics(
            listOf(line),
            maskMode = AmllObsceneMaskMode.Partial,
            options = AmllOptimizeOptions(tryAdvanceStartTime = false),
        ).groups.single().main

        assertEquals("**** ***", full.text)
        assertEquals("F*** **u", partial.text)
        assertEquals(full.text, full.syllables.single().text)
    }
}
