package com.neko.music.ui.components

import androidx.compose.animation.core.Easing
import com.neko.music.ui.screens.LrcLine
import java.text.BreakIterator
import java.util.Locale
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

// 动效模型对齐 AMLL Web 端 LyricPlayer 的强调、上浮与渐变扫光参数。
internal object AppleLyricMotion {
    const val InactiveLineScale = 0.97f
    const val FocusColorDurationMs = 120
    const val GradientWidth = 0.7f
    const val GradientReduction = 0.65f
    const val BackgroundOpacity = 0.4f
    const val SubLineOpacity = 0.3f
    const val WordFloatEm = 0.05f
    const val BackgroundWordFloatEm = 0.1f
}

internal data class KaraokeSyllableTiming(
    val startChar: Int,
    val endChar: Int,
    val startSeconds: Float,
    val endSeconds: Float,
)

internal fun buildKaraokeSyllableTimings(
    line: LrcLine,
    lineEndTime: Float,
): List<KaraokeSyllableTiming> {
    if (line.text.isEmpty() || line.syllables.isEmpty()) return emptyList()
    var searchFrom = 0
    return line.syllables.mapIndexedNotNull { index, syllable ->
        if (syllable.text.isEmpty()) return@mapIndexedNotNull null
        val needle = if (syllable.text.isBlank()) syllable.text else syllable.text.trim()
        val startChar = line.text.indexOf(needle, searchFrom)
        if (startChar < 0) return@mapIndexedNotNull null
        val endChar = startChar + needle.length
        searchFrom = endChar
        val start = max(line.time, syllable.time)
        KaraokeSyllableTiming(
            startChar, endChar, start,
            max(start + 0.001f, syllable.endTime ?: line.syllables.getOrNull(index + 1)?.time ?: lineEndTime),
        )
    }
}

internal fun karaokeRevealProgress(timing: KaraokeSyllableTiming, playheadSeconds: Float): Float =
    lyricSmootherStep((playheadSeconds - timing.startSeconds) /
        (timing.endSeconds - timing.startSeconds).coerceAtLeast(0.001f))

internal data class AppleGlyphTiming(
    val startChar: Int,
    val endChar: Int,
    val startMs: Float,
    val endMs: Float,
    val toneStartMs: Float,
    val toneDurationMs: Float,
    val toneCharacterIndex: Int,
    val toneCharacterCount: Int,
    val emphasized: Boolean = false,
    val lastWord: Boolean = false,
    val background: Boolean = false,
) {
    val isLongTone: Boolean get() = emphasized
}

internal data class AppleGlyphVisual(
    val reveal: Float,
    val lift: Float,
    val scale: Float,
    val glow: Float,
    val shakeX: Float,
    val shakeY: Float,
)

private data class AppleWordSlice(
    val startChar: Int,
    val endChar: Int,
    val startMs: Float,
    val endMs: Float,
    val text: String,
)

internal fun appleCharacterRanges(text: String): List<IntRange> {
    val iterator = BreakIterator.getCharacterInstance(Locale.ROOT).apply { setText(text) }
    return buildList {
        var start = iterator.first()
        var end = iterator.next()
        while (end != BreakIterator.DONE) {
            add(start until end)
            start = end
            end = iterator.next()
        }
    }
}

