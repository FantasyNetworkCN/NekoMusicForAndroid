package com.neko.music.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.os.Build
import android.os.SystemClock
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.LookaheadScope
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.neko.music.R
import com.neko.music.ui.screens.LrcLine
import com.neko.music.ui.theme.defaultLyricTextColor
import com.neko.music.ui.theme.isAppDarkTheme
import com.neko.music.ui.theme.lyricHighlightColorFromPrefs
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** 沉浸态焦点相对普通状态额外上移的视口比例。 */
private const val IMMERSIVE_ALIGN_LIFT = 0.06f

/**
 * AMLL 主题歌词：
 * - 对齐 Web 端 LyricPlayer 的焦点、时间线、景深与背景人声行为；
 * - 支持对唱左右对齐、逐词罗马音、注音、长音强调与不雅词遮罩；
 * - 间奏三点、点击跳转、悬停与触摸浏览均在手动交互后按 AMLL 规则恢复跟随。
 */
@Composable
fun AmllLyricsView(
    lyrics: List<LrcLine>,
    currentProgressSeconds: State<Float>,
    isLoading: Boolean,
    isPlaying: Boolean = false,
    playbackSpeed: Float = 1f,
    modifier: Modifier = Modifier,
    listState: LazyListState = rememberLazyListState(),
    active: Boolean = true,
    scrubPositionSeconds: Float? = null,
    immersive: Boolean = false,
    immersiveBottomExpansion: Dp = 0.dp,
    onLineClick: (Float) -> Unit = {},
) {
    val isDarkTheme = isAppDarkTheme()
    val isWideLayout = LocalConfiguration.current.screenWidthDp >= 600
    val context = LocalContext.current
    val appPrefs = remember(context) {
        context.getSharedPreferences("app_settings", Context.MODE_PRIVATE)
    }
    var lyricStyleRev by remember { mutableIntStateOf(0) }
    DisposableEffect(appPrefs) {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == null || key in LyricStylePreferences.keys) lyricStyleRev++
        }
        appPrefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { appPrefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    val lyricStyle = remember(isWideLayout, lyricStyleRev) {
        LyricStylePreferences.load(appPrefs, isWideLayout)
    }
    val highlightColor = remember(isDarkTheme, lyricStyleRev) {
        lyricHighlightColorFromPrefs(appPrefs, isDarkTheme)
    }
    val lyricTextColor = remember(isDarkTheme) { defaultLyricTextColor(isDarkTheme) }

    val document = remember(lyrics, lyricStyle.obsceneMaskMode) {
        processAmllLyrics(lyrics, lyricStyle.obsceneMaskMode)
    }
    val interludes = remember(document) {
        amllInterludes(document.groups)
    }
    val displayRows = remember(document, interludes) {
        amllDisplayRows(document.groups, interludes)
    }

    val playhead = remember(document) { mutableFloatStateOf(currentProgressSeconds.value) }
    var anchorPosition by remember(document) { mutableFloatStateOf(currentProgressSeconds.value) }
    var anchorRealtime by remember(document) { mutableStateOf(SystemClock.elapsedRealtime()) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var foreground by remember(lifecycle) {
        mutableStateOf(lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED))
    }
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, _ ->
            foreground = lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(currentProgressSeconds, playhead) {
        snapshotFlow { currentProgressSeconds.value }.collect { position ->
            anchorPosition = position
            anchorRealtime = SystemClock.elapsedRealtime()
            playhead.floatValue = position
        }
    }
    LaunchedEffect(isPlaying, playbackSpeed, active, foreground, playhead) {
        anchorPosition = currentProgressSeconds.value
        anchorRealtime = SystemClock.elapsedRealtime()
        playhead.floatValue = anchorPosition
        if (!isPlaying || !active || !foreground) return@LaunchedEffect
        while (true) {
            withFrameNanos {
                playhead.floatValue = anchorPosition +
                    (SystemClock.elapsedRealtime() - anchorRealtime) / 1000f *
                    playbackSpeed.coerceAtLeast(0f)
            }
        }
    }
    val position = remember(playhead, scrubPositionSeconds) {
        derivedStateOf { scrubPositionSeconds ?: playhead.floatValue }
    }
    val timeline by remember(document, interludes, position) {
        derivedStateOf {
            amllTimelineSnapshot(document.groups, interludes, position.value)
        }
    }
    val activeInterlude = timeline.activeInterlude
    val interludeConfig = remember(activeInterlude, scrubPositionSeconds) {
        activeInterlude?.let {
            buildAmllInterludeMotionConfig(
                interlude = it,
                currentSeconds = scrubPositionSeconds ?: it.startTime,
                forceReset = scrubPositionSeconds != null,
            )
        }
    }
    val canDisplayInterlude = interludeConfig?.valid == true
    val lastGroupIndex = document.groups.lastIndex
    val focusDisplayIndex = if (document.groups.isEmpty()) {
        -1
    } else if (canDisplayInterlude && activeInterlude != null) {
        amllDisplayIndexForInterlude(displayRows, activeInterlude).coerceAtLeast(0)
    } else {
        val focusGroupIndex = when {
            activeInterlude != null -> {
                (activeInterlude.anchorIndex + 1).coerceIn(0, lastGroupIndex)
            }
            timeline.isEndOfSong -> lastGroupIndex
            else -> timeline.scrollToIndex.coerceIn(0, lastGroupIndex)
        }
        amllDisplayIndexForGroup(displayRows, focusGroupIndex)
    }
    val passedBoundary = activeInterlude?.let {
        (it.anchorIndex + 1).coerceIn(0, document.groups.size)
    } ?: timeline.scrollToIndex

    var isUserBrowsing by remember(displayRows) { mutableStateOf(false) }
    var touchHeld by remember(displayRows) { mutableStateOf(false) }
    var awaitingScrollIdle by remember(displayRows) { mutableStateOf(false) }
    var interactionEndRealtime by remember(displayRows) { mutableLongStateOf(0L) }
    var followRevision by remember(displayRows) { mutableIntStateOf(0) }
    var hoveredDisplayIndex by remember(displayRows) { mutableIntStateOf(-1) }
    var selectedLineIndices by remember(displayRows) { mutableStateOf(emptySet<Int>()) }
    val density = LocalDensity.current
    // 首次定位与淡入只跟随歌词内容，切换注音或翻译时保留当前滚动和浏览状态。
    val motion = remember(displayRows) {
        AppleLyricScrollState(displayRows)
    }
    // 上方多行会同时改变高度，需要在重测前同步固定当前行，等协程启动才取位置会晚一帧。
    DisposableEffect(motion, lyricStyle.showRomanization, lyricStyle.showTranslation) {
        if (motion.positioned && !isUserBrowsing && selectedLineIndices.isEmpty()) {
            val anchor = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == focusDisplayIndex + 1 }
            if (anchor != null) listState.requestScrollToItem(anchor.index, -anchor.offset)
        }
        onDispose { }
    }
    val browsingConnection = remember(motion) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (source == NestedScrollSource.UserInput && abs(available.y) > 0.01f) {
                    isUserBrowsing = true
                    awaitingScrollIdle = true
                    interactionEndRealtime = SystemClock.elapsedRealtime()
                    motion.clear(focusDisplayIndex)
                }
                return Offset.Zero
            }
        }
    }
    LaunchedEffect(listState) {
        snapshotFlow { listState.isScrollInProgress }.collect { scrolling ->
            if (!scrolling && awaitingScrollIdle) {
                awaitingScrollIdle = false
                interactionEndRealtime = SystemClock.elapsedRealtime()
            }
        }
    }
    LaunchedEffect(
        focusDisplayIndex,
        isPlaying,
        isUserBrowsing,
        selectedLineIndices,
        listState.isScrollInProgress,
    ) {
        if (!isUserBrowsing || selectedLineIndices.isNotEmpty()) return@LaunchedEffect
        if (!isPlaying || touchHeld || listState.isScrollInProgress) return@LaunchedEffect
        if (SystemClock.elapsedRealtime() - interactionEndRealtime < 500L) {
            return@LaunchedEffect
        }
        val targetVisible = listState.layoutInfo.visibleItemsInfo.any {
            it.index == focusDisplayIndex + 1
        }
        if (targetVisible) {
            isUserBrowsing = false
            followRevision++
        }
    }
    LaunchedEffect(scrubPositionSeconds) {
        if (scrubPositionSeconds != null && !touchHeld) {
            isUserBrowsing = false
            awaitingScrollIdle = false
            interactionEndRealtime = 0L
            followRevision++
        }
    }
    LaunchedEffect(isUserBrowsing, selectedLineIndices) {
        if (isUserBrowsing || selectedLineIndices.isNotEmpty()) {
            motion.clear(focusDisplayIndex)
        }
    }
    BackHandler(enabled = selectedLineIndices.isNotEmpty()) { selectedLineIndices = emptySet() }

    Box(modifier.fillMaxSize()) {
        when {
            isLoading -> Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 28.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp, Alignment.CenterVertically),
            ) {
                repeat(6) { index ->
                    SkeletonBlock(
                        modifier = Modifier
                            .fillMaxWidth(if (index % 2 == 0) 0.38f else 0.82f)
                            .height(if (index % 2 == 0) 10.dp else 19.dp),
                        color = lyricTextColor,
                        corner = 9.dp,
                    )
                }
            }
            document.groups.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    stringResource(R.string.no_lyrics),
                    fontSize = 16.sp,
                    color = lyricTextColor.copy(alpha = 0.45f),
                )
            }
            else -> BoxWithConstraints(Modifier.fillMaxSize()) {
                val rowHeights = remember(displayRows, lyricStyle, density, maxWidth) {
                    mutableMapOf<Int, Int>()
                }
                val rawViewportHeightPx = with(density) { maxHeight.toPx() }
                val bottomExpansionPx = with(density) {
                    immersiveBottomExpansion.coerceAtLeast(0.dp).toPx()
                }
                // 底部控件隐藏后视口会向下扩张；剔除扩张高度并额外上移，避免当前行下沉。
                val focusViewportHeightPx = (rawViewportHeightPx - bottomExpansionPx)
                    .coerceAtLeast(rawViewportHeightPx * 0.45f)
                val focusAlignPosition = if (immersive) {
                    (lyricStyle.alignPosition - IMMERSIVE_ALIGN_LIFT).coerceAtLeast(0.10f)
                } else {
                    lyricStyle.alignPosition
                }
                val focusViewportKey = (focusViewportHeightPx / 4f).roundToInt()
                val lineSpacingPx = with(density) { lyricStyle.lineSpacingDp.dp.toPx() }
                val baseFontPx = with(density) {
                    lyricStyle.resolvedFontSizeSp(isWideLayout).sp.toPx()
                }
                val primaryHeightPx = baseFontPx * 1.2f
                val annotationHeightPx = baseFontPx * 0.5f * 1.5f + baseFontPx * 0.25f
                val stridePx = primaryHeightPx + annotationHeightPx * 2f + lineSpacingPx
                val interludeHeightPx = (
                    max(baseFontPx * 0.5f, min(baseFontPx * 3f, rawViewportHeightPx * 0.01f)) +
                        baseFontPx * 0.8f
                    )

                fun estimatedLineHeight(line: LrcLine, background: Boolean): Float {
                    if (line.text.isBlank()) return baseFontPx * 2f
                    val scale = if (background) 0.7f else 1f
                    val fontPx = baseFontPx * scale
                    val hasRuby = lyricStyle.showRomanization &&
                        line.syllables.any { it.ruby.isNotEmpty() }
                    val hasWordRoman = lyricStyle.showRomanization &&
                        line.syllables.any { it.romanization.isNotBlank() }
                    val mainHeight = fontPx * 1.2f +
                        (if (hasRuby) fontPx * 0.5f * 1.15f else 0f) +
                        (if (hasWordRoman) fontPx * 0.5f * 1.2f else 0f)
                    val subHeight = fontPx * 0.75f
                    return mainHeight +
                        (if (lyricStyle.showTranslation && line.translation.isNotBlank()) subHeight else 0f) +
                        (if (lyricStyle.showRomanization && line.romanization.isNotBlank()) subHeight else 0f)
                }

                fun estimatedHeight(index: Int): Float {
                    val row = displayRows.getOrNull(index) ?: return 0f
                    if (row.isInterlude) {
                        return if (canDisplayInterlude &&
                            row.interlude == activeInterlude
                        ) {
                            interludeHeightPx
                        } else {
                            0f
                        }
                    }
                    val group = row.group ?: return 0f
                    if (!group.hasBackgrounds) {
                        rowHeights[index]?.let { return it.toFloat() }
                    }
                    val showBackgrounds = row.groupIndex in timeline.highlightedGroups ||
                        row.groupIndex in selectedLineIndices || !isPlaying
                    val visibleLines = group.linesInVisualOrder(
                        lyricStyle.backgroundAlwaysBelow
                    ).filter { !it.background || showBackgrounds }
                    return (visibleLines.sumOf { line ->
                        estimatedLineHeight(line, line.background).toDouble()
                    } + lineSpacingPx.toDouble()).toFloat()
                }

                val reveal = remember(motion) { Animatable(0f) }
                val ready = motion.positioned || isUserBrowsing || selectedLineIndices.isNotEmpty()
                LaunchedEffect(ready, motion) {
                    if (ready) {
                        reveal.animateTo(1f, spring(dampingRatio = 1f, stiffness = 320f))
                    }
                }
                LaunchedEffect(
                    focusDisplayIndex,
                    isUserBrowsing,
                    selectedLineIndices,
                    focusViewportKey,
                    followRevision,
                    motion,
                    lyricStyle,
                    density,
                    maxWidth,
                    scrubPositionSeconds,
                    isPlaying,
                    focusAlignPosition,
                ) {
                    if (isUserBrowsing || selectedLineIndices.isNotEmpty()) return@LaunchedEffect
                    withFrameNanos { }
                    motion.follow(
                        listState = listState,
                        nextIndex = focusDisplayIndex,
                        viewportHeightPx = focusViewportHeightPx,
                        estimatedHeight = ::estimatedHeight,
                        smooth = lyricStyle.smoothScrollEnabled,
                        alignPosition = focusAlignPosition,
                        forcePosition = scrubPositionSeconds != null,
                    )
                }
                val flat by animateFloatAsState(
                    if (scrubPositionSeconds != null) 1f else 0f,
                    tween(180), label = "amll_scrub_flat",
                )
                val suppressBlur = touchHeld ||
                    awaitingScrollIdle ||
                    hoveredDisplayIndex >= 0
                val isManualLyricScrolling = listState.isScrollInProgress && !motion.isAutoScrolling

                LookaheadScope {
                    Layout(
                    modifier = Modifier
                        .fillMaxSize()
                        .clipToBounds()
                        .graphicsLayer { alpha = reveal.value }
                        .softEdgeFade(topFade = 52.dp, bottomFade = 84.dp),
                    content = {
                        LazyColumn(
                            state = listState,
                            modifier = Modifier
                                .fillMaxSize()
                                .nestedScroll(browsingConnection)
                                .pointerInput(motion) {
                                    awaitEachGesture {
                                        awaitFirstDown(false, PointerEventPass.Initial)
                                        touchHeld = true
                                        try {
                                            do {
                                                val event = awaitPointerEvent(PointerEventPass.Initial)
                                            } while (event.changes.any { it.pressed })
                                        } finally {
                                            touchHeld = false
                                        }
                                    }
                                },
                            verticalArrangement = Arrangement.spacedBy(0.dp),
                        ) {
                            item(key = "amll-lyrics-top") {
                                Spacer(Modifier.height(maxHeight * lyricStyle.alignPosition))
                            }
                            itemsIndexed(
                                displayRows,
                                key = { _, row ->
                                    if (row.isInterlude) {
                                        "interlude:${row.startTime}:${row.endTime}:${row.groupIndex}"
                                    } else {
                                        "group:${row.groupIndex}:${row.startTime}"
                                    }
                                },
                            ) { index, row ->
                                if (row.isInterlude) {
                                    val active = canDisplayInterlude &&
                                        row.interlude == activeInterlude
                                    if (active) {
                                        val nextGroup = document.groups.getOrNull(
                                            row.groupIndex + 1
                                        )
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 32.dp),
                                        ) {
                                            AmllInterludeDots(
                                                config = interludeConfig,
                                                playhead = position,
                                                alignRight = nextGroup?.main?.duet == true,
                                                color = highlightColor,
                                                baseFontPx = baseFontPx,
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .height(
                                                        with(density) {
                                                            interludeHeightPx.toDp()
                                                        }
                                                    ),
                                            )
                                        }
                                    } else {
                                        Spacer(Modifier.height(0.dp))
                                    }
                                    return@itemsIndexed
                                }

                                val group = row.group ?: return@itemsIndexed
                                val groupIndex = row.groupIndex
                                val selected = groupIndex in selectedLineIndices
                                val isCurrentLine = groupIndex in timeline.highlightedGroups
                                val focus by animateFloatAsState(
                                    if (selected || isCurrentLine) 1f else 0f,
                                    tween(
                                        if (selected || isCurrentLine) 300 else 450,
                                        easing = AppleLyricsSmoothStepEasing,
                                    ),
                                    label = "amll_group_focus",
                                )
                                val scale by animateFloatAsState(
                                    if (lyricStyle.scaleCurrentLine &&
                                        isPlaying &&
                                        !selected &&
                                        !isCurrentLine
                                    ) {
                                        AppleLyricMotion.InactiveLineScale
                                    } else {
                                        1f
                                    },
                                    spring(dampingRatio = 0.88f, stiffness = 180f),
                                    label = "amll_group_scale",
                                )
                                val hoverInteraction = remember { MutableInteractionSource() }
                                val hovered by hoverInteraction.collectIsHoveredAsState()
                                LaunchedEffect(hovered, index) {
                                    if (hovered) {
                                        hoveredDisplayIndex = index
                                    } else if (hoveredDisplayIndex == index) {
                                        hoveredDisplayIndex = -1
                                    }
                                }
                                val hoverProgress by animateFloatAsState(
                                    if (hovered) 1f else 0f,
                                    tween(160),
                                    label = "amll_group_hover",
                                )
                                val blurTarget = if (
                                    selected || isCurrentLine || suppressBlur
                                ) {
                                    0f
                                } else {
                                    amllBlurRadius(
                                        index = groupIndex,
                                        scrollToIndex = timeline.scrollToIndex,
                                        latestHighlightedIndex = timeline.latestHighlightedIndex,
                                        enabled = lyricStyle.distanceBlurEnabled,
                                        strength = 1f,
                                        narrowViewport = !isWideLayout,
                                    )
                                }
                                val blur by animateFloatAsState(
                                    blurTarget,
                                    tween(220, easing = FastOutSlowInEasing),
                                    label = "amll_group_blur",
                                )
                                val quantizedBlur = (
                                    (blur * (1f - flat)) * 2f
                                    ).roundToInt().coerceIn(0, 10) / 2f
                                val lineBlurEffect = remember(quantizedBlur) {
                                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                                        quantizedBlur > 0.05f
                                    ) {
                                        val radiusPx = quantizedBlur * density.density
                                        BlurEffect(radiusPx, radiusPx, TileMode.Clamp)
                                    } else {
                                        null
                                    }
                                }
                                val hiddenPassed = lyricStyle.hidePassedLines &&
                                    isPlaying &&
                                    groupIndex < passedBoundary &&
                                    !isCurrentLine &&
                                    !selected
                                val rowAlpha = if (selected) {
                                    1f
                                } else if (hiddenPassed) {
                                    0.0001f
                                } else {
                                    val base = if (isCurrentLine) {
                                        lyricStyle.activeAlpha
                                    } else {
                                        lyricStyle.inactiveAlpha
                                    }
                                    base +
                                        ((if (isCurrentLine) 1f else 0.62f) - base) * flat
                                }.coerceIn(0f, 1f)
                                val groupEnd = group.endTime
                                val linesInOrder = group.linesInVisualOrder(
                                    lyricStyle.backgroundAlwaysBelow
                                )
                                val bgFirst = linesInOrder.firstOrNull()?.background == true
                                val showBackgrounds = isCurrentLine || selected || !isPlaying
                                val activeStart = timeline.highlightedGroups.minOrNull()
                                    ?: timeline.scrollToIndex
                                val activeEnd = timeline.highlightedGroups.maxOrNull()
                                    ?: timeline.scrollToIndex
                                val distanceWeight = maxOf(
                                    0,
                                    activeStart - groupIndex,
                                    groupIndex - activeEnd,
                                )
                                val placementSpring = remember(
                                    distanceWeight,
                                    lyricStyle.springStrength,
                                    lyricStyle.springDamping,
                                ) {
                                    amllPlacementSpring(
                                        distanceWeight = distanceWeight,
                                        strengthScale = lyricStyle.springStrength,
                                        dampingScale = lyricStyle.springDamping,
                                    )
                                }

                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .springPlacement(
                                            lookaheadScope = this@LookaheadScope,
                                            itemKey = "group:${groupIndex}:${row.startTime}",
                                            isManualScrolling = isManualLyricScrolling,
                                            stiffness = placementSpring.stiffness,
                                            dampingRatio = placementSpring.dampingRatio,
                                        )
                                        .onSizeChanged { rowHeights[index] = it.height }
                                        .hoverable(hoverInteraction)
                                        .graphicsLayer {
                                            scaleX = scale + (1f - scale) * flat
                                            scaleY = scaleX
                                            alpha = rowAlpha +
                                                ((if (isCurrentLine) 1f else 0.62f) - rowAlpha) * flat
                                            compositingStrategy = if (lineBlurEffect != null) {
                                                CompositingStrategy.Offscreen
                                            } else {
                                                CompositingStrategy.Auto
                                            }
                                            renderEffect = lineBlurEffect
                                            transformOrigin = TransformOrigin(
                                                when {
                                                    group.hasDuet -> 1f
                                                    lyricStyle.centerText && !document.hasDuet -> 0.5f
                                                    else -> 0f
                                                },
                                                0f,
                                            )
                                        }
                                        .drawBehind {
                                            if (selected) {
                                                drawRoundRect(
                                                    highlightColor.copy(alpha = 0.12f),
                                                    cornerRadius = CornerRadius(14.dp.toPx()),
                                                )
                                            } else if (hoverProgress > 0.001f) {
                                                drawRoundRect(
                                                    highlightColor.copy(
                                                        alpha = 0.07f * hoverProgress,
                                                    ),
                                                    cornerRadius = CornerRadius(8.dp.toPx()),
                                                )
                                            }
                                        }
                                        .combinedClickable(
                                            interactionSource = remember { MutableInteractionSource() },
                                            indication = null,
                                            onClick = {
                                                if (selectedLineIndices.isNotEmpty()) {
                                                    selectedLineIndices = if (selected) {
                                                        selectedLineIndices - groupIndex
                                                    } else {
                                                        selectedLineIndices + groupIndex
                                                    }
                                                } else {
                                                    isUserBrowsing = false
                                                    awaitingScrollIdle = false
                                                    interactionEndRealtime = 0L
                                                    followRevision++
                                                    onLineClick(group.main.time)
                                                }
                                            },
                                            onLongClick = {
                                                selectedLineIndices = if (selected) {
                                                    selectedLineIndices - groupIndex
                                                } else {
                                                    selectedLineIndices + groupIndex
                                                }
                                            },
                                        )
                                        .padding(horizontal = 32.dp),
                                    horizontalAlignment = if (lyricStyle.centerText) {
                                        Alignment.CenterHorizontally
                                    } else {
                                        Alignment.Start
                                    },
                                ) {
                                    linesInOrder.forEachIndexed { lineIndex, line ->
                                        val isBackground = line.background
                                        val isLast = lineIndex == linesInOrder.lastIndex
                                        if (isBackground) {
                                            val hideDirection = if (bgFirst) 1 else -1
                                            AnimatedVisibility(
                                                visible = showBackgrounds,
                                                enter = fadeIn(tween(450)) +
                                                    scaleIn(
                                                        tween(600),
                                                        initialScale = 0.90f,
                                                        transformOrigin = TransformOrigin(
                                                            if (group.hasDuet) 1f else 0f,
                                                            if (bgFirst) 1f else 0f,
                                                        ),
                                                    ) +
                                                    expandVertically(tween(600)) +
                                                    slideInVertically(tween(600)) {
                                                        hideDirection * it
                                                    },
                                                exit = fadeOut(tween(450)) +
                                                    scaleOut(
                                                        tween(600),
                                                        targetScale = 0.90f,
                                                        transformOrigin = TransformOrigin(
                                                            if (group.hasDuet) 1f else 0f,
                                                            if (bgFirst) 1f else 0f,
                                                        ),
                                                    ) +
                                                    shrinkVertically(tween(600)) +
                                                    slideOutVertically(tween(600)) {
                                                        hideDirection * it
                                                    },
                                            ) {
                                                Box(
                                                    modifier = Modifier.graphicsLayer {
                                                        alpha = AppleLyricMotion.BackgroundOpacity
                                                    }
                                                ) {
                                                    AmllLyricLineBlock(
                                                        line = line,
                                                        isBackground = true,
                                                        isLast = isLast,
                                                        groupMainDuet = group.main.duet,
                                                        reserveDuetMargin = document.hasDuet,
                                                        groupEnd = groupEnd,
                                                        position = position,
                                                        style = lyricStyle,
                                                        textColor = lyricTextColor,
                                                        highlightColor = highlightColor,
                                                        isCurrentLine = isCurrentLine,
                                                        focus = focus,
                                                        quantizedBlur = quantizedBlur,
                                                        unplayedAlpha = 1f,
                                                    )
                                                }
                                            }
                                        } else {
                                            AmllLyricLineBlock(
                                                line = line,
                                                isBackground = false,
                                                isLast = isLast,
                                                groupMainDuet = group.main.duet,
                                                reserveDuetMargin = document.hasDuet,
                                                groupEnd = groupEnd,
                                                position = position,
                                                style = lyricStyle,
                                                textColor = lyricTextColor,
                                                highlightColor = highlightColor,
                                                isCurrentLine = isCurrentLine,
                                                focus = focus,
                                                quantizedBlur = quantizedBlur,
                                                unplayedAlpha = 1f,
                                            )
                                        }
                                    }
                                }
                                Spacer(Modifier.height(lyricStyle.lineSpacingDp.dp))
                            }
                            item(key = "amll-lyrics-bottom") {
                                Spacer(
                                    Modifier.height(
                                        maxHeight * (1f - lyricStyle.alignPosition) +
                                            with(density) { (stridePx * 4f).toDp() }
                                    )
                                )
                            }
                        }
                    },
                    ) { measurables, constraints ->
                        val expanded = (
                            constraints.maxHeight.toLong() + (stridePx * 4f).roundToInt()
                            ).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
                        val list = measurables.single().measure(
                            constraints.copy(minHeight = expanded, maxHeight = expanded)
                        )
                        layout(constraints.maxWidth, constraints.maxHeight) {
                            list.placeRelative(0, 0)
                        }
                    }
                }
            }
        }
        if (selectedLineIndices.isNotEmpty()) {
            val selectedText = selectedLineIndices.sorted()
                .mapNotNull(document.groups::getOrNull)
                .flatMap { group ->
                    buildList {
                        group.linesInVisualOrder(lyricStyle.backgroundAlwaysBelow).forEach { line ->
                            if (line.text.isNotBlank()) add(line.text)
                            if (lyricStyle.showTranslation && line.translation.isNotBlank()) {
                                add(line.translation)
                            }
                            if (lyricStyle.showRomanization && line.romanization.isNotBlank()) {
                                add(line.romanization)
                            }
                        }
                    }
                }.joinToString("\n")
            LyricSelectionToolbar(
                selectedCount = selectedLineIndices.size,
                isDarkTheme = isDarkTheme,
                accentColor = highlightColor,
                onCopy = {
                    if (selectedText.isNotBlank()) {
                        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE)
                            as ClipboardManager
                        clipboard.setPrimaryClip(
                            ClipData.newPlainText(
                                context.getString(R.string.player_tab_lyrics),
                                selectedText,
                            )
                        )
                        Toast.makeText(context, R.string.lyric_selection_copied, Toast.LENGTH_SHORT)
                            .show()
                    }
                    selectedLineIndices = emptySet()
                },
                onShare = {
                    if (selectedText.isNotBlank()) {
                        context.startActivity(
                            Intent.createChooser(
                                Intent(Intent.ACTION_SEND).apply {
                                    type = "text/plain"
                                    putExtra(Intent.EXTRA_TEXT, selectedText)
                                },
                                context.getString(R.string.lyric_selection_share),
                            )
                        )
                    }
                    selectedLineIndices = emptySet()
                },
                onCancel = { selectedLineIndices = emptySet() },
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(horizontal = 20.dp, vertical = 18.dp),
            )
        }
    }
}

