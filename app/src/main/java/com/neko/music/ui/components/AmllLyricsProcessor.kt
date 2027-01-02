package com.neko.music.ui.components

import com.neko.music.ui.screens.LrcLine
import com.neko.music.ui.screens.LrcSyllable
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

private val lyricWhitespaceRegex = Regex("\\s+")
private const val AMLL_MIN_INTERLUDE_GAP_SECONDS = 7f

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
 * 一组 AMLL 歌词：一条主歌词及其唯一一条背景人声。
 */
internal data class AmllLyricGroup(
    val main: LrcLine,
    val backgrounds: List<LrcLine> = emptyList(),
    val startTime: Float = main.time,
    val endTime: Float = main.endTime ?: (main.time + 4f),
) {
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
 * 按 AMLL Web 端的数据管线处理歌词：规范化空格、重建行时间、将多余背景行
 * 转为主歌词、同步主歌词与背景人声、稳定排序、清理无意重叠并提前点亮。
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
        .toMutableList()
    convertExcessiveBackgroundLines(normalized)

    val workingGroups = groupLines(normalized)
    if (workingGroups.isEmpty()) {
        return AmllLyricsDocument(emptyList(), nonDynamic = true, hasDuet = false)
    }

    workingGroups.sortWith(compareBy<WorkingGroup> { it.startTime }.thenBy { it.order })
    fillMissingEndTimes(workingGroups)
    val hasDynamicWordTiming = workingGroups.any { group ->
        group.main.syllables.size > 1 || group.backgrounds.any { it.syllables.size > 1 }
    }
    if (hasDynamicWordTiming) {
        workingGroups.forEach { group ->
            group.backgrounds.replaceAll { background ->
                if (background.syllables.isEmpty() && background.text.isNotBlank()) {
                    val endTime = background.endTime
                        ?.takeIf { it > background.time }
                        ?: group.endTime
                    if (endTime > background.time) {
                        background.copy(
                            syllables = listOf(
                                LrcSyllable(
                                    time = background.time,
                                    text = background.text,
                                    endTime = endTime,
                                ),
                            ),
                        )
                    } else {
                        background
                    }
                } else {
                    background
                }
            }
        }
    }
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
            line.translation.trim()
        } else {
            line.translation.trim()
        },
        romanization = if (options.normalizeSpaces) {
            line.romanization.trim()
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

private fun convertExcessiveBackgroundLines(lines: MutableList<LrcLine>) {
    var consecutiveBackgroundCount = 0
    for (index in lines.indices) {
        val line = lines[index]
        if (line.background) {
            consecutiveBackgroundCount++
            if (index == 0 || consecutiveBackgroundCount > 1) {
                lines[index] = line.copy(background = false)
            }
        } else {
            consecutiveBackgroundCount = 0
        }
    }
}

private fun groupLines(lines: List<LrcLine>): MutableList<WorkingGroup> {
    val groups = mutableListOf<WorkingGroup>()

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
                if (groups.last().backgrounds.isEmpty()) {
                    // 和声与所属主行同侧，不单独触发换边。
                    groups.last().backgrounds += line.copy(duet = groups.last().main.duet)
                    groups.last().startTime = min(groups.last().startTime, lineStartTime(line))
                    groups.last().endTime = max(groups.last().endTime, lineEndTime(line))
                } else {
                    addGroup(line.copy(background = false), emptyList())
                }
            } else {
                addGroup(line.copy(background = false), emptyList())
            }
        } else {
            addGroup(line, emptyList())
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

internal data class AmllInterlude(
    val startTime: Float,
    val endTime: Float,
    val anchorIndex: Int,
)

/**
 * 按 AMLL Web 端规则预计算间奏区间。间奏区间此前所有歌词的最晚结束时间开始，
 * 到下一句开始时间结束，且间隔不少于 7 秒。
 */
internal fun amllInterludes(groups: List<AmllLyricGroup>): List<AmllInterlude> {
    if (groups.isEmpty()) return emptyList()
    val result = mutableListOf<AmllInterlude>()
    var maximumEnd = 0f
    for (index in -1 until groups.lastIndex) {
        if (index >= 0) {
            maximumEnd = max(maximumEnd, groups[index].endTime)
        }
        val nextStart = groups[index + 1].startTime
        val gapEnd = max(maximumEnd, nextStart)
        if (gapEnd - maximumEnd >= AMLL_MIN_INTERLUDE_GAP_SECONDS) {
            result += AmllInterlude(
                startTime = maximumEnd,
                endTime = gapEnd,
                anchorIndex = index,
            )
        }
    }
    return result
}

/**
 * 歌词视图中的一行：真实歌词组或挂在其前后的间奏点占位。
 */
internal data class AmllDisplayRow(
    val group: AmllLyricGroup?,
    val interlude: AmllInterlude?,
    val groupIndex: Int,
    val startTime: Float,
    val endTime: Float,
) {
    val isInterlude: Boolean get() = interlude != null
}

internal fun amllDisplayRows(
    groups: List<AmllLyricGroup>,
    interludes: List<AmllInterlude>,
): List<AmllDisplayRow> {
    val result = mutableListOf<AmllDisplayRow>()
    var interludeCursor = 0
    for (index in -1 until groups.lastIndex) {
        while (interludeCursor < interludes.size &&
            interludes[interludeCursor].anchorIndex == index
        ) {
            val interlude = interludes[interludeCursor]
            result += AmllDisplayRow(
                group = null,
                interlude = interlude,
                groupIndex = interlude.anchorIndex,
                startTime = interlude.startTime,
                endTime = interlude.endTime,
            )
            interludeCursor++
        }
        val nextGroupIndex = index + 1
        if (nextGroupIndex in groups.indices) {
            val group = groups[nextGroupIndex]
            result += AmllDisplayRow(
                group = group,
                interlude = null,
                groupIndex = nextGroupIndex,
                startTime = group.startTime,
                endTime = group.endTime,
            )
        }
    }
    return result
}

internal data class AmllTimelineSnapshot(
    val playingGroups: Set<Int>,
    val highlightedGroups: Set<Int>,
    val scrollToIndex: Int,
    val latestHighlightedIndex: Int?,
    val activeInterlude: AmllInterlude?,
    val isEndOfSong: Boolean,
)

/**
 * 推导 AMLL Web 端时间线状态。唱完的行不会立刻熄灭，而会保持高亮到下一句开始；
 * 进入间奏或播完整首歌曲时清空高亮。
 */
internal fun amllTimelineSnapshot(
    groups: List<AmllLyricGroup>,
    interludes: List<AmllInterlude>,
    positionSeconds: Float,
): AmllTimelineSnapshot {
    val position = positionSeconds.coerceAtLeast(0f)
    if (groups.isEmpty()) {
        return AmllTimelineSnapshot(
            playingGroups = emptySet(),
            highlightedGroups = emptySet(),
            scrollToIndex = 0,
            latestHighlightedIndex = null,
            activeInterlude = null,
            isEndOfSong = false,
        )
    }

    val activeInterlude = interludes.firstOrNull {
        position >= it.startTime && position < it.endTime
    }
    val maximumEnd = groups.maxOf { it.endTime }
    val isEndOfSong = position >= maximumEnd
    val playingGroups = groups.indices
        .filter { index ->
            val group = groups[index]
            group.startTime <= position && group.endTime > position
        }
        .toSet()

    val highlightedGroups = when {
        isEndOfSong -> emptySet()
        activeInterlude != null && playingGroups.isEmpty() -> emptySet()
        else -> {
            val anchorIndex = groups.indices.lastOrNull { index ->
                val group = groups[index]
                group.startTime <= position && group.endTime > group.startTime
            } ?: -1
            if (anchorIndex < 0) {
                emptySet()
            } else {
                val anchorStart = groups[anchorIndex].startTime
                (0..anchorIndex).filterTo(mutableSetOf()) { index ->
                    groups[index].endTime > anchorStart
                }
            }
        }
    }

    return AmllTimelineSnapshot(
        playingGroups = playingGroups,
        highlightedGroups = highlightedGroups,
        scrollToIndex = highlightedGroups.minOrNull() ?: 0,
        latestHighlightedIndex = highlightedGroups.maxOrNull(),
        activeInterlude = activeInterlude,
        isEndOfSong = isEndOfSong,
    )
}

/**
 * 对齐 Web 端 LyricPlayer 的距离模糊：按到焦点/最新高亮行的距离分档，
 * 最远不超过 5px；触摸拖动、惯性滚动以及悬停时由调用方关闭。
 */
internal fun amllBlurRadius(
    index: Int,
    scrollToIndex: Int,
    latestHighlightedIndex: Int?,
    enabled: Boolean,
    strength: Float,
    narrowViewport: Boolean,
): Float {
    if (!enabled || strength <= 0f) return 0f
    val focus = latestHighlightedIndex ?: scrollToIndex
    val distance = if (index < scrollToIndex) {
        abs(scrollToIndex - index) + 1
    } else {
        abs(index - focus)
    }
    val level = (1f + distance) * if (narrowViewport) 0.8f else 1f
    return min(5f, level * strength.coerceAtLeast(0f))
}

internal fun amllDisplayIndexForGroup(
    rows: List<AmllDisplayRow>,
    groupIndex: Int,
): Int {
    val clamped = groupIndex.coerceAtLeast(0)
    return rows.indexOfFirst { !it.isInterlude && it.groupIndex == clamped }
        .takeIf { it >= 0 }
        ?: rows.indexOfLast { !it.isInterlude }.coerceAtLeast(0)
}

internal fun amllDisplayIndexForInterlude(
    rows: List<AmllDisplayRow>,
    interlude: AmllInterlude,
): Int = rows.indexOfFirst {
    it.interlude?.startTime == interlude.startTime &&
        it.interlude.endTime == interlude.endTime &&
        it.interlude.anchorIndex == interlude.anchorIndex
}
