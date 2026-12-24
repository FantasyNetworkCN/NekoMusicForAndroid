package com.neko.music.ui.components

import android.graphics.BlurMaskFilter
import android.graphics.Paint
import android.icu.text.BreakIterator as IcuBreakIterator
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.ResolvedTextDirection
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import com.neko.music.ui.screens.LrcLine
import java.text.BreakIterator
import java.util.Locale
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

private data class AppleDrawableGlyph(
    val text: String,
    val bounds: Rect,
    val baseline: Float,
    val rtl: Boolean,
    val timing: AppleGlyphTiming?,
)

private data class AppleSyllableRange(
    val startChar: Int,
    val endChar: Int,
)

private data class AppleAnnotationGlyph(
    val text: String,
    val left: Float,
    val width: Float,
    val baseline: Float,
    val startSeconds: Float,
    val endSeconds: Float,
)

private data class AppleAnnotationLayout(
    val rubies: List<AppleAnnotationGlyph>,
    val romans: List<AppleAnnotationGlyph>,
)

private data class AmllBreakUnit(
    val start: Int,
    val end: Int,
    val text: String,
    val isSpace: Boolean,
    val isCjk: Boolean,
    val endsWithPunctuation: Boolean,
    val isCjkWordBoundary: Boolean = false,
    val isSingleCharCjkBoundary: Boolean = false,
)

private val amllPunctuationRegex = Regex("[,;:!?，。；：！？、）】》」』’”)\\]}>~…]$")