internal fun buildAppleGlyphTimings(
    line: LrcLine,
    lineEndTime: Float,
    background: Boolean = false,
): List<AppleGlyphTiming> {
    val characters = appleCharacterRanges(line.text)
    val syllables = buildKaraokeSyllableTimings(line, lineEndTime)
    if (syllables.isEmpty()) return emptyList()

    val wordSlices = buildList {
        syllables.forEach { syllable ->
            val ranges = characters.filter {
                it.first >= syllable.startChar && it.first < syllable.endChar
            }
            if (ranges.isEmpty()) return@forEach
            val durationMs = (syllable.endSeconds - syllable.startSeconds) * 1000f
            val startMs = syllable.startSeconds * 1000f
            val totalLength = ranges.sumOf { it.last - it.first + 1 }.coerceAtLeast(1)
            val syllableText = line.text.substring(syllable.startChar, syllable.endChar)
            val allCjk = syllableText.isNotBlank() &&
                syllableText.codePoints().allMatch(::isAmllCjkCodePoint)

            if (allCjk && ranges.size > 1) {
                var consumed = 0
                ranges.forEach { range ->
                    val glyphLength = range.last - range.first + 1
                    val sliceStart = startMs + durationMs * consumed / totalLength
                    consumed += glyphLength
                    val sliceEnd = startMs + durationMs * consumed / totalLength
                    add(
                        AppleWordSlice(
                            startChar = range.first,
                            endChar = range.last + 1,
                            startMs = sliceStart,
                            endMs = sliceEnd,
                            text = line.text.substring(range),
                        ),
                    )
                }
                return@forEach
            }

            val runs = mutableListOf<MutableList<IntRange>>()
            var currentRun = mutableListOf<IntRange>()
            ranges.forEach { range ->
                if (line.text.substring(range).isBlank()) {
                    if (currentRun.isNotEmpty()) {
                        runs += currentRun
                        currentRun = mutableListOf()
                    }
                } else {
                    currentRun += range
                }
            }
            if (currentRun.isNotEmpty()) runs += currentRun

            runs.forEach { run ->
                val runStartChar = run.first().first
                val runEndChar = run.last().last + 1
                val unitsBefore = ranges
                    .filter { it.last < runStartChar }
                    .sumOf { it.last - it.first + 1 }
                val runUnits = run.sumOf { it.last - it.first + 1 }
                val sliceStart = startMs + durationMs * unitsBefore / totalLength
                val sliceEnd = startMs + durationMs * (unitsBefore + runUnits) / totalLength
                add(
                    AppleWordSlice(
                        startChar = runStartChar,
                        endChar = runEndChar,
                        startMs = sliceStart,
                        endMs = sliceEnd,
                        text = line.text.substring(runStartChar, runEndChar),
                    ),
                )
            }
        }
    }.let { slices ->
        // 相邻且没有空格的拉丁音节视为同一个单词，与 AMLL chunkAndSplitLyricWords 一致。
        val merged = mutableListOf<AppleWordSlice>()
        slices.forEach { slice ->
            val previous = merged.lastOrNull()
            val gap = previous?.let { line.text.substring(it.endChar, slice.startChar) }.orEmpty()
            val sameLatinWord = previous != null &&
                gap.isBlank() &&
                previous.text.codePoints().allMatch(::isLatinCodePoint) &&
                slice.text.codePoints().allMatch(::isLatinCodePoint)
            if (sameLatinWord) {
                merged[merged.lastIndex] = previous.copy(
                    endChar = slice.endChar,
                    endMs = max(previous.endMs, slice.endMs),
                    text = previous.text + slice.text,
                )
            } else {
                merged += slice
            }
        }
        merged
    }

    val lastNonBlank = wordSlices.indexOfLast { it.text.isNotBlank() }
    val result = mutableListOf<AppleGlyphTiming>()
    wordSlices.forEachIndexed { wordIndex, word ->
        val ranges = characters.filter {
            it.first >= word.startChar && it.first < word.endChar &&
                !line.text.substring(it).isBlank()
        }
        val totalLength = ranges.sumOf { it.last - it.first + 1 }.coerceAtLeast(1)
        val durationMs = max(1f, word.endMs - word.startMs)
        val emphasized = shouldEmphasizeAmllWord(
            text = word.text,
            durationMs = durationMs,
        )
        var consumed = 0
        ranges.forEachIndexed { index, range ->
            val glyphLength = range.last - range.first + 1
            val startMs = word.startMs + durationMs * consumed / totalLength
            consumed += glyphLength
            val endMs = word.startMs + durationMs * consumed / totalLength
            result += AppleGlyphTiming(
                startChar = range.first,
                endChar = range.last + 1,
                startMs = startMs,
                endMs = max(startMs + 0.001f, endMs),
                toneStartMs = word.startMs,
                toneDurationMs = durationMs,
                toneCharacterIndex = index,
                toneCharacterCount = ranges.size.coerceAtLeast(1),
                emphasized = emphasized,
                lastWord = wordIndex == lastNonBlank,
                background = background,
            )
        }
    }
    return result
}

internal fun shouldEmphasizeAmllWord(text: String, durationMs: Float): Boolean {
    if (durationMs < 1000f) return false
    val trimmed = text.trim()
    if (trimmed.isEmpty()) return false
    return if (trimmed.codePoints().allMatch(::isAmllCjkCodePoint)) {
        true
    } else {
        trimmed.length in 2..7
    }
}

