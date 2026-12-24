package com.neko.music.ui.components

import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * 负责把当前歌词行对齐到视口焦点位置；真正的弹性追赶由每行的 [springPlacement]
 * 完成。手动拖动期间直接跟手，自动切行、手动浏览后恢复跟随及布局高度变化时走弹簧。
 */
@Stable
internal class AppleLyricScrollState(private val rows: List<AmllDisplayRow>) {
    var focusIndex by mutableIntStateOf(-1)
        private set
    var positioned by mutableStateOf(false)
        private set
    var isAutoScrolling by mutableStateOf(false)
        private set
    val rowHeights = mutableMapOf<Int, Int>()

    fun clear(focus: Int = focusIndex) {
        focusIndex = focus
    }

    suspend fun follow(
        listState: LazyListState,
        nextIndex: Int,
        viewportHeightPx: Float,
        estimatedHeight: (Int) -> Float,
        smooth: Boolean,
        alignPosition: Float,
        forcePosition: Boolean = false,
    ) {
        if (nextIndex !in rows.indices) {
            focusIndex = -1
            listState.scrollToItem(0)
            positioned = true
            return
        }

        val previousIndex = focusIndex
        val desiredTop = (viewportHeightPx - estimatedHeight(nextIndex)) *
            alignPosition.coerceIn(0f, 1f)
        val targetOffset = -desiredTop.roundToInt()

        isAutoScrolling = true
        try {
            when {
                !positioned -> {
                    listState.scrollToItem(nextIndex + 1, targetOffset)
                    positioned = true
                }
                !smooth || forcePosition -> {
                    listState.scrollToItem(nextIndex + 1, targetOffset)
                }
                else -> {
                    val targetItem = listState.layoutInfo.visibleItemsInfo.firstOrNull {
                        it.index == nextIndex + 1
                    }
                    if (targetItem != null && abs(nextIndex - previousIndex) <= 4) {
                        val delta = targetItem.offset - desiredTop
                        if (abs(delta) > 0.5f) {
                            listState.scrollBy(delta)
                        }
                    } else {
                        listState.animateScrollToItem(nextIndex + 1, targetOffset)
                    }
                }
            }
        } finally {
            focusIndex = nextIndex
            isAutoScrolling = false
        }
    }
}

internal data class AmllPlacementSpring(
    val stiffness: Float,
    val dampingRatio: Float,
)

/**
 * 与 NeriPlayer 一致：越靠近当前歌词组的行刚度越高，手动设置的强度与阻尼再做线性缩放。
 */
internal fun amllPlacementSpring(
    distanceWeight: Int,
    strengthScale: Float = 1f,
    dampingScale: Float = 1f,
): AmllPlacementSpring {
    val baseStiffness = (
        120f - distanceWeight.coerceAtLeast(0) * 20f
        ).coerceAtLeast(20f)
    return AmllPlacementSpring(
        stiffness = (baseStiffness * strengthScale.coerceIn(0.5f, 1.5f)).coerceAtLeast(10f),
        dampingRatio = (0.95f * dampingScale.coerceIn(0.5f, 1.5f)).coerceIn(0.55f, 1.5f),
    )
}