// 歌词固定使用 iOS SF Pro 拉丁字形与内置 Noto Sans SC 中文/日文回退，
// 不跟随设备自定义系统字体。
// 字符蒙版、柔边揭示与长音动画移植自 MeloX，并补全注音与逐词罗马音。
@Composable
internal fun AppleKaraokeText(
    line: LrcLine,
    playheadSeconds: () -> Float,
    lineEndTime: Float,
    timed: Boolean,
    baseColor: Color,
    highlightColor: Color,
    fontSize: TextUnit,
    lineHeight: TextUnit,
    glowEnabled: Boolean,
    centerText: Boolean,
    rtlAlign: Boolean = false,
    timingStrength: Float,
    unplayedAlpha: Float,
    softBlurDp: Float,
    wordFadeWidth: Float = AppleLyricMotion.GradientWidth,
    showWordAnnotations: Boolean = true,
    isBackground: Boolean = false,
) {
    val density = LocalDensity.current
    val lyricFonts = rememberLyricFontSet()
    val measurer = rememberTextMeasurer(cacheSize = 64)
    val displayText = remember(line) {
        if (line.text.isNotBlank()) line.text
        else line.syllables.joinToString(separator = "") { it.text }
    }
    val style = remember(
        fontSize,
        lineHeight,
        centerText,
        rtlAlign,
        isBackground,
        lyricFonts,
    ) {
        TextStyle(
            fontSize = fontSize,
            lineHeight = lineHeight,
            fontFamily = if (isBackground) lyricFonts.semiboldFamily else lyricFonts.boldFamily,
            fontWeight = FontWeight.Normal,
            textAlign = when {
                rtlAlign -> TextAlign.End
                centerText -> TextAlign.Center
                else -> TextAlign.Start
            },
        )
    }
    val hasRuby = remember(line, showWordAnnotations) {
        showWordAnnotations && line.syllables.any { it.ruby.isNotEmpty() }
    }
    val hasWordRoman = remember(line, showWordAnnotations) {
        showWordAnnotations && line.syllables.any { it.romanization.isNotBlank() }
    }
    val annotationPx = with(density) { fontSize.toPx() * 0.5f }
    val rubyBand = if (hasRuby) annotationPx * 1.4f else 0f
    val romanBand = if (hasWordRoman) annotationPx * 1.55f else 0f

    // 连写文字保留整段塑形；中日韩与拉丁文本直接绘制缓存的单字形，减少整段重复栅格化。
    val needsShaping = remember(displayText) {
        displayText.codePoints().anyMatch { code ->
            Character.isLetter(code) && Character.UnicodeScript.of(code) !in setOf(
                Character.UnicodeScript.LATIN,
                Character.UnicodeScript.HAN,
                Character.UnicodeScript.HIRAGANA,
                Character.UnicodeScript.KATAKANA,
                Character.UnicodeScript.HANGUL,
                Character.UnicodeScript.CYRILLIC,
                Character.UnicodeScript.GREEK,
            )
        }
    }
    val paint = remember(fontSize, density, isBackground, lyricFonts) {
        Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
            textSize = with(density) { fontSize.toPx() }
            typeface = if (isBackground) {
                lyricFonts.semiboldTypeface
            } else {
                lyricFonts.boldTypeface
            }
            isFakeBoldText = false
        }
    }
    val annotationPaint = remember(annotationPx, lyricFonts) {
        Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
            textSize = annotationPx
            typeface = lyricFonts.regularTypeface
            isFakeBoldText = false
            textAlign = Paint.Align.LEFT
        }
    }
    val blurMask = remember(softBlurDp, density) {
        if (softBlurDp > 0.05f) {
            BlurMaskFilter(with(density) { softBlurDp.dp.toPx() }, BlurMaskFilter.Blur.NORMAL)
        } else {
            null
        }
    }
    val glowRadius = with(density) { max(fontSize.toPx() * 0.12f, 3.dp.toPx()) }
    val glowMask = remember(glowRadius) { BlurMaskFilter(glowRadius, BlurMaskFilter.Blur.NORMAL) }

    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val widthPx = with(density) { maxWidth.roundToPx().coerceAtLeast(1) }
        val balancedText = remember(displayText, widthPx, style, measurer) {
            balanceLyricText(displayText, widthPx.toFloat(), style, measurer)
        }
        val glyphTimings = remember(line, lineEndTime, balancedText, isBackground) {
            buildAppleGlyphTimings(
                line = line.copy(text = balancedText),
                lineEndTime = lineEndTime,
                background = isBackground,
            )
        }
        val timingsByStart = remember(glyphTimings) {
            glyphTimings.associateBy { it.startChar }
        }
        val syllableRanges = remember(line, balancedText) {
            buildSyllableRanges(line, balancedText)
        }
        val firstStartMs = remember(glyphTimings) {
            glyphTimings.minOfOrNull { it.startMs } ?: 0f
        }
        val layout = remember(balancedText, widthPx, style, measurer) {
            measurer.measure(
                AnnotatedString(balancedText),
                style,
                constraints = Constraints(minWidth = widthPx, maxWidth = widthPx),
                softWrap = true,
            )
        }
        val annotations = remember(
            line,
            syllableRanges,
            layout,
            annotationPaint,
            rubyBand,
            hasRuby,
            hasWordRoman,
        ) {
            buildAppleAnnotations(
                line = line,
                syllableRanges = syllableRanges,
                layout = layout,
                paint = annotationPaint,
                rubyBand = rubyBand,
                hasRuby = hasRuby,
                hasWordRoman = hasWordRoman,
            )
        }
        val glyphs = remember(layout, balancedText, timingsByStart) {
            appleCharacterRanges(balancedText).mapNotNull { range ->
                if (balancedText[range.first] == '\n' || balancedText[range.first] == '\r') {
                    return@mapNotNull null
                }
                val box = layout.getBoundingBox(range.first)
                if (!box.width.isFinite() || box.width <= 0f) return@mapNotNull null
                val row = layout.getLineForOffset(range.first)
                AppleDrawableGlyph(
                    text = balancedText.substring(range),
                    bounds = Rect(
                        box.left,
                        layout.getLineTop(row),
                        box.right,
                        layout.getLineBottom(row),
                    ),
                    baseline = layout.getLineBaseline(row),
                    rtl = layout.getBidiRunDirection(range.first) == ResolvedTextDirection.Rtl,
                    timing = timingsByStart[range.first],
                )
            }
        }
        val totalHeight = rubyBand + layout.size.height + romanBand
        Canvas(
            Modifier
                .fillMaxWidth()
                .height(with(density) { totalHeight.toDp() })
                .then(if (needsShaping && softBlurDp > 0.05f) Modifier.blur(softBlurDp.dp) else Modifier)
                .semantics { text = AnnotatedString(displayText) },
        ) {
            val now = playheadSeconds() * 1000f
            val activation = lyricSmootherStep(
                (now - firstStartMs) / AppleLyricMotion.FocusColorDurationMs,
            )
            val effects = min(timingStrength, activation)
            val emPx = fontSize.toPx()
            val shouldAnimate = timed && glyphTimings.isNotEmpty()
            val staticColor = blendLyricColor(
                baseColor,
                highlightColor,
                timingStrength.coerceIn(0f, 1f),
            )

            if (!shouldAnimate) {
                if (needsShaping || blurMask != null) {
                    if (needsShaping) {
                        drawText(
                            layout,
                            color = staticColor,
                            topLeft = Offset(0f, rubyBand),
                        )
                    } else {
                        paint.setColorWithAlpha(staticColor, 1f)
                        paint.maskFilter = blurMask
                        glyphs.forEach { glyph ->
                            paint.isFakeBoldText = glyph.text.codePoints()
                                .anyMatch(::isAmllCjkCodePoint)
                            drawContext.canvas.nativeCanvas.drawText(
                                glyph.text,
                                glyph.bounds.left,
                                glyph.baseline + rubyBand,
                                paint,
                            )
                        }
                        paint.maskFilter = null
                    }
                } else {
                    paint.setColorWithAlpha(staticColor, 1f)
                    glyphs.forEach { glyph ->
                        paint.isFakeBoldText = glyph.text.codePoints()
                            .anyMatch(::isAmllCjkCodePoint)
                        drawContext.canvas.nativeCanvas.drawText(
                            glyph.text,
                            glyph.bounds.left,
                            glyph.baseline + rubyBand,
                            paint,
                        )
                    }
                }
            } else {
                glyphs.forEach { glyph ->
                    val bounds = glyph.bounds.translate(0f, rubyBand)
                    val fx = glyph.timing?.let { appleGlyphVisual(it, now) }
                    withTransform({
                        translate(
                            left = (fx?.shakeX ?: 0f) * emPx * effects,
                            top = (fx?.shakeY ?: 0f) * emPx * effects,
                        )
                        val scale = 1f + ((fx?.scale ?: 1f) - 1f) * effects
                        scale(scale, scale, bounds.center)
                    }) {
                        fun drawGlyph(color: Color, alpha: Float, glow: Boolean = false) {
                            if (needsShaping) {
                                clipRect(bounds.left, bounds.top, bounds.right, bounds.bottom) {
                                    drawText(
                                        layout,
                                        color = color.copy(
                                            alpha = color.alpha * alpha.coerceIn(0f, 1f),
                                        ),
                                        topLeft = Offset(0f, rubyBand),
                                        shadow = if (glow) {
                                            Shadow(color.copy(alpha = alpha), blurRadius = glowRadius)
                                        } else {
                                            null
                                        },
                                    )
                                }
                            } else {
                                paint.setColorWithAlpha(color, alpha)
                                paint.maskFilter = if (glow) glowMask else blurMask
                                paint.isFakeBoldText = glyph.text.codePoints()
                                    .anyMatch(::isAmllCjkCodePoint)
                                drawContext.canvas.nativeCanvas.drawText(
                                    glyph.text,
                                    bounds.left,
                                    glyph.baseline + rubyBand,
                                    paint,
                                )
                                paint.maskFilter = null
                            }
                        }
                        drawGlyph(baseColor, unplayedAlpha)
                        val reveal = fx?.reveal ?: 0f
                        if (reveal <= 0f) return@withTransform
                        val glow = if (glowEnabled) {
                            ((fx?.glow ?: 0f) * effects).coerceIn(0f, 1f)
                        } else {
                            0f
                        }
                        if (glow > 0.001f) {
                            val front = if (glyph.rtl) {
                                bounds.right - bounds.width * reveal
                            } else {
                                bounds.left + bounds.width * reveal
                            }
                            clipRect(
                                if (glyph.rtl) front - glowRadius else bounds.left - glowRadius,
                                bounds.top - glowRadius,
                                if (glyph.rtl) bounds.right + glowRadius else front + glowRadius,
                                bounds.bottom + glowRadius,
                            ) {
                                drawGlyph(highlightColor, glow, glow = true)
                            }
                        }
                        val feather = max(
                            bounds.width * wordFadeWidth.coerceIn(0.05f, 1.5f),
                            1.5.dp.toPx(),
                        )
                        val front = if (glyph.rtl) {
                            bounds.right + feather - (bounds.width + feather) * reveal
                        } else {
                            bounds.left - feather + (bounds.width + feather) * reveal
                        }
                        val solidLeft = if (glyph.rtl) max(front, bounds.left) else bounds.left
                        val solidRight = if (glyph.rtl) bounds.right else min(front, bounds.right)
                        if (solidRight > solidLeft) {
                            clipRect(solidLeft, bounds.top, solidRight, bounds.bottom) {
                                drawGlyph(highlightColor, 1f)
                            }
                        }
                        repeat(3) { step ->
                            val a = step / 3f
                            val b = (step + 1) / 3f
                            val mid = (a + b) * 0.5f
                            val mask = (1f - mid) * (1f - AppleLyricMotion.GradientReduction * mid)
                            val alpha = mask + (1f - mask) * glow * 0.14f
                            val left = if (glyph.rtl) {
                                max(front - feather * b, bounds.left)
                            } else {
                                max(front + feather * a, bounds.left)
                            }
                            val right = if (glyph.rtl) {
                                min(front - feather * a, bounds.right)
                            } else {
                                min(front + feather * b, bounds.right)
                            }
                            if (right > left) {
                                clipRect(left, bounds.top, right, bounds.bottom) {
                                    drawGlyph(highlightColor, alpha)
                                }
                            }
                        }
                    }
                }
            }

            drawAnnotations(
                annotations = annotations,
                paint = annotationPaint,
                blurMask = if (needsShaping) null else blurMask,
                nowMs = now,
                timed = shouldAnimate,
                baseColor = baseColor,
                highlightColor = highlightColor,
                unplayedAlpha = if (shouldAnimate) unplayedAlpha else 1f,
                effects = effects,
            )
        }
    }
}

