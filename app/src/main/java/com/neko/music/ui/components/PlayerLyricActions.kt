package com.neko.music.ui.components

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.lerp
import com.kyant.backdrop.highlight.Highlight
import com.kyant.backdrop.shadow.Shadow
import com.neko.music.R
import com.neko.music.service.StemSeparationController
import com.neko.music.service.StemStreamPhase
import com.neko.music.ui.icons.NekoIcon
import com.neko.music.ui.theme.isAppDarkTheme
import kotlin.math.abs
import kotlin.math.roundToInt

@Composable
internal fun PlayerLyricActions(
    style: LyricStyleSettings,
    onRomanizationChange: (Boolean) -> Unit,
    onTranslationChange: (Boolean) -> Unit,
    separation: StemSeparationController,
    wide: Boolean,
    menuOpen: Boolean,
    onMenuChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val dark = isAppDarkTheme()
    val ink = if (dark) Color.White else Color(0xFF19191D)
    val active = style.showRomanization || style.showTranslation
    val tint = if (dark) Color.White.copy(alpha = 0.16f) else Color.Black.copy(alpha = 0.12f)
    BackHandler(enabled = menuOpen) { onMenuChange(false) }
    Box(modifier) {
        if (menuOpen) {
            Box(
                Modifier.matchParentSize().clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClickLabel = stringResource(R.string.close),
                ) { onMenuChange(false) },
            )
        }
        Box(
            Modifier.align(Alignment.BottomEnd)
                .fillMaxWidth(if (wide) 0.46f else 1f)
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
                .padding(start = 8.dp, end = 18.dp),
        ) {
            Column(horizontalAlignment = Alignment.Start, modifier = Modifier.align(Alignment.BottomStart)) {
                val pivot = TransformOrigin(0.15f, 1f)
                AnimatedVisibility(
                    visible = menuOpen,
                    enter = fadeIn(tween(130)) + scaleIn(
                        initialScale = 0.78f,
                        transformOrigin = pivot,
                        animationSpec = spring(dampingRatio = 0.82f, stiffness = 620f),
                    ),
                    exit = fadeOut(tween(110)) + scaleOut(tween(145), targetScale = 0.85f, transformOrigin = pivot),
                ) {
                    GlassSurface(
                        modifier = Modifier.width(224.dp),
                        shape = RoundedCornerShape(31.dp),
                        surfaceTint = Color.White.copy(alpha = if (dark) 0.14f else 0.38f),
                        liquidBlur = 22.dp,
                        liquidLensHeight = 10.dp,
                        liquidLensAmount = 16.dp,
                        kyantHighlight = Highlight.Default.copy(alpha = if (dark) 0.44f else 0.70f),
                        kyantShadow = Shadow.Default.copy(alpha = if (dark) 0.30f else 0.14f),
                        material3Container = scheme.surfaceContainerHigh,
                        material3Elevation = 5.dp,
                    ) {
                        Column(Modifier.padding(vertical = 3.dp)) {
                            LanguageOption(
                                enabled = style.showRomanization,
                                onChange = onRomanizationChange,
                                icon = R.drawable.ic_lyric_romanization,
                                filledIcon = R.drawable.ic_lyric_romanization_filled,
                                showLabel = R.string.lyrics_style_show_romanization,
                                hideLabel = R.string.lyrics_style_hide_romanization,
                            )
                            LanguageOption(
                                enabled = style.showTranslation,
                                onChange = onTranslationChange,
                                icon = R.drawable.ic_lyric_translation,
                                filledIcon = R.drawable.ic_lyric_translation_filled,
                                showLabel = R.string.lyrics_style_show_translation,
                                hideLabel = R.string.lyrics_style_hide_translation,
                            )
                        }
                    }
                }
                Box(
                    Modifier.padding(start = 10.dp).size(48.dp)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            role = Role.Button,
                        ) { onMenuChange(!menuOpen) },
                    contentAlignment = Alignment.Center,
                ) {
                    GlassSurface(
                        shape = CircleShape,
                        surfaceTint = if (active) ink.copy(alpha = 0.78f) else tint,
                        liquidLensHeight = 6.dp,
                        liquidLensAmount = 9.dp,
                    ) {
                        Box(Modifier.size(36.dp), contentAlignment = Alignment.Center) {
                            NekoIcon(
                                R.drawable.ic_lyric_languages, stringResource(R.string.lyric_languages),
                                Modifier.size(27.dp), if (active) scheme.surface else ink,
                            )
                        }
                    }
                }
            }
            VocalControl(separation, ink, tint, Modifier.align(Alignment.BottomEnd))
            if (!menuOpen) {
                VocalStatus(separation, Modifier.align(Alignment.BottomCenter).padding(start = 64.dp, end = 54.dp))
            }
        }
    }
}

