package com.neko.music.ui.components

import androidx.compose.animation.core.DeferredTargetAnimation
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.ApproachLayoutModifierNode
import androidx.compose.ui.layout.ApproachMeasureScope
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.LookaheadScope
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.Placeable
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.round

/**
 * 参考 NeriPlayer 的歌词行弹簧放置实现。
 *
 * LazyColumn 的 lookahead 位置变化时，对每一行单独做弹簧追赶，从而在自动切行、
 * 背景和声展开/收起以及手动浏览后恢复跟随时保持连续弹性位移。
 */
private class SpringPlacementNode(
    var lookaheadScope: LookaheadScope,
    var itemKey: Any,
    var isManualScrolling: Boolean,
    var stiffness: Float,
    var dampingRatio: Float,
) : ApproachLayoutModifierNode, Modifier.Node() {
    private var offsetAnimation = DeferredTargetAnimation(IntOffset.VectorConverter)
    private var isFirstFrame = true

    override fun isMeasurementApproachInProgress(lookaheadSize: IntSize): Boolean = false

    override fun Placeable.PlacementScope.isPlacementApproachInProgress(
        lookaheadCoordinates: LayoutCoordinates,
    ): Boolean {
        val target = with(lookaheadScope) {
            lookaheadScopeCoordinates.localLookaheadPositionOf(lookaheadCoordinates).round()
        }
        offsetAnimation.updateTarget(
            target,
            coroutineScope,
            if (isFirstFrame || isManualScrolling) {
                snap()
            } else {
                spring(dampingRatio = dampingRatio, stiffness = stiffness)
            },
        )
        return !offsetAnimation.isIdle
    }

    override fun ApproachMeasureScope.approachMeasure(
        measurable: Measurable,
        constraints: Constraints,
    ): MeasureResult {
        val placeable = measurable.measure(constraints)
        return layout(placeable.width, placeable.height) {
            val coordinates = coordinates
            if (coordinates != null) {
                val target = with(lookaheadScope) {
                    lookaheadScopeCoordinates.localLookaheadPositionOf(coordinates).round()
                }
                val animatedOffset = offsetAnimation.updateTarget(
                    target,
                    coroutineScope,
                    if (isFirstFrame || isManualScrolling) {
                        snap()
                    } else {
                        spring(dampingRatio = dampingRatio, stiffness = stiffness)
                    },
                )
                isFirstFrame = false
                val placementOffset = with(lookaheadScope) {
                    lookaheadScopeCoordinates.localPositionOf(coordinates, Offset.Zero).round()
                }
                val delta = animatedOffset - placementOffset
                placeable.place(delta.x, delta.y)
            } else {
                placeable.place(0, 0)
            }
        }
    }

    fun updateState(
        newScope: LookaheadScope,
        newKey: Any,
        newIsManualScrolling: Boolean,
        newStiffness: Float,
        newDampingRatio: Float,
    ) {
        lookaheadScope = newScope
        isManualScrolling = newIsManualScrolling
        stiffness = newStiffness
        dampingRatio = newDampingRatio
        if (itemKey != newKey) {
            itemKey = newKey
            offsetAnimation = DeferredTargetAnimation(IntOffset.VectorConverter)
            isFirstFrame = true
        }
    }
}

private data class SpringPlacementNodeElement(
    val lookaheadScope: LookaheadScope,
    val itemKey: Any,
    val isManualScrolling: Boolean,
    val stiffness: Float,
    val dampingRatio: Float,
) : ModifierNodeElement<SpringPlacementNode>() {
    override fun update(node: SpringPlacementNode) {
        node.updateState(lookaheadScope, itemKey, isManualScrolling, stiffness, dampingRatio)
    }

    override fun create(): SpringPlacementNode =
        SpringPlacementNode(lookaheadScope, itemKey, isManualScrolling, stiffness, dampingRatio)

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is SpringPlacementNodeElement) return false
        return lookaheadScope == other.lookaheadScope &&
            itemKey == other.itemKey &&
            isManualScrolling == other.isManualScrolling &&
            stiffness == other.stiffness &&
            dampingRatio == other.dampingRatio
    }

    override fun hashCode(): Int {
        var result = lookaheadScope.hashCode()
        result = 31 * result + itemKey.hashCode()
        result = 31 * result + isManualScrolling.hashCode()
        result = 31 * result + stiffness.hashCode()
        result = 31 * result + dampingRatio.hashCode()
        return result
    }
}

internal fun Modifier.springPlacement(
    lookaheadScope: LookaheadScope,
    itemKey: Any,
    isManualScrolling: Boolean,
    stiffness: Float,
    dampingRatio: Float,
): Modifier = this.then(
    SpringPlacementNodeElement(
        lookaheadScope = lookaheadScope,
        itemKey = itemKey,
        isManualScrolling = isManualScrolling,
        stiffness = stiffness,
        dampingRatio = dampingRatio,
    ),
)
