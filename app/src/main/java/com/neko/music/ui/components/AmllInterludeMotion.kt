package com.neko.music.ui.components

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

private const val DOT3_TRAILING_MS = 750f
private const val EXIT_PHASE1_MS = 750f
private const val EXIT_PHASE2_MS = 250f
private const val EXIT_TOTAL_MS = EXIT_PHASE1_MS + EXIT_PHASE2_MS
private const val EXIT_FADE_MS = 250f
private const val ENTER_HOLD_MS = 500f
private const val ENTER_FADE_MS = 180f
private const val DOT_ENTER_FADE_MS = 750f
private const val DOT_ENTER_STAGGER_MS = 80f
private const val DOT_ENTER_TOTAL_MS =
    (3f - 1f) * DOT_ENTER_STAGGER_MS + DOT_ENTER_FADE_MS
private const val BREATHE_BASE_PERIOD_MS = 4000f
private const val FALLBACK_HOLD_THRESHOLD_MS = 3000f
private const val BREATHE_MAX_SCALE = 1.25f
private const val BREATHE_MIN_SCALE = 0.4f
private const val DOT_INACTIVE_OPACITY = 0.2f
private const val DOT_ACTIVE_OPACITY = 0.9f

private val amllLightingEasing: Easing = CubicBezierEasing(0.56f, 0.01f, 0.45f, 1f)
private val amllEnterFadeEasing: Easing = CubicBezierEasing(0.59f, 0.02f, 0.07f, 1f)
private val amllExitPhase1Easing: Easing = CubicBezierEasing(0.14f, 0.06f, 0.25f, 1f)
private val amllExitPhase2Easing: Easing = CubicBezierEasing(0.29f, 0.03f, 1f, 0.38f)
private val amllExitFadeEasing: Easing = CubicBezierEasing(0.43f, 0.08f, 0.83f, 0.31f)

internal data class AmllInterludeMotionConfig(
    val valid: Boolean,
    val anchorTimeMs: Float,
    val delayEndMs: Float,
    val bodyEndMs: Float,
    val totalEndMs: Float,
    val breathePeriodMs: Float,
    val segmentMs: Float,
    val dot3DurationMs: Float,
    val dot3Target: Float,
    val fallbackHold: Boolean,
)

internal data class AmllInterludeVisual(
    val active: Boolean,
    val dotOpacities: List<Float>,
    val scale: Float,
    val opacity: Float,
)

private val hiddenInterludeVisual = AmllInterludeVisual(
    active = false,
    dotOpacities = listOf(0f, 0f, 0f),
    scale = 1f,
    opacity = 0f,
)

/**
 * 按 AMLL Web 端 InterludeDots 的生命周期配置一次间奏演出。
 * 完整间奏包含 500ms 入场缓冲、呼吸与三段式点亮，以及 1000ms 收束退场。
 */
internal fun buildAmllInterludeMotionConfig(
    interlude: AmllInterlude,
    currentSeconds: Float,
    forceReset: Boolean,
): AmllInterludeMotionConfig {
    val startMs = interlude.startTime * 1000f
    val endMs = interlude.endTime * 1000f
    val currentMs = currentSeconds * 1000f
    val anchorTimeMs = if (forceReset) currentMs else startMs
    val delayEndMs = if (forceReset || interlude.anchorIndex >= 0) ENTER_HOLD_MS else 0f
    val remainingMs = max(0f, endMs - anchorTimeMs)
    val bodyMs = remainingMs - delayEndMs - EXIT_TOTAL_MS
    if (bodyMs < DOT_ENTER_TOTAL_MS) {
        return AmllInterludeMotionConfig(
            valid = false,
            anchorTimeMs = anchorTimeMs,
            delayEndMs = delayEndMs,
            bodyEndMs = 0f,
            totalEndMs = 0f,
            breathePeriodMs = BREATHE_BASE_PERIOD_MS,
            segmentMs = 0f,
            dot3DurationMs = 0f,
            dot3Target = 0f,
            fallbackHold = true,
        )
    }

    val bodyEndMs = delayEndMs + bodyMs
    val fallbackHold = bodyMs < FALLBACK_HOLD_THRESHOLD_MS
    val breatheCycles = if (fallbackHold) {
        1
    } else {
        max(1, floor(bodyMs / BREATHE_BASE_PERIOD_MS).toInt())
    }
    val breathePeriodMs = if (fallbackHold) {
        BREATHE_BASE_PERIOD_MS
    } else {
        bodyMs / breatheCycles
    }
    val segmentMs = if (fallbackHold) {
        0f
    } else {
        ((bodyMs + DOT3_TRAILING_MS) / 3f).roundToInt().toFloat()
    }
    val dot3DurationMs = if (fallbackHold) 0f else bodyMs - segmentMs * 2f
    val dot3Target = if (fallbackHold || segmentMs <= 0f) 1f else dot3DurationMs / segmentMs

    return AmllInterludeMotionConfig(
        valid = true,
        anchorTimeMs = anchorTimeMs,
        delayEndMs = delayEndMs,
        bodyEndMs = bodyEndMs,
        totalEndMs = bodyEndMs + EXIT_TOTAL_MS,
        breathePeriodMs = breathePeriodMs,
        segmentMs = segmentMs,
        dot3DurationMs = dot3DurationMs,
        dot3Target = dot3Target,
        fallbackHold = fallbackHold,
    )
}