private fun balanceLyricText(
    text: String,
    containerWidth: Float,
    style: TextStyle,
    measurer: androidx.compose.ui.text.TextMeasurer,
): String {
    if (text.length <= 1 || containerWidth <= 0f) return text
    return text.split('\n').joinToString(separator = "\n") { paragraph ->
        balanceLyricParagraph(paragraph, containerWidth, style, measurer)
    }
}

private fun balanceLyricParagraph(
    text: String,
    containerWidth: Float,
    style: TextStyle,
    measurer: androidx.compose.ui.text.TextMeasurer,
): String {
    if (text.length <= 1) return text
    val fullWidth = measurer.measure(
        AnnotatedString(text),
        style,
        constraints = Constraints(),
        softWrap = false,
    ).size.width
    if (fullWidth <= containerWidth) return text
    val units = buildAmllBreakUnits(text)
    if (units.size <= 1) return text
    val widths = FloatArray(units.size) { index ->
        measurer.measure(
            AnnotatedString(units[index].text),
            style,
            constraints = Constraints(),
            softWrap = false,
        ).size.width.toFloat()
    }
    val breaks = calcAmllLineBreaks(
        widths = widths,
        isSpace = BooleanArray(units.size) { units[it].isSpace },
        isCjkBoundary = BooleanArray(units.size) { index ->
            units.getOrNull(index)?.isCjk == true
        },
        endsWithPunctuation = BooleanArray(units.size) { units[it].endsWithPunctuation },
        containerWidth = containerWidth,
        isCjkWordBoundary = BooleanArray(units.size) { units[it].isCjkWordBoundary },
        isSingleCharCjkBoundary = BooleanArray(units.size) {
            units[it].isSingleCharCjkBoundary
        },
    )
    if (breaks.isEmpty()) return text
    val breakSet = breaks.toSet()
    return buildString(text.length + breaks.size) {
        units.forEachIndexed { index, unit ->
            if (index in breakSet) append('\n')
            append(unit.text)
        }
    }
}

