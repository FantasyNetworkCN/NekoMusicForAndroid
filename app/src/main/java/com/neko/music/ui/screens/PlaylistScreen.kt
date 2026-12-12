package com.neko.music.ui.screens

import android.Manifest
import android.content.res.Configuration
import android.widget.Toast
import com.neko.music.ui.icons.NekoIcon
import com.neko.music.ui.icons.NekoSymbol
import com.neko.music.ui.icons.NekoSymbolIcon

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.FilterChip
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.ripple
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.compose.ui.window.Dialog
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import coil3.compose.AsyncImage
import com.neko.music.R
import com.neko.music.data.api.MusicApi
import com.neko.music.data.api.PlaylistApi
import com.neko.music.data.api.PlaylistInfo
import com.neko.music.data.api.FavoriteApi
import com.neko.music.data.manager.TokenManager
import com.neko.music.data.manager.PlaylistManager
import com.neko.music.data.manager.TogetherRoomViewState
import com.neko.music.data.lan.LanDevice
import com.neko.music.data.lan.LanDeviceManager
import com.neko.music.data.lan.LanMusic
import com.neko.music.data.model.Music
import com.neko.music.service.MusicPlayerManager
import com.neko.music.ui.components.GlassSurface
import com.neko.music.ui.components.LiquidGlassDefaults
import com.neko.music.ui.theme.SakuraPink
import com.neko.music.ui.theme.RoseRed
import com.neko.music.ui.theme.isAppDarkTheme
import com.neko.music.util.UrlConfig
import com.neko.music.util.DownloadHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Collections
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch
import kotlin.math.min
import kotlin.math.roundToInt

