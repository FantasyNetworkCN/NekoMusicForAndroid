package com.neko.music.ui.components

import com.neko.music.ui.screens.LrcLine
import com.neko.music.ui.screens.LrcSyllable
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class KaraokeAnimationTest {
    @Test
    fun mapsSyllablesToRenderedCharacterRanges() {
        val line = LrcLine(
            time = 1f,
            text = "逐字歌词",
            syllables = listOf(
                LrcSyllable(1f, "逐字", endTime = 2f),
                LrcSyllable(2f, "歌词", endTime = 3f),
            ),
        )

        val timings = buildKaraokeSyllableTimings(line, lineEndTime = 3f)

        assertEquals(2, timings.size)
        assertEquals(0, timings[0].startChar)
        assertEquals(2, timings[0].endChar)
        assertEquals(1f, timings[0].startSeconds)
        assertEquals(2f, timings[0].endSeconds)
        assertEquals(2, timings[1].startChar)
        assertEquals(4, timings[1].endChar)
    }

    @Test
    fun revealProgressIsClampedAndSmooth() {
        val timing = KaraokeSyllableTiming(0, 2, 1f, 2f)

        assertEquals(0f, karaokeRevealProgress(timing, 0.9f))
        val halfway = karaokeRevealProgress(timing, 1.5f)
        assertTrue(halfway in 0f..1f)
        assertEquals(1f, karaokeRevealProgress(timing, 2.1f))
    }

    @Test
    fun leavesLineOnlyLyricsWithoutSyntheticWordTiming() {
        val line = LrcLine(time = 4f, text = "整行歌词")

        val timings = buildKaraokeSyllableTimings(line, lineEndTime = 6f)

        assertTrue(timings.isEmpty())
    }

    @Test
    fun splitsCjkWordIntoPerCharacterTimingsLikeAmll() {
        val line = LrcLine(1f, "你好", syllables = listOf(LrcSyllable(1f, "你好", 3f)))

        val timings = buildAppleGlyphTimings(line, 3f)

        assertEquals(2, timings.size)
        assertEquals(1000f, timings[0].startMs)
        assertEquals(2000f, timings[0].endMs)
        assertEquals(2000f, timings[1].startMs)
        assertEquals(3000f, timings[1].endMs)
        assertEquals(0f, appleGlyphVisual(timings[1], 1900f).reveal)
        assertEquals(1f, appleGlyphVisual(timings[0], 2100f).reveal)
    }

    @Test
    fun longWordUsesLocalCharacterIndexForEmphasis() {
        val line = LrcLine(
            1f, "前面啊",
            syllables = listOf(LrcSyllable(1f, "前面", 2f), LrcSyllable(2f, "啊", 4f)),
        )
        val timings = buildAppleGlyphTimings(line, 4f)
        val tone = timings.last()

        assertEquals(0, tone.toneCharacterIndex)
        assertEquals(1, tone.toneCharacterCount)
        assertTrue(tone.isLongTone)
        assertTrue(tone.lastWord)
        assertEquals(1f, appleGlyphVisual(tone, 1999f).scale)
        val active = appleGlyphVisual(tone, 3000f)
        assertTrue(active.scale > 1f)
        assertTrue(active.glow > 0f)
        assertEquals(1f, appleGlyphVisual(tone, 4500f).scale, 0.0001f)
    }

    @Test
    fun ordinaryWordFloatsWithoutDefaultBounceOrGlow() {
        val line = LrcLine(1f, "字", syllables = listOf(LrcSyllable(1f, "字", 1.5f)))
        val timing = buildAppleGlyphTimings(line, 1.5f).single()

        val visual = appleGlyphVisual(timing, 1250f)

        assertTrue(visual.lift in 0f..1f)
        assertTrue(visual.reveal in 0f..1f)
        assertEquals(1f, visual.scale)
        assertEquals(0f, visual.glow)
        assertEquals(1f, appleGlyphVisual(timing, 2050f).lift)
    }

    @Test
    fun latinWordSharesEmphasisWhileRevealingEachCharacterSeparately() {
        val line = LrcLine(1f, "love", syllables = listOf(LrcSyllable(1f, "love", 3f)))

        val timings = buildAppleGlyphTimings(line, 3f)

        assertTrue(timings.all { it.isLongTone })
        assertTrue(timings.all { it.toneStartMs == 1000f && it.toneDurationMs == 2000f })
        assertEquals(0f, appleGlyphVisual(timings.last(), 1500f).reveal)
        assertTrue(appleGlyphVisual(timings.first(), 1500f).reveal > 0f)
    }

    @Test
    fun supplementaryAndCombiningCharactersKeepTheirGlyphRanges() {
        val line = LrcLine(1f, "🎵e\u0301", syllables = listOf(LrcSyllable(1f, "🎵e\u0301", 3f)))

        val timings = buildAppleGlyphTimings(line, 3f)

        assertEquals(listOf(0 until 2, 2 until 4), appleCharacterRanges(line.text))
        assertEquals(listOf(0, 2), timings.map { it.startChar })
        assertEquals(listOf(2, 4), timings.map { it.endChar })
    }

    @Test
    fun backgroundWordsFloatTwiceAsFarAsMainWords() {
        val line = LrcLine(0f, "a", syllables = listOf(LrcSyllable(0f, "a", 1f)))
        val main = buildAppleGlyphTimings(line, 1f, background = false).single()
        val background = buildAppleGlyphTimings(line, 1f, background = true).single()

        assertEquals(
            appleGlyphVisual(main, 1000f).shakeY * 2f,
            appleGlyphVisual(background, 1000f).shakeY,
            0.0001f,
        )
    }

    @Test
    fun emphasisThresholdMatchesWebAmll() {
        assertTrue(shouldEmphasizeAmllWord("你", 1000f))
        assertTrue(shouldEmphasizeAmllWord("love", 1000f))
        assertFalse(shouldEmphasizeAmllWord("love", 999f))
        assertFalse(shouldEmphasizeAmllWord("hello world", 2000f))
        assertTrue(shouldEmphasizeAmllWord("a", 1000f).not())
    }

    @Test
    fun interludesReserveSpaceOnlyForSevenSecondGaps() {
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
        val display = amllDisplayRows(document.groups, interludes)

        assertEquals(listOf(7f, 17f), display.filter { it.isInterlude }.map { it.startTime })
        assertEquals(listOf(15f, 27f), display.filter { it.isInterlude }.map { it.endTime })
        assertEquals(
            listOf(0, 1),
            display.filter { it.isInterlude }.map { it.interlude!!.anchorIndex },
        )
        assertEquals(
            lines.map { it.text },
            display.filterNot { it.isInterlude }.map { it.group!!.main.text },
        )
    }

    @Test
    fun interludeDotsFollowWebLifecycle() {
        val interlude = AmllInterlude(0f, 12f, 0)
        val config = buildAmllInterludeMotionConfig(interlude, currentSeconds = 0f, forceReset = false)

        assertTrue(config.valid)
        assertFalse(config.fallbackHold)
        assertEquals(5250f, config.breathePeriodMs, 0.01f)
        assertEquals(3750f, config.segmentMs, 0.01f)
        assertEquals(3000f, config.dot3DurationMs, 0.01f)
        assertEquals(0.8f, config.dot3Target, 0.0001f)

        val waiting = amllInterludeVisual(config, 0f)
        assertTrue(waiting.active)
        assertEquals(0f, waiting.opacity, 0.0001f)

        val entering = amllInterludeVisual(config, 1f)
        assertTrue(entering.active)
        assertTrue(entering.opacity > 0f)
        assertTrue(entering.dotOpacities.all { it > 0f })
        assertTrue(entering.scale in 1f..1.25f)

        val exiting = amllInterludeVisual(config, 11.5f)
        assertTrue(exiting.active)
        assertTrue(exiting.scale > 1f)
        assertTrue(exiting.opacity > 0f)

        assertFalse(amllInterludeVisual(config, 12f).active)
    }

    @Test
    fun seekNearInterludeEndHidesDotsLikeWebFallback() {
        val interlude = AmllInterlude(0f, 1.5f, 0)
        val config = buildAmllInterludeMotionConfig(
            interlude,
            currentSeconds = 1.4f,
            forceReset = true,
        )

        assertFalse(config.valid)
        assertFalse(amllInterludeVisual(config, 1.4f).active)
    }

    @Test
    fun placementSpringFollowsDistanceAndUserStrength() {
        val near = amllPlacementSpring(distanceWeight = 0)
        val far = amllPlacementSpring(distanceWeight = 5)
        val stronger = amllPlacementSpring(
            distanceWeight = 0,
            strengthScale = 1.5f,
            dampingScale = 1.2f,
        )

        assertEquals(120f, near.stiffness, 0.0001f)
        assertEquals(20f, far.stiffness, 0.0001f)
        assertEquals(0.95f, near.dampingRatio, 0.0001f)
        assertTrue(stronger.stiffness > near.stiffness)
        assertTrue(stronger.dampingRatio > near.dampingRatio)
    }

    @Test
    fun cubicBezierEasingEndpointsAndContinuity() {
        assertEquals(0f, emphasizeEasing(0f), 0.0001f)
        assertEquals(1f, emphasizeEasing(0.5f), 0.0001f)
        assertEquals(0f, emphasizeEasing(1f), 0.0001f)
        assertTrue((0..1000).all { emphasizeEasing(it / 1000f).isFinite() })
        assertTrue(
            abs(emphasizeEasing(0.499f) - emphasizeEasing(0.5f)) < 0.01f,
        )
    }

    @Test
    fun balancedLineBreaksPreferFullBalancedRows() {
        val breaks = calcAmllLineBreaks(
            widths = floatArrayOf(100f, 100f, 100f, 100f),
            isSpace = booleanArrayOf(false, false, false, false),
            isCjkBoundary = booleanArrayOf(false, false, false, false),
            endsWithPunctuation = booleanArrayOf(false, false, false, false),
            containerWidth = 220f,
        )

        assertEquals(listOf(2), breaks)
    }

    @Test
    fun punctuationAndSpaceOffsetsShareLineWidth() {
        val breaks = calcAmllLineBreaks(
            widths = floatArrayOf(150f, 150f, 50f),
            isSpace = booleanArrayOf(false, false, false),
            isCjkBoundary = booleanArrayOf(false, false, false),
            endsWithPunctuation = booleanArrayOf(false, false, false),
            containerWidth = 200f,
        )

        assertEquals(listOf(1), breaks)
    }

    @Test
    fun cjkWordBoundariesAvoidBreakingInsideWords() {
        val breaks = calcAmllLineBreaks(
            widths = floatArrayOf(100f, 100f, 150f),
            isSpace = booleanArrayOf(false, false, false),
            isCjkBoundary = booleanArrayOf(true, true, true),
            endsWithPunctuation = booleanArrayOf(false, false, false),
            containerWidth = 250f,
            isCjkWordBoundary = booleanArrayOf(false, true, false),
            isSingleCharCjkBoundary = booleanArrayOf(false, false, false),
        )

        assertEquals(listOf(1), breaks)
    }
}