private fun buildAmllBreakUnits(text: String): List<AmllBreakUnit> {
    val result = mutableListOf<AmllBreakUnit>()
    val iterator = IcuBreakIterator.getWordInstance(Locale.getDefault()).apply { setText(text) }
    var previousWasSingleCjkWord = false
    var start = iterator.first()
    var end = iterator.next()
    while (end != IcuBreakIterator.DONE) {
        val part = text.substring(start, end)
        val containsCjk = part.codePoints().anyMatch(::isCjkCodePoint)
        val wordLike = part.codePoints().anyMatch(Character::isLetterOrDigit)
        val graphemeRanges = appleCharacterRanges(part)
        val singleCjkWord = wordLike && containsCjk && graphemeRanges.size == 1
        if (part.isBlank()) {
            result += AmllBreakUnit(
                start = start,
                end = end,
                text = part,
                isSpace = true,
                isCjk = false,
                endsWithPunctuation = false,
            )
        } else if (wordLike && containsCjk) {
            val cjkWordBoundary = start > 0
            val singleCjkBoundary = cjkWordBoundary &&
                (previousWasSingleCjkWord || singleCjkWord)
            graphemeRanges.forEachIndexed { index, range ->
                val grapheme = part.substring(range)
                result += AmllBreakUnit(
                    start = start + range.first,
                    end = start + range.last + 1,
                    text = grapheme,
                    isSpace = false,
                    isCjk = grapheme.codePoints().anyMatch(::isCjkCodePoint),
                    endsWithPunctuation = amllPunctuationRegex.containsMatchIn(grapheme),
                    isCjkWordBoundary = cjkWordBoundary && index == 0,
                    isSingleCharCjkBoundary = singleCjkBoundary && index == 0,
                )
            }
        } else {
            result += AmllBreakUnit(
                start = start,
                end = end,
                text = part,
                isSpace = false,
                isCjk = false,
                endsWithPunctuation = amllPunctuationRegex.containsMatchIn(part),
            )
        }
        previousWasSingleCjkWord = singleCjkWord
        start = end
        end = iterator.next()
    }
    return result
}

