package com.neko.music.ui.components

import com.neko.music.ui.screens.LrcLine
import com.neko.music.ui.screens.LrcSyllable
import kotlin.math.max
import kotlin.math.min

private val lyricWhitespaceRegex = Regex("\\s+")

enum class AmllObsceneMaskMode(val prefValue: Int) {
    Disabled(0),
    Partial(1),
    Full(2),
    ;

    companion object {
        fun fromPrefValue(value: Int): AmllObsceneMaskMode =
            entries.firstOrNull { it.prefValue == value } ?: Disabled
    }
}

internal data class AmllOptimizeOptions(
    val normalizeSpaces: Boolean = true,
    val resetLineTimestamps: Boolean = true,
    val syncMainAndBackgroundLines: Boolean = true,
    val cleanUnintentionalOverlaps: Boolean = true,
    val tryAdvanceStartTime: Boolean = true,
)

/**
 * 一组并行展示的 AMLL 歌词：一条主歌词及其任意多条背景和声行。
 */
internal data class AmllLyricGroup(
    val main: LrcLine,
    val backgrounds: List<LrcLine> = emptyList(),
    val startTime: Float = main.time,
    val endTime: Float = main.endTime ?: (main.time + 4f),
) {
    val isInterlude: Boolean
        get() = main.text.isBlank() && backgrounds.isEmpty()

    val hasDuet: Boolean
        get() = main.duet || backgrounds.any { it.duet }

    val hasBackgrounds: Boolean
        get() = backgrounds.isNotEmpty()

    fun linesInVisualOrder(alwaysPostpositionBackground: Boolean): List<LrcLine> {
        if (backgrounds.isEmpty()) return listOf(main)
        val sorted = backgrounds.sortedBy { it.firstWordTime() }
        val splitIndex = if (alwaysPostpositionBackground) {
            0
        } else {
            val mainStart = main.firstWordTime()
            sorted.indexOfLast { it.firstWordTime() < mainStart } + 1
        }
        return buildList {
            addAll(sorted.subList(0, splitIndex.coerceIn(0, sorted.size)))
            add(main)
            addAll(sorted.subList(splitIndex.coerceIn(0, sorted.size), sorted.size))
        }
    }
}

internal data class AmllLyricsDocument(
    val groups: List<AmllLyricGroup>,
    val nonDynamic: Boolean,
    val hasDuet: Boolean,
)

/**
 * 按 AMLL 的数据管线处理歌词。与上游不同，这里保留主歌词下的全部背景行，
 * 让同一组的和声/背景人声可以多行并行显示。
 */
internal fun processAmllLyrics(
    source: List<LrcLine>,
    maskMode: AmllObsceneMaskMode = AmllObsceneMaskMode.Disabled,
    options: AmllOptimizeOptions = AmllOptimizeOptions(),
): AmllLyricsDocument {
    val normalized = source
        .filter { it.text.isNotBlank() || it.syllables.any { syllable -> syllable.text.isNotBlank() } }
        .map { line ->
            val normalizedLine = normalizeLine(line, options)
            if (options.resetLineTimestamps) resetLineTimestamps(normalizedLine) else normalizedLine
        }

    val workingGroups = groupLines(normalized)
    if (workingGroups.isEmpty()) {
        return AmllLyricsDocument(emptyList(), nonDynamic = true, hasDuet = false)
    }

    workingGroups.sortWith(compareBy<WorkingGroup> { it.startTime }.thenBy { it.order })
    fillMissingEndTimes(workingGroups)
    if (options.syncMainAndBackgroundLines) syncGroupTimes(workingGroups)
    if (options.cleanUnintentionalOverlaps) {
        cleanUnintentionalOverlaps(
            workingGroups,
            syncBackgroundLines = options.syncMainAndBackgroundLines,
        )
    }
    if (options.tryAdvanceStartTime) {
        tryAdvanceStartTime(
            workingGroups,
            syncBackgroundLines = options.syncMainAndBackgroundLines,
        )
    }

    val groups = workingGroups.map { group ->
        val maskedMain = applyMask(group.main, maskMode)
        val maskedBackgrounds = group.backgrounds.map { applyMask(it, maskMode) }
        AmllLyricGroup(
            main = maskedMain,
            backgrounds = maskedBackgrounds,
            startTime = group.startTime,
            endTime = group.endTime,
        )
    }
    val nonDynamic = groups.none { group ->
        group.main.syllables.size > 1 || group.backgrounds.any { it.syllables.size > 1 }
    }
    return AmllLyricsDocument(
        groups = groups,
        nonDynamic = nonDynamic,
        hasDuet = groups.any { it.hasDuet },
    )
}