@Composable
private fun LanguageOption(
    enabled: Boolean,
    onChange: (Boolean) -> Unit,
    @DrawableRes icon: Int,
    @DrawableRes filledIcon: Int,
    @StringRes showLabel: Int,
    @StringRes hideLabel: Int,
) {
    val color = MaterialTheme.colorScheme.onSurface
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp)
            .clickable(role = Role.Button) { onChange(!enabled) }
            .padding(start = 24.dp, end = 16.dp, top = 4.dp, bottom = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(13.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Crossfade(targetState = enabled, animationSpec = tween(140), label = "歌词语言图标") { shown ->
            NekoIcon(
                drawableRes = if (shown) filledIcon else icon,
                contentDescription = null,
                modifier = Modifier.size(20.dp),
                tint = color,
            )
        }
        Text(
            text = stringResource(if (enabled) hideLabel else showLabel),
            color = color,
            fontSize = 16.sp,
            lineHeight = 21.sp,
            letterSpacing = 0.15.sp,
        )
    }
}

@Composable
private fun VocalStatus(separation: StemSeparationController, modifier: Modifier) {
    val state = separation.state.collectAsState()
    val enabled by remember(state) { derivedStateOf { state.value.enabled } }
    if (!enabled) return
    val phase by separation.streamPhase.collectAsState()
    if (phase == StemStreamPhase.ACTIVE) return
    val message by separation.statusMessage.collectAsState()
    val progress by separation.processingProgress.collectAsState()
    val detail = when {
        phase == StemStreamPhase.FAILED || phase == StemStreamPhase.UNSUPPORTED ->
            stemPreparationDescription(phase, message)
        progress.queuePosition > 0 -> stringResource(R.string.stem_progress_queue, progress.queuePosition)
        progress.fullFallback -> stringResource(R.string.stem_progress_preparing)
        progress.totalChunks > 0 && !progress.finished ->
            stringResource(R.string.stem_progress_chunks, progress.completedChunks, progress.totalChunks)
        else -> stemPreparationDescription(phase, message)
    }
    Box(modifier.heightIn(min = 48.dp), contentAlignment = Alignment.Center) {
        Text(
            detail, textAlign = TextAlign.Center, style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2,
        )
    }
}

@Composable
private fun VocalControl(
    separation: StemSeparationController,
    ink: Color,
    tint: Color,
    modifier: Modifier,
) {
    val context = LocalContext.current
    val state by separation.state.collectAsState()
    if (state.instrumental) return
    VocalLevelButton(
        enabled = state.enabled,
        vocals = state.vocals,
        onToggle = {
            if (!separation.setEnabled(!state.enabled)) {
                Toast.makeText(context, R.string.stem_vip_required, Toast.LENGTH_SHORT).show()
            }
        },
        onVolumeChange = separation::setVocals,
        ink = ink,
        tint = tint,
        modifier = modifier,
    )
}