internal fun calcAmllLineBreaks(
    widths: FloatArray,
    isSpace: BooleanArray,
    isCjkBoundary: BooleanArray,
    endsWithPunctuation: BooleanArray,
    containerWidth: Float,
    isCjkWordBoundary: BooleanArray = isCjkBoundary,
    isSingleCharCjkBoundary: BooleanArray = BooleanArray(isCjkBoundary.size),
): List<Int> {
    val count = widths.size
    if (count <= 1 || containerWidth <= 0f) return emptyList()
    val prefixWidth = DoubleArray(count + 1)
    for (index in 0 until count) {
        prefixWidth[index + 1] = prefixWidth[index] + widths[index].toDouble()
    }
    if (prefixWidth[count] <= containerWidth) return emptyList()

    val width = containerWidth.toDouble()
    val dp = DoubleArray(count + 1) { Double.POSITIVE_INFINITY }
    val nextBreak = IntArray(count + 1) { -1 }
    dp[count] = 0.0
    val overflowPenaltyMultiplier = 1000.0
    val punctuationReward = (width * 0.6) * (width * 0.6)
    val spaceReward = (width * 0.4) * (width * 0.4)
    val cjkPenalty = (width * 0.15) * (width * 0.15)
    val singleCjkPenalty = (width * 0.35) * (width * 0.35)
    val normalPenalty = (width * 0.5) * (width * 0.5)

    for (i in count - 1 downTo 0) {
        for (j in i + 1..count) {
            val lineWidth = prefixWidth[j] - prefixWidth[i]
            val lineCost = if (lineWidth > width) {
                if (j != i + 1) continue
                (lineWidth - width) * (lineWidth - width) * overflowPenaltyMultiplier
            } else {
                (width - lineWidth) * (width - lineWidth)
            }
            var breakPenalty = 0.0
            if (j < count) {
                val previous = j - 1
                breakPenalty = when {
                    isSpace.getOrElse(j) { false } -> normalPenalty
                    endsWithPunctuation.getOrElse(previous) { false } -> -punctuationReward
                    isSpace.getOrElse(previous) { false } -> -spaceReward
                    isCjkWordBoundary.getOrElse(j) { false } -> {
                        if (isSingleCharCjkBoundary.getOrElse(j) { false }) {
                            singleCjkPenalty
                        } else {
                            cjkPenalty
                        }
                    }
                    else -> normalPenalty
                }
            }
            val totalCost = lineCost + breakPenalty + dp[j]
            if (totalCost < dp[i] || (totalCost == dp[i] && nextBreak[i] == -1)) {
                dp[i] = totalCost
                nextBreak[i] = j
            }
        }
    }

    val breaks = mutableListOf<Int>()
    var cursor = 0
    while (cursor < count) {
        val next = nextBreak[cursor]
        if (next <= cursor) break
        cursor = next
        if (cursor < count) breaks += cursor
    }
    return breaks
}