private data class WorkingGroup(
    val order: Int,
    var main: LrcLine,
    val backgrounds: MutableList<LrcLine>,
    var startTime: Float,
    var endTime: Float,
)

private fun normalizeLine(line: LrcLine, options: AmllOptimizeOptions): LrcLine {
    val normalizedSyllables = line.syllables.map { syllable ->
        syllable.copy(
            text = if (options.normalizeSpaces) collapseLyricSpaces(syllable.text) else syllable.text,
            romanization = if (options.normalizeSpaces) {
                collapseLyricSpaces(syllable.romanization).trim()
            } else {
                syllable.romanization.trim()
            },
            ruby = syllable.ruby.map { ruby ->
                ruby.copy(
                    text = if (options.normalizeSpaces) {
                        collapseLyricSpaces(ruby.text).trim()
                    } else {
                        ruby.text.trim()
                    }
                )
            }.filter { it.text.isNotBlank() },
        )
    }
    val joinedWords = normalizedSyllables.joinToString(separator = "") { it.text }
    val text = when {
        line.text.isNotBlank() && options.normalizeSpaces -> collapseLyricSpaces(line.text)
        line.text.isNotBlank() -> line.text
        joinedWords.isNotBlank() -> joinedWords
        options.normalizeSpaces -> collapseLyricSpaces(line.text)
        else -> line.text
    }
    return line.copy(
        time = line.time.coerceAtLeast(0f),
        text = text,
        translation = if (options.normalizeSpaces) {
            collapseLyricSpaces(line.translation).trim()
        } else {
            line.translation.trim()
        },
        romanization = if (options.normalizeSpaces) {
            collapseLyricSpaces(line.romanization).trim()
        } else {
            line.romanization.trim()
        },
        syllables = normalizedSyllables,
        endTime = line.endTime?.takeIf { it > line.time },
    )
}

private fun resetLineTimestamps(line: LrcLine): LrcLine {
    if (line.syllables.isEmpty()) return line
    val first = line.syllables.first()
    val last = line.syllables.last()
    val expectedLineStart = line.time
    val expectedLineEnd = line.endTime
    val filled = if (line.syllables.size == 1 &&
        first.time == 0f &&
        first.endTime == null &&
        (expectedLineStart > 0f || expectedLineEnd != null)
    ) {
        listOf(
            first.copy(
                time = expectedLineStart,
                endTime = expectedLineEnd ?: (expectedLineStart + 4f),
            ),
        )
    } else {
        line.syllables.mapIndexed { index, syllable ->
            val nextStart = line.syllables.getOrNull(index + 1)?.time
            val resolvedEnd = syllable.endTime
                ?: nextStart
                ?: expectedLineEnd
                ?: (syllable.time + 0.2f)
            syllable.copy(
                endTime = max(resolvedEnd, syllable.time + 0.001f),
            )
        }
    }
    val start = filled.first().time.coerceAtLeast(0f)
    val end = max(
        filled.maxOf { it.endTime ?: it.time },
        expectedLineEnd ?: 0f,
    ).takeIf { it > start } ?: (start + 4f)
    return line.copy(
        time = start,
        endTime = end,
        syllables = filled,
        text = line.text.ifBlank { filled.joinToString(separator = "") { it.text } },
    )
}