@Composable
private fun AmllLyricLineBlock(
    line: LrcLine,
    isBackground: Boolean,
    isLast: Boolean,
    groupMainDuet: Boolean,
    reserveDuetMargin: Boolean,
    groupEnd: Float,
    position: State<Float>,
    style: LyricStyleSettings,
    textColor: Color,
    highlightColor: Color,
    isCurrentLine: Boolean,
    focus: Float,
    quantizedBlur: Float,
    unplayedAlpha: Float,
) {
    val lineActive = if (isBackground) {
        isCurrentLine || focus > 0.001f
    } else {
        isCurrentLine
    }
    val lineTimed = style.karaokeEnabled && (lineActive || focus > 0.001f)
    val isRtlLine = remember(line.text) { isAmllRtlText(line.text) }
    val isDuet = if (isBackground) groupMainDuet else line.duet
    val center = style.centerText && !reserveDuetMargin
    val alignToEnd = isDuet || (isRtlLine && !center && !reserveDuetMargin)
    val lyricFonts = rememberLyricFontSet()
    val rowFontSize = style.fontSizeSp * if (isBackground) 0.7f else 1f
    val annotationSize = rowFontSize * 0.5f
    val textBlurDp = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        0f
    } else {
        quantizedBlur
    }
    val annotationAlign = when {
        alignToEnd -> TextAlign.End
        center -> TextAlign.Center
        else -> TextAlign.Start
    }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val duetInset = if (reserveDuetMargin) maxWidth * 0.15f else 0.dp
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    start = if (isDuet) duetInset else 0.dp,
                    end = if (reserveDuetMargin && !isDuet) duetInset else 0.dp,
                )
        ) {
            AppleKaraokeText(
                line = line,
                playheadSeconds = { position.value },
                lineEndTime = groupEnd,
                timed = lineTimed,
                baseColor = textColor,
                highlightColor = highlightColor,
                fontSize = rowFontSize.sp,
                lineHeight = (rowFontSize * 1.2f).sp,
                glowEnabled = style.glowEnabled,
                centerText = center,
                rtlAlign = alignToEnd,
                timingStrength = if (isCurrentLine) 1f else focus,
                unplayedAlpha = unplayedAlpha,
                softBlurDp = textBlurDp,
                wordFadeWidth = style.wordFadeWidth,
                showWordAnnotations = style.showRomanization,
                isBackground = isBackground,
            )
            if (style.showTranslation && line.translation.isNotBlank()) {
                Text(
                    line.translation,
                    fontSize = annotationSize.sp,
                    lineHeight = (annotationSize * 1.5f).sp,
                    fontFamily = lyricFonts.regularFamily,
                    fontWeight = FontWeight.Normal,
                    color = textColor.copy(alpha = AppleLyricMotion.SubLineOpacity),
                    textAlign = annotationAlign,
                    modifier = Modifier
                        .fillMaxWidth()
                        .blur(textBlurDp.dp)
                        .padding(top = (rowFontSize * 0.25f).dp),
                )
            }
            if (style.showRomanization && line.romanization.isNotBlank()) {
                Text(
                    line.romanization,
                    fontSize = annotationSize.sp,
                    lineHeight = (annotationSize * 1.5f).sp,
                    fontFamily = lyricFonts.regularFamily,
                    fontWeight = FontWeight.Normal,
                    color = textColor.copy(alpha = AppleLyricMotion.SubLineOpacity),
                    textAlign = annotationAlign,
                    modifier = Modifier
                        .fillMaxWidth()
                        .blur(textBlurDp.dp)
                        .padding(top = (rowFontSize * 0.25f).dp),
                )
            }
            if (!isLast) {
                Spacer(Modifier.height((style.fontSizeSp * 0.3f).dp))
            }
        }
    }
}