private fun isCjkCodePoint(codePoint: Int): Boolean =
    codePoint in 0x1100..0x11FF ||
        codePoint in 0x2000..0x33FF ||
        codePoint in 0x3400..0x4DBF ||
        codePoint in 0x4E00..0x9FFF ||
        codePoint in 0xF900..0xFAFF ||
        codePoint in 0xFE30..0xFE4F ||
        codePoint in 0xFF00..0xFFEF ||
        codePoint in 0x20000..0x3FFFF

private fun buildSyllableRanges(
    line: LrcLine,
    displayText: String,
): List<AppleSyllableRange?> {
    var searchFrom = 0
    return line.syllables.map { syllable ->
        if (syllable.text.isEmpty()) return@map null
        val needle = if (syllable.text.isBlank()) syllable.text else syllable.text.trim()
        val start = displayText.indexOf(needle, searchFrom)
        if (start < 0) return@map null
        val end = start + needle.length
        searchFrom = end
        AppleSyllableRange(start, end)
    }
}

private fun buildAppleAnnotations(
    line: LrcLine,
    syllableRanges: List<AppleSyllableRange?>,
    layout: androidx.compose.ui.text.TextLayoutResult,
    paint: Paint,
    rubyBand: Float,
    hasRuby: Boolean,
    hasWordRoman: Boolean,
): AppleAnnotationLayout {
    if (!hasRuby && !hasWordRoman) return AppleAnnotationLayout(emptyList(), emptyList())
    val rubies = mutableListOf<AppleAnnotationGlyph>()
    val romans = mutableListOf<AppleAnnotationGlyph>()
    val lastTextIndex = (layout.layoutInput.text.length - 1).coerceAtLeast(0)
    line.syllables.forEachIndexed { index, syllable ->
        val range = syllableRanges.getOrNull(index) ?: return@forEachIndexed
        val safeStart = range.startChar.coerceIn(0, lastTextIndex)
        val safeEnd = (range.endChar - 1).coerceIn(0, lastTextIndex)
        val row = layout.getLineForOffset(safeStart)
        val rowTop = rubyBand + layout.getLineTop(row)
        val rowBottom = rubyBand + layout.getLineBottom(row)
        val firstBox = layout.getBoundingBox(safeStart)
        val lastBox = layout.getBoundingBox(safeEnd)
        val anchorX = (min(firstBox.left, lastBox.left) + max(firstBox.right, lastBox.right)) * 0.5f
        val syllableEnd = (syllable.endTime ?: (syllable.time + 0.2f))
            .coerceAtLeast(syllable.time + 0.001f)

        if (hasRuby && syllable.ruby.isNotEmpty()) {
            val fullRuby = syllable.ruby.joinToString(separator = "") { it.text }
            val fullWidth = paint.measureText(fullRuby)
            var cursorX = anchorX - fullWidth * 0.5f
            val rubyBaseline = rowTop - paint.textSize * 0.24f
            syllable.ruby.forEach { ruby ->
                val rubyText = ruby.text
                val rubyWidth = paint.measureText(rubyText)
                val rubyEnd = ruby.endTime ?: (
                    ruby.time + (syllableEnd - ruby.time).coerceAtLeast(0.05f) *
                        rubyText.length / fullRuby.length.coerceAtLeast(1)
                    )
                rubies += AppleAnnotationGlyph(
                    text = rubyText,
                    left = cursorX,
                    width = rubyWidth,
                    baseline = rubyBaseline,
                    startSeconds = ruby.time,
                    endSeconds = max(rubyEnd, ruby.time + 0.001f),
                )
                cursorX += rubyWidth
            }
        }

        if (hasWordRoman && syllable.romanization.isNotBlank()) {
            val roman = syllable.romanization
            val width = paint.measureText(roman)
            romans += AppleAnnotationGlyph(
                text = roman,
                left = anchorX - width * 0.5f,
                width = width,
                baseline = rowBottom + paint.textSize * 1.08f,
                startSeconds = syllable.time,
                endSeconds = syllableEnd,
            )
        }
    }
    return AppleAnnotationLayout(rubies, romans)
}

