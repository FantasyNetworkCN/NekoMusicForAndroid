package com.neko.music.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.neko.music.ui.theme.isAppDarkTheme

/** 骨架屏统一呼吸幅度，保持各页面的加载动画一致。 */
private const val SkeletonMinAlpha = 0.42f
private const val SkeletonMaxAlpha = 0.86f
private const val SkeletonPeriodMillis = 820

@Composable
fun rememberSkeletonPulse(): Float {
    val transition = rememberInfiniteTransition(label = "nekoSkeleton")
    val pulse by transition.animateFloat(
        initialValue = SkeletonMinAlpha,
        targetValue = SkeletonMaxAlpha,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = SkeletonPeriodMillis, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "nekoSkeletonPulse",
    )
    return pulse
}

@Composable
fun SkeletonBlock(
    modifier: Modifier,
    color: Color = MaterialTheme.colorScheme.onSurface,
    corner: Dp = 6.dp,
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(corner))
            .background(color.copy(alpha = 0.13f)),
    )
}

@Composable
private fun SkeletonTextLine(
    widthFraction: Float,
    height: Dp,
    color: Color,
    corner: Dp,
) {
    SkeletonBlock(
        modifier = Modifier
            .fillMaxWidth(widthFraction)
            .height(height),
        color = color,
        corner = corner,
    )
}

@Composable
private fun SkeletonListItem(
    index: Int,
    color: Color,
    pulse: Float,
    isDark: Boolean,
) {
    val glass = LiquidGlassDefaults.playlistDetail
    GlassSurface(
        modifier = Modifier
            .fillMaxWidth()
            .height(64.dp)
            .alpha(pulse),
        shape = RoundedCornerShape(18.dp),
        backgroundAlpha = if (isDark) glass.musicRowBackgroundAlphaDark else glass.musicRowBackgroundAlphaLight,
        borderAlpha = if (isDark) glass.musicRowBorderAlphaDark else glass.musicRowBorderAlphaLight,
        highlightAlpha = if (isDark) glass.musicRowHighlightAlphaDark else glass.musicRowHighlightAlphaLight,
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(
                modifier = Modifier.width(24.dp),
                contentAlignment = Alignment.Center,
            ) {
                SkeletonBlock(
                    modifier = Modifier
                        .width(10.dp)
                        .height(12.dp),
                    color = color,
                    corner = 4.dp,
                )
            }
            SkeletonBlock(
                modifier = Modifier.size(48.dp),
                color = color,
                corner = 8.dp,
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                SkeletonTextLine(
                    widthFraction = if (index % 2 == 0) 0.58f else 0.72f,
                    height = 13.dp,
                    color = color,
                    corner = 5.dp,
                )
                SkeletonTextLine(
                    widthFraction = if (index % 2 == 0) 0.38f else 0.46f,
                    height = 10.dp,
                    color = color,
                    corner = 4.dp,
                )
            }
            SkeletonBlock(
                modifier = Modifier
                    .width(24.dp)
                    .height(10.dp),
                color = color,
                corner = 4.dp,
            )
            SkeletonBlock(
                modifier = Modifier.size(18.dp),
                color = color,
                corner = 9.dp,
            )
        }
    }
}

/** 通用曲目/行式内容骨架屏，用于页面首次加载。 */
@Composable
fun NekoListSkeleton(
    modifier: Modifier = Modifier,
    itemCount: Int = 6,
    contentPadding: PaddingValues = PaddingValues(start = 16.dp, top = 16.dp, end = 16.dp, bottom = 150.dp),
    spacing: Dp = 8.dp,
) {
    val color = MaterialTheme.colorScheme.onSurfaceVariant
    val pulse = rememberSkeletonPulse()
    val isDark = isAppDarkTheme()
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = contentPadding,
        verticalArrangement = Arrangement.spacedBy(spacing),
    ) {
        items(itemCount) { index ->
            SkeletonListItem(index = index, color = color, pulse = pulse, isDark = isDark)
        }
    }
}