internal fun appleGlyphVisual(timing: AppleGlyphTiming, nowMs: Float): AppleGlyphVisual {
    val duration = (timing.endMs - timing.startMs).coerceAtLeast(1f)
    val raw = ((nowMs - timing.startMs) / duration).coerceIn(0f, 1f)
    val reveal = lyricSmootherStep(raw)
    val wordElapsed = (nowMs - timing.toneStartMs).coerceAtLeast(0f)
    val wordDuration = max(1000f, timing.toneDurationMs)
    val floatHeight = if (timing.background) {
        AppleLyricMotion.BackgroundWordFloatEm
    } else {
        AppleLyricMotion.WordFloatEm
    }

    if (!timing.emphasized) {
        val floatProgress = easeOutCubic((wordElapsed / wordDuration).coerceIn(0f, 1f))
        return AppleGlyphVisual(
            reveal = reveal,
            lift = floatProgress,
            scale = 1f,
            glow = 0f,
            shakeX = 0f,
            shakeY = -floatProgress * floatHeight,
        )
    }

    var du = wordDuration
    var amount = du / 2000f
    amount = if (amount > 1f) sqrt(amount) else amount * amount * amount
    var glowLevel = du / 3000f
    glowLevel = if (glowLevel > 1f) sqrt(glowLevel) else glowLevel * glowLevel * glowLevel
    amount *= 0.6f
    glowLevel *= 0.5f
    if (timing.lastWord) {
        amount *= 1.6f
        glowLevel *= 1.5f
        du *= 1.2f
    }
    amount = min(1.2f, amount)
    glowLevel = min(0.8f, glowLevel)

    val charDelay = du / 2.5f * timing.toneCharacterIndex /
        timing.toneCharacterCount.coerceAtLeast(1)
    val emphasisProgress = ((wordElapsed - charDelay) / du).coerceIn(0f, 1f)
    val emphasis = emphasizeEasing(emphasisProgress)
    val floatProgress = (wordElapsed / (du * 1.4f)).coerceIn(0f, 1f)
    val floatCurve = sin(floatProgress * kotlin.math.PI.toFloat()) + floatProgress
    val offsetX = -emphasis * 0.03f * amount *
        (timing.toneCharacterCount * 0.5f - timing.toneCharacterIndex)
    val offsetY = -emphasis * 0.025f * amount - floatCurve * floatHeight
    return AppleGlyphVisual(
        reveal = reveal,
        lift = floatCurve.coerceIn(0f, 1.5f),
        scale = 1f + emphasis * 0.1f * amount,
        glow = emphasis * glowLevel,
        shakeX = offsetX,
        shakeY = offsetY,
    )
}

private fun easeOutCubic(value: Float): Float {
    val inverted = 1f - value.coerceIn(0f, 1f)
    return 1f - inverted * inverted * inverted
}

internal fun emphasizeEasing(progress: Float): Float {
    val x = progress.coerceIn(0f, 1f)
    return if (x < 0.5f) {
        cubicBezierEasing(x / 0.5f, 0.2f, 0.4f, 0.58f, 1f)
    } else {
        1f - cubicBezierEasing((x - 0.5f) / 0.5f, 0.3f, 0f, 0.58f, 1f)
    }
}

internal fun cubicBezierEasing(
    x: Float,
    x1: Float,
    y1: Float,
    x2: Float,
    y2: Float,
): Float {
    val target = x.coerceIn(0f, 1f)
    if (target <= 0f) return 0f
    if (target >= 1f) return 1f
    var low = 0f
    var high = 1f
    repeat(24) {
        val mid = (low + high) * 0.5f
        val sample = sampleBezier(mid, x1, x2)
        if (sample < target) low = mid else high = mid
    }
    return sampleBezier((low + high) * 0.5f, y1, y2)
}

private fun sampleBezier(t: Float, p1: Float, p2: Float): Float {
    val inverse = 1f - t
    return 3f * inverse * inverse * t * p1 + 3f * inverse * t * t * p2 + t * t * t
}

internal fun isAmllCjkCodePoint(codePoint: Int): Boolean =
    codePoint in 0x1100..0x11FF ||
        codePoint in 0x2000..0x33FF ||
        codePoint in 0x3400..0x4DBF ||
        codePoint in 0x4E00..0x9FFF ||
        codePoint in 0xF900..0xFAFF ||
        codePoint in 0xFE30..0xFE4F ||
        codePoint in 0xFF00..0xFFEF ||
        codePoint in 0x20000..0x3FFFF

private fun isLatinCodePoint(codePoint: Int): Boolean =
    Character.UnicodeScript.of(codePoint) == Character.UnicodeScript.LATIN

internal fun isAmllRtlText(text: String): Boolean =
    text.codePoints().anyMatch { codePoint ->
        codePoint in 0x0590..0x05FF ||
            codePoint in 0x0600..0x06FF ||
            codePoint in 0x0750..0x077F ||
            codePoint in 0x08A0..0x08FF ||
            codePoint in 0xFB50..0xFDFF ||
            codePoint in 0xFE70..0xFEFF
    }

internal fun lyricSmootherStep(value: Float): Float {
    val p = value.coerceIn(0f, 1f)
    return p * p * p * (p * (p * 6f - 15f) + 10f)
}

internal object AppleLyricsSmoothStepEasing : Easing {
    override fun transform(fraction: Float): Float {
        val p = fraction.coerceIn(0f, 1f)
        return p * p * (3f - 2f * p)
    }
}
