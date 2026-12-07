package com.neko.music.ui.screens

import com.neko.music.ui.icons.NekoIcon

import android.Manifest
import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.google.accompanist.permissions.ExperimentalPermissionsApi
import com.google.accompanist.permissions.isGranted
import com.google.accompanist.permissions.rememberPermissionState
import com.kyant.backdrop.backdrops.layerBackdrop
import com.neko.music.R
import com.neko.music.data.manager.LocalMusicManager
import com.neko.music.data.manager.LocalMusicScanUpdate
import com.neko.music.data.manager.TogetherSessionManager
import com.neko.music.data.model.Music
import com.neko.music.debug.NekoLog as Log
import com.neko.music.service.MusicPlayerManager
import com.neko.music.ui.components.AppPageBackgroundImage
import com.neko.music.ui.components.GlassSurface
import com.neko.music.ui.components.SkeletonBlock
import com.neko.music.ui.components.rememberSkeletonPulse
import com.neko.music.ui.components.NekoInlineSkeleton
import com.neko.music.ui.components.LiquidGlassDefaults
import com.neko.music.ui.components.LocalLiquidLayerBackdrop
import com.neko.music.ui.components.NekoAdaptivePageContent
import com.neko.music.ui.components.NekoBasicTextField
import com.neko.music.ui.components.PlaylistPageDarkTintOverlay
import com.neko.music.ui.components.rememberLiquidPageBackdrop
import com.neko.music.ui.theme.RoseRed
import com.neko.music.ui.theme.SakuraPink
import com.neko.music.ui.theme.SkyBlue
import com.neko.music.ui.theme.isAppDarkTheme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@OptIn(ExperimentalPermissionsApi::class)
@Composable
fun LocalMusicScreen(
    onBackClick: () -> Unit,
    onNavigateToPlayer: (Music) -> Unit,
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val scope = rememberCoroutineScope()
    val playerManager = remember { MusicPlayerManager.getInstance(context) }
    val localMusicManager = remember { LocalMusicManager(context) }
    val togetherState by TogetherSessionManager.state.collectAsState()
    val togetherActive = togetherState != null
    val readAudioPermission =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            Manifest.permission.READ_MEDIA_AUDIO
        } else {
            Manifest.permission.READ_EXTERNAL_STORAGE
        }
    val permissionState = rememberPermissionState(readAudioPermission)
    val hasPermission = permissionState.status.isGranted || Build.VERSION.SDK_INT < Build.VERSION_CODES.M

    val isDarkTheme = isAppDarkTheme()
    val scheme = MaterialTheme.colorScheme
    val pageBackdrop = rememberLiquidPageBackdrop(scheme.background)
    val glassTint = LiquidGlassDefaults.screenListCard
    val glassBg = glassTint.background(isDarkTheme)
    val glassBorder = glassTint.border(isDarkTheme)
    val glassHighlight = glassTint.highlight(isDarkTheme)

    val localMusic = remember { mutableStateListOf<Music>() }
    var isLoading by remember { mutableStateOf(false) }
    var scanError by remember { mutableStateOf<String?>(null) }
    var scannedCount by remember { mutableStateOf(0) }
    var totalCount by remember { mutableStateOf(0) }
    var refreshToken by remember { mutableStateOf(0) }
    var searchQuery by remember { mutableStateOf("") }
    val scanFailedMessage = androidx.compose.ui.res.stringResource(R.string.local_music_scan_failed)

    LaunchedEffect(hasPermission, togetherActive, refreshToken) {
        if (!hasPermission || togetherActive) {
            isLoading = false
            return@LaunchedEffect
        }
        localMusic.clear()
        scanError = null
        scannedCount = 0
        totalCount = 0
        isLoading = true
        try {
            localMusicManager.scanLocalMusicIncrementally().collect { update ->
                when (update) {
                    is LocalMusicScanUpdate.Started -> totalCount = update.total
                    is LocalMusicScanUpdate.Item -> {
                        val index = localMusic.indexOfFirst { it.filePath == update.music.filePath }
                        if (index >= 0) {
                            if (update.enriched) localMusic[index] = update.music
                        } else {
                            localMusic.add(update.music)
                        }
                    }
                    is LocalMusicScanUpdate.Progress -> {
                        scannedCount = update.completed
                        totalCount = update.total
                    }
                    LocalMusicScanUpdate.Completed -> Unit
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e("LocalMusicScreen", "扫描本地音乐失败", e)
            scanError = scanFailedMessage
            android.widget.Toast.makeText(context, scanFailedMessage, android.widget.Toast.LENGTH_SHORT).show()
        } finally {
            isLoading = false
        }
    }

    val filteredMusic by remember(searchQuery) {
        derivedStateOf {
            val query = searchQuery.trim()
            if (query.isEmpty()) {
                localMusic.toList()
            } else {
                localMusic.filter { music ->
                    music.title.contains(query, ignoreCase = true) ||
                        music.artist.contains(query, ignoreCase = true) ||
                        music.album.contains(query, ignoreCase = true)
                }
            }
        }
    }

    fun playMusicList(startIndexInFiltered: Int) {
        if (togetherActive) {
            android.widget.Toast.makeText(
                context,
                R.string.together_local_playback_disabled,
                android.widget.Toast.LENGTH_SHORT,
            ).show()
            return
        }
        if (filteredMusic.isEmpty()) return
        scope.launch {
            playerManager.playMusicListAndAwait(filteredMusic, startIndexInFiltered)
            onNavigateToPlayer(filteredMusic[startIndexInFiltered])
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .layerBackdrop(pageBackdrop)
        ) {
            AppPageBackgroundImage(modifier = Modifier.fillMaxSize())
            PlaylistPageDarkTintOverlay(enabled = isDarkTheme)
        }

        CompositionLocalProvider(LocalLiquidLayerBackdrop provides pageBackdrop) {
            NekoAdaptivePageContent {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
            ) {
                LocalMusicTopBar(
                    count = localMusic.size,
                    isDarkTheme = isDarkTheme,
                    onBackClick = onBackClick,
                    onRefreshClick = { refreshToken++ },
                    canRefresh = hasPermission && !isLoading && !togetherActive,
                )

                if (hasPermission && !togetherActive) {
                    LocalMusicSearchBar(
                        query = searchQuery,
                        onQueryChange = { searchQuery = it },
                        isDarkTheme = isDarkTheme,
                        glassBg = glassBg,
                        glassBorder = glassBorder,
                        glassHighlight = glassHighlight,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                    )

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (isLoading) {
                                NekoInlineSkeleton(
                                    width = 40.dp,
                                    height = 8.dp,
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                            }
                            Text(
                                text = when {
                                    isLoading && totalCount > 0 ->
                                        androidx.compose.ui.res.stringResource(
                                            R.string.local_music_scan_progress,
                                            scannedCount,
                                            totalCount,
                                        )
                                    isLoading -> androidx.compose.ui.res.stringResource(
                                        R.string.local_music_scanning
                                    )
                                    searchQuery.isBlank() ->
                                        androidx.compose.ui.res.stringResource(
                                            R.string.local_music_song_count,
                                            localMusic.size,
                                        )
                                    else -> androidx.compose.ui.res.stringResource(
                                        R.string.local_music_search_count,
                                        filteredMusic.size,
                                    )
                                },
                                color = if (isDarkTheme) Color(0xFFB8B8D1).copy(alpha = 0.82f) else scheme.onSurfaceVariant,
                                fontSize = 13.sp,
                            )
                        }
                        TextButton(
                            onClick = { playMusicList(0) },
                            enabled = filteredMusic.isNotEmpty(),
                        ) {
                            NekoIcon(
                                imageVector = Icons.Default.PlayArrow,
                                contentDescription = null,
                                tint = if (filteredMusic.isNotEmpty()) RoseRed else scheme.onSurfaceVariant.copy(alpha = 0.45f),
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = androidx.compose.ui.res.stringResource(R.string.play_all),
                                color = if (filteredMusic.isNotEmpty()) RoseRed else scheme.onSurfaceVariant.copy(alpha = 0.45f),
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                ) {
                    when {
                        togetherActive -> {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(32.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = androidx.compose.ui.res.stringResource(
                                        R.string.together_local_playback_disabled
                                    ),
                                    color = scheme.onSurfaceVariant,
                                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                                )
                            }
                        }

                        !hasPermission -> {
                            LocalMusicPermissionState(
                                onRequestPermission = { permissionState.launchPermissionRequest() },
                                isDarkTheme = isDarkTheme,
                                modifier = Modifier.fillMaxSize(),
                            )
                        }

                        scanError != null && localMusic.isEmpty() -> {
                            LocalMusicErrorState(
                                message = scanError.orEmpty(),
                                onRetry = { refreshToken++ },
                                isDarkTheme = isDarkTheme,
                                modifier = Modifier.fillMaxSize(),
                            )
                        }

                        isLoading && localMusic.isEmpty() -> {
                            LocalMusicSkeleton(
                                modifier = Modifier.fillMaxSize(),
                                glassBg = glassBg,
                                glassBorder = glassBorder,
                                glassHighlight = glassHighlight,
                            )
                        }

                        filteredMusic.isEmpty() -> {
                            LocalMusicEmptyState(
                                isSearching = searchQuery.isNotBlank(),
                                isDarkTheme = isDarkTheme,
                                modifier = Modifier.fillMaxSize(),
                            )
                        }

                        else -> {
                            LazyColumn(
                                modifier = Modifier.fillMaxSize(),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                                contentPadding = PaddingValues(
                                    start = 16.dp,
                                    end = 16.dp,
                                    top = 10.dp,
                                    bottom = 150.dp,
                                ),
                            ) {
                                itemsIndexed(
                                    items = filteredMusic,
                                    key = { _, music -> music.id },
                                ) { index, music ->
                                    LocalMusicItem(
                                        music = music,
                                        isDarkTheme = isDarkTheme,
                                        glassBg = glassBg,
                                        glassBorder = glassBorder,
                                        glassHighlight = glassHighlight,
                                        onClick = { playMusicList(index) },
                                    )
                                }
                            }
                        }
                    }
                }
            }
            }
        }
    }
}

@Composable
private fun LocalMusicTopBar(
    count: Int,
    isDarkTheme: Boolean,
    onBackClick: () -> Unit,
    onRefreshClick: () -> Unit,
    canRefresh: Boolean,
) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(56.dp)
            .padding(horizontal = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(
            onClick = onBackClick,
            modifier = Modifier.size(48.dp),
        ) {
            NekoIcon(
                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = androidx.compose.ui.res.stringResource(R.string.back),
                tint = if (isDarkTheme) Color(0xFFB8B8D1).copy(alpha = 0.9f) else scheme.onSurface,
            )
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = androidx.compose.ui.res.stringResource(R.string.local_music),
                color = if (isDarkTheme) Color(0xFFF0F0F5).copy(alpha = 0.95f) else scheme.onSurface,
                fontSize = 16.sp,
                fontWeight = FontWeight.Medium,
            )
            if (count > 0) {
                Text(
                    text = androidx.compose.ui.res.stringResource(R.string.local_music_song_count, count),
                    color = if (isDarkTheme) Color(0xFFB8B8D1).copy(alpha = 0.7f) else scheme.onSurfaceVariant,
                    fontSize = 11.sp,
                )
            }
        }
        IconButton(
            onClick = onRefreshClick,
            enabled = canRefresh,
            modifier = Modifier.size(48.dp),
        ) {
            NekoIcon(
                imageVector = Icons.Default.Refresh,
                contentDescription = androidx.compose.ui.res.stringResource(R.string.refresh),
                tint = if (canRefresh) {
                    if (isDarkTheme) Color(0xFFB8B8D1).copy(alpha = 0.9f) else scheme.onSurface
                } else {
                    scheme.onSurfaceVariant.copy(alpha = 0.35f)
                },
            )
        }
    }
}