internal fun amllInterludeVisual(
    config: AmllInterludeMotionConfig,
    currentSeconds: Float,
): AmllInterludeVisual {
    if (!config.valid) return hiddenInterludeVisual
    val elapsedMs = currentSeconds * 1000f - config.anchorTimeMs
    if (elapsedMs >= config.totalEndMs) return hiddenInterludeVisual
    if (elapsedMs < config.delayEndMs) {
        return AmllInterludeVisual(
            active = true,
            dotOpacities = listOf(0f, 0f, 0f),
            scale = 1f,
            opacity = 0f,
        )
    }

    val internalMs = elapsedMs - config.delayEndMs
    if (elapsedMs >= config.bodyEndMs) {
        val exitElapsed = elapsedMs - config.bodyEndMs
        val fadeT = clamp01(
            (exitElapsed - (EXIT_TOTAL_MS - EXIT_FADE_MS)) / EXIT_FADE_MS,
        )
        val opacity = enterOpacity(internalMs) * (1f - amllExitFadeEasing.transform(fadeT))
        val scale = if (exitElapsed < EXIT_PHASE1_MS) {
            1f + amllExitPhase1Easing.transform(exitElapsed / EXIT_PHASE1_MS) *
                (BREATHE_MAX_SCALE - 1f)
        } else {
            val phase2 = clamp01((exitElapsed - EXIT_PHASE1_MS) / EXIT_PHASE2_MS)
            BREATHE_MAX_SCALE - amllExitPhase2Easing.transform(phase2) *
                (BREATHE_MAX_SCALE - BREATHE_MIN_SCALE)
        }
        val trailing = clamp01(exitElapsed / DOT3_TRAILING_MS)
        return AmllInterludeVisual(
            active = true,
            dotOpacities = writeDotOpacities(
                internalMs = internalMs,
                fractions = floatArrayOf(
                    1f,
                    1f,
                    config.dot3Target + (1f - config.dot3Target) * trailing,
                ),
            ),
            scale = scale,
            opacity = opacity,
        )
    }

    val opacity = enterOpacity(internalMs)
    if (config.fallbackHold) {
        return AmllInterludeVisual(
            active = true,
            dotOpacities = writeDotOpacities(internalMs, floatArrayOf(1f, 1f, 1f)),
            scale = 1f,
            opacity = opacity,
        )
    }

    val cycleT = (
        internalMs - floor(internalMs / config.breathePeriodMs) * config.breathePeriodMs
        ) / config.breathePeriodMs
    val progress = breathingProgress(cycleT)
    val scale = if (progress <= 0.5f) {
        1f + (progress / 0.5f) * (BREATHE_MAX_SCALE - 1f)
    } else {
        BREATHE_MAX_SCALE -
            ((progress - 0.5f) / 0.5f) * (BREATHE_MAX_SCALE - 1f)
    }
    return AmllInterludeVisual(
        active = true,
        dotOpacities = writeDotOpacities(
            internalMs = internalMs,
            fractions = floatArrayOf(
                computeDotFraction(0f, config.segmentMs, internalMs, 1f),
                computeDotFraction(config.segmentMs, config.segmentMs, internalMs, 1f),
                computeDotFraction(
                    config.segmentMs * 2f,
                    config.dot3DurationMs,
                    internalMs,
                    config.dot3Target,
                ),
            ),
        ),
        scale = scale,
        opacity = opacity,
    )
}

private fun writeDotOpacities(
    internalMs: Float,
    fractions: FloatArray,
): List<Float> = List(3) { index ->
    dotOpacity(fractions[index]) * dotEnterAlpha(index, internalMs)
}

private fun breathingProgress(t: Float): Float {
    if (t <= 0f) return 0f
    if (t >= 1f) return 1f
    val angle = 4.0 * PI * t
    val s = sin(angle).toFloat()
    val c = cos(angle).toFloat()
    return t - 0.084f * s + 0.008f * (1f - c) + 0.0046f * s * (c - s)
}

private fun dotOpacity(fraction: Float): Float =
    DOT_INACTIVE_OPACITY +
        (DOT_ACTIVE_OPACITY - DOT_INACTIVE_OPACITY) * clamp01(fraction)

private fun enterOpacity(internalMs: Float): Float =
    amllEnterFadeEasing.transform(clamp01(internalMs / ENTER_FADE_MS))

private fun dotEnterAlpha(index: Int, internalMs: Float): Float {
    val t = clamp01(
        (internalMs - index * DOT_ENTER_STAGGER_MS) / DOT_ENTER_FADE_MS,
    )
    return t * t
}

private fun computeDotFraction(
    startDelay: Float,
    duration: Float,
    internalMs: Float,
    target: Float,
): Float {
    if (internalMs <= startDelay || duration <= 0f) return 0f
    val local = (internalMs - startDelay) / duration
    return amllLightingEasing.transform(clamp01(local)) * target
}

private fun clamp01(value: Float): Float = min(1f, max(0f, value))