@Composable
private fun LyricSelectionToolbar(
    selectedCount: Int,
    isDarkTheme: Boolean,
    accentColor: Color,
    onCopy: () -> Unit,
    onShare: () -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(24.dp)
    val surfaceColor = if (isDarkTheme) Color(0xF21C1C20) else Color(0xF7FFFFFF)
    val borderColor = if (isDarkTheme) {
        Color.White.copy(alpha = 0.12f)
    } else {
        Color.Black.copy(alpha = 0.08f)
    }
    val primaryColor = if (isDarkTheme) Color.White else Color(0xFF17171A)
    val secondaryColor = if (isDarkTheme) {
        Color.White.copy(alpha = 0.62f)
    } else {
        Color(0xFF6E6E73)
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .shadow(12.dp, shape, clip = false)
            .clip(shape)
            .background(surfaceColor)
            .border(0.5.dp, borderColor, shape)
            .padding(horizontal = 14.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = stringResource(R.string.lyric_selection_count, selectedCount),
            color = primaryColor,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            modifier = Modifier.weight(1f),
        )
        LyricSelectionAction(
            label = stringResource(R.string.lyric_selection_copy),
            color = accentColor,
            onClick = onCopy,
        )
        LyricSelectionAction(
            label = stringResource(R.string.lyric_selection_share),
            color = accentColor,
            onClick = onShare,
        )
        LyricSelectionAction(
            label = stringResource(R.string.cancel),
            color = secondaryColor,
            onClick = onCancel,
        )
    }
}