@Composable
private fun LocalMusicSearchBar(
    query: String,
    onQueryChange: (String) -> Unit,
    isDarkTheme: Boolean,
    glassBg: Float,
    glassBorder: Float,
    glassHighlight: Float,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    GlassSurface(
        modifier = modifier.height(40.dp),
        shape = RoundedCornerShape(20.dp),
        backgroundAlpha = glassBg,
        borderAlpha = glassBorder,
        highlightAlpha = glassHighlight,
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            NekoIcon(
                imageVector = Icons.Default.Search,
                contentDescription = androidx.compose.ui.res.stringResource(R.string.search),
                tint = if (isDarkTheme) Color(0xFFB8B8D1).copy(alpha = 0.7f) else scheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
            )
            Spacer(modifier = Modifier.width(8.dp))
            NekoBasicTextField(
                value = query,
                onValueChange = onQueryChange,
                modifier = Modifier.weight(1f),
                singleLine = true,
                textStyle = TextStyle(
                    fontSize = 14.sp,
                    color = if (isDarkTheme) Color(0xFFF0F0F5).copy(alpha = 0.95f) else scheme.onSurface,
                ),
                decorationBox = { innerTextField ->
                    Box(modifier = Modifier.fillMaxWidth()) {
                        if (query.isEmpty()) {
                            Text(
                                text = androidx.compose.ui.res.stringResource(R.string.search_songs),
                                fontSize = 14.sp,
                                color = if (isDarkTheme) {
                                    Color(0xFFB8B8D1).copy(alpha = 0.55f)
                                } else {
                                    scheme.onSurfaceVariant.copy(alpha = 0.65f)
                                },
                            )
                        }
                        innerTextField()
                    }
                },
            )
        }
    }
}