@Composable
fun PlaylistScreen(
    isVisible: Boolean,
    currentMusicId: Int?,
    onBackClick: () -> Unit,
    onMusicClick: (Music) -> Unit,
    togetherState: TogetherRoomViewState? = null,
    onTogetherSelect: (String) -> Unit = {},
    onTogetherRemove: (String) -> Unit = {},
) {
    val context = LocalContext.current
    val playlistManager = PlaylistManager.getInstance(context)
    val playlist by playlistManager.playlist.collectAsState(initial = emptyList())
    val lanManager = remember { LanDeviceManager.getInstance(context) }
    val lanDevices by lanManager.devices.collectAsState()
    val selectedDeviceId by lanManager.selectedDeviceId.collectAsState()
    val remoteQueue by lanManager.remoteQueue.collectAsState()
    var hasLocalNetworkPermission by remember { mutableStateOf(LanDeviceManager.hasLocalNetworkPermission(context)) }
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        hasLocalNetworkPermission = granted
        if (granted) {
            lanManager.start()
        } else {
            lanManager.stop()
            Toast.makeText(context, R.string.lan_permission_denied, Toast.LENGTH_LONG).show()
        }
    }
    LaunchedEffect(isVisible) {
        if (isVisible) {
            hasLocalNetworkPermission = LanDeviceManager.hasLocalNetworkPermission(context)
            if (hasLocalNetworkPermission) lanManager.start()
        }
    }
    val scope = rememberCoroutineScope()
    val isDark = isAppDarkTheme()
    val configuration = LocalConfiguration.current
    val useSidePanel = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE &&
        configuration.screenWidthDp >= 840

    if (useSidePanel) {
        WidePlaylistPanel(
            isVisible = isVisible,
            playlist = playlist,
            currentMusicId = currentMusicId,
            togetherState = togetherState,
            onTogetherSelect = onTogetherSelect,
            onTogetherRemove = onTogetherRemove,
            lanDevices = lanDevices,
            selectedDeviceId = selectedDeviceId,
            remoteQueue = remoteQueue,
            hasLocalNetworkPermission = hasLocalNetworkPermission,
            onRequestLocalNetworkPermission = {
                permissionLauncher.launch(Manifest.permission.ACCESS_LOCAL_NETWORK)
            },
            onSelectDevice = { lanManager.selectDevice(it) },
            onBackClick = onBackClick,
            onMusicClick = onMusicClick,
            playlistManager = playlistManager,
            scope = scope,
        )
        return
    }

    AnimatedVisibility(
        visible = isVisible,
        enter = slideInVertically(initialOffsetY = { it }),
        exit = slideOutVertically(targetOffsetY = { it })
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.5f))
                .clickable(onClick = onBackClick)
        ) {
            BackHandler(enabled = isVisible) {
                onBackClick()
            }

            val density = LocalDensity.current
            val fullHeightPx = constraints.maxHeight.toFloat().coerceAtLeast(1f)
            val baseHeightPx = min(
                with(density) { 600.dp.toPx() },
                fullHeightPx * 0.72f,
            ).coerceAtLeast(1f)
            val panelHeight = remember(fullHeightPx) { Animatable(baseHeightPx) }
            val dragScope = rememberCoroutineScope()
            var dragging by remember { mutableStateOf(false) }
            val statusBarTopPx = WindowInsets.statusBars.getTop(density).toFloat()
            val fullscreenProgress = if (fullHeightPx > baseHeightPx) {
                ((panelHeight.value - baseHeightPx) / (fullHeightPx - baseHeightPx))
                    .coerceIn(0f, 1f)
            } else {
                0f
            }
            val dynamicTopInset = with(density) {
                (statusBarTopPx * fullscreenProgress).toDp()
            }

            fun settleHeight(velocityY: Float) {
                val current = panelHeight.value
                val shouldClose = current <= baseHeightPx * 0.56f || velocityY >= 1_250f
                val target = when {
                    shouldClose -> 0f
                    velocityY <= -900f || current >= (baseHeightPx + fullHeightPx) / 2f ->
                        fullHeightPx
                    else -> baseHeightPx
                }
                dragScope.launch {
                    panelHeight.animateTo(
                        targetValue = target,
                        animationSpec = spring(
                            dampingRatio = 0.9f,
                            stiffness = Spring.StiffnessMediumLow,
                            visibilityThreshold = 0.5f,
                        ),
                    )
                    if (target == 0f && isVisible) onBackClick()
                }
            }

            val dragModifier = Modifier.pointerInput(baseHeightPx, fullHeightPx) {
                val velocityTracker = VelocityTracker()
                detectVerticalDragGestures(
                    onDragStart = {
                        velocityTracker.resetTracking()
                        dragging = true
                    },
                    onVerticalDrag = { change, dragAmount ->
                        velocityTracker.addPosition(change.uptimeMillis, change.position)
                        change.consume()
                        dragScope.launch(start = CoroutineStart.UNDISPATCHED) {
                            panelHeight.snapTo(
                                (panelHeight.value - dragAmount).coerceIn(0f, fullHeightPx),
                            )
                        }
                    },
                    onDragEnd = {
                        dragging = false
                        settleHeight(velocityTracker.calculateVelocity().y)
                    },
                    onDragCancel = {
                        dragging = false
                        dragScope.launch {
                            panelHeight.animateTo(
                                targetValue = if (panelHeight.value >= (baseHeightPx + fullHeightPx) / 2f) {
                                    fullHeightPx
                                } else {
                                    baseHeightPx
                                },
                                animationSpec = spring(
                                    dampingRatio = 0.9f,
                                    stiffness = Spring.StiffnessMediumLow,
                                    visibilityThreshold = 0.5f,
                                ),
                            )
                        }
                    },
                )
            }

            val panelShape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp)
            val panelModifier = Modifier
                .align(Alignment.BottomCenter)
                .widthIn(max = 840.dp)
                .fillMaxWidth()
                .height(with(density) { panelHeight.value.toDp() })
                .clip(panelShape)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {}
                )

            val modalGlass = LiquidGlassDefaults.playlistModalBottomSheet
            GlassSurface(
                modifier = panelModifier,
                shape = panelShape,
                backgroundAlpha = modalGlass.tint.background(isDark),
                borderAlpha = modalGlass.tint.border(isDark),
                highlightAlpha = modalGlass.tint.highlight(isDark),
                borderColor = if (isDark) SakuraPink else MaterialTheme.colorScheme.outline,
                liquidBlur = modalGlass.liquid.blur,
                liquidLensHeight = modalGlass.liquid.lensHeight,
                liquidLensAmount = modalGlass.liquid.lensAmount
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(top = dynamicTopInset),
                ) {
                    PlaylistDragHandle(
                        isDarkTheme = isDark,
                        dragging = dragging,
                        modifier = dragModifier,
                        onClick = {
                            val expanding = panelHeight.value < (baseHeightPx + fullHeightPx) / 2f
                            dragScope.launch {
                                panelHeight.animateTo(
                                    targetValue = if (expanding) fullHeightPx else baseHeightPx,
                                    animationSpec = spring(
                                        dampingRatio = 0.9f,
                                        stiffness = Spring.StiffnessMediumLow,
                                        visibilityThreshold = 0.5f,
                                    ),
                                )
                            }
                        },
                    )
                    Box(modifier = Modifier.weight(1f)) {
                        if (togetherState != null) {
                            TogetherRoomPlaylistContent(
                                state = togetherState,
                                onBackClick = onBackClick,
                                onSelect = onTogetherSelect,
                                onRemove = onTogetherRemove,
                            )
                        } else {
                            PlaylistContent(
                                playlist = playlist,
                                currentMusicId = currentMusicId,
                                lanDevices = lanDevices,
                                selectedDeviceId = selectedDeviceId,
                                remoteQueue = remoteQueue,
                                hasLocalNetworkPermission = hasLocalNetworkPermission,
                                onRequestLocalNetworkPermission = {
                                    permissionLauncher.launch(Manifest.permission.ACCESS_LOCAL_NETWORK)
                                },
                                onSelectDevice = { lanManager.selectDevice(it) },
                                onBackClick = onBackClick,
                                onMusicClick = onMusicClick,
                                playlistManager = playlistManager,
                                scope = scope
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun WidePlaylistPanel(
    isVisible: Boolean,
    playlist: List<Music>,
    currentMusicId: Int?,
    togetherState: TogetherRoomViewState?,
    onTogetherSelect: (String) -> Unit,
    onTogetherRemove: (String) -> Unit,
    lanDevices: List<LanDevice>,
    selectedDeviceId: String?,
    remoteQueue: com.neko.music.data.lan.LanQueueSnapshot?,
    hasLocalNetworkPermission: Boolean,
    onRequestLocalNetworkPermission: () -> Unit,
    onSelectDevice: (LanDevice?) -> Unit,
    onBackClick: () -> Unit,
    onMusicClick: (Music) -> Unit,
    playlistManager: PlaylistManager,
    scope: kotlinx.coroutines.CoroutineScope,
) {
    val isDark = isAppDarkTheme()
    AnimatedVisibility(
        visible = isVisible,
        enter = slideInHorizontally(initialOffsetX = { it }) + fadeIn(),
        exit = slideOutHorizontally(targetOffsetX = { it }) + fadeOut(),
    ) {
        BackHandler(enabled = isVisible, onBack = onBackClick)
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.22f))
                .clickable(onClick = onBackClick),
        ) {
            val panelWidth = minOf(400.dp, maxWidth * 0.46f)
            val panelShape = RoundedCornerShape(
                topStart = 22.dp,
                bottomStart = 22.dp,
            )
            val modalGlass = LiquidGlassDefaults.playlistModalBottomSheet
            GlassSurface(
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .fillMaxHeight()
                    .width(panelWidth)
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .clip(panelShape)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {},
                    ),
                shape = panelShape,
                backgroundAlpha = modalGlass.tint.background(isDark),
                borderAlpha = modalGlass.tint.border(isDark),
                highlightAlpha = modalGlass.tint.highlight(isDark),
                borderColor = if (isDark) SakuraPink else MaterialTheme.colorScheme.outline,
                liquidBlur = modalGlass.liquid.blur,
                liquidLensHeight = modalGlass.liquid.lensHeight,
                liquidLensAmount = modalGlass.liquid.lensAmount,
            ) {
                if (togetherState != null) {
                    TogetherRoomPlaylistContent(
                        state = togetherState,
                        onBackClick = onBackClick,
                        onSelect = onTogetherSelect,
                        onRemove = onTogetherRemove,
                    )
                } else {
                    PlaylistContent(
                        playlist = playlist,
                        currentMusicId = currentMusicId,
                        lanDevices = lanDevices,
                        selectedDeviceId = selectedDeviceId,
                        remoteQueue = remoteQueue,
                        hasLocalNetworkPermission = hasLocalNetworkPermission,
                        onRequestLocalNetworkPermission = onRequestLocalNetworkPermission,
                        onSelectDevice = onSelectDevice,
                        onBackClick = onBackClick,
                        onMusicClick = onMusicClick,
                        playlistManager = playlistManager,
                        scope = scope,
                        isSidePanel = true,
                    )
                }
            }
        }
    }
}

