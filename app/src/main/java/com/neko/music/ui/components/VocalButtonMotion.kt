package com.neko.music.ui.components

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.ui.util.lerp

// 根据录屏中胶囊顶边、液面和底色分别拟合，底边与麦克风位置不随开关移动。
private val grow = CubicBezierEasing(0.20f, 0.05f, 0.33f, 1f)
private val settle = CubicBezierEasing(0.37f, 0.19f, 0.29f, 0.88f)
private val refill = CubicBezierEasing(0.40f, 0.91f, 0.46f, 0.87f)
private val shrink = CubicBezierEasing(0.90f, 0.09f, 0.38f, 0.87f)

internal const val VOCAL_ON_MS = 1060
internal const val VOCAL_OFF_MS = 940

internal data class VocalButtonFrame(
    val light: Float,
    val extension: Float,
    val levelMix: Float,
    val darkIcon: Float,
    val shimmer: Float = 0f,
) {
    // 开关过程中的满格仅用于绘制，不改动实际混音增益。
    fun fill(vocals: Float): Float = lerp(1f, vocals, levelMix)

    fun transition(opening: Boolean, elapsedMs: Float): VocalButtonFrame {
        fun phase(start: Int, duration: Int, easing: Easing = LinearEasing): Float =
            easing.transform(((elapsedMs - start) / duration).coerceIn(0f, 1f))

        return if (opening) {
            VocalButtonFrame(
                light = lerp(light, 1f, phase(0, 220)),
                extension = lerp(extension, 1f, phase(200, 340, grow)),
                levelMix = lerp(levelMix, 1f, phase(338, 722, settle)),
                darkIcon = lerp(darkIcon, 1f, phase(0, 40)),
                shimmer = lerp(shimmer, 1f, phase(110, 430)) * (1f - phase(590, 420)),
            )
        } else {
            VocalButtonFrame(
                light = lerp(light, 0f, phase(715, 225)),
                extension = lerp(extension, 0f, phase(260, 475, shrink)),
                levelMix = lerp(levelMix, 0f, phase(0, 470, refill)),
                darkIcon = lerp(darkIcon, 0f, phase(695, 40)),
                shimmer = lerp(shimmer, 1f, phase(40, 410)) * (1f - phase(500, 290)),
            )
        }
    }

    companion object {
        val Off = VocalButtonFrame(0f, 0f, 0f, 0f)
        val On = VocalButtonFrame(1f, 1f, 1f, 1f)
    }
}