/** 收藏/最近播放/歌单详情首屏：封面信息、双按钮和歌曲行与真实页面一致。 */
@Composable
fun NekoCollectionSkeleton(
    modifier: Modifier = Modifier,
    coverSize: Dp = 120.dp,
    rowCount: Int = 5,
    showTitle: Boolean = true,
) {
    val color = MaterialTheme.colorScheme.onSurfaceVariant
    val pulse = rememberSkeletonPulse()
    Column(modifier = modifier.fillMaxSize()) {
        Spacer(modifier = Modifier.height(16.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            SkeletonBlock(
                modifier = Modifier
                    .size(coverSize)
                    .alpha(pulse),
                color = color,
                corner = 12.dp,
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (showTitle) {
                    SkeletonTextLine(
                        widthFraction = 0.72f,
                        height = 22.dp,
                        color = color,
                        corner = 7.dp,
                    )
                    SkeletonTextLine(
                        widthFraction = 0.42f,
                        height = 14.dp,
                        color = color,
                        corner = 5.dp,
                    )
                } else {
                    SkeletonTextLine(
                        widthFraction = 0.38f,
                        height = 13.dp,
                        color = color,
                        corner = 5.dp,
                    )
                    SkeletonTextLine(
                        widthFraction = 0.70f,
                        height = 11.dp,
                        color = color,
                        corner = 5.dp,
                    )
                    SkeletonTextLine(
                        widthFraction = 0.46f,
                        height = 10.dp,
                        color = color,
                        corner = 5.dp,
                    )
                }
            }
        }
        Spacer(modifier = Modifier.height(16.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .alpha(pulse),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            repeat(2) {
                SkeletonBlock(
                    modifier = Modifier
                        .weight(1f)
                        .height(42.dp),
                    color = color,
                    corner = 21.dp,
                )
            }
        }
        Spacer(modifier = Modifier.height(20.dp))
        NekoListSkeleton(
            modifier = Modifier.weight(1f),
            itemCount = rowCount,
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 150.dp),
        )
    }
}

/** 通知/歌单行骨架屏：圆角封面 + 主副文本 + 右侧操作占位。 */
@Composable
fun NekoRowSkeleton(
    modifier: Modifier = Modifier,
    rowHeight: Dp = 76.dp,
    coverSize: Dp = 48.dp,
    coverCorner: Dp = 12.dp,
    spacing: Dp = 16.dp,
) {
    val color = MaterialTheme.colorScheme.onSurfaceVariant
    val pulse = rememberSkeletonPulse()
    val isDark = isAppDarkTheme()
    val glass = LiquidGlassDefaults.myPlaylistsListRow
    GlassSurface(
        modifier = modifier
            .fillMaxWidth()
            .height(rowHeight)
            .padding(horizontal = 16.dp),
        shape = RoundedCornerShape(16.dp),
        backgroundAlpha = glass.tint.background(isDark),
        borderAlpha = glass.tint.border(isDark),
        highlightAlpha = glass.tint.highlight(isDark),
        liquidBlur = glass.liquid.blur,
        liquidLensHeight = glass.liquid.lensHeight,
        liquidLensAmount = glass.liquid.lensAmount,
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = spacing)
                .alpha(pulse),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing),
        ) {
            SkeletonBlock(
                modifier = Modifier.size(coverSize),
                color = color,
                corner = coverCorner,
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                SkeletonTextLine(
                    widthFraction = 0.62f,
                    height = 16.dp,
                    color = color,
                    corner = 5.dp,
                )
                SkeletonTextLine(
                    widthFraction = 0.36f,
                    height = 13.dp,
                    color = color,
                    corner = 4.dp,
                )
            }
            SkeletonBlock(
                modifier = Modifier.size(40.dp),
                color = color,
                corner = 20.dp,
            )
        }
    }
}

/** 首页推荐歌单网格骨架屏。 */
@Composable
fun NekoGridSkeleton(
    modifier: Modifier = Modifier,
    rowCount: Int = 2,
    columns: Int = 2,
) {
    val color = MaterialTheme.colorScheme.onSurfaceVariant
    val pulse = rememberSkeletonPulse()
    Column(
        modifier = modifier
            .fillMaxWidth()
            .alpha(pulse)
            .padding(horizontal = 18.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        repeat(rowCount) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                repeat(columns) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        SkeletonBlock(
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(adaptiveHomeCardAspectRatio()),
                            color = color,
                            corner = 18.dp,
                        )
                        SkeletonBlock(
                            modifier = Modifier
                                .fillMaxWidth(0.78f)
                                .height(13.dp),
                            color = color,
                            corner = 5.dp,
                        )
                        SkeletonBlock(
                            modifier = Modifier
                                .fillMaxWidth(0.48f)
                                .height(9.dp),
                            color = color,
                            corner = 4.dp,
                        )
                    }
                }
            }
        }
    }
}

/** 按钮、解析状态等小尺寸加载占位。 */
@Composable
fun NekoInlineSkeleton(
    modifier: Modifier = Modifier,
    width: Dp = 28.dp,
    height: Dp = 10.dp,
    corner: Dp = 5.dp,
    color: Color = MaterialTheme.colorScheme.onSurface,
) {
    val pulse = rememberSkeletonPulse()
    SkeletonBlock(
        modifier = modifier
            .alpha(pulse)
            .width(width)
            .height(height),
        color = color,
        corner = corner,
    )
}

/** 保存、上传等阻塞操作的全屏骨架遮罩。 */
@Composable
fun NekoOverlaySkeleton(
    modifier: Modifier = Modifier,
    scrimColor: Color = Color.Black.copy(alpha = 0.35f),
    color: Color = Color.White,
) {
    val pulse = rememberSkeletonPulse()
    Box(
        modifier = modifier.background(scrimColor),
        contentAlignment = Alignment.Center,
    ) {
        SkeletonBlock(
            modifier = Modifier
                .padding(horizontal = 32.dp)
                .fillMaxWidth()
                .heightIn(min = 18.dp)
                .alpha(pulse),
            color = color,
            corner = 9.dp,
        )
    }
}