@Composable
private fun PlaylistDragHandle(
    isDarkTheme: Boolean,
    dragging: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val handleAlpha by androidx.compose.animation.core.animateFloatAsState(
        targetValue = if (dragging) 1f else 0.72f,
        animationSpec = tween(140),
        label = "playlist_drag_handle_alpha",
    )
    val handleScale by androidx.compose.animation.core.animateFloatAsState(
        targetValue = if (dragging) 0.92f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium,
        ),
        label = "playlist_drag_handle_scale",
    )
    val handleDescription = stringResource(R.string.playlist_drag_handle)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(42.dp)
            .clickable(onClick = onClick)
            .semantics { contentDescription = handleDescription },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(width = 44.dp, height = 5.dp)
                .graphicsLayer {
                    alpha = handleAlpha
                    scaleX = handleScale
                    scaleY = handleScale
                }
                .clip(CircleShape)
                .background(
                    if (isDarkTheme) {
                        Color.White.copy(alpha = 0.46f)
                    } else {
                        Color.Black.copy(alpha = 0.18f)
                    },
                ),
        )
    }
}

@Composable
private fun TogetherRoomPlaylistContent(
    state: TogetherRoomViewState,
    onBackClick: () -> Unit,
    onSelect: (String) -> Unit,
    onRemove: (String) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val isDark = isAppDarkTheme()
    val glass = LiquidGlassDefaults.playlistDetail
    val onlineCount = state.members.count { it.online }
    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.together_temporary_playlist),
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    color = scheme.onSurface,
                )
                Text(
                    text = stringResource(
                        R.string.together_member_count_format,
                        onlineCount,
                        state.maxMembers,
                    ),
                    fontSize = 12.sp,
                    color = scheme.onSurfaceVariant,
                )
            }
            IconButton(onClick = onBackClick) {
                NekoIcon(
                    imageVector = Icons.Default.KeyboardArrowDown,
                    contentDescription = stringResource(R.string.close),
                    tint = scheme.onSurfaceVariant,
                )
            }
        }

        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            itemsIndexed(state.playlist.items, key = { _, item -> item.entryId }) { index, item ->
                val selected = item.entryId == state.playlist.currentEntryId
                GlassSurface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(62.dp)
                        .combinedClickable(
                            onClick = { onSelect(item.entryId) },
                            onLongClick = {},
                        ),
                    shape = RoundedCornerShape(16.dp),
                    material3Shape = RoundedCornerShape(16.dp),
                    material3Container = scheme.surfaceContainerLow,
                    backgroundAlpha = if (selected) {
                        if (isDark) 0.20f else 0.14f
                    } else if (isDark) {
                        glass.musicRowBackgroundAlphaDark
                    } else {
                        glass.musicRowBackgroundAlphaLight
                    },
                    borderAlpha = if (isDark) {
                        glass.musicRowBorderAlphaDark
                    } else {
                        glass.musicRowBorderAlphaLight
                    },
                    highlightAlpha = if (isDark) {
                        glass.musicRowHighlightAlphaDark
                    } else {
                        glass.musicRowHighlightAlphaLight
                    },
                    borderColor = if (selected) RoseRed else if (isDark) Color.White else scheme.outline,
                    liquidBlur = glass.musicRowLiquidBlur,
                    liquidLensHeight = glass.musicRowLiquidLensHeight,
                    liquidLensAmount = glass.musicRowLiquidLensAmount,
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "${index + 1}",
                            modifier = Modifier.width(24.dp),
                            textAlign = TextAlign.Center,
                            color = if (selected) RoseRed else scheme.onSurfaceVariant,
                            fontSize = 13.sp,
                        )
                        AsyncImage(
                            model = UrlConfig.getMusicCoverUrl(item.track.id),
                            contentDescription = stringResource(R.string.cover),
                            modifier = Modifier
                                .size(44.dp)
                                .clip(RoundedCornerShape(10.dp)),
                            contentScale = ContentScale.Crop,
                            placeholder = painterResource(R.drawable.music),
                            error = painterResource(R.drawable.music),
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = item.track.title,
                                fontSize = 14.sp,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                color = if (selected) RoseRed else scheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = item.track.artist,
                                fontSize = 11.sp,
                                color = scheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        IconButton(onClick = { onRemove(item.entryId) }) {
                            NekoIcon(
                                imageVector = Icons.Default.Delete,
                                contentDescription = stringResource(R.string.together_remove),
                                tint = scheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
            if (state.playlist.items.isEmpty()) {
                item {
                    Text(
                        text = stringResource(R.string.together_playlist_empty),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 48.dp),
                        textAlign = TextAlign.Center,
                        color = scheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
fun PlaylistContent(
    playlist: List<Music>,
    currentMusicId: Int?,
    lanDevices: List<LanDevice>,
    selectedDeviceId: String?,
    remoteQueue: com.neko.music.data.lan.LanQueueSnapshot?,
    onSelectDevice: (LanDevice?) -> Unit,
    onBackClick: () -> Unit,
    onMusicClick: (Music) -> Unit,
    playlistManager: PlaylistManager,
    scope: kotlinx.coroutines.CoroutineScope,
    hasLocalNetworkPermission: Boolean = true,
    onRequestLocalNetworkPermission: () -> Unit = {},
    isSidePanel: Boolean = false,
) {
    val scheme = MaterialTheme.colorScheme
    val context = LocalContext.current
    val density = LocalDensity.current
    val itemHeightPx = with(density) { (64.dp + 8.dp).toPx() }
    val isRemote = selectedDeviceId != null
    val shownPlaylist = if (isRemote) {
        remoteQueue?.items?.map { it.toMusic() } ?: emptyList()
    } else {
        playlist
    }
    val remotePlaylist = remoteQueue?.items?.map { it.toMusic() } ?: emptyList()
    val shownCurrentId = if (isRemote) remoteQueue?.currentMusicId else currentMusicId

    val ordered = remember { mutableStateListOf<Music>() }
    var draggingIndex by remember { mutableStateOf<Int?>(null) }
    var dragOffsetY by remember { mutableFloatStateOf(0f) }
    var batchMode by remember { mutableStateOf(false) }
    var selectedIds by remember { mutableStateOf<Set<Int>>(emptySet()) }
    var showPlaylistPicker by remember { mutableStateOf(false) }
    var pickerLoading by remember { mutableStateOf(false) }
    var pickerPlaylists by remember { mutableStateOf<List<PlaylistInfo>>(emptyList()) }

    LaunchedEffect(shownPlaylist, draggingIndex) {
        if (draggingIndex == null) {
            ordered.clear()
            ordered.addAll(shownPlaylist)
        }
    }
    LaunchedEffect(shownPlaylist, isRemote) {
        val validIds = shownPlaylist.mapTo(mutableSetOf()) { it.id }
        selectedIds = selectedIds.intersect(validIds)
        if (isRemote || shownPlaylist.isEmpty()) {
            batchMode = false
            selectedIds = emptySet()
        }
    }

    fun removeFromQueue(music: Music) {
        val player = MusicPlayerManager.getInstance(context)
        scope.launch {
            val wasCurrent = music.id == currentMusicId
            val nextBeforeRemove = if (wasCurrent) playlistManager.getNextMusic(music.id) else null
            // 从待播列表拿掉的曲目不应再强制插播
            player.cancelForcedNext(music.id)
            playlistManager.removeFromPlaylist(music.id)
            if (wasCurrent) {
                val api = MusicApi(context)
                val target = nextBeforeRemove ?: playlistManager.getFirstMusic()
                if (target != null && target.id != music.id) {
                    val url = api.getMusicFileUrl(target)
                    val fullCoverUrl = if (!target.coverFilePath.isNullOrEmpty()) {
                        UrlConfig.buildFullUrl(target.coverFilePath)
                    } else {
                        UrlConfig.getMusicCoverUrl(target.id)
                    }
                    player.playMusic(
                        url,
                        target.id,
                        target.title,
                        target.artist,
                        target.coverFilePath ?: "",
                        fullCoverUrl
                    )
                } else {
                    player.pause()
                }
            }
        }
    }

    fun replaceAndPlayRemote(startIndex: Int) {
        if (!isRemote || remotePlaylist.isEmpty()) return
        scope.launch {
            MusicPlayerManager.getInstance(context)
                .playMusicListAndAwait(remotePlaylist, startIndex)
            onSelectDevice(null)
            onBackClick()
        }
    }

    fun exitBatchMode() {
        batchMode = false
        selectedIds = emptySet()
    }

    fun selectedMusic(): List<Music> =
        ordered.filter { it.id in selectedIds }

    fun removeSelectedFromQueue() {
        val targets = selectedMusic()
        if (targets.isEmpty()) return
        val player = MusicPlayerManager.getInstance(context)
        val targetIds = targets.mapTo(mutableSetOf()) { it.id }
        scope.launch {
            val wasCurrent = currentMusicId in targetIds
            val next = if (wasCurrent && currentMusicId != null) {
                playlistManager.getNextMusic(currentMusicId)
                    ?.takeIf { it.id !in targetIds }
                    ?: shownPlaylist.firstOrNull { it.id !in targetIds }
            } else {
                null
            }
            targets.forEach {
                player.cancelForcedNext(it.id)
                playlistManager.removeFromPlaylist(it.id)
            }
            if (wasCurrent && currentMusicId != null) {
                if (next != null) {
                    val url = MusicApi(context).getMusicFileUrl(next)
                    val fullCoverUrl = if (!next.coverFilePath.isNullOrEmpty()) {
                        UrlConfig.buildFullUrl(next.coverFilePath)
                    } else {
                        UrlConfig.getMusicCoverUrl(next.id)
                    }
                    player.playMusic(
                        url,
                        next.id,
                        next.title,
                        next.artist,
                        next.coverFilePath ?: "",
                        fullCoverUrl,
                    )
                } else {
                    player.pause()
                }
            }
            exitBatchMode()
        }
    }

    fun downloadSelected() {
        val targets = selectedMusic()
        if (targets.isEmpty()) return
        scope.launch {
            val (total, fails) = withContext(Dispatchers.IO) {
                val helper = DownloadHelper(context.applicationContext)
                var failCount = 0
                targets.forEach { music ->
                    if (helper.downloadMusicWithLyrics(music).isFailure) failCount++
                }
                targets.size to failCount
            }
            val message = when {
                fails == 0 -> context.getString(R.string.playlist_batch_download_all_ok, total)
                fails == total -> context.getString(R.string.playlist_batch_download_all_fail, total)
                else -> context.getString(
                    R.string.playlist_batch_download_partial,
                    total - fails,
                    fails,
                )
            }
            Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
        }
    }

    fun unfavoriteSelected() {
        val targets = selectedMusic().filter { it.id > 0 }
        if (targets.isEmpty()) return
        val token = TokenManager(context).getToken()
        if (token.isNullOrBlank()) {
            Toast.makeText(context, R.string.please_login_first, Toast.LENGTH_SHORT).show()
            return
        }
        scope.launch {
            val api = FavoriteApi(context)
            val succeeded = targets.count { api.removeFavorite(token, it.id).success }
            val failed = targets.size - succeeded
            val message = if (failed == 0) {
                context.getString(R.string.playlist_batch_unfavorite_done, succeeded)
            } else {
                context.getString(
                    R.string.playlist_batch_operation_partial,
                    succeeded,
                    failed,
                )
            }
            Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
        }
    }

    fun openPlaylistPicker() {
        val token = TokenManager(context).getToken()
        if (token.isNullOrBlank()) {
            Toast.makeText(context, R.string.please_login_first, Toast.LENGTH_SHORT).show()
            return
        }
        showPlaylistPicker = true
        pickerLoading = true
        scope.launch {
            val response = PlaylistApi(token, context).getMyPlaylists()
            pickerPlaylists = if (response.success) response.playlists.orEmpty() else emptyList()
            pickerLoading = false
        }
    }

    fun addSelectedToPlaylist(playlist: PlaylistInfo) {
        val ids = selectedMusic().map { it.id }.filter { it > 0 }.distinct()
        val token = TokenManager(context).getToken()
        if (ids.isEmpty() || token.isNullOrBlank()) return
        scope.launch {
            val result = PlaylistApi(token, context).addMusicsToPlaylist(playlist.id, ids)
            Toast.makeText(
                context,
                if (result.success) {
                    context.getString(R.string.playlist_batch_add_done, ids.size, playlist.name)
                } else {
                    result.message.ifBlank {
                        context.getString(R.string.playlist_batch_operation_failed)
                    }
                },
                Toast.LENGTH_SHORT,
            ).show()
            if (result.success) {
                showPlaylistPicker = false
                exitBatchMode()
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp)
                .padding(horizontal = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = {
                    if (batchMode) exitBatchMode() else onBackClick()
                },
                modifier = Modifier.size(48.dp)
            ) {
                NekoIcon(
                    imageVector = if (batchMode) Icons.Default.Close
                    else Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = stringResource(
                        id = if (batchMode) R.string.playlist_batch_done else R.string.back
                    ),
                    tint = scheme.onSurface.copy(alpha = 0.88f),
                    modifier = Modifier.size(24.dp)
                )
            }

            Column(
                modifier = Modifier.weight(1f),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = if (batchMode) {
                        stringResource(R.string.playlist_batch_selected_count, selectedIds.size)
                    } else {
                        stringResource(id = R.string.playback_list)
                    },
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    color = scheme.onSurface
                )
                if (!batchMode) {
                    Text(
                        text = if (isRemote) {
                            lanDevices.firstOrNull { it.deviceId == selectedDeviceId }?.deviceName
                                ?: "远程设备"
                        } else "本机",
                        fontSize = 11.sp,
                        color = scheme.onSurfaceVariant
                    )
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                if (!isRemote && shownPlaylist.isNotEmpty()) {
                    TextButton(
                        onClick = {
                            if (batchMode) {
                                exitBatchMode()
                            } else {
                                batchMode = true
                            }
                        },
                    ) {
                        Text(
                            text = if (batchMode) {
                                stringResource(R.string.playlist_batch_done)
                            } else {
                                stringResource(R.string.playlist_batch_mode)
                            },
                            fontSize = 13.sp,
                            color = scheme.onSurfaceVariant,
                        )
                    }
                }
                if (!batchMode) {
                    TextButton(
                        enabled = !isRemote,
                        onClick = {
                            scope.launch {
                                if (!isRemote) {
                                    // 清空待播列表时，之前排的「下一首播放」也一并作废
                                    MusicPlayerManager.getInstance(context).clearForcedNextQueue()
                                    currentMusicId?.let { playlistManager.clearPlaylistExcept(it) }
                                }
                            }
                        }
                    ) {
                        Text(
                            text = stringResource(id = R.string.clear),
                            fontSize = 13.sp,
                            color = scheme.onSurfaceVariant
                        )
                    }
                }
                IconButton(
                    onClick = onBackClick,
                    modifier = Modifier.size(40.dp),
                ) {
                    NekoIcon(
                        imageVector = Icons.Default.Close,
                        contentDescription = stringResource(R.string.close),
                        tint = scheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }

        AnimatedVisibility(visible = batchMode) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 8.dp, vertical = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(
                    onClick = {
                        selectedIds = if (selectedIds.size == ordered.size) {
                            emptySet()
                        } else {
                            ordered.mapTo(mutableSetOf()) { it.id }
                        }
                    },
                ) {
                    Text(
                        if (selectedIds.size == ordered.size) {
                            stringResource(R.string.playlist_batch_clear_selection)
                        } else {
                            stringResource(R.string.playlist_batch_select_all)
                        }
                    )
                }
                TextButton(enabled = selectedIds.isNotEmpty(), onClick = ::openPlaylistPicker) {
                    NekoSymbolIcon(
                        symbol = NekoSymbol.AddToPlaylist,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(stringResource(R.string.add_to_playlist))
                }
                TextButton(enabled = selectedIds.isNotEmpty(), onClick = ::downloadSelected) {
                    Text(stringResource(R.string.playlist_batch_download_short))
                }
                TextButton(enabled = selectedIds.isNotEmpty(), onClick = ::unfavoriteSelected) {
                    Text(stringResource(R.string.unfavorite_song))
                }
                TextButton(enabled = selectedIds.isNotEmpty(), onClick = ::removeSelectedFromQueue) {
                    Text(stringResource(R.string.playlist_batch_remove_queue))
                }
            }
        }

        LazyRow(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            item {
                FilterChip(
                    selected = !isRemote,
                    onClick = { onSelectDevice(null) },
                    label = { Text("本机", maxLines = 1) }
                )
            }
            items(lanDevices, key = { it.deviceId }) { device ->
                FilterChip(
                    selected = selectedDeviceId == device.deviceId,
                    onClick = { onSelectDevice(device) },
                    label = { Text(device.deviceName, maxLines = 1) }
                )
            }
            if (!hasLocalNetworkPermission) {
                item {
                    OutlinedButton(onClick = onRequestLocalNetworkPermission) {
                        Text(stringResource(R.string.lan_permission_enable))
                    }
                }
            } else if (lanDevices.isEmpty()) {
                item {
                    Text(
                        text = "未发现其他设备",
                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 9.dp),
                        fontSize = 12.sp,
                        color = scheme.onSurfaceVariant.copy(alpha = 0.75f)
                    )
                }
            }
        }

        if (!hasLocalNetworkPermission) {
            Text(
                text = stringResource(R.string.lan_permission_hint),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant,
            )
        }

        if (isRemote && remotePlaylist.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = {
                        val startIndex = remoteQueue?.currentIndex
                            ?.coerceIn(0, remotePlaylist.lastIndex)
                            ?: 0
                        replaceAndPlayRemote(startIndex)
                    },
                    modifier = Modifier.weight(1f)
                ) {
                    NekoIcon(
                        imageVector = Icons.Default.PlayArrow,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("播放全部", maxLines = 1)
                }
            }
        }

        HorizontalDivider(
            modifier = Modifier.fillMaxWidth(),
            thickness = 1.dp,
            color = scheme.outline.copy(alpha = 0.35f)
        )

        Text(
            text = stringResource(id = R.string.content_description_drag_reorder),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 6.dp),
            fontSize = 12.sp,
            color = scheme.onSurfaceVariant.copy(alpha = 0.85f)
        )

        if (shownPlaylist.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = stringResource(id = R.string.playlist_empty),
                    fontSize = 14.sp,
                    color = scheme.onSurfaceVariant
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                itemsIndexed(ordered, key = { _, m -> m.id }) { index, music ->
                    PlaylistItem(
                        music = music,
                        isPlaying = music.id == shownCurrentId,
                        readOnly = isRemote || batchMode,
                        selectionMode = batchMode,
                        selected = music.id in selectedIds,
                        isDragging = draggingIndex == index,
                        dragOffsetY = if (draggingIndex == index) dragOffsetY else 0f,
                        modifier = Modifier.zIndex(if (draggingIndex == index) 1f else 0f),
                        onPlayClick = {
                            if (batchMode) {
                                selectedIds = if (music.id in selectedIds) {
                                    selectedIds - music.id
                                } else {
                                    selectedIds + music.id
                                }
                            } else if (isRemote) {
                                replaceAndPlayRemote(index)
                            } else {
                                onMusicClick(music)
                            }
                        },
                        onRemoveClick = { if (!isRemote) removeFromQueue(music) },
                        onReorderDragStart = {
                            if (!isRemote) {
                                draggingIndex = index
                                dragOffsetY = 0f
                            }
                        },
                        onReorderDrag = { dy ->
                            dragOffsetY += dy
                            while (true) {
                                val i = draggingIndex ?: break
                                if (dragOffsetY > itemHeightPx / 2f && i < ordered.lastIndex) {
                                    Collections.swap(ordered, i, i + 1)
                                    draggingIndex = i + 1
                                    dragOffsetY -= itemHeightPx
                                } else if (dragOffsetY < -itemHeightPx / 2f && i > 0) {
                                    Collections.swap(ordered, i, i - 1)
                                    draggingIndex = i - 1
                                    dragOffsetY += itemHeightPx
                                } else {
                                    break
                                }
                            }
                        },
                        onReorderDragEnd = {
                            if (!isRemote) {
                                val ids = ordered.map { it.id }
                                scope.launch {
                                    playlistManager.applyQueueOrder(ids)
                                    draggingIndex = null
                                    dragOffsetY = 0f
                                }
                            }
                        },
                        onReorderDragCancel = {
                            draggingIndex = null
                            dragOffsetY = 0f
                        }
                    )
                }
            }
        }
    }
    if (showPlaylistPicker) {
        PlaylistBatchPickerDialog(
            loading = pickerLoading,
            playlists = pickerPlaylists,
            onDismiss = { showPlaylistPicker = false },
            onSelect = ::addSelectedToPlaylist,
        )
    }
}

@Composable
private fun PlaylistBatchPickerDialog(
    loading: Boolean,
    playlists: List<PlaylistInfo>,
    onDismiss: () -> Unit,
    onSelect: (PlaylistInfo) -> Unit,
) {
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            tonalElevation = 6.dp,
            modifier = Modifier.widthIn(max = 420.dp),
        ) {
            Column(modifier = Modifier.padding(vertical = 18.dp)) {
                Text(
                    text = stringResource(R.string.add_to_playlist),
                    modifier = Modifier.padding(horizontal = 20.dp),
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                )
                Spacer(Modifier.height(12.dp))
                when {
                    loading -> Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(120.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(28.dp))
                    }
                    playlists.isEmpty() -> Text(
                        text = stringResource(R.string.playlist_empty),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 28.dp),
                        textAlign = TextAlign.Center,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    else -> LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 360.dp),
                    ) {
                        items(playlists, key = { it.id }) { playlist ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onSelect(playlist) }
                                    .padding(horizontal = 20.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = playlist.name,
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = stringResource(
                                            R.string.playlist_music_count,
                                            playlist.musicCount,
                                        ),
                                        fontSize = 12.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                NekoSymbolIcon(
                                    symbol = NekoSymbol.ChevronRight,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                    }
                }
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .align(Alignment.End)
                        .padding(horizontal = 12.dp),
                ) {
                    Text(stringResource(R.string.cancel))
                }
            }
        }
    }
}