@Composable
private fun LocalMusicItem(
    music: Music,
    isDarkTheme: Boolean,
    glassBg: Float,
    glassBorder: Float,
    glassHighlight: Float,
    onClick: () -> Unit,
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val playerManager = remember { MusicPlayerManager.getInstance(context) }
    val currentMusicId by playerManager.currentMusicId.collectAsState()
    val isCurrent = currentMusicId == music.id
    val scheme = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(12.dp)

    GlassSurface(
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (isCurrent) {
                    Modifier.border(1.dp, RoseRed.copy(alpha = 0.55f), shape)
                } else {
                    Modifier
                }
            )
            .clickable(onClick = onClick),
        shape = shape,
        backgroundAlpha = glassBg,
        borderAlpha = glassBorder,
        highlightAlpha = glassHighlight,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(54.dp)
                    .background(SkyBlue.copy(alpha = 0.16f), RoundedCornerShape(10.dp)),
                contentAlignment = Alignment.Center,
            ) {
                if (!music.coverFilePath.isNullOrBlank()) {
                    AsyncImage(
                        model = music.coverFilePath,
                        contentDescription = music.title,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    NekoIcon(
                        drawableRes = R.drawable.music,
                        contentDescription = null,
                        tint = if (isCurrent) RoseRed else SkyBlue,
                        modifier = Modifier.size(28.dp),
                    )
                }
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = music.title,
                    color = if (isDarkTheme) Color(0xFFF0F0F5).copy(alpha = 0.95f) else scheme.onSurface,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = buildPrimaryLocalMeta(music),
                    color = if (isDarkTheme) Color(0xFFB8B8D1).copy(alpha = 0.78f) else scheme.onSurfaceVariant,
                    fontSize = 13.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
//                val secondaryMeta = buildSecondaryLocalMeta(music)
//                if (secondaryMeta.isNotBlank()) {
//                    Spacer(modifier = Modifier.height(3.dp))
//                    Text(
//                        text = secondaryMeta,
//                        color = if (isDarkTheme) Color(0xFFB8B8D1).copy(alpha = 0.58f) else scheme.onSurfaceVariant.copy(alpha = 0.78f),
//                        fontSize = 12.sp,
//                        maxLines = 1,
//                        overflow = TextOverflow.Ellipsis,
//                    )
//                }
//                if (!music.lyricsPreview.isNullOrBlank()) {
//                    Spacer(modifier = Modifier.height(3.dp))
//                    Text(
//                        text = music.lyricsPreview,
//                        color = RoseRed.copy(alpha = if (isDarkTheme) 0.82f else 0.72f),
//                        fontSize = 12.sp,
//                        maxLines = 1,
//                        overflow = TextOverflow.Ellipsis,
//                    )
//                }
            }

            NekoIcon(
                imageVector = Icons.Default.PlayArrow,
                contentDescription = androidx.compose.ui.res.stringResource(R.string.play),
                tint = if (isCurrent) RoseRed else SakuraPink,
                modifier = Modifier.size(28.dp),
            )
        }
    }
}