private fun groupLines(lines: List<LrcLine>): MutableList<WorkingGroup> {
    val groups = mutableListOf<WorkingGroup>()
    val leadingBackgrounds = mutableListOf<LrcLine>()

    fun addGroup(main: LrcLine, backgrounds: List<LrcLine>) {
        val normalizedMain = main.copy(background = false)
        val normalizedBackgrounds = backgrounds.map { it.copy(background = true) }
        val allLines = listOf(normalizedMain) + normalizedBackgrounds
        val start = allLines.minOf(::lineStartTime)
        val end = allLines.maxOf(::lineEndTime)
        groups += WorkingGroup(
            order = groups.size,
            main = normalizedMain,
            backgrounds = normalizedBackgrounds.toMutableList(),
            startTime = start,
            endTime = end,
        )
    }

    lines.forEach { line ->
        if (line.background) {
            if (groups.isNotEmpty()) {
                groups.last().backgrounds += line
                groups.last().startTime = min(groups.last().startTime, lineStartTime(line))
                groups.last().endTime = max(groups.last().endTime, lineEndTime(line))
            } else {
                leadingBackgrounds += line
            }
        } else {
            addGroup(line, leadingBackgrounds.toList())
            leadingBackgrounds.clear()
        }
    }

    if (leadingBackgrounds.isNotEmpty()) {
        if (groups.isNotEmpty()) {
            groups.last().backgrounds += leadingBackgrounds
            groups.last().startTime = leadingBackgrounds.minOf(::lineStartTime).coerceAtMost(groups.last().startTime)
            groups.last().endTime = leadingBackgrounds.maxOf(::lineEndTime).coerceAtLeast(groups.last().endTime)
        } else {
            addGroup(leadingBackgrounds.first(), leadingBackgrounds.drop(1))
        }
    }
    return groups
}

private fun lineStartTime(line: LrcLine): Float =
    line.syllables.minOfOrNull { it.time }?.coerceAtMost(line.time) ?: line.time

private fun lineEndTime(line: LrcLine): Float = max(
    line.endTime ?: line.time,
    line.syllables.maxOfOrNull { it.endTime ?: it.time } ?: line.time,
)

private fun fillMissingEndTimes(groups: MutableList<WorkingGroup>) {
    groups.forEachIndexed { index, group ->
        if (group.endTime <= group.startTime) {
            val nextStart = groups.getOrNull(index + 1)?.startTime
            group.endTime = if (nextStart != null && nextStart > group.startTime) {
                nextStart
            } else {
                group.startTime + 4f
            }
        }
    }
}

private fun syncGroupTimes(groups: MutableList<WorkingGroup>) {
    groups.forEach { group ->
        group.main = group.main.copy(
            time = group.startTime,
            endTime = group.endTime,
        )
        group.backgrounds.replaceAll { line ->
            line.copy(time = group.startTime, endTime = group.endTime)
        }
    }
}

private fun cleanUnintentionalOverlaps(
    groups: MutableList<WorkingGroup>,
    syncBackgroundLines: Boolean,
) {
    for (i in groups.indices) {
        val current = groups[i]
        for (j in i + 1 until groups.size) {
            val next = groups[j]
            val overlap = current.endTime - next.startTime
            if (overlap <= 0f) break

            val nextDuration = (next.endTime - next.startTime).coerceAtLeast(0.001f)
            val isIntentional = overlap >= 0.5f ||
                (overlap > 0.1001f && overlap > nextDuration * 0.1f)
            if (isIntentional) continue

            current.endTime = next.startTime
            if (syncBackgroundLines) {
                current.main = current.main.copy(endTime = current.endTime)
                current.backgrounds.replaceAll { it.copy(endTime = current.endTime) }
            }
            break
        }
    }
}

private fun tryAdvanceStartTime(
    groups: MutableList<WorkingGroup>,
    syncBackgroundLines: Boolean,
) {
    var previousLineStart = 0f
    var previousLineEnd = 0f
    var previousGroupStart = 0f
    var previousGroupEnd = 0f
    var hasPrevious = false

    groups.forEach { group ->
        val originalStart = group.startTime
        val originalEnd = group.endTime
        val advanceAmount: Float
        val safeBoundary: Float
        if (hasPrevious) {
            if (originalStart >= previousLineEnd) {
                advanceAmount = 0.6f
                safeBoundary = previousGroupEnd
            } else {
                val overlap = (previousLineEnd - originalStart).coerceAtLeast(0f)
                advanceAmount = min(0.4f, overlap * 0.7f)
                safeBoundary = previousLineStart
            }
        } else {
            advanceAmount = 0.6f
            safeBoundary = 0f
        }
        val newStart = max(safeBoundary, originalStart - advanceAmount).coerceAtLeast(0f)
        if (newStart < group.startTime) {
            group.startTime = newStart
            group.main = group.main.copy(time = newStart)
            if (syncBackgroundLines) {
                group.backgrounds.replaceAll { it.copy(time = newStart) }
            }
        }

        if (hasPrevious) {
            val overlapsPreviousGroup =
                originalStart < previousGroupEnd && originalEnd > previousGroupStart
            if (overlapsPreviousGroup) {
                previousGroupStart = min(previousGroupStart, originalStart)
                previousGroupEnd = max(previousGroupEnd, originalEnd)
            } else {
                previousGroupStart = originalStart
                previousGroupEnd = originalEnd
            }
        } else {
            previousGroupStart = originalStart
            previousGroupEnd = originalEnd
        }
        previousLineStart = group.startTime
        previousLineEnd = originalEnd
        hasPrevious = true
    }
}