@Composable
fun PlaylistItem(
    music: Music,
    isPlaying: Boolean,
    readOnly: Boolean = false,
    selectionMode: Boolean = false,
    selected: Boolean = false,
    isDragging: Boolean,
    dragOffsetY: Float,
    modifier: Modifier = Modifier,
    onPlayClick: () -> Unit,
    onRemoveClick: () -> Unit,
    onReorderDragStart: () -> Unit,
    onReorderDrag: (dy: Float) -> Unit,
    onReorderDragEnd: () -> Unit,
    onReorderDragCancel: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val isDark = isAppDarkTheme()
    val rowGlass = LiquidGlassDefaults.playlistQueueRow

    GlassSurface(
        modifier = modifier
            .fillMaxWidth()
            .offset { IntOffset(0, dragOffsetY.roundToInt()) },
        shape = RoundedCornerShape(12.dp),
        backgroundAlpha = rowGlass.backgroundAlpha(isPlaying, isDark),
        borderAlpha = rowGlass.borderAlpha(isPlaying, isDark),
        highlightAlpha = rowGlass.highlightAlpha(isPlaying, isDark),
        borderColor = if (isDark) SakuraPink.copy(alpha = rowGlass.darkBorderSakuraAlpha) else scheme.outline,
        liquidBlur = rowGlass.liquid.blur,
        liquidLensHeight = rowGlass.liquid.lensHeight,
        liquidLensAmount = rowGlass.liquid.lensAmount
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(8.dp))
                        .pointerInput(music.id) {
                            detectDragGesturesAfterLongPress(
                            onDragStart = { if (!readOnly) onReorderDragStart() },
                            onDrag = { _, dragAmount -> onReorderDrag(dragAmount.y) },
                            onDragEnd = { if (!readOnly) onReorderDragEnd() },
                            onDragCancel = { if (!readOnly) onReorderDragCancel() }
                        )
                    }
                    .clickable(
                        interactionSource = remember(music.id) { MutableInteractionSource() },
                        indication = ripple(bounded = true),
                        onClick = onPlayClick
                    )
                    .padding(horizontal = 4.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                PlaylistItemRow(
                    music = music,
                    isPlaying = isPlaying,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            if (!readOnly) {
                IconButton(
                    onClick = onRemoveClick,
                    modifier = Modifier.size(44.dp)
                ) {
                    NekoIcon(
                        imageVector = Icons.Default.Close,
                        contentDescription = stringResource(id = R.string.playback_queue_remove_from_list),
                        tint = scheme.onSurfaceVariant.copy(alpha = 0.75f),
                        modifier = Modifier.size(22.dp)
                    )
                }
            } else if (selectionMode) {
                Box(
                    modifier = Modifier.size(44.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    NekoSymbolIcon(
                        symbol = if (selected) NekoSymbol.CheckCircle else NekoSymbol.Circle,
                        contentDescription = stringResource(
                            if (selected) R.string.selected else R.string.select
                        ),
                        color = if (selected) RoseRed else scheme.onSurfaceVariant,
                        modifier = Modifier.size(24.dp),
                    )
                }
            }
        }
    }
}

private fun LanMusic.toMusic(): Music {
    return Music(
        id = id,
        title = title,
        artist = artist,
        album = album,
        duration = duration,
        coverFilePath = coverPath
    )
}

@Composable
private fun PlaylistItemRow(
    music: Music,
    isPlaying: Boolean,
    modifier: Modifier = Modifier
) {
    val scheme = MaterialTheme.colorScheme

    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(48.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(scheme.surfaceVariant.copy(alpha = 0.65f)),
            contentAlignment = Alignment.Center
        ) {
            val coverUrl = if (!music.coverFilePath.isNullOrEmpty()) {
                UrlConfig.buildFullUrl("${music.coverFilePath}")
            } else {
                UrlConfig.getMusicCoverUrl(music.id)
            }
            AsyncImage(
                model = coverUrl,
                contentDescription = "封面",
                modifier = Modifier.fillMaxSize(),
                contentScale = androidx.compose.ui.layout.ContentScale.Crop
            )
        }

        Spacer(modifier = Modifier.width(12.dp))

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.Center
        ) {
            Text(
                text = music.title,
                fontSize = 15.sp,
                fontWeight = if (isPlaying) FontWeight.Bold else FontWeight.Medium,
                color = if (isPlaying) scheme.primary else scheme.onSurface,
                maxLines = 1
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = music.artist,
                fontSize = 13.sp,
                color = scheme.onSurfaceVariant,
                maxLines = 1
            )
        }
    }
}