private fun DrawScope.drawAnnotations(
    annotations: AppleAnnotationLayout,
    paint: Paint,
    blurMask: BlurMaskFilter?,
    nowMs: Float,
    timed: Boolean,
    baseColor: Color,
    highlightColor: Color,
    unplayedAlpha: Float,
    effects: Float,
) {
    if (annotations.rubies.isEmpty() && annotations.romans.isEmpty()) return
    val nativeCanvas = drawContext.canvas.nativeCanvas
    paint.maskFilter = blurMask
    fun drawGlyph(glyph: AppleAnnotationGlyph) {
        drawAnnotationText(
            nativeCanvas = nativeCanvas,
            annotation = glyph,
            paint = paint,
            nowMs = nowMs,
            timed = timed,
            baseColor = baseColor,
            highlightColor = highlightColor,
            unplayedAlpha = unplayedAlpha,
            effects = effects,
        )
    }
    annotations.rubies.forEach(::drawGlyph)
    annotations.romans.forEach(::drawGlyph)
    paint.maskFilter = null
}

private fun drawAnnotationText(
    nativeCanvas: android.graphics.Canvas,
    annotation: AppleAnnotationGlyph,
    paint: Paint,
    nowMs: Float,
    timed: Boolean,
    baseColor: Color,
    highlightColor: Color,
    unplayedAlpha: Float,
    effects: Float,
) {
    val text = annotation.text
    val left = annotation.left
    val baseline = annotation.baseline
    val width = annotation.width
    val subLineAlpha = AppleLyricMotion.SubLineOpacity
    paint.setColorWithAlpha(baseColor, unplayedAlpha * subLineAlpha)
    nativeCanvas.drawText(text, left, baseline, paint)
    if (!timed || width <= 0f) return
    val duration = (annotation.endSeconds - annotation.startSeconds).coerceAtLeast(0.001f)
    val progress = lyricSmootherStep(
        ((nowMs / 1000f) - annotation.startSeconds) / duration,
    )
    if (progress <= 0f) return
    val alpha = (subLineAlpha + (1f - subLineAlpha) * progress * (0.55f + 0.45f * effects))
        .coerceIn(0f, 1f)
    paint.setColorWithAlpha(highlightColor, alpha)
    nativeCanvas.save()
    nativeCanvas.clipRect(left, baseline - paint.textSize * 1.2f, left + width * progress, baseline + paint.textSize * 0.4f)
    nativeCanvas.drawText(text, left, baseline, paint)
    nativeCanvas.restore()
}

private fun Paint.setColorWithAlpha(color: Color, alphaMultiplier: Float) {
    this.color = color.toArgb()
    alpha = (color.alpha * alphaMultiplier.coerceIn(0f, 1f) * 255f).roundToInt()
}

private fun blendLyricColor(from: Color, to: Color, fraction: Float): Color {
    val t = fraction.coerceIn(0f, 1f)
    return Color(
        red = from.red + (to.red - from.red) * t,
        green = from.green + (to.green - from.green) * t,
        blue = from.blue + (to.blue - from.blue) * t,
        alpha = from.alpha + (to.alpha - from.alpha) * t,
    )
}
