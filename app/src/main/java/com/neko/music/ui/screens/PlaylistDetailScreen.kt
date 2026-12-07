package com.neko.music.ui.screens

import com.neko.music.ui.icons.NekoIcon

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import com.neko.music.debug.NekoLog as Log
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import com.neko.music.ui.theme.isAppDarkTheme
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
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import com.kyant.backdrop.backdrops.LayerBackdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.neko.music.ui.components.GlassSurface
import com.neko.music.ui.components.NekoListSkeleton
import com.neko.music.ui.components.SkeletonBlock
import com.neko.music.ui.components.rememberSkeletonPulse
import com.neko.music.ui.components.LiquidGlassDefaults
import com.neko.music.ui.components.LocalLiquidLayerBackdrop
import com.neko.music.ui.components.NekoAdaptivePageContent
import com.neko.music.ui.components.NekoBasicTextField
import com.neko.music.ui.components.PlaylistDetailLiquidGlassParams
import com.neko.music.ui.components.ShareSheetLiquidSection
import com.neko.music.ui.components.PlaylistPageDarkTintOverlay
import com.neko.music.ui.components.rememberLiquidPageBackdrop
import com.neko.music.ui.components.AppPageBackgroundImage
import com.neko.music.ui.components.isLiquidGlassEffectActive
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ripple
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import com.neko.music.R
import com.neko.music.ads.NekoBannerAd
import com.neko.music.data.api.FavoriteApi
import com.neko.music.data.api.PlaylistApi
import com.neko.music.data.api.PlaylistMusic
import com.neko.music.data.api.PlaylistMusicListResponse
import com.neko.music.data.api.PlaylistResponse
import com.neko.music.data.manager.TokenManager
import com.neko.music.data.model.Music
import com.neko.music.ui.theme.RoseRed
import com.neko.music.ui.theme.SakuraPink
import com.neko.music.util.DownloadHelper
import com.neko.music.util.UrlConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun PlaylistDetailScreen(
    playlistId: Int,
    playlistName: String,
    playlistCover: String?,
    playlistDescription: String = "",
    creatorNickname: String? = null,
    creatorUserId: Int? = null,
    isOwner: Boolean = true,
    onBackClick: () -> Unit,
    /** 点击歌单曲目时，将整张歌单加入播放列表，并从点击的曲目开始播放。 */
    onPlayAll: (List<PlaylistMusic>, Int) -> Unit,
    /** 「添加到播放列表」：将整张歌单追加到当前待播队列。 */
    onAddAllToPlaylist: (List<Music>) -> Unit = {},
    /** 「下一首播放」：加入播放列表并强制排在当前歌曲之后 */
    onPlayNext: (com.neko.music.data.model.Music) -> Unit = {},
    /** 单击曲目：加入待播列表并立即播放 */
    onMusicClick: (Music) -> Unit = {},
    /** 歌单批量编辑时请求宿主暂时隐藏底部迷你播放器与底栏，避免遮挡 */
    onPlaylistBatchModeChange: (inBatchEdit: Boolean) -> Unit = {}
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val tokenManager = remember { TokenManager(context) }
    val playlistApi = remember { PlaylistApi(tokenManager.getToken(), context) }
    val favoriteApi = remember { FavoriteApi(context) }

    var musicList by remember { mutableStateOf<List<PlaylistMusic>>(emptyList()) }
    var isLoading by remember { mutableStateOf(true) }
    var errorMessage by remember { mutableStateOf("") }
    var actualCreatorNickname by remember { mutableStateOf<String?>(null) }
    var actualCreatorUserId by remember { mutableStateOf<Int?>(null) }
    
    var currentDescription by remember { mutableStateOf(playlistDescription) }
    
    var showEditDescriptionDialog by remember { mutableStateOf(false) }
    var editingDescription by remember { mutableStateOf(playlistDescription) }
    var showShareDialog by remember { mutableStateOf(false) }
    
    var isFavorited by remember { mutableStateOf(false) }
    var isCheckingFavorite by remember { mutableStateOf(true) }

    var batchMode by remember { mutableStateOf(false) }
    var selectedIds by remember { mutableStateOf<Set<Int>>(emptySet()) }
    var showBatchDeleteConfirm by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }

    LaunchedEffect(playlistId) {
        batchMode = false
        selectedIds = emptySet()
        searchQuery = ""
        try {
            isLoading = true
            isCheckingFavorite = true
            
            // 先获取歌单详情（包含创建者信息）
            val detailResponse: PlaylistResponse = playlistApi.getPlaylistDetail(playlistId)
            Log.d("PlaylistDetailScreen", "歌单详情: playlist=${detailResponse.playlist}")
            if (detailResponse.success && detailResponse.playlist != null) {
                actualCreatorNickname = detailResponse.playlist.creator?.displayName
                actualCreatorUserId = detailResponse.playlist.creator?.id ?: detailResponse.playlist.userId
                Log.d("PlaylistDetailScreen", "创建者: nickname=$actualCreatorNickname, userId=$actualCreatorUserId")
            }
            
            // 再获取歌单音乐列表
            val musicResponse: PlaylistMusicListResponse = playlistApi.getPlaylistMusic(playlistId)
            Log.d("PlaylistDetailScreen", "加载歌单音乐: playlistId=$playlistId, success=${musicResponse.success}")
            if (musicResponse.success) {
                musicList = musicResponse.musicList ?: emptyList()
                Log.d("PlaylistDetailScreen", "加载到${musicList.size}首音乐")
            } else {
                errorMessage = musicResponse.message
            }
            
            // 检查收藏状态（仅当不是自己的歌单时）
            val currentUserId = tokenManager.getUserId()
            if (currentUserId != -1 && actualCreatorUserId != currentUserId) {
                val token = tokenManager.getToken()
                if (token != null) {
                    isFavorited = favoriteApi.isPlaylistFavorited(token, playlistId)
                }
            }
        } catch (e: Exception) {
            Log.e("PlaylistDetailScreen", "加载歌单音乐失败", e)
            errorMessage = context.getString(R.string.load_failed_msg, e.message ?: "")
        } finally {
            isLoading = false
            isCheckingFavorite = false
        }
    }

    val coverUrl = remember(playlistCover, musicList) {
        if (!playlistCover.isNullOrEmpty()) {
            // 如果 playlistCover 已经是完整 URL，直接使用；否则拼接
            if (playlistCover.startsWith("http")) {
                playlistCover
            } else {
                UrlConfig.buildFullUrl(playlistCover)
            }
        } else {
            val firstMusic = musicList.firstOrNull()
            if (firstMusic != null) {
                UrlConfig.getMusicCoverUrl(firstMusic.id)
            } else {
                UrlConfig.getDefaultAvatarUrl()
            }
        }
    }
    val filteredMusicList = remember(musicList, searchQuery) {
        val query = searchQuery.trim()
        if (query.isEmpty()) {
            musicList.withIndex().toList()
        } else {
            musicList.withIndex().filter { (_, music) ->
                music.title.contains(query, ignoreCase = true) ||
                    music.artist.contains(query, ignoreCase = true) ||
                    music.album.contains(query, ignoreCase = true)
            }
        }
    }
    // 判断是否是自己的歌单
    val isOwnPlaylist = tokenManager.getUserId() == actualCreatorUserId
    val listState = rememberLazyListState()
    val collapseDistancePx = with(LocalDensity.current) { 140.dp.toPx() }
    val collapseTarget by remember(listState, collapseDistancePx) {
        derivedStateOf {
            if (listState.firstVisibleItemIndex > 0) {
                1f
            } else {
                (listState.firstVisibleItemScrollOffset / collapseDistancePx).coerceIn(0f, 1f)
            }
        }
    }
    val collapseProgress by animateFloatAsState(
        targetValue = collapseTarget,
        animationSpec = tween(durationMillis = 140),
        label = "playlist_header_collapse",
    )
    val coverSize = lerp(120.dp, 60.dp, collapseProgress)
    val headerGap = lerp(16.dp, 6.dp, collapseProgress)

    LaunchedEffect(searchQuery) {
        if (filteredMusicList.isNotEmpty()) {
            listState.scrollToItem(0)
        }
    }

    BackHandler(enabled = batchMode) {
        batchMode = false
        selectedIds = emptySet()
    }

    LaunchedEffect(batchMode, isOwnPlaylist) {
        onPlaylistBatchModeChange(batchMode && isOwnPlaylist)
    }

    // 收藏/取消收藏歌单的函数
    val toggleFavorite: () -> Unit = {
        scope.launch {
            try {
                val token = tokenManager.getToken()
                if (token != null) {
                    val response = if (isFavorited) {
                        favoriteApi.removeFavoritePlaylist(token, playlistId)
                    } else {
                        favoriteApi.addFavoritePlaylist(token, playlistId)
                    }
                    
                    if (response.success) {
                        isFavorited = !isFavorited
                        android.widget.Toast.makeText(
                            context,
                            if (isFavorited) context.getString(R.string.add_to_favorites_success) else context.getString(R.string.remove_from_favorites_success),
                            android.widget.Toast.LENGTH_SHORT
                        ).show()
                    } else {
                        android.widget.Toast.makeText(
                            context,
                            response.message,
                            android.widget.Toast.LENGTH_SHORT
                        ).show()
                    }
                }
            } catch (e: Exception) {
                android.widget.Toast.makeText(
                    context,
                    context.getString(R.string.operation_failed_msg, e.message ?: ""),
                    android.widget.Toast.LENGTH_SHORT
                ).show()
            }
        }
    }

    // 移除音乐（单次请求，musicIds 仅含一首）
    val removeMusic: (PlaylistMusic) -> Unit = { music ->
        scope.launch {
            try {
                val token = tokenManager.getToken()
                if (token != null) {
                    val response = playlistApi.removeMusicsFromPlaylist(playlistId, listOf(music.id))
                    val removedCount = response.removedCount ?: 0
                    val anyRemoved = response.success || removedCount > 0
                    if (anyRemoved) {
                        val failed = response.failedMusicIds?.size ?: 0
                        val toastText = when {
                            response.success && failed == 0 ->
                                context.getString(R.string.removed_from_playlist_success)
                            removedCount > 0 && failed > 0 ->
                                context.getString(R.string.playlist_batch_delete_partial, removedCount, failed)
                            response.message.isNotBlank() -> response.message
                            else -> context.getString(R.string.removed_from_playlist_success)
                        }
                        android.widget.Toast.makeText(
                            context,
                            toastText,
                            android.widget.Toast.LENGTH_SHORT
                        ).show()
                        val newResponse: PlaylistMusicListResponse = playlistApi.getPlaylistMusic(playlistId)
                        if (newResponse.success) {
                            musicList = newResponse.musicList ?: emptyList()
                        }
                    } else {
                        android.widget.Toast.makeText(
                            context,
                            response.message.ifBlank { context.getString(R.string.remove_from_playlist_failed, "") },
                            android.widget.Toast.LENGTH_SHORT
                        ).show()
                    }
                }
            } catch (e: Exception) {
                android.widget.Toast.makeText(
                    context,
                    context.getString(R.string.remove_from_playlist_failed, e.message ?: ""),
                    android.widget.Toast.LENGTH_SHORT
                ).show()
            }
        }
    }

    val performBatchRemove: () -> Unit = removeBatchLabel@{
        if (selectedIds.isEmpty()) return@removeBatchLabel
        scope.launch {
            try {
                val token = tokenManager.getToken()
                if (token != null) {
                    val ids = selectedIds.toList()
                    val response = playlistApi.removeMusicsFromPlaylist(playlistId, ids)
                    val removedCount = response.removedCount ?: 0
                    val failed = response.failedMusicIds?.size ?: 0
                    val anyRemoved = response.success || removedCount > 0
                    if (anyRemoved) {
                        val newResponse: PlaylistMusicListResponse = playlistApi.getPlaylistMusic(playlistId)
                        if (newResponse.success) {
                            musicList = newResponse.musicList ?: emptyList()
                        }
                        val toastText = when {
                            response.success && failed == 0 ->
                                context.getString(R.string.removed_from_playlist_success)
                            removedCount > 0 && failed > 0 ->
                                context.getString(R.string.playlist_batch_delete_partial, removedCount, failed)
                            response.message.isNotBlank() -> response.message
                            else -> context.getString(R.string.removed_from_playlist_success)
                        }
                        android.widget.Toast.makeText(
                            context,
                            toastText,
                            android.widget.Toast.LENGTH_SHORT
                        ).show()
                    } else {
                        android.widget.Toast.makeText(
                            context,
                            response.message.ifBlank { context.getString(R.string.remove_from_playlist_failed, "") },
                            android.widget.Toast.LENGTH_SHORT
                        ).show()
                    }
                    batchMode = false
                    selectedIds = emptySet()
                    showBatchDeleteConfirm = false
                } else {
                    showBatchDeleteConfirm = false
                }
            } catch (e: Exception) {
                android.widget.Toast.makeText(
                    context,
                    context.getString(R.string.remove_from_playlist_failed, e.message ?: ""),
                    android.widget.Toast.LENGTH_SHORT
                ).show()
                batchMode = false
                selectedIds = emptySet()
                showBatchDeleteConfirm = false
            }
        }
    }

    val scheme = MaterialTheme.colorScheme
    val liquidGlass = LiquidGlassDefaults.playlistDetail
    val pageBackdrop = rememberLiquidPageBackdrop(scheme.background)
    val isDarkTheme = isAppDarkTheme()

    Box(modifier = Modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .layerBackdrop(pageBackdrop)
        ) {
            AppPageBackgroundImage(
                modifier = Modifier.fillMaxSize(),
            )
            PlaylistPageDarkTintOverlay(enabled = isDarkTheme)
        }

        CompositionLocalProvider(LocalLiquidLayerBackdrop provides pageBackdrop) {
            NekoAdaptivePageContent {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .statusBarsPadding()
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(56.dp)
                            .padding(horizontal = 8.dp),
                        contentAlignment = Alignment.CenterStart
                    ) {
                        IconButton(
                            onClick = onBackClick,
                            modifier = Modifier.size(48.dp)
                        ) {
                            NekoIcon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = "返回",
                                tint = if (isDarkTheme) {
                                    Color(0xFFB8B8D1).copy(alpha = 0.9f)
                                } else {
                                    Color.Black
                                }
                            )
                        }

                        Box(
                            modifier = Modifier.fillMaxWidth(),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = playlistName,
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (isDarkTheme) {
                                    Color(0xFFF0F0F5).copy(alpha = 0.95f)
                                } else {
                                    Color.Black
                                },
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        Row(
                            modifier = Modifier.align(Alignment.CenterEnd),
                            horizontalArrangement = Arrangement.spacedBy(0.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (isOwnPlaylist) {
                                TextButton(
                                    onClick = {
                                        batchMode = !batchMode
                                        if (batchMode) {
                                            searchQuery = ""
                                        } else {
                                            selectedIds = emptySet()
                                        }
                                    },
                                    modifier = Modifier.padding(end = 2.dp)
                                ) {
                                    Text(
                                        text = if (batchMode) {
                                            stringResource(id = R.string.playlist_batch_done)
                                        } else {
                                            stringResource(id = R.string.playlist_batch_mode)
                                        },
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = if (isDarkTheme) {
                                            Color(0xFFB8B8D1).copy(alpha = 0.95f)
                                        } else {
                                            Color(0xFF2C2C2C)
                                        }
                                    )
                                }
                            }

                            if (!isOwnPlaylist && !isCheckingFavorite) {
                                IconButton(
                                    onClick = toggleFavorite,
                                    modifier = Modifier.size(48.dp)
                                ) {
                                    NekoIcon(
                                        drawableRes = if (isFavorited) R.drawable.ic_favorite_filled else R.drawable.ic_favorite_border,
                                        contentDescription = if (isFavorited) "取消收藏" else "收藏",
                                        tint = RoseRed
                                    )
                                }
                            }

                            IconButton(
                                onClick = { showShareDialog = true },
                                modifier = Modifier.size(48.dp)
                            ) {
                                NekoIcon(
                                    imageVector = Icons.Default.Share,
                                    contentDescription = stringResource(id = R.string.share_playlist),
                                    tint = if (isDarkTheme) {
                                        Color(0xFFB8B8D1).copy(alpha = 0.92f)
                                    } else {
                                        Color(0xFF2C2C2C)
                                    }
                                )
                            }
                        }
                    }

                    Column {
                        Spacer(modifier = Modifier.height(8.dp))
                        PlaylistSearchBar(
                            query = searchQuery,
                            onQueryChange = { searchQuery = it },
                            liquidGlass = liquidGlass,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp)
                        )
                    }

                    if (isLoading) {
                        PlaylistDetailHeaderSkeleton(
                            modifier = Modifier.fillMaxWidth(),
                        )
                    } else {
                    Spacer(modifier = Modifier.height(headerGap))

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(coverSize)
                                .clip(RoundedCornerShape(12.dp))
                                .background(
                                    if (isDarkTheme) {
                                        Color(0xFF252545).copy(alpha = 0.6f)
                                    } else {
                                        Color(0xFFF5F5F5)
                                    }
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            AsyncImage(
                                model = ImageRequest.Builder(LocalContext.current)
                                    .data(coverUrl)
                                    .crossfade(true)
                                    .build(),
                                contentDescription = "歌单封面",
                                modifier = Modifier.fillMaxSize(),
                                contentScale = ContentScale.Crop,
                                placeholder = painterResource(R.drawable.music),
                                error = painterResource(R.drawable.music)
                            )
                        }

                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.Center
                        ) {
                            Text(
                                text = stringResource(
                                    id = R.string.songs_count_label,
                                    musicList.size
                                ),
                                fontSize = (14f - 2f * collapseProgress).sp,
                                color = if (isDarkTheme) {
                                    Color(0xFFB8B8D1).copy(alpha = 0.8f)
                                } else {
                                    Color.Gray
                                }
                            )

                            AnimatedVisibility(
                                visible = collapseProgress < 0.62f,
                                enter = fadeIn(tween(160)) +
                                    expandVertically(
                                        animationSpec = tween(200),
                                        expandFrom = Alignment.Top,
                                    ),
                                exit = fadeOut(tween(120)) +
                                    shrinkVertically(
                                        animationSpec = tween(200),
                                        shrinkTowards = Alignment.Top,
                                    ),
                            ) {
                                Column {
                                    if (currentDescription.isNotEmpty()) {
                                        Spacer(modifier = Modifier.height(6.dp))
                                        Text(
                                            text = currentDescription,
                                            fontSize = 13.sp,
                                            color = if (isDarkTheme) {
                                                Color(0xFFB8B8D1).copy(alpha = 0.8f)
                                            } else {
                                                Color.Gray
                                            },
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.clickable {
                                                editingDescription = currentDescription
                                                showEditDescriptionDialog = true
                                            }
                                        )
                                    } else {
                                        Spacer(modifier = Modifier.height(6.dp))
                                        Text(
                                            text = stringResource(id = R.string.no_description_click_to_edit),
                                            fontSize = 13.sp,
                                            color = if (isDarkTheme) {
                                                Color(0xFFB8B8D1).copy(alpha = 0.8f)
                                            } else {
                                                Color.Gray
                                            },
                                            modifier = Modifier.clickable {
                                                editingDescription = ""
                                                showEditDescriptionDialog = true
                                            }
                                        )
                                    }

                                    val displayCreatorNickname = actualCreatorNickname ?: creatorNickname
                                    val displayCreatorUserId = actualCreatorUserId ?: creatorUserId

                                    if (displayCreatorUserId != null && displayCreatorUserId != -1) {
                                        Spacer(modifier = Modifier.height(8.dp))
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            AsyncImage(
                                                model = ImageRequest.Builder(LocalContext.current)
                                                    .data(UrlConfig.getUserAvatarUrl(displayCreatorUserId))
                                                    .crossfade(true)
                                                    .build(),
                                                contentDescription = "创建者头像",
                                                modifier = Modifier
                                                    .size(20.dp)
                                                    .clip(CircleShape),
                                                placeholder = painterResource(R.drawable.user),
                                                error = painterResource(R.drawable.user)
                                            )
                                            Text(
                                                text = if (displayCreatorNickname != null)
                                                    stringResource(
                                                        id = R.string.creator_info,
                                                        displayCreatorNickname
                                                    )
                                                else
                                                    stringResource(
                                                        id = R.string.creator_id_info,
                                                        displayCreatorUserId
                                                    ),
                                                fontSize = 12.sp,
                                                color = if (isDarkTheme) {
                                                    Color(0xFFB8B8D1).copy(alpha = 0.8f)
                                                } else {
                                                    Color.Gray
                                                }
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    AnimatedVisibility(
                        visible = collapseProgress < 0.48f,
                        enter = fadeIn(tween(160)) +
                            expandVertically(animationSpec = tween(200), expandFrom = Alignment.Top),
                        exit = fadeOut(tween(120)) +
                            shrinkVertically(animationSpec = tween(200), shrinkTowards = Alignment.Top),
                    ) {
                        Column {
                            Spacer(modifier = Modifier.height(16.dp))

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Button(
                                    onClick = {
                                        if (musicList.isNotEmpty()) {
                                            onPlayAll(musicList, 0)
                                        }
                                    },
                                    enabled = musicList.isNotEmpty(),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(42.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = scheme.primary,
                                        contentColor = scheme.onPrimary,
                                        disabledContainerColor = scheme.primary.copy(alpha = 0.38f),
                                        disabledContentColor = scheme.onPrimary.copy(alpha = 0.38f),
                                    ),
                                    shape = RoundedCornerShape(21.dp),
                                    contentPadding = PaddingValues(horizontal = 12.dp)
                                ) {
                                    NekoIcon(
                                        imageVector = Icons.Default.PlayArrow,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(5.dp))
                                    Text(
                                        text = stringResource(id = R.string.play_all),
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }

                                PlaylistAddToQueueButton(
                                    enabled = musicList.isNotEmpty(),
                                    onClick = {
                                        onAddAllToPlaylist(musicList.map { it.toLocalMusic() })
                                    },
                                    liquidGlass = liquidGlass,
                                    modifier = Modifier.weight(1f)
                                )
                            }

                            Spacer(modifier = Modifier.height(20.dp))
                        }
                    }

                    }

                    if (isLoading) {
                        NekoListSkeleton(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f),
                            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 40.dp),
                            itemCount = 5,
                        )
                    } else if (errorMessage.isNotEmpty()) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 40.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = errorMessage,
                                fontSize = 16.sp,
                                color = if (isDarkTheme) {
                                    Color(0xFFB8B8D1).copy(alpha = 0.8f)
                                } else {
                                    Color.Gray
                                }
                            )
                        }
                    } else if (musicList.isEmpty()) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 40.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = stringResource(id = R.string.no_songs),
                                fontSize = 16.sp,
                                color = if (isDarkTheme) {
                                    Color(0xFFB8B8D1).copy(alpha = 0.8f)
                                } else {
                                    Color.Gray
                                }
                            )
                        }
                    } else if (filteredMusicList.isEmpty()) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 40.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = stringResource(id = R.string.no_search_results),
                                fontSize = 16.sp,
                                color = if (isDarkTheme) {
                                    Color(0xFFB8B8D1).copy(alpha = 0.8f)
                                } else {
                                    Color.Gray
                                }
                            )
                        }
                    } else {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f)
                        ) {
                            LazyColumn(
                                state = listState,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .weight(1f),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                                contentPadding = PaddingValues(
                                    start = 16.dp,
                                    end = 16.dp,
                                    top = 16.dp,
                                    bottom = if (isOwnPlaylist && batchMode) 108.dp else 150.dp
                                )
                            ) {
                                itemsIndexed(
                                    items = filteredMusicList,
                                    key = { _, indexedMusic -> indexedMusic.value.id }
                                ) { _, indexedMusic ->
                                    val music = indexedMusic.value
                                    val index = indexedMusic.index
                                    PlaylistMusicItem(
                                        music = music,
                                        position = index + 1,
                                        selectionMode = batchMode && isOwnPlaylist,
                                        selected = selectedIds.contains(music.id),
                                        onToggleSelect = {
                                            selectedIds =
                                                if (music.id in selectedIds) selectedIds - music.id
                                                else selectedIds + music.id
                                        },
                                        onClick = { onMusicClick(music.toLocalMusic()) },
                                        onPlayNext = { onPlayNext(music.toLocalMusic()) },
                                        onRemove = { removeMusic(music) },
                                        showDeleteButton = isOwner && !batchMode,
                                        liquidGlass = liquidGlass,
                                    )
                                }
                                item(key = "playlist-detail-banner") {
                                    NekoBannerAd(modifier = Modifier.fillMaxWidth())
                                }
                            }
                            if (isOwnPlaylist && batchMode) {
                                val batchBarShape = RoundedCornerShape(
                                    topStart = liquidGlass.batchDockTopCornerDp,
                                    topEnd = liquidGlass.batchDockTopCornerDp,
                                )
                                GlassSurface(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .windowInsetsPadding(WindowInsets.navigationBars),
                                    shape = batchBarShape,
                                    backgroundAlpha = if (isDarkTheme) {
                                        liquidGlass.batchDockBackgroundAlphaDark
                                    } else {
                                        liquidGlass.batchDockBackgroundAlphaLight
                                    },
                                    borderAlpha = if (isDarkTheme) {
                                        liquidGlass.batchDockBorderAlphaDark
                                    } else {
                                        liquidGlass.batchDockBorderAlphaLight
                                    },
                                    highlightAlpha = if (isDarkTheme) {
                                        liquidGlass.batchDockHighlightAlphaDark
                                    } else {
                                        liquidGlass.batchDockHighlightAlphaLight
                                    },
                                    borderColor = if (isDarkTheme) {
                                        SakuraPink.copy(alpha = liquidGlass.batchDockDarkBorderSakuraAlpha)
                                    } else {
                                        scheme.outline
                                    },
                                    liquidBlur = liquidGlass.batchDockLiquidBlur,
                                    liquidLensHeight = liquidGlass.batchDockLiquidLensHeight,
                                    liquidLensAmount = liquidGlass.batchDockLiquidLensAmount,
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 12.dp, vertical = 10.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        TextButton(
                                            onClick = {
                                                selectedIds =
                                                    if (selectedIds.size == musicList.size) {
                                                        emptySet()
                                                    } else {
                                                        musicList.map { it.id }.toSet()
                                                    }
                                            },
                                            colors = ButtonDefaults.textButtonColors(
                                                containerColor = Color.Transparent,
                                                contentColor = RoseRed
                                            )
                                        ) {
                                            Text(
                                                text = if (selectedIds.size == musicList.size) {
                                                    stringResource(id = R.string.playlist_batch_clear_selection)
                                                } else {
                                                    stringResource(id = R.string.playlist_batch_select_all)
                                                },
                                                fontSize = 15.sp,
                                                fontWeight = FontWeight.Medium
                                            )
                                        }
                                        Row(
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            TextButton(
                                                onClick = {
                                                    if (selectedIds.isEmpty()) return@TextButton
                                                    val targets =
                                                        musicList.filter { it.id in selectedIds }
                                                    scope.launch {
                                                        val appCtx = context.applicationContext
                                                        val (total, fails) = withContext(Dispatchers.IO) {
                                                            val helper = DownloadHelper(appCtx)
                                                            var failCount = 0
                                                            for (pm in targets) {
                                                                val model = Music(
                                                                    pm.id,
                                                                    pm.title,
                                                                    pm.artist,
                                                                    pm.coverPath ?: "",
                                                                    pm.duration,
                                                                    "",
                                                                    "",
                                                                    0,
                                                                    ""
                                                                )
                                                                try {
                                                                    val r =
                                                                        helper.downloadMusicWithLyrics(model)
                                                                    if (r.isFailure) failCount++
                                                                } catch (_: Exception) {
                                                                    failCount++
                                                                }
                                                            }
                                                            targets.size to failCount
                                                        }
                                                        val msg = when {
                                                            fails == 0 ->
                                                                context.getString(
                                                                    R.string.playlist_batch_download_all_ok,
                                                                    total
                                                                )
                                                            fails == total ->
                                                                context.getString(
                                                                    R.string.playlist_batch_download_all_fail,
                                                                    total
                                                                )
                                                            else ->
                                                                context.getString(
                                                                    R.string.playlist_batch_download_partial,
                                                                    total - fails,
                                                                    fails
                                                                )
                                                        }
                                                        Toast.makeText(
                                                            context,
                                                            msg,
                                                            Toast.LENGTH_SHORT
                                                        ).show()
                                                    }
                                                },
                                                enabled = selectedIds.isNotEmpty(),
                                                colors = ButtonDefaults.textButtonColors(
                                                    containerColor = Color.Transparent,
                                                    contentColor = RoseRed,
                                                    disabledContentColor = RoseRed.copy(alpha = 0.35f)
                                                )
                                            ) {
                                                Text(
                                                    text = stringResource(
                                                        id = R.string.playlist_batch_download,
                                                        selectedIds.size
                                                    ),
                                                    fontSize = 15.sp,
                                                    fontWeight = FontWeight.Medium
                                                )
                                            }
                                            Button(
                                                onClick = {
                                                    if (selectedIds.isNotEmpty()) {
                                                        showBatchDeleteConfirm = true
                                                    }
                                                },
                                                enabled = selectedIds.isNotEmpty(),
                                                colors = ButtonDefaults.buttonColors(
                                                    containerColor = RoseRed,
                                                    disabledContainerColor = RoseRed.copy(alpha = 0.35f)
                                                ),
                                                shape = RoundedCornerShape(20.dp)
                                            ) {
                                                Text(
                                                    text = stringResource(
                                                        id = R.string.playlist_batch_delete,
                                                        selectedIds.size
                                                    ),
                                                    color = Color.White,
                                                    fontSize = 15.sp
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

        if (showShareDialog) {
            PlaylistShareSheet(
                playlistName = playlistName,
                playlistId = playlistId,
                liquidBackdrop = pageBackdrop,
                liquidGlass = liquidGlass,
                onDismiss = { showShareDialog = false },
            )
        }

        if (showBatchDeleteConfirm) {
            PlaylistBatchDeleteGlassDialog(
                selectedCount = selectedIds.size,
                pageBackdrop = pageBackdrop,
                liquidGlass = liquidGlass,
                onDismiss = { showBatchDeleteConfirm = false },
                onConfirm = { performBatchRemove() },
            )
        }

        if (showEditDescriptionDialog) {
            AlertDialog(
                onDismissRequest = { showEditDescriptionDialog = false },
                title = {
                    Text(
                        text = stringResource(id = R.string.edit_description),
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (isDarkTheme) {
                            Color(0xFFF0F0F5).copy(alpha = 0.95f)
                        } else {
                            Color.Black
                        }
                    )
                },
                text = {
                    OutlinedTextField(
                        value = editingDescription,
                        onValueChange = { editingDescription = it },
                        placeholder = { 
                            Text(
                                stringResource(id = R.string.enter_description),
                                color = if (isDarkTheme) {
                                    Color(0xFFB8B8D1).copy(alpha = 0.6f)
                                } else {
                                    Color.Gray
                                }
                            )
                        },
                        singleLine = false,
                        maxLines = 4,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(120.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = RoseRed,
                            unfocusedBorderColor = if (isDarkTheme) {
                                Color(0xFFB8B8D1).copy(alpha = 0.5f)
                            } else {
                                Color.Gray
                            },
                            cursorColor = RoseRed,
                            focusedTextColor = if (isDarkTheme) {
                                Color(0xFFF0F0F5).copy(alpha = 0.95f)
                            } else {
                                Color.Black
                            },
                            unfocusedTextColor = if (isDarkTheme) {
                                Color(0xFFF0F0F5).copy(alpha = 0.95f)
                            } else {
                                Color.Black
                            }
                        )
                    )
                },
                confirmButton = {
                    Button(
                        onClick = {
                            scope.launch {
                                try {
                                    val token = tokenManager.getToken()
                                    if (token != null) {
                                        val response = playlistApi.updatePlaylist(playlistId, playlistName, editingDescription)
                                        if (response.success) {
                                            currentDescription = editingDescription
                                            android.widget.Toast.makeText(
                                                context,
                                                context.getString(R.string.description_updated_success),
                                                android.widget.Toast.LENGTH_SHORT
                                            ).show()
                                            showEditDescriptionDialog = false
                                        } else {
                                            android.widget.Toast.makeText(
                                                context,
                                                response.message,
                                                android.widget.Toast.LENGTH_SHORT
                                            ).show()
                                        }
                                    }
                                } catch (e: Exception) {
                                    android.widget.Toast.makeText(
                                        context,
                                        context.getString(R.string.description_update_failed_msg, e.message ?: ""),
                                        android.widget.Toast.LENGTH_SHORT
                                    ).show()
                                }
                            }
                        },
                        enabled = editingDescription != currentDescription,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = RoseRed
                        )
                    ) {
                        Text(
                            stringResource(id = R.string.confirm),
                            color = if (isDarkTheme) {
                                Color.White.copy(alpha = 0.95f)
                            } else {
                                Color.White
                            }
                        )
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showEditDescriptionDialog = false }) {
                        Text(
                            stringResource(id = R.string.cancel),
                            color = if (isDarkTheme) {
                                Color(0xFFB8B8D1).copy(alpha = 0.8f)
                            } else {
                                Color.Gray
                            }
                        )
                    }
                }
            )
        }
    }
}

@Composable
private fun PlaylistBatchDeleteGlassDialog(
    selectedCount: Int,
    pageBackdrop: LayerBackdrop,
    liquidGlass: PlaylistDetailLiquidGlassParams,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    val isDarkTheme = isAppDarkTheme()
    val scheme = MaterialTheme.colorScheme
    BackHandler(onBack = onDismiss)
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            dismissOnBackPress = true,
            dismissOnClickOutside = true,
        ),
    ) {
        CompositionLocalProvider(LocalLiquidLayerBackdrop provides pageBackdrop) {
            Box(modifier = Modifier.fillMaxSize()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = liquidGlass.batchDialogScrimAlpha))
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = onDismiss,
                        ),
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 24.dp, vertical = 16.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    GlassSurface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = {},
                            ),
                        shape = RoundedCornerShape(liquidGlass.batchDialogCornerDp),
                        backgroundAlpha = if (isDarkTheme) {
                            liquidGlass.batchDockBackgroundAlphaDark
                        } else {
                            liquidGlass.batchDockBackgroundAlphaLight
                        },
                        borderAlpha = if (isDarkTheme) {
                            liquidGlass.batchDockBorderAlphaDark
                        } else {
                            liquidGlass.batchDockBorderAlphaLight
                        },
                        highlightAlpha = if (isDarkTheme) {
                            liquidGlass.batchDockHighlightAlphaDark
                        } else {
                            liquidGlass.batchDockHighlightAlphaLight
                        },
                        borderColor = if (isDarkTheme) {
                            SakuraPink.copy(alpha = liquidGlass.batchDockDarkBorderSakuraAlpha)
                        } else {
                            scheme.outline
                        },
                        liquidBlur = liquidGlass.batchDockLiquidBlur,
                        liquidLensHeight = liquidGlass.batchDockLiquidLensHeight,
                        liquidLensAmount = liquidGlass.batchDockLiquidLensAmount,
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 20.dp, vertical = 18.dp),
                        ) {
                            Text(
                                text = stringResource(
                                    id = R.string.playlist_batch_delete_confirm,
                                    selectedCount,
                                ),
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (isDarkTheme) {
                                    Color(0xFFF0F0F5).copy(alpha = 0.95f)
                                } else {
                                    scheme.onSurface
                                },
                            )
                            Spacer(modifier = Modifier.height(20.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.End,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                TextButton(
                                    onClick = onDismiss,
                                    colors = ButtonDefaults.textButtonColors(
                                        containerColor = Color.Transparent,
                                    ),
                                ) {
                                    Text(
                                        text = stringResource(id = R.string.cancel),
                                        color = if (isDarkTheme) {
                                            Color(0xFFB8B8D1).copy(alpha = 0.9f)
                                        } else {
                                            scheme.onSurfaceVariant
                                        },
                                        fontWeight = FontWeight.Medium,
                                    )
                                }
                                Spacer(modifier = Modifier.width(8.dp))
                                TextButton(
                                    onClick = onConfirm,
                                    colors = ButtonDefaults.textButtonColors(
                                        containerColor = Color.Transparent,
                                        contentColor = RoseRed,
                                    ),
                                ) {
                                    Text(
                                        text = stringResource(id = R.string.confirm),
                                        fontWeight = FontWeight.Medium,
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

@Composable
internal fun PlaylistShareSheet(
    playlistName: String,
    playlistId: Int,
    liquidBackdrop: LayerBackdrop,
    liquidGlass: PlaylistDetailLiquidGlassParams,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var sheetShown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { sheetShown = true }
    val scrimAlpha by animateFloatAsState(
        targetValue = if (sheetShown) 1f else 0f,
        animationSpec = tween(240, easing = FastOutSlowInEasing),
        label = "playlist_share_scrim",
    )
    BackHandler(onBack = onDismiss)
    val isDarkTheme = isAppDarkTheme()
    val scheme = MaterialTheme.colorScheme
    val shareLabelTint =
        if (isDarkTheme) Color.White.copy(alpha = 0.82f) else scheme.onSurfaceVariant
    val dividerColor = if (isDarkTheme) Color.White.copy(alpha = 0.1f) else scheme.outlineVariant
    val cancelTextColor = if (isDarkTheme) Color.White.copy(alpha = 0.8f) else scheme.onSurface
    val copyLinkIconColor = if (isDarkTheme) RoseRed.copy(alpha = 0.92f) else RoseRed

    fun shareText(): String =
        context.getString(R.string.share_playlist_text, playlistName, playlistId)

    // Dialog 独立窗口，叠在 MainActivity 迷你播放器/底栏之上；内层仍提供本页录屏供 Kyant 采样。
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            dismissOnBackPress = true,
            dismissOnClickOutside = true,
        ),
    ) {
        CompositionLocalProvider(LocalLiquidLayerBackdrop provides liquidBackdrop) {
            Box(modifier = Modifier.fillMaxSize()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.42f * scrimAlpha))
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = onDismiss,
                        ),
                )
                AnimatedVisibility(
                    visible = sheetShown,
                    enter = slideInVertically(
                        initialOffsetY = { it },
                        animationSpec = tween(280, easing = FastOutSlowInEasing),
                    ) + fadeIn(tween(240, easing = FastOutSlowInEasing)),
                    exit = slideOutVertically(
                        targetOffsetY = { it },
                        animationSpec = tween(220, easing = FastOutSlowInEasing),
                    ) + fadeOut(tween(180)),
                    modifier = Modifier
                        .widthIn(max = 840.dp)
                        .fillMaxWidth()
                        .align(Alignment.BottomCenter)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = {},
                        ),
                ) {
                    val panelShape = RoundedCornerShape(
                        topStart = liquidGlass.sharePanelTopCornerDp,
                        topEnd = liquidGlass.sharePanelTopCornerDp,
                    )
                    GlassSurface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .windowInsetsPadding(WindowInsets.navigationBars),
                        shape = panelShape,
                        backgroundAlpha = if (isDarkTheme) {
                            liquidGlass.sharePanelBackgroundAlphaDark
                        } else {
                            liquidGlass.sharePanelBackgroundAlphaLight
                        },
                        borderAlpha = if (isDarkTheme) {
                            liquidGlass.sharePanelBorderAlphaDark
                        } else {
                            liquidGlass.sharePanelBorderAlphaLight
                        },
                        highlightAlpha = if (isDarkTheme) {
                            liquidGlass.sharePanelHighlightAlphaDark
                        } else {
                            liquidGlass.sharePanelHighlightAlphaLight
                        },
                        borderColor = if (isDarkTheme) {
                            RoseRed.copy(alpha = liquidGlass.sharePanelDarkBorderRoseAlpha)
                        } else {
                            scheme.outline
                        },
                        liquidBlur = liquidGlass.sharePanelLiquidBlur,
                        liquidLensHeight = liquidGlass.sharePanelLiquidLensHeight,
                        liquidLensAmount = liquidGlass.sharePanelLiquidLensAmount,
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                        ) {
                            Text(
                                text = stringResource(id = R.string.share_playlist),
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (isDarkTheme) Color(0xFFF0F0F5).copy(alpha = 0.95f) else scheme.onSurface,
                                modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp),
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            ShareSheetLiquidSection(modifier = Modifier.padding(horizontal = 4.dp)) {
                                LazyRow(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 10.dp, vertical = 10.dp),
                                    horizontalArrangement = Arrangement.spacedBy(20.dp),
                                ) {
                                    item {
                                        ShareGridItem(
                                            iconRes = R.drawable.twitter,
                                            label = stringResource(id = R.string.share_to_twitter),
                                            color = Color(0xFF1DA1F2),
                                            labelColor = shareLabelTint,
                                            onClick = {
                                                val text = shareText()
                                                val encoded = java.net.URLEncoder.encode(text, "UTF-8")
                                                context.startActivity(
                                                    Intent(Intent.ACTION_VIEW).apply {
                                                        data = Uri.parse("https://twitter.com/intent/tweet?text=$encoded")
                                                    },
                                                )
                                                onDismiss()
                                            },
                                        )
                                    }
                                    item {
                                        ShareGridItem(
                                            iconRes = R.drawable.qq,
                                            label = stringResource(id = R.string.share_to_qq),
                                            color = Color(0xFF12B7F5),
                                            labelColor = shareLabelTint,
                                            onClick = {
                                                scope.launch {
                                                    onDismiss()
                                                    try {
                                                        val text = shareText()
                                                        val qqIntent = Intent(Intent.ACTION_SEND).apply {
                                                            type = "text/plain"
                                                            putExtra(Intent.EXTRA_TEXT, text)
                                                            setPackage("com.tencent.mobileqq")
                                                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                                        }
                                                        try {
                                                            context.startActivity(qqIntent)
                                                        } catch (_: Exception) {
                                                            Toast.makeText(
                                                                context,
                                                                context.getString(R.string.qq_not_installed),
                                                                Toast.LENGTH_SHORT,
                                                            ).show()
                                                        }
                                                    } catch (_: Exception) {
                                                        Toast.makeText(
                                                            context,
                                                            context.getString(R.string.share_failed),
                                                            Toast.LENGTH_SHORT,
                                                        ).show()
                                                    }
                                                }
                                            },
                                        )
                                    }
                                    item {
                                        ShareGridItem(
                                            iconRes = R.drawable.copy_link,
                                            label = stringResource(id = R.string.copy_link),
                                            color = copyLinkIconColor,
                                            labelColor = shareLabelTint,
                                            onClick = {
                                                val text = shareText()
                                                val clip = ClipData.newPlainText(
                                                    context.getString(R.string.playlist_link),
                                                    text,
                                                )
                                                val clipboard =
                                                    context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                                clipboard.setPrimaryClip(clip)
                                                Toast.makeText(
                                                    context,
                                                    context.getString(R.string.link_copied),
                                                    Toast.LENGTH_SHORT,
                                                ).show()
                                                onDismiss()
                                            },
                                        )
                                    }
                                }
                            }
                            Spacer(modifier = Modifier.height(8.dp))
                            HorizontalDivider(color = dividerColor)
                            TextButton(
                                onClick = onDismiss,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text(
                                    text = stringResource(id = R.string.cancel),
                                    fontSize = 17.sp,
                                    color = cancelTextColor,
                                    fontWeight = FontWeight.Medium,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun PlaylistSearchBar(
    query: String,
    onQueryChange: (String) -> Unit,
    liquidGlass: PlaylistDetailLiquidGlassParams,
    placeholder: String = stringResource(id = R.string.playlist_search_hint),
    modifier: Modifier = Modifier,
) {
    val isDarkTheme = isAppDarkTheme()
    val scheme = MaterialTheme.colorScheme
    val haptics = LocalHapticFeedback.current
    val useLiquidStyle = isLiquidGlassEffectActive(LocalLiquidLayerBackdrop.current)
    val textColor = scheme.onSurface
    val secondaryColor = scheme.onSurfaceVariant
    val fieldHeight = if (useLiquidStyle) 44.dp else 56.dp

    GlassSurface(
        modifier = modifier.height(fieldHeight),
        shape = RoundedCornerShape(22.dp),
        material3Shape = RoundedCornerShape(28.dp),
        material3Container = scheme.surfaceContainerHigh,
        material3BorderColor = scheme.outlineVariant,
        material3BorderWidth = 1.dp,
        backgroundAlpha = if (isDarkTheme) {
            liquidGlass.musicRowBackgroundAlphaDark
        } else {
            liquidGlass.musicRowBackgroundAlphaLight
        },
        borderAlpha = if (isDarkTheme) {
            liquidGlass.musicRowBorderAlphaDark
        } else {
            liquidGlass.musicRowBorderAlphaLight
        },
        highlightAlpha = if (isDarkTheme) {
            liquidGlass.musicRowHighlightAlphaDark
        } else {
            liquidGlass.musicRowHighlightAlphaLight
        },
        borderColor = if (isDarkTheme) Color.White else scheme.outline,
        liquidBlur = liquidGlass.musicRowLiquidBlur,
        liquidLensHeight = liquidGlass.musicRowLiquidLensHeight,
        liquidLensAmount = liquidGlass.musicRowLiquidLensAmount,
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(start = 14.dp, end = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            NekoIcon(
                imageVector = Icons.Default.Search,
                contentDescription = null,
                tint = secondaryColor,
                modifier = Modifier.size(20.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            NekoBasicTextField(
                value = query,
                onValueChange = onQueryChange,
                modifier = Modifier.weight(1f),
                textStyle = androidx.compose.ui.text.TextStyle(
                    fontSize = 14.sp,
                    color = textColor
                ),
                singleLine = true,
                cursorBrush = SolidColor(scheme.primary),
                decorationBox = { innerTextField ->
                    Box {
                        if (query.isEmpty()) {
                            Text(
                                text = placeholder,
                                fontSize = 14.sp,
                                color = secondaryColor,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        innerTextField()
                    }
                }
            )
            if (query.isNotEmpty()) {
                IconButton(
                    onClick = { onQueryChange("") },
                    modifier = Modifier.size(32.dp)
                ) {
                    NekoIcon(
                        imageVector = Icons.Default.Clear,
                        contentDescription = stringResource(id = R.string.clear),
                        tint = secondaryColor,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}

@Composable
internal fun PlaylistAddToQueueButton(
    enabled: Boolean,
    onClick: () -> Unit,
    liquidGlass: PlaylistDetailLiquidGlassParams,
    modifier: Modifier = Modifier,
) {
    val isDarkTheme = isAppDarkTheme()
    val scheme = MaterialTheme.colorScheme
    val haptics = LocalHapticFeedback.current
    val useLiquidStyle = isLiquidGlassEffectActive(LocalLiquidLayerBackdrop.current)
    val shape = RoundedCornerShape(21.dp)
    val contentColor = if (useLiquidStyle) {
        RoseRed.copy(alpha = if (enabled) 1f else 0.38f)
    } else {
        scheme.onSecondaryContainer.copy(alpha = if (enabled) 1f else 0.38f)
    }

    GlassSurface(
        modifier = modifier
            .height(42.dp)
            .clip(shape)
            .clickable(enabled = enabled) {
                haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                onClick()
            },
        shape = shape,
        material3Shape = RoundedCornerShape(20.dp),
        material3Container = scheme.secondaryContainer,
        backgroundAlpha = if (isDarkTheme) {
            liquidGlass.musicRowBackgroundAlphaDark
        } else {
            liquidGlass.musicRowBackgroundAlphaLight
        },
        borderAlpha = if (isDarkTheme) {
            liquidGlass.musicRowBorderAlphaDark
        } else {
            liquidGlass.musicRowBorderAlphaLight
        },
        highlightAlpha = if (isDarkTheme) {
            liquidGlass.musicRowHighlightAlphaDark
        } else {
            liquidGlass.musicRowHighlightAlphaLight
        },
        borderColor = if (isDarkTheme) Color.White else scheme.outline,
        liquidBlur = liquidGlass.musicRowLiquidBlur,
        liquidLensHeight = liquidGlass.musicRowLiquidLensHeight,
        liquidLensAmount = liquidGlass.musicRowLiquidLensAmount,
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 10.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            NekoIcon(
                imageVector = Icons.Default.Add,
                contentDescription = null,
                tint = contentColor,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(5.dp))
            Text(
                text = stringResource(id = R.string.playlist_add_to_queue),
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                color = contentColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun PlaylistDetailHeaderSkeleton(
    modifier: Modifier,
    coverSize: androidx.compose.ui.unit.Dp = 120.dp,
) {
    val color = MaterialTheme.colorScheme.onSurfaceVariant
    val pulse = rememberSkeletonPulse()
    Column(modifier = modifier) {
        Spacer(modifier = Modifier.height(16.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .alpha(pulse),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            SkeletonBlock(
                modifier = Modifier.size(coverSize),
                color = color,
                corner = 12.dp,
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(7.dp),
            ) {
                SkeletonBlock(
                    modifier = Modifier
                        .fillMaxWidth(0.34f)
                        .height(13.dp),
                    color = color,
                    corner = 4.dp,
                )
                SkeletonBlock(
                    modifier = Modifier
                        .fillMaxWidth(0.92f)
                        .height(11.dp),
                    color = color,
                    corner = 4.dp,
                )
                SkeletonBlock(
                    modifier = Modifier
                        .fillMaxWidth(0.68f)
                        .height(11.dp),
                    color = color,
                    corner = 4.dp,
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    SkeletonBlock(
                        modifier = Modifier.size(20.dp),
                        color = color,
                        corner = 10.dp,
                    )
                    SkeletonBlock(
                        modifier = Modifier
                            .width(96.dp)
                            .height(10.dp),
                        color = color,
                        corner = 4.dp,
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
    }
}

@Composable
fun PlaylistMusicItem(
    music: PlaylistMusic,
    position: Int,
    selectionMode: Boolean = false,
    selected: Boolean = false,
    onToggleSelect: () -> Unit = {},
    onClick: () -> Unit,
    onPlayNext: () -> Unit = {},
    onRemove: () -> Unit,
    showDeleteButton: Boolean = true,
    liquidGlass: PlaylistDetailLiquidGlassParams = LiquidGlassDefaults.playlistDetail,
) {
    val isDarkTheme = isAppDarkTheme()
    val scheme = MaterialTheme.colorScheme
    val playNextText = stringResource(id = R.string.play_next)
    val moreActionsText = stringResource(id = R.string.more)
    var actionsExpanded by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val isPlayable = music.playable
    val notPlayableText = stringResource(id = R.string.music_not_playable)

    val coverUrl = remember(music.id) {
        UrlConfig.getMusicCoverUrl(music.id)
    }

    val rowClick = {
        when {
            selectionMode -> onToggleSelect()
            isPlayable -> onClick()
            else -> Toast.makeText(context, notPlayableText, Toast.LENGTH_SHORT).show()
        }
    }

    GlassSurface(
        modifier = Modifier
            .fillMaxWidth()
            .height(64.dp)
            .alpha(if (isPlayable) 1f else 0.45f)
            .combinedClickable(
                interactionSource = remember(music.id, selectionMode) { MutableInteractionSource() },
                indication = ripple(),
                onClick = rowClick,
                onLongClick = {
                    if (!selectionMode) actionsExpanded = true
                },
            ),
        shape = RoundedCornerShape(liquidGlass.musicRowCornerDp),
        material3Shape = RoundedCornerShape(16.dp),
        material3Container = scheme.surfaceContainerLow,
        backgroundAlpha = if (isDarkTheme) {
            liquidGlass.musicRowBackgroundAlphaDark
        } else {
            liquidGlass.musicRowBackgroundAlphaLight
        },
        borderAlpha = if (isDarkTheme) {
            liquidGlass.musicRowBorderAlphaDark
        } else {
            liquidGlass.musicRowBorderAlphaLight
        },
        highlightAlpha = if (isDarkTheme) {
            liquidGlass.musicRowHighlightAlphaDark
        } else {
            liquidGlass.musicRowHighlightAlphaLight
        },
        borderColor = if (isDarkTheme) Color.White else scheme.outline,
        liquidBlur = liquidGlass.musicRowLiquidBlur,
        liquidLensHeight = liquidGlass.musicRowLiquidLensHeight,
        liquidLensAmount = liquidGlass.musicRowLiquidLensAmount
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (selectionMode) {
                Box(
                    modifier = Modifier
                        .size(22.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .border(
                            width = 2.dp,
                            color = RoseRed,
                            shape = RoundedCornerShape(4.dp)
                        )
                        .background(
                            if (selected) RoseRed.copy(alpha = 0.28f) else Color.Transparent
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    if (selected) {
                        NekoIcon(
                            imageVector = Icons.Default.Check,
                            contentDescription = null,
                            tint = RoseRed,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }
            }

            Text(
                text = "$position",
                fontSize = 14.sp,
                color = scheme.onSurfaceVariant,
                modifier = Modifier.width(24.dp),
                textAlign = androidx.compose.ui.text.style.TextAlign.Center
            )

            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(scheme.surfaceContainerHighest),
                contentAlignment = Alignment.Center
            ) {
                AsyncImage(
                    model = ImageRequest.Builder(LocalContext.current)
                        .data(coverUrl)
                        .crossfade(true)
                        .build(),
                    contentDescription = "封面",
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop,
                    placeholder = painterResource(R.drawable.music),
                    error = painterResource(R.drawable.music)
                )
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.Center
            ) {
                Text(
                    text = music.title,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium,
                    color = scheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = music.artist,
                    fontSize = 13.sp,
                    color = scheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Text(
                text = formatTime(music.duration * 1000L),
                fontSize = 13.sp,
                color = scheme.onSurfaceVariant
            )

            if (!selectionMode) {
                Box {
                    IconButton(
                        onClick = { actionsExpanded = true },
                        modifier = Modifier.size(36.dp)
                    ) {
                        NekoIcon(
                            imageVector = Icons.Default.MoreVert,
                            contentDescription = moreActionsText,
                            tint = scheme.onSurfaceVariant
                        )
                    }
                    DropdownMenu(
                        expanded = actionsExpanded,
                        onDismissRequest = { actionsExpanded = false }
                    ) {
                        DropdownMenuItem(
                            text = { Text(playNextText, fontSize = 14.sp) },
                            leadingIcon = {
                                NekoIcon(
                                    imageVector = Icons.Default.PlayArrow,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                            },
                            enabled = isPlayable,
                            onClick = {
                                actionsExpanded = false
                                if (isPlayable) onPlayNext()
                            }
                        )
                        if (showDeleteButton) {
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = stringResource(id = R.string.remove_from_playlist_success),
                                        fontSize = 14.sp
                                    )
                                },
                                leadingIcon = {
                                    NekoIcon(
                                        imageVector = Icons.Default.Delete,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                },
                                onClick = {
                                    actionsExpanded = false
                                    onRemove()
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}

/** 歌单接口返回的曲目转成播放队列使用的 [Music]。 */
private fun PlaylistMusic.toLocalMusic(): Music =
    Music(
        id = id,
        title = title,
        artist = artist,
        album = album,
        duration = duration,
        filePath = filePath,
        coverFilePath = coverPath ?: "",
        uploadUserId = 0,
        createdAt = "",
        playable = playable
    )