@Composable
internal fun VocalLevelButton(
    enabled: Boolean,
    vocals: Float,
    onToggle: () -> Unit,
    onVolumeChange: (Float) -> Unit,
    ink: Color,
    tint: Color,
    modifier: Modifier = Modifier,
) {
    val haptics = LocalHapticFeedback.current
    val currentVocals by rememberUpdatedState(vocals)
    val toggle by rememberUpdatedState(onToggle)
    val changeVolume by rememberUpdatedState(onVolumeChange)
    var held by remember(enabled) { mutableStateOf(false) }
    var pressed by remember(enabled) { mutableStateOf(false) }
    val pressScale by animateFloatAsState(
        if (!pressed || held) 1f else if (enabled) 1.035f else 0.94f,
        spring(dampingRatio = 0.68f, stiffness = 1050f),
        label = "麦克风按压",
    )
    val expansion by animateFloatAsState(
        if (held) 1f else 0f, spring(dampingRatio = 0.85f, stiffness = 550f), label = "人声音量展开",
    )
    val target = if (enabled) VocalButtonFrame.On else VocalButtonFrame.Off
    var frame by remember { mutableStateOf(target) }
    val extension by remember { derivedStateOf { frame.extension } }
    LaunchedEffect(enabled, held) {
        // 拖动优先，快速反向点击从上一帧接续。重新进入播放页时直接显示当前状态。
        if (!held && frame != target) {
            val start = frame
            val duration = if (enabled) VOCAL_ON_MS else VOCAL_OFF_MS
            animate(0f, duration.toFloat(), animationSpec = tween(duration, easing = LinearEasing)) { time, _ ->
                frame = start.transition(enabled, time)
            }
        }
        frame = target
    }
    val microphone = painterResource(R.drawable.ic_vocal_separation)
    val lightBackground = ink.luminance() < 0.5f
    val fillAlpha = if (lightBackground) 0.94f else 0.62f
    val star = remember {
        Path().apply {
            moveTo(0f, -1f)
            cubicTo(0.18f, -0.22f, 0.22f, -0.18f, 1f, 0f)
            cubicTo(0.22f, 0.18f, 0.18f, 0.22f, 0f, 1f)
            cubicTo(-0.18f, 0.22f, -0.22f, 0.18f, -1f, 0f)
            cubicTo(-0.22f, -0.18f, -0.18f, -0.22f, 0f, -1f)
            close()
        }
    }
    val percent = stringResource(R.string.player_volume_percent, (vocals * 100).roundToInt())
    val label = stringResource(R.string.stem_separation)
    val hint = stringResource(R.string.stem_adjust)
    // 手势区域固定，放大只改变内部绘制尺寸，避免拖动时坐标随胶囊跳变。
    Box(
        modifier.size(48.dp, if (enabled) 86.dp else 48.dp)
            .semantics {
                contentDescription = label
                role = Role.Switch
                toggleableState = ToggleableState(enabled)
                onClick { toggle(); true }
                if (enabled) {
                    stateDescription = "$percent · $hint"
                    progressBarRangeInfo = ProgressBarRangeInfo(vocals, 0f..1f)
                    setProgress { value -> changeVolume(value); true }
                }
            }
            .pointerInput(enabled) {
                val range = 152.dp.toPx()
                awaitEachGesture {
                    val down = awaitFirstDown()
                    down.consume()
                    pressed = true
                    var distance = 0f
                    val initial = currentVocals
                    try {
                        while (true) {
                            val event = if (enabled && !held) {
                                val elapsed = currentEvent.changes.first().uptimeMillis - down.uptimeMillis
                                withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis - elapsed) {
                                    awaitPointerEvent()
                                }
                            } else awaitPointerEvent()
                            if (event == null) {
                                held = true
                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                continue
                            }
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (change.isConsumed) break
                            distance += change.positionChange().y
                            change.consume()
                            if (!change.pressed) {
                                if (!held && (change.position - down.position).getDistance() < viewConfiguration.touchSlop) toggle()
                                break
                            }
                            if (enabled && abs(distance) > viewConfiguration.touchSlop) held = true
                            if (held) changeVolume((initial - distance / range).coerceIn(0f, 1f))
                        }
                    } finally {
                        pressed = false
                        held = false
                    }
                }
            }
            .padding(6.dp)
            .wrapContentSize(Alignment.BottomEnd, unbounded = true),
    ) {
        GlassSurface(
            modifier = Modifier
                .graphicsLayer {
                    scaleX = pressScale
                    scaleY = pressScale
                    // 浅色封面下，满格白色液面也要能看清胶囊边缘。
                    shape = CircleShape
                    shadowElevation = if (lightBackground) 5.dp.toPx() * frame.light else 0f
                }
                .layout { measurable, _ ->
                    val width = (36.dp + 38.dp * expansion).roundToPx()
                    val height = (36.dp + 38.dp * extension + 78.dp * expansion).roundToPx()
                    val child = measurable.measure(Constraints.fixed(width, height))
                    layout(width, height) { child.place(0, 0) }
                },
            shape = CircleShape,
            surfaceTint = tint,
            liquidLensHeight = 6.dp,
            liquidLensAmount = 9.dp,
            material3Container = MaterialTheme.colorScheme.surfaceContainerHighest,
        ) {
            Spacer(
                Modifier.fillMaxSize().drawBehind {
                    val current = frame
                    val top = size.height * (1f - current.fill(vocals))
                    drawRect(
                        color = Color.White.copy(alpha = current.light * lerp(fillAlpha, 1f, expansion.coerceIn(0f, 1f))),
                        topLeft = Offset(0f, top),
                        size = Size(size.width, size.height - top),
                    )
                    val iconSize = (22.dp + 16.dp * expansion).toPx()
                    val iconTop = size.height - (size.width + iconSize) / 2f
                    // 液面经过麦克风时只反转浸入部分，星光与麦克风共用裁剪边界。
                    if (top > iconTop) {
                        clipRect(bottom = top) { drawVocalIcon(microphone, star, ink, iconSize, current.shimmer) }
                    }
                    if (top < iconTop + iconSize) {
                        val color = lerp(ink, Color(0xFF202024), current.darkIcon)
                        clipRect(top = top) { drawVocalIcon(microphone, star, color, iconSize, current.shimmer) }
                    }
                },
            )
        }
    }
}

private fun DrawScope.drawVocalIcon(
    microphone: Painter,
    star: Path,
    color: Color,
    side: Float,
    shimmer: Float,
) {
    translate((size.width - side) / 2f, size.height - (size.width + side) / 2f) {
        with(microphone) { draw(Size(side, side), colorFilter = ColorFilter.tint(color)) }
        val unit = side / 28f
        fun sparkle(x: Float, y: Float, radius: Float, offset: Float) {
            val fade = ((shimmer - offset) * 1.6f).coerceIn(0f, 1f)
            if (fade >= 1f) return
            translate(x * unit, y * unit) {
                scale(unit * radius * (1f + 0.42f * fade), pivot = Offset.Zero) {
                    drawPath(star, color, alpha = 1f - fade)
                }
            }
        }
        sparkle(5.4f, 7.5f, 4.2f, 0.14f)
        sparkle(21.8f, 19f, 5.2f, 0.34f)
        sparkle(13.5f, 24f, 3.2f, 0f)
    }
}