@Composable
private fun LocalMusicSkeleton(
    modifier: Modifier,
    glassBg: Float,
    glassBorder: Float,
    glassHighlight: Float,
) {
    val color = MaterialTheme.colorScheme.onSurfaceVariant
    val pulse = rememberSkeletonPulse()
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 150.dp),
    ) {
        items(6) { index ->
            GlassSurface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                backgroundAlpha = glassBg,
                borderAlpha = glassBorder,
                highlightAlpha = glassHighlight,
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp)
                        .alpha(pulse),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    SkeletonBlock(
                        modifier = Modifier.size(54.dp),
                        color = color,
                        corner = 10.dp,
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        SkeletonBlock(
                            modifier = Modifier
                                .fillMaxWidth(if (index % 2 == 0) 0.55f else 0.68f)
                                .height(15.dp),
                            color = color,
                            corner = 5.dp,
                        )
                        SkeletonBlock(
                            modifier = Modifier
                                .fillMaxWidth(if (index % 2 == 0) 0.34f else 0.44f)
                                .height(13.dp),
                            color = color,
                            corner = 4.dp,
                        )
                    }
                    SkeletonBlock(
                        modifier = Modifier.size(28.dp),
                        color = color,
                        corner = 14.dp,
                    )
                }
            }
        }
    }
}