private fun applyMask(line: LrcLine, mode: AmllObsceneMaskMode): LrcLine {
    if (mode == AmllObsceneMaskMode.Disabled || line.syllables.none { it.obscene }) return line
    val masked = line.syllables.map { syllable ->
        if (syllable.obscene) {
            syllable.copy(text = maskLyricText(syllable.text, mode))
        } else {
            syllable
        }
    }
    return line.copy(
        text = masked.joinToString(separator = "") { it.text },
        syllables = masked,
    )
}

internal fun maskLyricText(
    text: String,
    mode: AmllObsceneMaskMode,
    maskChar: Char = '*',
): String {
    if (mode == AmllObsceneMaskMode.Disabled || text.isEmpty()) return text
    val graphemes = appleCharacterRanges(text).map { text.substring(it) }
    if (mode == AmllObsceneMaskMode.Full) {
        return graphemes.joinToString(separator = "") { grapheme ->
            if (grapheme.isBlank()) grapheme else maskChar.toString()
        }
    }
    val visibleIndexes = graphemes.indices.filter { graphemes[it].isNotBlank() }
    if (visibleIndexes.size <= 2) return maskLyricText(text, AmllObsceneMaskMode.Full, maskChar)
    val firstVisible = visibleIndexes.first()
    val lastVisible = visibleIndexes.last()
    return graphemes.mapIndexed { index, grapheme ->
        when {
            grapheme.isBlank() -> grapheme
            index == firstVisible || index == lastVisible -> grapheme
            else -> maskChar.toString()
        }
    }.joinToString(separator = "")
}

private fun collapseLyricSpaces(text: String): String =
    text.replace(lyricWhitespaceRegex, " ")

internal fun LrcLine.firstWordTime(): Float =
    syllables.minOfOrNull { it.time } ?: time

internal fun appleDisplayGroups(groups: List<AmllLyricGroup>): List<AmllLyricGroup> = buildList {
    var previousEnd = 0f
    var previousBlank = false
    groups.forEach { group ->
        val countdownEnd = group.startTime - 0.25f
        if (countdownEnd - previousEnd >= 4f && !previousBlank) {
            val interlude = AmllLyricGroup(
                main = LrcLine(
                    time = previousEnd,
                    text = "",
                    endTime = countdownEnd,
                ),
                backgrounds = emptyList(),
                startTime = previousEnd,
                endTime = countdownEnd,
            )
            add(interlude)
        }
        add(group)
        previousEnd = group.endTime
        previousBlank = group.main.text.isBlank()
    }
}

internal fun amllActiveGroupIndexes(
    groups: List<AmllLyricGroup>,
    positionSeconds: Float,
): Set<Int> {
    val latest = groups.indexOfLast { it.startTime <= positionSeconds }
    if (latest < 0) return emptySet()
    if (groups[latest].isInterlude) return setOf(latest)

    val active = buildSet {
        for (index in 0..latest) {
            val group = groups[index]
            if (!group.isInterlude &&
                group.startTime <= positionSeconds &&
                group.endTime > positionSeconds
            ) {
                add(index)
            }
        }
    }
    return if (active.isNotEmpty()) active else setOf(latest)
}

internal fun AmllLyricGroup.effectiveEndTime(
    allGroups: List<AmllLyricGroup>,
    index: Int,
): Float = endTime.takeIf { it > startTime }
    ?: allGroups.getOrNull(index + 1)?.startTime?.takeIf { it > startTime }
    ?: (startTime + 4f)

internal fun LrcSyllable.normalizedEndTime(
    next: LrcSyllable?,
    lineEnd: Float,
): Float = (endTime ?: next?.time ?: lineEnd).coerceAtLeast(time + 0.001f)
