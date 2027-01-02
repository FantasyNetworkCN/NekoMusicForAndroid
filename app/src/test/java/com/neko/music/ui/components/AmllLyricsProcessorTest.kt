package com.neko.music.ui.components

import com.neko.music.data.model.LyricsPayload
import com.neko.music.data.model.RichLyricLine
import com.neko.music.ui.screens.parseLyricsPayload
import com.neko.music.ui.screens.LrcLine
import com.neko.music.ui.screens.LrcSyllable
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AmllLyricsProcessorTest {
    @Test
    fun duetKeepsSingerAndHarmonyOnTheSameSide() {
        val lines = parseLyricsPayload(LyricsPayload("", listOf(
            RichLyricLine(0, 900, "左", agent = "v1", agentType = "person"),
            RichLyricLine(1000, 2000, "右", duet = true, agent = "v2", agentType = "person"),
            RichLyricLine(1200, 1800, "和声", background = true),
            RichLyricLine(2100, 3000, "合唱", agent = "v3", agentType = "group"),
        )))
        val doc = processAmllLyrics(lines)
        assertTrue(doc.hasDuet)
        assertEquals(listOf(false, true, false), doc.groups.map { it.main.duet })
        assertEquals("v2", doc.groups[1].main.agent)
        assertTrue(doc.groups[1].backgrounds.single().duet)
        assertEquals("group", doc.groups[2].main.agentType)
    }

    @Test
    fun defaultBackgroundOrderingKeepsHarmonyBelowMain() {
        assertTrue(LyricStylePreferences.DEFAULT_BACKGROUND_ALWAYS_BELOW)
    }

    @Test
    fun keepsOneBackgroundAndConvertsExcessBackgroundsLikeWeb() {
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

        assertEquals(2, document.groups.size)
        val first = document.groups[0]
        assertEquals("主唱", first.main.text)
        assertEquals(listOf("和声一"), first.backgrounds.map { it.text })
        assertEquals(0.8f, first.startTime, 0.0001f)
        assertEquals(3f, first.endTime, 0.0001f)

        val second = document.groups[1]
        assertEquals("和声二", second.main.text)
        assertTrue(second.backgrounds.isEmpty())
        assertEquals(1.2f, second.startTime, 0.0001f)
        assertEquals(2.8f, second.endTime, 0.0001f)
    }

    @Test
    fun synthesizesWordTimingForBackgroundLinesInDynamicLyrics() {
        val main = LrcLine(
            time = 1f,
            text = "逐字主唱",
            endTime = 3f,
            syllables = listOf(
                LrcSyllable(1f, "逐字", endTime = 2f),
                LrcSyllable(2f, "主唱", endTime = 3f),
            ),
        )
        val background = LrcLine(
            time = 1.5f,
            text = "背景和声",
            endTime = 2.5f,
            background = true,
        )

        val group = processAmllLyrics(
            listOf(main, background),
            options = AmllOptimizeOptions(tryAdvanceStartTime = false),
        ).groups.single()

        val synthesized = group.backgrounds.single().syllables.single()
        assertEquals("背景和声", synthesized.text)
        assertEquals(1.5f, synthesized.time, 0.0001f)
        assertEquals(2.5f, synthesized.endTime!!, 0.0001f)
    }

    @Test
    fun doesNotSynthesizeWordTimingForPlainLineLyrics() {
        val main = LrcLine(1f, "整行主唱", endTime = 3f)
        val background = LrcLine(
            time = 1.5f,
            text = "背景和声",
            endTime = 2.5f,
            background = true,
        )

        val group = processAmllLyrics(
            listOf(main, background),
            options = AmllOptimizeOptions(tryAdvanceStartTime = false),
        ).groups.single()

        assertTrue(group.backgrounds.single().syllables.isEmpty())
    }

    @Test
    fun leadingBackgroundBecomesMainLineLikeWeb() {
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

        assertEquals(2, document.groups.size)
        assertFalse(document.groups[0].main.background)
        assertEquals("前奏和声", document.groups[0].main.text)
        assertTrue(document.groups[0].backgrounds.isEmpty())
        assertEquals("主唱", document.groups[1].main.text)
    }

    @Test
    fun backgroundOrderingCanKeepHarmonyAboveOrBelowMain() {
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
        val group = processAmllLyrics(
            listOf(main, earlyHarmony),
            options = AmllOptimizeOptions(tryAdvanceStartTime = false),
        ).groups.single()

        assertEquals(
            listOf("早和声", "主唱"),
            group.linesInVisualOrder(alwaysPostpositionBackground = false).map { it.text },
        )
        assertEquals(
            listOf("主唱", "早和声"),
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

    @Test
    fun interludesUseSevenSecondGapAndAnchorToPreviousGroup() {
        val lines = listOf(
            LrcLine(5f, "第一句", endTime = 7f),
            LrcLine(15f, "第二句", endTime = 17f),
            LrcLine(27f, "第三句", endTime = 29f),
        )
        val document = processAmllLyrics(
            lines,
            options = AmllOptimizeOptions(tryAdvanceStartTime = false),
        )
        val interludes = amllInterludes(document.groups)

        assertEquals(listOf(7f, 17f), interludes.map { it.startTime })
        assertEquals(listOf(15f, 27f), interludes.map { it.endTime })
        assertEquals(listOf(0, 1), interludes.map { it.anchorIndex })

        val rows = amllDisplayRows(document.groups, interludes)
        assertEquals(
            listOf("第一句", null, "第二句", null, "第三句"),
            rows.map { it.group?.main?.text },
        )
    }

    @Test
    fun timelineKeepsFinishedHighlightUntilNextLineStarts() {
        val groups = processAmllLyrics(
            listOf(
                LrcLine(1f, "A", endTime = 2f),
                LrcLine(5f, "B", endTime = 6f),
            ),
            options = AmllOptimizeOptions(tryAdvanceStartTime = false),
        ).groups
        val interludes = amllInterludes(groups)

        val afterFirst = amllTimelineSnapshot(groups, interludes, 2.5f)
        assertTrue(afterFirst.playingGroups.isEmpty())
        assertEquals(setOf(0), afterFirst.highlightedGroups)
        assertEquals(0, afterFirst.scrollToIndex)
        assertEquals(0, afterFirst.latestHighlightedIndex)

        val secondPlaying = amllTimelineSnapshot(groups, interludes, 5.1f)
        assertEquals(setOf(1), secondPlaying.playingGroups)
        assertEquals(setOf(1), secondPlaying.highlightedGroups)
        assertEquals(1, secondPlaying.scrollToIndex)

        val ended = amllTimelineSnapshot(groups, interludes, 6f)
        assertTrue(ended.isEndOfSong)
        assertTrue(ended.highlightedGroups.isEmpty())
    }

    @Test
    fun timelineClearsHighlightDuringInterlude() {
        val groups = processAmllLyrics(
            listOf(
                LrcLine(1f, "A", endTime = 2f),
                LrcLine(10f, "B", endTime = 11f),
            ),
            options = AmllOptimizeOptions(tryAdvanceStartTime = false),
        ).groups
        val interludes = amllInterludes(groups)
        val snapshot = amllTimelineSnapshot(groups, interludes, 3f)

        assertEquals(2f, snapshot.activeInterlude!!.startTime, 0.0001f)
        assertEquals(10f, snapshot.activeInterlude.endTime, 0.0001f)
        assertTrue(snapshot.highlightedGroups.isEmpty())
    }

    @Test
    fun timelineTracksOverlappingGroupsAndStickyHighlight() {
        val groups = processAmllLyrics(
            listOf(
                LrcLine(1f, "主唱", endTime = 4f),
                LrcLine(2f, "和声", endTime = 3f),
                LrcLine(5f, "下一句", endTime = 9f),
            ),
            options = AmllOptimizeOptions(tryAdvanceStartTime = false),
        ).groups
        val interludes = amllInterludes(groups)

        val both = amllTimelineSnapshot(groups, interludes, 2.5f)
        assertEquals(setOf(0, 1), both.playingGroups)
        assertEquals(setOf(0, 1), both.highlightedGroups)
        assertEquals(0, both.scrollToIndex)
        assertEquals(1, both.latestHighlightedIndex)

        val sticky = amllTimelineSnapshot(groups, interludes, 3.5f)
        assertEquals(setOf(0), sticky.playingGroups)
        assertEquals(setOf(0, 1), sticky.highlightedGroups)

        val next = amllTimelineSnapshot(groups, interludes, 5.1f)
        assertEquals(setOf(2), next.highlightedGroups)
        assertEquals(2, next.scrollToIndex)
    }

    @Test
    fun blurFollowsWebDistanceAndCapsAtFivePixels() {
        assertEquals(
            4f,
            amllBlurRadius(
                index = 0,
                scrollToIndex = 2,
                latestHighlightedIndex = 2,
                enabled = true,
                strength = 1f,
                narrowViewport = false,
            ),
            0.0001f,
        )
        assertEquals(
            2f,
            amllBlurRadius(
                index = 3,
                scrollToIndex = 2,
                latestHighlightedIndex = 2,
                enabled = true,
                strength = 1f,
                narrowViewport = false,
            ),
            0.0001f,
        )
        assertEquals(
            1.6f,
            amllBlurRadius(
                index = 3,
                scrollToIndex = 2,
                latestHighlightedIndex = 2,
                enabled = true,
                strength = 1f,
                narrowViewport = true,
            ),
            0.0001f,
        )
        assertEquals(
            0f,
            amllBlurRadius(
                index = 0,
                scrollToIndex = 2,
                latestHighlightedIndex = 2,
                enabled = false,
                strength = 1f,
                narrowViewport = false,
            ),
            0.0001f,
        )
        assertEquals(
            5f,
            amllBlurRadius(
                index = 0,
                scrollToIndex = 8,
                latestHighlightedIndex = 8,
                enabled = true,
                strength = 1f,
                narrowViewport = false,
            ),
            0.0001f,
        )
    }
}