@Composable
private fun LocalMusicPermissionState(
    onRequestPermission: () -> Unit,
    isDarkTheme: Boolean,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    Column(
        modifier = modifier.padding(horizontal = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        NekoIcon(
            drawableRes = R.drawable.music,
            contentDescription = null,
            tint = RoseRed,
            modifier = Modifier.size(48.dp),
        )
        Spacer(modifier = Modifier.height(14.dp))
        Text(
            text = androidx.compose.ui.res.stringResource(R.string.local_music_permission_title),
            color = if (isDarkTheme) Color(0xFFF0F0F5).copy(alpha = 0.95f) else scheme.onSurface,
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold,
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = androidx.compose.ui.res.stringResource(R.string.local_music_permission_message),
            color = if (isDarkTheme) Color(0xFFB8B8D1).copy(alpha = 0.78f) else scheme.onSurfaceVariant,
            fontSize = 14.sp,
            lineHeight = 20.sp,
        )
        Spacer(modifier = Modifier.height(18.dp))
        Button(
            onClick = onRequestPermission,
            colors = ButtonDefaults.buttonColors(containerColor = RoseRed),
            shape = RoundedCornerShape(18.dp),
        ) {
            Text(text = androidx.compose.ui.res.stringResource(R.string.authorize))
        }
    }
}

@Composable
private fun LocalMusicEmptyState(
    isSearching: Boolean,
    isDarkTheme: Boolean,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    Box(
        modifier = modifier,
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = if (isSearching) {
                androidx.compose.ui.res.stringResource(R.string.no_related_songs)
            } else {
                androidx.compose.ui.res.stringResource(R.string.local_music_empty)
            },
            color = if (isDarkTheme) Color(0xFFB8B8D1).copy(alpha = 0.82f) else scheme.onSurfaceVariant,
            fontSize = 16.sp,
        )
    }
}

@Composable
private fun LocalMusicErrorState(
    message: String,
    onRetry: () -> Unit,
    isDarkTheme: Boolean,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    Column(
        modifier = modifier.padding(horizontal = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            text = message,
            color = if (isDarkTheme) Color(0xFFB8B8D1).copy(alpha = 0.82f) else scheme.onSurfaceVariant,
            fontSize = 16.sp,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        )
        Spacer(modifier = Modifier.height(14.dp))
        Button(
            onClick = onRetry,
            colors = ButtonDefaults.buttonColors(containerColor = RoseRed),
            shape = RoundedCornerShape(18.dp),
        ) {
            Text(text = androidx.compose.ui.res.stringResource(R.string.retry))
        }
    }
}

private fun formatDurationSeconds(seconds: Int): String {
    if (seconds <= 0) return ""
    val minutes = seconds / 60
    val remain = seconds % 60
    return "%d:%02d".format(minutes, remain)
}

private fun buildPrimaryLocalMeta(music: Music): String {
    return listOf(
        music.artist,
        music.album,
        formatDurationSeconds(music.duration),
    ).filter { it.isNotBlank() }.joinToString(" · ")
}

private fun buildSecondaryLocalMeta(music: Music): String {
    val track = listOfNotNull(
        music.discNumber?.takeIf { it.isNotBlank() }?.let { "D$it" },
        music.trackNumber?.takeIf { it.isNotBlank() }?.let { "#$it" },
    ).joinToString(" ")
    return listOf(
        music.year.orEmpty(),
        music.genre.orEmpty(),
        music.albumArtist?.takeIf { it != music.artist }.orEmpty(),
        music.composer?.takeIf { it != music.artist }.orEmpty(),
        track,
        if (music.lrc) "LRC" else "",
    ).filter { it.isNotBlank() }.joinToString(" · ")
}