@Composable
private fun LyricSelectionAction(
    label: String,
    color: Color,
    onClick: () -> Unit,
) {
    Text(
        text = label,
        color = color,
        fontSize = 13.sp,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier
            .clip(CircleShape)
            .clickable(onClick = onClick)
            .heightIn(min = 48.dp)
            .padding(horizontal = 10.dp, vertical = 14.dp),
    )
}

@Composable
private fun AmllInterludeDots(
    config: AmllInterludeMotionConfig,
    playhead: State<Float>,
    alignRight: Boolean,
    color: Color,
    baseFontPx: Float,
    modifier: Modifier = Modifier,
) {
    androidx.compose.foundation.Canvas(modifier) {
        val visual = amllInterludeVisual(config, playhead.value)
        if (!visual.active || visual.opacity <= 0.001f) return@Canvas
        val dotDiameter = baseFontPx * 0.3f
        val gap = baseFontPx * 0.18f
        val horizontalPadding = baseFontPx * 0.4f
        val dotsWidth = dotDiameter * 3f + gap * 2f
        val left = if (alignRight) {
            size.width - horizontalPadding - dotsWidth
        } else {
            horizontalPadding
        }.coerceAtLeast(0f)
        val center = Offset(
            x = left + dotsWidth * 0.5f,
            y = size.height * 0.5f,
        )
        scale(visual.scale, visual.scale, center) {
            repeat(3) { index ->
                drawCircle(
                    color = color.copy(
                        alpha = color.alpha * visual.opacity *
                            visual.dotOpacities.getOrElse(index) { 0f },
                    ),
                    radius = dotDiameter * 0.5f,
                    center = Offset(
                        x = left + dotDiameter * 0.5f +
                            index * (dotDiameter + gap),
                        y = size.height * 0.5f,
                    ),
                )
            }
        }
    }
}
