package com.neko.music.ui.screens

import com.neko.music.ui.icons.NekoIcon

import com.neko.music.debug.NekoLog as Log
import android.widget.Toast
import androidx.compose.animation.*
import androidx.compose.foundation.Image
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Create
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import androidx.activity.compose.BackHandler
import com.kyant.backdrop.backdrops.LayerBackdrop
import coil3.compose.AsyncImage
import com.neko.music.R
import com.neko.music.ads.NekoBannerAd
import com.neko.music.util.KugouMusicPlaylistImport
import com.neko.music.util.NeteasePlaylistImport
import com.neko.music.util.QqMusicPlaylistImport
import com.neko.music.util.UrlConfig
import androidx.compose.ui.zIndex
import coil3.request.ImageRequest
import coil3.request.crossfade
import com.neko.music.ui.theme.isAppDarkTheme
import coil3.request.error
import coil3.request.placeholder
import com.neko.music.data.manager.TokenManager
import com.neko.music.data.api.ExternalPlaylistPullApi
import com.neko.music.data.api.ExternalPullCallbacks
import com.neko.music.data.api.ExternalPullProgress
import com.neko.music.data.api.ExternalPullTrack
import com.neko.music.data.api.PlaylistApi
import com.neko.music.data.api.PlaylistMusicListResponse
import com.neko.music.data.api.PlaylistListResponse
import com.neko.music.data.api.PlaylistResponse
import com.neko.music.data.api.FavoriteApi
import com.neko.music.data.model.Playlist
import com.neko.music.ui.theme.*
import com.kyant.backdrop.backdrops.layerBackdrop
import com.neko.music.data.manager.AppBackgroundKind
import com.neko.music.ui.components.AppPageBackgroundImage
import com.neko.music.ui.components.GlassDialogOverlay
import com.neko.music.ui.components.GlassSurface
import com.neko.music.ui.components.LiquidGlassDefaults
import com.neko.music.ui.components.LocalLiquidLayerBackdrop
import com.neko.music.ui.components.NekoAdaptivePageContent
import com.neko.music.ui.components.NekoBasicTextField
import com.neko.music.ui.components.NekoRowSkeleton
import com.neko.music.ui.components.NekoInlineSkeleton
import com.neko.music.ui.components.rememberLiquidPageBackdrop
import com.neko.music.ui.components.isLiquidGlassEffectActive
import kotlinx.coroutines.launch

/** 暗色底图上可读的主/次文字色（避免灰紫 B8B8D1 对比不足） */
private val MyPlaylistsDarkPrimaryText = Color(0xFFFFF8FA)
private val MyPlaylistsDarkSecondaryText = LightRose
private val MyPlaylistsDarkPlaceholderText = SakuraPink.copy(alpha = 0.88f)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MyPlaylistsScreen(
    onNavigateToPlaylistDetail: (Int, String, String?, String?, String?, Int?) -> Unit,
    onNavigateToFavorite: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val tokenManager = remember { TokenManager(context) }
    val playlistApi = remember { PlaylistApi(tokenManager.getToken(), context) }
    val favoriteApi = remember { FavoriteApi(context) }
    val externalPullApi = remember { ExternalPlaylistPullApi() }
    
    // 预加载字符串资源
    val pleaseLoginFirst = stringResource(id = R.string.please_login_first)
    val myFavoritesLabel = stringResource(id = R.string.my_favorites_label)
    val loadingFailed = stringResource(id = R.string.loading_failed)

    val scheme = MaterialTheme.colorScheme
    val pageBackdrop = rememberLiquidPageBackdrop(scheme.background)
    val useLiquidStyle = isLiquidGlassEffectActive(pageBackdrop)
    
    // 歌单数据
    var playlists by remember { mutableStateOf<List<Playlist>>(emptyList()) }
    var favoritePlaylists by remember { mutableStateOf<List<Playlist>>(emptyList()) }
    var favoritesCount by remember { mutableStateOf(0) }
    var favorites by remember { mutableStateOf<List<com.neko.music.data.api.FavoriteMusic>>(emptyList()) }
    var playlistFirstMusicCovers by remember { mutableStateOf<Map<Int, String>>(emptyMap()) } // 存储每个歌单第一首音乐的封面
    var isLoading by remember { mutableStateOf(true) }
    var isRefreshing by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf("") }
    var showError by remember { mutableStateOf(false) }
    
    // 初始化 - 加载歌单和收藏数据
    LaunchedEffect(Unit) {
        try {
            val token = tokenManager.getToken()
            if (token != null) {
                // 加载歌单列表
                val playlistResponse: PlaylistListResponse = playlistApi.getMyPlaylists()
                Log.d("MyPlaylistsScreen", "歌单API响应: success=${playlistResponse.success}, message=${playlistResponse.message}")
                if (playlistResponse.success) {
                    // 转换PlaylistInfo到Playlist
                    playlists = playlistResponse.playlists?.map { info ->
                        val creatorUserId = info.creator?.id ?: info.userId ?: 1
                        val creatorNickname = info.creator?.displayName ?: info.nickname
                        Log.d("MyPlaylistsScreen", "API返回歌单: id=${info.id}, name=${info.name}, userId=${info.userId}, creator=${info.creator}, creatorNickname=$creatorNickname")
                        Playlist(info.id, info.name, info.musicCount, creatorUserId, info.createdAt, info.coverPath, info.description, creatorNickname)
                    } ?: emptyList()
                    Log.d("MyPlaylistsScreen", "歌单列表: ${playlists.size}个")
                    playlists.forEach { 
                        Log.d("MyPlaylistsScreen", "转换后歌单: id=${it.id}, name=${it.name}, userId=${it.userId}, nickname=${it.nickname}")
                    }
                    
                    // 异步加载每个歌单的第一首音乐封面（仅当歌单没有封面时）
                    playlists.forEach { playlist ->
                        if (playlist.coverPath.isNullOrEmpty() && playlist.musicCount > 0) {
                            scope.launch {
                                try {
                                    val musicResponse: PlaylistMusicListResponse = playlistApi.getPlaylistMusic(playlist.id)
                                    if (musicResponse.success && musicResponse.musicList?.isNotEmpty() == true) {
                                        val firstMusic = musicResponse.musicList[0]
                                        // 使用第一首音乐的ID来获取封面
                                        val coverUrl = UrlConfig.getMusicCoverUrl(firstMusic.id)
                                        playlistFirstMusicCovers = playlistFirstMusicCovers + (playlist.id to coverUrl)
                                        Log.d("MyPlaylistsScreen", "歌单${playlist.id}第一首音乐ID: ${firstMusic.id}, 封面: $coverUrl")
                                    }
                                } catch (e: Exception) {
                                    Log.e("MyPlaylistsScreen", "加载歌单${playlist.id}第一首音乐封面失败", e)
                                }
                            }
                        }
                    }
                } else {
                    Log.e("MyPlaylistsScreen", "加载歌单失败: ${playlistResponse.message}")
                }
                
                // 加载收藏列表
                val favoriteResponse = favoriteApi.getFavorites(token)
                Log.d("MyPlaylistsScreen", "收藏API响应: success=${favoriteResponse.success}, 数量=${favoriteResponse.favorites.size}")
                if (favoriteResponse.success) {
                    favoritesCount = favoriteResponse.favorites.size
                    favorites = favoriteResponse.favorites
                    if (favorites.isNotEmpty()) {
                        Log.d("MyPlaylistsScreen", "第一首音乐: id=${favorites[0].id}, title=${favorites[0].title}")
                        
                        // 为"我喜欢的音乐"加载封面（使用第一首收藏音乐的封面）
                        val firstFavorite = favorites[0]
                        val coverUrl = UrlConfig.getMusicCoverUrl(firstFavorite.id)
                        playlistFirstMusicCovers = playlistFirstMusicCovers + (0 to coverUrl)
                    }
                }

                // 加载收藏歌单列表
                val favoritePlaylistResponse = favoriteApi.getFavoritePlaylists(token)
                Log.d("MyPlaylistsScreen", "收藏歌单API响应: success=${favoritePlaylistResponse.success}, 数量=${favoritePlaylistResponse.playlists.size}")
                if (favoritePlaylistResponse.success) {
                    favoritePlaylists = favoritePlaylistResponse.playlists.map { info ->
                        Playlist(
                            info.id,
                            info.name,
                            info.musicCount,
                            1,
                            java.text.SimpleDateFormat("yyyy-MM-dd").format(java.util.Date(info.createdAt)),
                            null,
                            info.description,
                            info.creator?.displayName
                        )
                    }
                    Log.d("MyPlaylistsScreen", "收藏歌单列表: ${favoritePlaylists.size}个")

                    // 异步加载每个收藏歌单的第一首音乐封面
                    favoritePlaylists.forEach { playlist ->
                        if (playlist.musicCount > 0) {
                            scope.launch {
                                try {
                                    // 使用收藏歌单的API获取音乐列表
                                    val musicResponse: PlaylistMusicListResponse = playlistApi.getPlaylistMusic(playlist.id)
                                    if (musicResponse.success && musicResponse.musicList?.isNotEmpty() == true) {
                                        val firstMusic = musicResponse.musicList[0]
                                        val coverUrl = UrlConfig.getMusicCoverUrl(firstMusic.id)
                                        playlistFirstMusicCovers = playlistFirstMusicCovers + (playlist.id to coverUrl)
                                    }
                                } catch (e: Exception) {
                                    Log.e("MyPlaylistsScreen", "加载收藏歌单${playlist.id}封面失败", e)
                                }
                            }
                        }
                    }
                }
            }
        } catch (e: Exception) {
            Log.e("MyPlaylistsScreen", "初始化失败", e)
            errorMessage = "$loadingFailed: ${e.message ?: ""}"
            showError = true
        } finally {
            isLoading = false
        }
    }

    // 刷新函数
    suspend fun refreshData() {
        try {
            val token = tokenManager.getToken()
            if (token != null) {
                // 加载歌单列表
                val playlistResponse: PlaylistListResponse = playlistApi.getMyPlaylists()
                Log.d("MyPlaylistsScreen", "刷新歌单API响应: success=${playlistResponse.success}")
                if (playlistResponse.success) {
                    playlists = playlistResponse.playlists?.map { info ->
                        Playlist(info.id, info.name, info.musicCount, 1, info.createdAt, info.coverPath, info.description, info.nickname)
                    } ?: emptyList()

                    // 清空之前的封面缓存
                    playlistFirstMusicCovers = emptyMap()

                    // 异步加载每个歌单的第一首音乐封面
                    playlists.forEach { playlist ->
                        if (playlist.coverPath.isNullOrEmpty() && playlist.musicCount > 0) {
                            scope.launch {
                                try {
                                    val musicResponse: PlaylistMusicListResponse = playlistApi.getPlaylistMusic(playlist.id)
                                    if (musicResponse.success && musicResponse.musicList?.isNotEmpty() == true) {
                                        val firstMusic = musicResponse.musicList[0]
                                        val coverUrl = UrlConfig.getMusicCoverUrl(firstMusic.id)
                                        playlistFirstMusicCovers = playlistFirstMusicCovers + (playlist.id to coverUrl)
                                    }
                                } catch (e: Exception) {
                                    Log.e("MyPlaylistsScreen", "加载歌单${playlist.id}封面失败", e)
                                }
                            }
                        }
                    }
                }

                // 加载收藏列表
                val favoriteResponse = favoriteApi.getFavorites(token)
                Log.d("MyPlaylistsScreen", "刷新收藏API响应: success=${favoriteResponse.success}")
                if (favoriteResponse.success) {
                    favoritesCount = favoriteResponse.favorites.size
                    favorites = favoriteResponse.favorites
                    
                    // 为"我喜欢的音乐"加载封面（使用第一首收藏音乐的封面）
                    if (favorites.isNotEmpty()) {
                        val firstFavorite = favorites[0]
                        val coverUrl = UrlConfig.getMusicCoverUrl(firstFavorite.id)
                        playlistFirstMusicCovers = playlistFirstMusicCovers + (0 to coverUrl)
                    }
                }

                // 加载收藏歌单列表
                val favoritePlaylistResponse = favoriteApi.getFavoritePlaylists(token)
                Log.d("MyPlaylistsScreen", "刷新收藏歌单API响应: success=${favoritePlaylistResponse.success}")
                if (favoritePlaylistResponse.success) {
                    favoritePlaylists = favoritePlaylistResponse.playlists.map { info ->
                        Playlist(
                            info.id,
                            info.name,
                            info.musicCount,
                            1,
                            java.text.SimpleDateFormat("yyyy-MM-dd").format(java.util.Date(info.createdAt)),
                            null,
                            info.description,
                            info.creator?.displayName
                        )
                    }

                    // 异步加载每个收藏歌单的第一首音乐封面
                    favoritePlaylists.forEach { playlist ->
                        if (playlist.musicCount > 0) {
                            scope.launch {
                                try {
                                    val musicResponse: PlaylistMusicListResponse = playlistApi.getPlaylistMusic(playlist.id)
                                    if (musicResponse.success && musicResponse.musicList?.isNotEmpty() == true) {
                                        val firstMusic = musicResponse.musicList[0]
                                        val coverUrl = UrlConfig.getMusicCoverUrl(firstMusic.id)
                                        playlistFirstMusicCovers = playlistFirstMusicCovers + (playlist.id to coverUrl)
                                    }
                                } catch (e: Exception) {
                                    Log.e("MyPlaylistsScreen", "加载收藏歌单${playlist.id}封面失败", e)
                                }
                            }
                        }
                    }
                }
            }
        } catch (e: Exception) {
            Log.e("MyPlaylistsScreen", "刷新失败", e)
            errorMessage = context.getString(R.string.refresh_failed_format, e.message ?: "")
            showError = true
        } finally {
            isRefreshing = false
        }
    }

    // 获取完整的歌单列表
    val allPlaylists = remember(playlists, favoritePlaylists, favoritesCount) {
        listOf(
            Playlist(0, myFavoritesLabel, favoritesCount, 1, "2026-01-15", null, null, null)
        ) + playlists + favoritePlaylists
    }
    
    // 创建/编辑歌单对话框
    var showCreateDialog by remember { mutableStateOf(false) }
    var dialogPlaylistName by remember { mutableStateOf("") }
    var editingPlaylist by remember { mutableStateOf<Playlist?>(null) }
    var playlistPendingDelete by remember { mutableStateOf<Playlist?>(null) }
    var playlistToShare by remember { mutableStateOf<Playlist?>(null) }

    // 外部导入
    var showImportSourceDialog by remember { mutableStateOf(false) }
    var showNeteasePlaylistIdDialog by remember { mutableStateOf(false) }
    var neteasePlaylistId by remember { mutableStateOf("") }
    var showQqPlaylistIdDialog by remember { mutableStateOf(false) }
    var qqPlaylistId by remember { mutableStateOf("") }
    var showKugouPlaylistIdDialog by remember { mutableStateOf(false) }
    var kugouPlaylistId by remember { mutableStateOf("") }
    var showQishuiPlaylistIdDialog by remember { mutableStateOf(false) }
    var qishuiPlaylistId by remember { mutableStateOf("") }
    var importDestination by remember { mutableStateOf<ImportDestination?>(null) }
    var importNewPlaylistName by remember { mutableStateOf("") }
    var isNeteaseImportLoading by remember { mutableStateOf(false) }
    var isQqImportLoading by remember { mutableStateOf(false) }
    var isKugouImportLoading by remember { mutableStateOf(false) }
    var isQishuiImportLoading by remember { mutableStateOf(false) }
    var importProgress by remember { mutableStateOf(ImportProgress()) }
    val importNeteaseProcessing = stringResource(R.string.import_netease_processing)
    val importQqProcessing = stringResource(R.string.import_netease_processing)
    val importKugouProcessing = stringResource(R.string.import_netease_processing)
    val importQishuiProcessing = stringResource(R.string.import_netease_processing)
    val importNewPlaylistLabel = stringResource(R.string.import_destination_new_playlist)

    val importDestinationOptions = remember(playlists, importNewPlaylistLabel) {
        buildList {
            playlists.forEach { playlist ->
                add(ImportDestinationOption(ImportDestination.UserPlaylist(playlist.id, playlist.name), playlist.name))
            }
            add(ImportDestinationOption(ImportDestination.NewPlaylist, importNewPlaylistLabel))
        }
    }
    // 创建或更新歌单
    val createOrUpdatePlaylist = {
        scope.launch {
            try {
                val token = tokenManager.getToken()
                if (token != null) {
                    val response: PlaylistResponse = if (editingPlaylist != null) {
                        // 更新歌单
                        playlistApi.updatePlaylist(editingPlaylist!!.id, dialogPlaylistName)
                    } else {
                        // 创建歌单
                        playlistApi.createPlaylist(dialogPlaylistName)
                    }
                    
                    if (response.success) {
                        // 重新加载歌单列表
                        val newPlaylistResponse: PlaylistListResponse = playlistApi.getMyPlaylists()
                        if (newPlaylistResponse.success) {
                            playlists = newPlaylistResponse.playlists?.map { info ->
                                Playlist(info.id, info.name, info.musicCount, 1, info.createdAt, info.coverPath, info.description)
                            } ?: emptyList()
                        }
                        showCreateDialog = false
                        dialogPlaylistName = ""
                        editingPlaylist = null
                    } else {
                        errorMessage = response.message
                        showError = true
                    }
                }
            } catch (e: Exception) {
                Log.e("MyPlaylistsScreen", "操作失败", e)
                errorMessage = context.getString(R.string.operation_failed_generic)
                showError = true
            }
        }
    }
    
    // 删除歌单
    val deletePlaylist = { playlist: Playlist ->
        scope.launch {
            try {
                val response: PlaylistResponse = playlistApi.deletePlaylist(playlist.id)
                if (response.success) {
                    // 重新加载歌单列表
                    val newPlaylistResponse: PlaylistListResponse = playlistApi.getMyPlaylists()
                    if (newPlaylistResponse.success) {
                        playlists = newPlaylistResponse.playlists?.map { info ->
                            Playlist(info.id, info.name, info.musicCount, 1, info.createdAt, info.coverPath)
                        } ?: emptyList()
                    }
                } else {
                    errorMessage = response.message
                    showError = true
                }
            } catch (e: Exception) {
                Log.e("MyPlaylistsScreen", "删除失败", e)
                errorMessage = context.getString(R.string.delete_failed_format, e.message ?: "")
                showError = true
            }
        }
    }
    
    Box(modifier = Modifier.fillMaxSize()) {
        // 仅背景进入本页 layerBackdrop；列表在兄弟层上采样，避免 NavHost 内多行共享 export 导致 SIGSEGV（对齐底栏「录屏在下、玻璃在上」）。
        Box(
            modifier = Modifier
                .fillMaxSize()
                .layerBackdrop(pageBackdrop)
        ) {
            AppPageBackgroundImage(
                kind = com.neko.music.data.manager.AppBackgroundKind.MyPlaylists,
                modifier = Modifier.fillMaxSize(),
            )
        }

        CompositionLocalProvider(LocalLiquidLayerBackdrop provides pageBackdrop) {
            NekoAdaptivePageContent {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
            ) {
                // 顶部标题栏
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color.Transparent)
                        .padding(top = 8.dp, bottom = 8.dp, start = 16.dp, end = 16.dp)
                ) {
                    Text(
                        text = stringResource(id = R.string.my_playlists),
                        fontSize = 24.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (isAppDarkTheme()) {
                            MyPlaylistsDarkPrimaryText
                        } else {
                            MaterialTheme.colorScheme.onBackground
                        }
                    )
                }

                if (isLoading) {
                    Column(modifier = Modifier.fillMaxSize()) {
                        repeat(6) {
                            NekoRowSkeleton(
                                rowHeight = if (useLiquidStyle) 80.dp else 72.dp,
                                spacing = 20.dp,
                            )
                            Spacer(modifier = Modifier.height(12.dp))
                        }
                    }
                } else if (allPlaylists.isEmpty()) {
                    // 空状态
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(16.dp)
                        ) {
                            Image(
                                painter = painterResource(R.drawable.music),
                                contentDescription = null,
                                modifier = Modifier.size(64.dp)
                            )
                            Text(
                                text = stringResource(id = R.string.no_playlists_yet),
                                fontSize = 18.sp,
                                color = if (isAppDarkTheme()) {
                                    MyPlaylistsDarkSecondaryText
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                } else {
                    val pullRefreshState = rememberPullToRefreshState()

                    PullToRefreshBox(
                        isRefreshing = isRefreshing,
                        onRefresh = {
                            isRefreshing = true
                            scope.launch {
                                refreshData()
                            }
                        },
                        state = pullRefreshState,
                        modifier = Modifier.fillMaxSize()
                    ) {
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 16.dp),
                            verticalArrangement = Arrangement.spacedBy(
                                if (useLiquidStyle) 12.dp else 6.dp
                            ),
                            contentPadding = PaddingValues(bottom = 150.dp)
                        ) {
                            itemsIndexed(allPlaylists) { index, playlist ->
                                // 检查是否是第一个收藏歌单（"我喜欢的音乐"的索引是0，所以用户歌单从1开始）
                                val isFirstFavoritePlaylist =
                                    index == playlists.size + 1 && favoritePlaylists.isNotEmpty()

                                // 如果是第一个收藏歌单，先显示分割线
                                if (isFirstFavoritePlaylist) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = 8.dp)
                                            .height(1.dp)
                                            .background(scheme.outlineVariant)
                                    )
                                }

                                PlaylistItem(
                                    playlist = playlist,
                                    favorites = favorites,
                                    firstMusicCover = playlistFirstMusicCovers[playlist.id],
                                    onEdit = {
                                        if (playlist.id != 0) { // "我的收藏"不能编辑
                                            editingPlaylist = playlist
                                            dialogPlaylistName = playlist.name
                                            showCreateDialog = true
                                        }
                                    },
                                    onDelete = {
                                        if (playlist.id != 0) { // "我的收藏"不能删除
                                            playlistPendingDelete = playlist
                                        }
                                    },
                                    onShare = { playlistToShare = playlist },
                                    onClick = {
                                        // 点击歌单
                                        if (playlist.id == 0) {
                                            // "我的收藏"直接跳转到收藏页面
                                            onNavigateToFavorite()
                                        } else {
                                            // 其他歌单跳转到歌单详情页面
                                            onNavigateToPlaylistDetail(
                                                playlist.id,
                                                playlist.name,
                                                playlist.coverPath,
                                                playlist.description,
                                                playlist.nickname,
                                                playlist.userId
                                            )
                                        }
                                    }
                                )
                            }

                            // 添加创建按钮项
                            item {
                                val isDark = isAppDarkTheme()
                                val rowScheme = MaterialTheme.colorScheme
                                val rowGlass = LiquidGlassDefaults.myPlaylistsListRow
                                GlassSurface(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(if (useLiquidStyle) 80.dp else 72.dp)
                                        .clickable {
                                            if (tokenManager.getToken() != null) {
                                                editingPlaylist = null
                                                dialogPlaylistName = ""
                                                showCreateDialog = true
                                            } else {
                                                Toast.makeText(
                                                    context,
                                                    pleaseLoginFirst,
                                                    Toast.LENGTH_SHORT
                                                ).show()
                                            }
                                        },
                                    shape = RoundedCornerShape(16.dp),
                                    material3Shape = RoundedCornerShape(16.dp),
                                    material3Container = rowScheme.surfaceContainerLow,
                                    backgroundAlpha = rowGlass.tint.background(isDark),
                                    borderAlpha = rowGlass.tint.border(isDark),
                                    highlightAlpha = rowGlass.tint.highlight(isDark),
                                    borderColor = if (isDark) Color.White else rowScheme.outline,
                                    liquidBlur = rowGlass.liquid.blur,
                                    liquidLensHeight = rowGlass.liquid.lensHeight,
                                    liquidLensAmount = rowGlass.liquid.lensAmount
                                ) {
                                    Box(
                                        modifier = Modifier.fillMaxSize(),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            NekoIcon(
                                                imageVector = Icons.Default.Add,
                                                contentDescription = null,
                                                tint = rowScheme.primary
                                            )
                                            Text(
                                                text = stringResource(id = R.string.create_new_playlist),
                                                fontSize = 16.sp,
                                                color = rowScheme.onSurface,
                                                fontWeight = FontWeight.Medium
                                            )
                                        }
                                    }
                                }
                            }

                            item {
                                val isDark = isAppDarkTheme()
                                val rowScheme = MaterialTheme.colorScheme
                                val rowGlass = LiquidGlassDefaults.myPlaylistsListRow
                                GlassSurface(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(if (useLiquidStyle) 80.dp else 72.dp)
                                        .clickable {
                                            if (tokenManager.getToken() != null) {
                                                showImportSourceDialog = true
                                            } else {
                                                Toast.makeText(
                                                    context,
                                                    pleaseLoginFirst,
                                                    Toast.LENGTH_SHORT,
                                                ).show()
                                            }
                                        },
                                    shape = RoundedCornerShape(16.dp),
                                    material3Shape = RoundedCornerShape(16.dp),
                                    material3Container = rowScheme.surfaceContainerLow,
                                    backgroundAlpha = rowGlass.tint.background(isDark),
                                    borderAlpha = rowGlass.tint.border(isDark),
                                    highlightAlpha = rowGlass.tint.highlight(isDark),
                                    borderColor = if (isDark) Color.White else rowScheme.outline,
                                    liquidBlur = rowGlass.liquid.blur,
                                    liquidLensHeight = rowGlass.liquid.lensHeight,
                                    liquidLensAmount = rowGlass.liquid.lensAmount
                                ) {
                                    Box(
                                        modifier = Modifier.fillMaxSize(),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            NekoIcon(
                                                imageVector = Icons.Default.Add,
                                                contentDescription = null,
                                                tint = rowScheme.primary
                                            )
                                            Text(
                                                text = stringResource(id = R.string.import_playlist_from_external),
                                                fontSize = 16.sp,
                                                color = rowScheme.onSurface,
                                                fontWeight = FontWeight.Medium
                                            )
                                        }
                                    }
                                }

                                NekoBannerAd(modifier = Modifier.fillMaxWidth())
                            }
                        }
                    }
                }
            }
            }
        }

        TopLevelImportDialogVisibility(visible = showImportSourceDialog) {
            ImportPlaylistSourceDialog(
                sampleBackdrop = pageBackdrop,
                onNeteaseClick = {
                    showImportSourceDialog = false
                    neteasePlaylistId = ""
                    importDestination = null
                    importNewPlaylistName = ""
                    showNeteasePlaylistIdDialog = true
                },
                onQqClick = {
                    showImportSourceDialog = false
                    qqPlaylistId = ""
                    importDestination = null
                    importNewPlaylistName = ""
                    showQqPlaylistIdDialog = true
                },
                onKugouClick = {
                    showImportSourceDialog = false
                    kugouPlaylistId = ""
                    importDestination = null
                    importNewPlaylistName = ""
                    showKugouPlaylistIdDialog = true
                },
                onQishuiClick = {
                    showImportSourceDialog = false
                    qishuiPlaylistId = ""
                    importDestination = null
                    importNewPlaylistName = ""
                    showQishuiPlaylistIdDialog = true
                },
                onDismiss = { showImportSourceDialog = false },
            )
        }

        TopLevelImportDialogVisibility(visible = showNeteasePlaylistIdDialog) {
            PlaylistIdDialog(
                playlistId = neteasePlaylistId,
                destinationOptions = importDestinationOptions,
                selectedDestination = importDestination,
                newPlaylistName = importNewPlaylistName,
                isLoading = isNeteaseImportLoading,
                loadingText = importLoadingText(importNeteaseProcessing, importProgress),
                progressFraction = importProgress.fraction,
                detailText = importDetailText(importProgress),
                sampleBackdrop = pageBackdrop,
                dialogTitleText = stringResource(R.string.import_netease_playlist_title),
                idHintText = stringResource(R.string.netease_playlist_id_hint),
                onIdChange = { neteasePlaylistId = NeteasePlaylistImport.normalizePlaylistIdInput(it) },
                onDestinationChange = { importDestination = it },
                onNewPlaylistNameChange = { importNewPlaylistName = it },
                onConfirm = {
                    val sourceId = NeteasePlaylistImport.parsePlaylistId(neteasePlaylistId)
                        ?: neteasePlaylistId.trim()
                    if (sourceId.isEmpty() || !sourceId.all { it.isDigit() }) {
                        Toast.makeText(
                            context,
                            context.getString(R.string.import_netease_playlist_id_invalid),
                            Toast.LENGTH_SHORT,
                        ).show()
                        return@PlaylistIdDialog
                    }
                    val destination = importDestination
                    val targetPlaylistId =
                        (destination as? ImportDestination.UserPlaylist)?.id
                    val targetPlaylistName =
                        (destination as? ImportDestination.NewPlaylist)
                            ?.let { importNewPlaylistName.trim() }
                            ?.takeIf { it.isNotEmpty() }
                    val token = tokenManager.getToken()
                    if (token == null) {
                        Toast.makeText(context, pleaseLoginFirst, Toast.LENGTH_SHORT).show()
                        return@PlaylistIdDialog
                    }
                    if (destination == null) {
                        Toast.makeText(
                            context,
                            context.getString(R.string.import_destination_label),
                            Toast.LENGTH_SHORT,
                        ).show()
                        return@PlaylistIdDialog
                    }
                    scope.launch {
                        isNeteaseImportLoading = true
                        importProgress = ImportProgress()
                        try {
                            externalPullApi.pull(
                                source = ExternalPlaylistPullApi.SOURCE_NETEASE,
                                externalPlaylistId = sourceId,
                                targetPlaylistId = targetPlaylistId,
                                targetPlaylistName = targetPlaylistName,
                                token = token,
                                callbacks = ExternalPullCallbacks(
                                    onStart = { start ->
                                        importProgress = ImportProgress(total = start.total)
                                    },
                                    onTrack = { track ->
                                        importProgress = applyPullTrack(importProgress, track)
                                    },
                                    onProgress = { progress ->
                                        importProgress = applyPullProgress(importProgress, progress)
                                    },
                                    onDone = { summary ->
                                        showImportSummaryToast(
                                            context = context,
                                            added = summary.imported + summary.existed,
                                            failed = summary.failed,
                                        )
                                        scope.launch { refreshData() }
                                    },
                                    onError = { message ->
                                        Toast.makeText(
                                            context,
                                            context.getString(
                                                R.string.import_netease_import_failed,
                                                message,
                                            ),
                                            Toast.LENGTH_LONG,
                                        ).show()
                                    },
                                ),
                            ).also { result ->
                                if (result.isSuccess) {
                                    showNeteasePlaylistIdDialog = false
                                    neteasePlaylistId = ""
                                    importDestination = null
                                    importNewPlaylistName = ""
                                }
                            }
                        } finally {
                            isNeteaseImportLoading = false
                        }
                    }
                },
                onDismiss = {
                    if (isNeteaseImportLoading) return@PlaylistIdDialog
                    showNeteasePlaylistIdDialog = false
                    neteasePlaylistId = ""
                    importDestination = null
                    importNewPlaylistName = ""
                },
            )
        }

        TopLevelImportDialogVisibility(visible = showQqPlaylistIdDialog) {
            PlaylistIdDialog(
                playlistId = qqPlaylistId,
                destinationOptions = importDestinationOptions,
                selectedDestination = importDestination,
                newPlaylistName = importNewPlaylistName,
                isLoading = isQqImportLoading,
                loadingText = importLoadingText(importQqProcessing, importProgress),
                progressFraction = importProgress.fraction,
                detailText = importDetailText(importProgress),
                sampleBackdrop = pageBackdrop,
                dialogTitleText = stringResource(R.string.import_qq_playlist_title),
                idHintText = stringResource(R.string.qq_playlist_id_hint),
                onIdChange = { qqPlaylistId = QqMusicPlaylistImport.normalizePlaylistIdInput(it) },
                onDestinationChange = { importDestination = it },
                onNewPlaylistNameChange = { importNewPlaylistName = it },
                onConfirm = {
                    val sourceId = QqMusicPlaylistImport.parsePlaylistId(qqPlaylistId)
                        ?: qqPlaylistId.trim()
                    if (sourceId.isEmpty() || !sourceId.all { it.isDigit() }) {
                        Toast.makeText(
                            context,
                            context.getString(R.string.import_qq_playlist_id_invalid),
                            Toast.LENGTH_SHORT,
                        ).show()
                        return@PlaylistIdDialog
                    }
                    val destination = importDestination
                    val targetPlaylistId =
                        (destination as? ImportDestination.UserPlaylist)?.id
                    val targetPlaylistName =
                        (destination as? ImportDestination.NewPlaylist)
                            ?.let { importNewPlaylistName.trim() }
                            ?.takeIf { it.isNotEmpty() }
                    val token = tokenManager.getToken()
                    if (token == null) {
                        Toast.makeText(context, pleaseLoginFirst, Toast.LENGTH_SHORT).show()
                        return@PlaylistIdDialog
                    }
                    if (destination == null) {
                        Toast.makeText(
                            context,
                            context.getString(R.string.import_destination_label),
                            Toast.LENGTH_SHORT,
                        ).show()
                        return@PlaylistIdDialog
                    }
                    scope.launch {
                        isQqImportLoading = true
                        importProgress = ImportProgress()
                        try {
                            externalPullApi.pull(
                                source = ExternalPlaylistPullApi.SOURCE_QQ,
                                externalPlaylistId = sourceId,
                                targetPlaylistId = targetPlaylistId,
                                targetPlaylistName = targetPlaylistName,
                                token = token,
                                callbacks = ExternalPullCallbacks(
                                    onStart = { start ->
                                        importProgress = ImportProgress(total = start.total)
                                    },
                                    onTrack = { track ->
                                        importProgress = applyPullTrack(importProgress, track)
                                    },
                                    onProgress = { progress ->
                                        importProgress = applyPullProgress(importProgress, progress)
                                    },
                                    onDone = { summary ->
                                        showImportSummaryToast(
                                            context = context,
                                            added = summary.imported + summary.existed,
                                            failed = summary.failed,
                                        )
                                        scope.launch { refreshData() }
                                    },
                                    onError = { message ->
                                        Toast.makeText(
                                            context,
                                            context.getString(
                                                R.string.import_netease_import_failed,
                                                message,
                                            ),
                                            Toast.LENGTH_LONG,
                                        ).show()
                                    },
                                ),
                            ).also { result ->
                                if (result.isSuccess) {
                                    showQqPlaylistIdDialog = false
                                    qqPlaylistId = ""
                                    importDestination = null
                                    importNewPlaylistName = ""
                                }
                            }
                        } finally {
                            isQqImportLoading = false
                        }
                    }
                },
                onDismiss = {
                    if (isQqImportLoading) return@PlaylistIdDialog
                    showQqPlaylistIdDialog = false
                    qqPlaylistId = ""
                    importDestination = null
                    importNewPlaylistName = ""
                },
            )
        }

        TopLevelImportDialogVisibility(visible = showKugouPlaylistIdDialog) {
            PlaylistIdDialog(
                playlistId = kugouPlaylistId,
                destinationOptions = importDestinationOptions,
                selectedDestination = importDestination,
                newPlaylistName = importNewPlaylistName,
                isLoading = isKugouImportLoading,
                loadingText = importLoadingText(importKugouProcessing, importProgress),
                progressFraction = importProgress.fraction,
                detailText = importDetailText(importProgress),
                sampleBackdrop = pageBackdrop,
                dialogTitleText = stringResource(R.string.import_kugou_playlist_title),
                idHintText = stringResource(R.string.kugou_playlist_id_hint),
                onIdChange = { kugouPlaylistId = KugouMusicPlaylistImport.normalizeListIdInput(it) },
                onDestinationChange = { importDestination = it },
                onNewPlaylistNameChange = { importNewPlaylistName = it },
                onConfirm = {
                    // 酷狗 listid 支持数字 ID / 网页链接 / 分享短码，后端会自行解析
                    val sourceId = KugouMusicPlaylistImport.parseListId(kugouPlaylistId)
                        ?: kugouPlaylistId.trim()
                    if (sourceId.isEmpty() || sourceId.length > 255) {
                        Toast.makeText(
                            context,
                            context.getString(R.string.import_kugou_playlist_id_invalid),
                            Toast.LENGTH_SHORT,
                        ).show()
                        return@PlaylistIdDialog
                    }
                    val destination = importDestination
                    val targetPlaylistId =
                        (destination as? ImportDestination.UserPlaylist)?.id
                    val targetPlaylistName =
                        (destination as? ImportDestination.NewPlaylist)
                            ?.let { importNewPlaylistName.trim() }
                            ?.takeIf { it.isNotEmpty() }
                    val token = tokenManager.getToken()
                    if (token == null) {
                        Toast.makeText(context, pleaseLoginFirst, Toast.LENGTH_SHORT).show()
                        return@PlaylistIdDialog
                    }
                    if (destination == null) {
                        Toast.makeText(
                            context,
                            context.getString(R.string.import_destination_label),
                            Toast.LENGTH_SHORT,
                        ).show()
                        return@PlaylistIdDialog
                    }
                    scope.launch {
                        isKugouImportLoading = true
                        importProgress = ImportProgress()
                        try {
                            externalPullApi.pull(
                                source = ExternalPlaylistPullApi.SOURCE_KUGOU,
                                externalPlaylistId = sourceId,
                                targetPlaylistId = targetPlaylistId,
                                targetPlaylistName = targetPlaylistName,
                                token = token,
                                callbacks = ExternalPullCallbacks(
                                    onStart = { start ->
                                        importProgress = ImportProgress(total = start.total)
                                    },
                                    onTrack = { track ->
                                        importProgress = applyPullTrack(importProgress, track)
                                    },
                                    onProgress = { progress ->
                                        importProgress = applyPullProgress(importProgress, progress)
                                    },
                                    onDone = { summary ->
                                        showImportSummaryToast(
                                            context = context,
                                            added = summary.imported + summary.existed,
                                            failed = summary.failed,
                                        )
                                        scope.launch { refreshData() }
                                    },
                                    onError = { message ->
                                        Toast.makeText(
                                            context,
                                            context.getString(
                                                R.string.import_netease_import_failed,
                                                message,
                                            ),
                                            Toast.LENGTH_LONG,
                                        ).show()
                                    },
                                ),
                            ).also { result ->
                                if (result.isSuccess) {
                                    showKugouPlaylistIdDialog = false
                                    kugouPlaylistId = ""
                                    importDestination = null
                                    importNewPlaylistName = ""
                                }
                            }
                        } finally {
                            isKugouImportLoading = false
                        }
                    }
                },
                onDismiss = {
                    if (isKugouImportLoading) return@PlaylistIdDialog
                    showKugouPlaylistIdDialog = false
                    kugouPlaylistId = ""
                    importDestination = null
                    importNewPlaylistName = ""
                },
            )
        }

        TopLevelImportDialogVisibility(visible = showQishuiPlaylistIdDialog) {
            PlaylistIdDialog(
                playlistId = qishuiPlaylistId,
                destinationOptions = importDestinationOptions,
                selectedDestination = importDestination,
                newPlaylistName = importNewPlaylistName,
                isLoading = isQishuiImportLoading,
                loadingText = importLoadingText(importQishuiProcessing, importProgress),
                progressFraction = importProgress.fraction,
                detailText = importDetailText(importProgress),
                sampleBackdrop = pageBackdrop,
                dialogTitleText = stringResource(R.string.import_qishui_playlist_title),
                idHintText = stringResource(R.string.qishui_playlist_id_hint),
                onIdChange = { qishuiPlaylistId = it },
                onDestinationChange = { importDestination = it },
                onNewPlaylistNameChange = { importNewPlaylistName = it },
                onConfirm = {
                    val sourceId = qishuiPlaylistId.trim()
                    if (sourceId.isEmpty() || sourceId.length > 2048) {
                        Toast.makeText(context, context.getString(R.string.import_qishui_playlist_id_invalid), Toast.LENGTH_SHORT).show()
                        return@PlaylistIdDialog
                    }
                    val destination = importDestination
                    val targetPlaylistId = (destination as? ImportDestination.UserPlaylist)?.id
                    val targetPlaylistName = (destination as? ImportDestination.NewPlaylist)
                        ?.let { importNewPlaylistName.trim() }?.takeIf { it.isNotEmpty() }
                    val token = tokenManager.getToken()
                    if (token == null) {
                        Toast.makeText(context, pleaseLoginFirst, Toast.LENGTH_SHORT).show()
                        return@PlaylistIdDialog
                    }
                    if (destination == null) {
                        Toast.makeText(context, context.getString(R.string.import_destination_label), Toast.LENGTH_SHORT).show()
                        return@PlaylistIdDialog
                    }
                    scope.launch {
                        isQishuiImportLoading = true
                        importProgress = ImportProgress()
                        try {
                            externalPullApi.pull(
                                source = ExternalPlaylistPullApi.SOURCE_QISHUI,
                                externalPlaylistId = sourceId,
                                targetPlaylistId = targetPlaylistId,
                                targetPlaylistName = targetPlaylistName,
                                token = token,
                                callbacks = ExternalPullCallbacks(
                                    onStart = { start -> importProgress = ImportProgress(total = start.total) },
                                    onTrack = { track -> importProgress = applyPullTrack(importProgress, track) },
                                    onProgress = { progress -> importProgress = applyPullProgress(importProgress, progress) },
                                    onDone = { summary ->
                                        showImportSummaryToast(context, summary.imported + summary.existed, summary.failed)
                                        scope.launch { refreshData() }
                                    },
                                    onError = { message ->
                                        Toast.makeText(context, context.getString(R.string.import_netease_import_failed, message), Toast.LENGTH_LONG).show()
                                    },
                                ),
                            ).also { result ->
                                if (result.isSuccess) {
                                    showQishuiPlaylistIdDialog = false
                                    qishuiPlaylistId = ""
                                    importDestination = null
                                    importNewPlaylistName = ""
                                }
                            }
                        } finally {
                            isQishuiImportLoading = false
                        }
                    }
                },
                onDismiss = {
                    if (isQishuiImportLoading) return@PlaylistIdDialog
                    showQishuiPlaylistIdDialog = false
                    qishuiPlaylistId = ""
                    importDestination = null
                    importNewPlaylistName = ""
                },
            )
        }

        // 创建/编辑歌单对话框
        AnimatedVisibility(
            visible = showCreateDialog,
            enter = LiquidCenterModalTransitions.Enter,
            exit = LiquidCenterModalTransitions.Exit,
            modifier = Modifier
                .fillMaxSize()
                .zIndex(45f),
        ) {
            PlaylistDialog(
                title = if (editingPlaylist != null) stringResource(id = R.string.edit_playlist) else stringResource(id = R.string.create_playlist_dialog),
                playlistName = dialogPlaylistName,
                sampleBackdrop = pageBackdrop,
                onNameChange = { dialogPlaylistName = it },
                onConfirm = { createOrUpdatePlaylist() },
                onDismiss = { 
                    showCreateDialog = false
                    dialogPlaylistName = ""
                    editingPlaylist = null
                }
            )
        }

        TopLevelImportDialogVisibility(visible = playlistPendingDelete != null) {
            playlistPendingDelete?.let { playlist ->
                PlaylistDeleteConfirmDialog(
                    playlistName = playlist.name,
                    sampleBackdrop = pageBackdrop,
                    onConfirm = {
                        playlistPendingDelete = null
                        deletePlaylist(playlist)
                    },
                    onDismiss = { playlistPendingDelete = null },
                )
            }
        }

        playlistToShare?.let { playlist ->
            PlaylistShareSheet(
                playlistName = playlist.name,
                playlistId = playlist.id,
                liquidBackdrop = pageBackdrop,
                liquidGlass = LiquidGlassDefaults.playlistDetail,
                onDismiss = { playlistToShare = null },
            )
        }
        
        // 错误提示
        if (showError) {
            LaunchedEffect(showError) {
                if (showError) {
                    kotlinx.coroutines.delay(2000)
                    showError = false
                }
            }
            
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(bottom = 100.dp),
                contentAlignment = Alignment.BottomCenter
            ) {
                Surface(
                    modifier = Modifier
                        .padding(horizontal = 40.dp)
                        .shadow(
                            elevation = 12.dp,
                            spotColor = RoseRed.copy(alpha = 0.35f),
                            ambientColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.18f)
                        ),
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surface
                ) {
                    Text(
                        text = errorMessage,
                        modifier = Modifier.padding(horizontal = 28.dp, vertical = 18.dp),
                        color = MaterialTheme.colorScheme.onSurface,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
        }
    }
}

@Composable
fun PlaylistItem(
    playlist: Playlist,
    favorites: List<com.neko.music.data.api.FavoriteMusic>,
    firstMusicCover: String? = null,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onShare: () -> Unit,
    onClick: () -> Unit = {}
) {
    val coverText = stringResource(id = R.string.content_description_cover)
    val songsCountLabelText = stringResource(id = R.string.songs_count_label, playlist.musicCount)
    val editText = stringResource(id = R.string.edit_playlist)
    val deleteText = stringResource(id = R.string.delete)
    val shareText = stringResource(id = R.string.share_playlist)
    val moreText = stringResource(id = R.string.more)
    var actionsExpanded by remember { mutableStateOf(false) }

    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val useLiquidStyle = isLiquidGlassEffectActive(LocalLiquidLayerBackdrop.current)
    val scale by animateFloatAsState(
        targetValue = if (useLiquidStyle && isPressed) 0.98f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessLow
        )
    )

    val isMyFavorites = playlist.id == 0
    val isDarkTheme = isAppDarkTheme()
    val itemScheme = MaterialTheme.colorScheme

    val coverUrl = remember(playlist, favorites, firstMusicCover) {
        val url = when {
            playlist.id == 0 && playlist.name == "我的收藏" -> {
                val firstFavorite = favorites.firstOrNull()
                if (firstFavorite != null) {
                    UrlConfig.getMusicCoverUrl(firstFavorite.id)
                } else {
                    UrlConfig.getDefaultAvatarUrl()
                }
            }
            !playlist.coverPath.isNullOrEmpty() -> {
                UrlConfig.buildFullUrl("${playlist.coverPath}")
            }
            !firstMusicCover.isNullOrEmpty() -> {
                firstMusicCover
            }
            else -> {
                UrlConfig.getDefaultAvatarUrl()
            }
        }
        Log.d("PlaylistItem", "歌单ID=${playlist.id}, 名称=${playlist.name}, coverPath=${playlist.coverPath}, firstMusicCover=$firstMusicCover, coverUrl=$url")
        url
    }

    val rowGlass = LiquidGlassDefaults.myPlaylistsListRow
    GlassSurface(
        modifier = Modifier
            .fillMaxWidth()
            .height(if (useLiquidStyle) 80.dp else 72.dp)
            .clickable(
                interactionSource = interactionSource,
                indication = if (useLiquidStyle) null else ripple(),
                onClick = onClick,
            )
            .scale(scale),
        shape = RoundedCornerShape(16.dp),
        material3Shape = RoundedCornerShape(16.dp),
        material3Container = itemScheme.surfaceContainerLow,
        backgroundAlpha = rowGlass.tint.background(isDarkTheme),
        borderAlpha = rowGlass.tint.border(isDarkTheme),
        highlightAlpha = rowGlass.tint.highlight(isDarkTheme),
        borderColor = if (isDarkTheme) Color.White else itemScheme.outline,
        liquidBlur = rowGlass.liquid.blur,
        liquidLensHeight = rowGlass.liquid.lensHeight,
        liquidLensAmount = rowGlass.liquid.lensAmount
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, top = 12.dp, end = 16.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            // 歌单封面
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(itemScheme.surfaceContainerHighest),
                contentAlignment = Alignment.Center
            ) {
                AsyncImage(
                    model = ImageRequest.Builder(LocalContext.current)
                        .data(coverUrl)
                        .crossfade(true)
                        .error(R.drawable.music)
                        .placeholder(R.drawable.music)
                        .build(),
                    contentDescription = coverText,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop
                )
            }

            Spacer(modifier = Modifier.width(20.dp))

            // 歌单信息
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.Center
            ) {
                Text(
                    text = playlist.name,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    color = itemScheme.onSurface
                )
                Spacer(modifier = Modifier.height(1.dp))
                Text(
                    text = songsCountLabelText,
                    fontSize = 14.sp,
                    color = itemScheme.onSurfaceVariant
                )
            }

            // 单个更多入口：编辑 / 分享 / 删除
            if (!isMyFavorites) {
                Box {
                    IconButton(
                        onClick = { actionsExpanded = true },
                        modifier = Modifier.size(40.dp),
                        colors = IconButtonDefaults.iconButtonColors(
                            containerColor = Color.Transparent
                        )
                    ) {
                        NekoIcon(
                            imageVector = Icons.Default.MoreVert,
                            contentDescription = moreText,
                            tint = itemScheme.onSurfaceVariant
                        )
                    }
                    DropdownMenu(
                        expanded = actionsExpanded,
                        onDismissRequest = { actionsExpanded = false },
                    ) {
                        DropdownMenuItem(
                            text = { Text(editText, fontSize = 14.sp) },
                            leadingIcon = {
                                NekoIcon(
                                    imageVector = Icons.Default.Create,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                            },
                            onClick = {
                                actionsExpanded = false
                                onEdit()
                            },
                        )
                        DropdownMenuItem(
                            text = { Text(shareText, fontSize = 14.sp) },
                            leadingIcon = {
                                NekoIcon(
                                    imageVector = Icons.Default.Share,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                            },
                            onClick = {
                                actionsExpanded = false
                                onShare()
                            },
                        )
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = deleteText,
                                    fontSize = 14.sp,
                                    color = RoseRed,
                                )
                            },
                            leadingIcon = {
                                NekoIcon(
                                    imageVector = Icons.Default.Delete,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                    tint = RoseRed,
                                )
                            },
                            onClick = {
                                actionsExpanded = false
                                onDelete()
                            }
                        )
                    }
                }
            }
        }
    }
}

private sealed class ImportDestination {
    data class UserPlaylist(val id: Int, val name: String) : ImportDestination()
    data object NewPlaylist : ImportDestination()
}

private data class ImportProgress(
    val total: Int = 0,
    val finished: Int = 0,
    val currentTitle: String = "",
    val downloadPercent: Int = -1,
) {
    /** 有总数时才给确定进度，否则让界面显示转圈。 */
    val fraction: Float?
        get() = if (total > 0) (finished.toFloat() / total).coerceIn(0f, 1f) else null
}

private fun importLoadingText(base: String, progress: ImportProgress): String = buildString {
    append(base)
    if (progress.total > 0) {
        append(" ${progress.finished}/${progress.total}")
    }
}

private fun importDetailText(progress: ImportProgress): String {
    val title = progress.currentTitle
    val percent = if (progress.downloadPercent in 0..100) "${progress.downloadPercent}%" else ""
    return when {
        title.isBlank() -> percent
        percent.isBlank() -> title
        else -> "$title · $percent"
    }
}

private fun applyPullTrack(current: ImportProgress, track: ExternalPullTrack): ImportProgress {
    val total = if (track.total > 0) track.total else current.total
    return if (track.status == "downloading" || track.status == "matching") {
        current.copy(
            total = total,
            currentTitle = listOf(track.title, track.artist)
                .filter { it.isNotBlank() }
                .joinToString(" — "),
            downloadPercent = -1,
        )
    } else {
        current.copy(
            total = total,
            finished = current.finished + 1,
            downloadPercent = -1,
        )
    }
}

private fun applyPullProgress(current: ImportProgress, progress: ExternalPullProgress): ImportProgress =
    if (progress.percent in 0..100) current.copy(downloadPercent = progress.percent) else current

private data class ImportDestinationOption(
    val destination: ImportDestination,
    val label: String,
)

@Composable
private fun TopLevelImportDialogVisibility(
    visible: Boolean,
    content: @Composable () -> Unit,
) {
    val visibilityState = remember { MutableTransitionState(false) }

    LaunchedEffect(visible) {
        visibilityState.targetState = visible
    }

    if (visibilityState.currentState || visibilityState.targetState) {
        Popup(
            alignment = Alignment.TopStart,
            properties = PopupProperties(focusable = true),
        ) {
            AnimatedVisibility(
                visibleState = visibilityState,
                enter = LiquidCenterModalTransitions.Enter,
                exit = LiquidCenterModalTransitions.Exit,
                modifier = Modifier.fillMaxSize(),
            ) {
                content()
            }
        }
    }
}

@Composable
private fun ImportPlaylistSourceDialog(
    sampleBackdrop: LayerBackdrop,
    onNeteaseClick: () -> Unit,
    onQqClick: () -> Unit,
    onKugouClick: () -> Unit,
    onQishuiClick: () -> Unit,
    onDismiss: () -> Unit,
) {
    val title = stringResource(R.string.import_playlist_source_title)
    val neteaseLabel = stringResource(R.string.import_source_netease)
    val qqLabel = stringResource(R.string.import_source_qq)
    val kugouLabel = stringResource(R.string.import_source_kugou)
    val qishuiLabel = stringResource(R.string.import_source_qishui)
    val scheme = MaterialTheme.colorScheme
    val isDark = isAppDarkTheme()
    val dialogGlass = LiquidGlassDefaults.myPlaylistsDialog
    val optionGlass = LiquidGlassDefaults.myPlaylistsDialogInput
    val titleColor = if (isDark) MyPlaylistsDarkPrimaryText else scheme.onSurface
    val mutedColor = if (isDark) MyPlaylistsDarkSecondaryText else scheme.onSurfaceVariant

    GlassDialogOverlay(sampleBackdrop = sampleBackdrop, onDismiss = onDismiss) {
        GlassSurface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(24.dp),
            sampleBackdrop = sampleBackdrop,
            backgroundAlpha = dialogGlass.tint.background(isDark),
            borderAlpha = dialogGlass.tint.border(isDark),
            highlightAlpha = dialogGlass.tint.highlight(isDark),
            borderColor = if (isDark) {
                SakuraPink.copy(alpha = LiquidGlassDefaults.appUpdateDialogDarkBorderSakuraAlpha)
            } else {
                scheme.outline
            },
            liquidBlur = dialogGlass.liquid.blur,
            liquidLensHeight = dialogGlass.liquid.lensHeight,
            liquidLensAmount = dialogGlass.liquid.lensAmount,
        ) {
            Column(modifier = Modifier.padding(28.dp)) {
                Text(
                    text = title,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold,
                    color = titleColor,
                )
                Spacer(modifier = Modifier.height(20.dp))
                ImportSourceOptionRow(
                    label = neteaseLabel,
                    sampleBackdrop = sampleBackdrop,
                    optionGlass = optionGlass,
                    isDark = isDark,
                    textColor = titleColor,
                    onClick = onNeteaseClick,
                )
                Spacer(modifier = Modifier.height(12.dp))
                ImportSourceOptionRow(
                    label = qqLabel,
                    sampleBackdrop = sampleBackdrop,
                    optionGlass = optionGlass,
                    isDark = isDark,
                    textColor = titleColor,
                    onClick = onQqClick,
                )
                Spacer(modifier = Modifier.height(12.dp))
                ImportSourceOptionRow(
                    label = kugouLabel,
                    sampleBackdrop = sampleBackdrop,
                    optionGlass = optionGlass,
                    isDark = isDark,
                    textColor = titleColor,
                    onClick = onKugouClick,
                )
                Spacer(modifier = Modifier.height(12.dp))
                ImportSourceOptionRow(
                    label = qishuiLabel,
                    sampleBackdrop = sampleBackdrop,
                    optionGlass = optionGlass,
                    isDark = isDark,
                    textColor = titleColor,
                    onClick = onQishuiClick,
                )
            }
        }
    }
}

@Composable
private fun ImportSourceOptionRow(
    label: String,
    sampleBackdrop: LayerBackdrop,
    optionGlass: com.neko.music.ui.components.LiquidGlassPanel,
    isDark: Boolean,
    textColor: Color,
    onClick: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    GlassSurface(
        modifier = Modifier
            .fillMaxWidth()
            .height(52.dp)
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(14.dp),
        sampleBackdrop = sampleBackdrop,
        backgroundAlpha = optionGlass.tint.background(isDark),
        borderAlpha = optionGlass.tint.border(isDark),
        highlightAlpha = optionGlass.tint.highlight(isDark),
        borderColor = if (isDark) Color.White.copy(alpha = 0.22f) else scheme.outline,
        liquidBlur = optionGlass.liquid.blur,
        liquidLensHeight = optionGlass.liquid.lensHeight,
        liquidLensAmount = optionGlass.liquid.lensAmount,
    ) {
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = label,
                fontSize = 16.sp,
                fontWeight = FontWeight.Medium,
                color = textColor,
            )
        }
    }
}

@Composable
private fun PlaylistIdDialog(
    playlistId: String,
    destinationOptions: List<ImportDestinationOption>,
    selectedDestination: ImportDestination?,
    newPlaylistName: String,
    isLoading: Boolean,
    loadingText: String,
    progressFraction: Float?,
    detailText: String,
    sampleBackdrop: LayerBackdrop,
    dialogTitleText: String,
    idHintText: String,
    onIdChange: (String) -> Unit,
    onDestinationChange: (ImportDestination) -> Unit,
    onNewPlaylistNameChange: (String) -> Unit,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val title = dialogTitleText
    val idLabel = stringResource(R.string.playlist_id)
    val idHint = idHintText
    val destinationLabel = stringResource(R.string.import_destination_label)
    val newNameLabel = stringResource(R.string.import_new_playlist_name)
    val newNameHint = stringResource(R.string.import_new_playlist_name_hint)
    val cancelText = stringResource(R.string.cancel)
    val confirmText = stringResource(R.string.confirm)

    val scheme = MaterialTheme.colorScheme
    val isDark = isAppDarkTheme()
    val dialogGlass = LiquidGlassDefaults.myPlaylistsDialog
    val inputGlass = LiquidGlassDefaults.myPlaylistsDialogInput
    val confirmGlass = LiquidGlassDefaults.myPlaylistsDialogPrimaryButton
    val titleColor = if (isDark) MyPlaylistsDarkPrimaryText else scheme.onSurface
    val mutedColor = if (isDark) MyPlaylistsDarkSecondaryText else scheme.onSurfaceVariant
    val inputTextColor = if (isDark) MyPlaylistsDarkPrimaryText else scheme.onSurface
    val placeholderColor = if (isDark) MyPlaylistsDarkPlaceholderText else scheme.onSurfaceVariant
    val scrollState = rememberScrollState()
    val showNewPlaylistName = selectedDestination is ImportDestination.NewPlaylist
    val canConfirm = !isLoading &&
        playlistId.isNotBlank() &&
        selectedDestination != null &&
        (!showNewPlaylistName || newPlaylistName.isNotBlank())

    GlassDialogOverlay(
        sampleBackdrop = sampleBackdrop,
        onDismiss = { if (!isLoading) onDismiss() },
    ) {
        GlassSurface(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 560.dp),
            shape = RoundedCornerShape(24.dp),
            sampleBackdrop = sampleBackdrop,
            backgroundAlpha = dialogGlass.tint.background(isDark),
            borderAlpha = dialogGlass.tint.border(isDark),
            highlightAlpha = dialogGlass.tint.highlight(isDark),
            borderColor = if (isDark) {
                SakuraPink.copy(alpha = LiquidGlassDefaults.appUpdateDialogDarkBorderSakuraAlpha)
            } else {
                scheme.outline
            },
            liquidBlur = dialogGlass.liquid.blur,
            liquidLensHeight = dialogGlass.liquid.lensHeight,
            liquidLensAmount = dialogGlass.liquid.lensAmount,
        ) {
            Box {
                Column(
                    modifier = Modifier
                        .padding(28.dp)
                        .verticalScroll(scrollState),
                ) {
                Text(
                    text = title,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold,
                    color = titleColor,
                )
                Spacer(modifier = Modifier.height(20.dp))
                Text(text = idLabel, fontSize = 14.sp, color = mutedColor)
                Spacer(modifier = Modifier.height(8.dp))
                GlassSurface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(68.dp),
                    shape = RoundedCornerShape(14.dp),
                    sampleBackdrop = sampleBackdrop,
                    backgroundAlpha = inputGlass.tint.background(isDark),
                    borderAlpha = inputGlass.tint.border(isDark),
                    highlightAlpha = inputGlass.tint.highlight(isDark),
                    borderColor = if (isDark) Color.White.copy(alpha = 0.22f) else scheme.outline,
                    liquidBlur = inputGlass.liquid.blur,
                    liquidLensHeight = inputGlass.liquid.lensHeight,
                    liquidLensAmount = inputGlass.liquid.lensAmount,
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 18.dp),
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        if (playlistId.isEmpty()) {
                            Text(text = idHint, fontSize = 17.sp, color = placeholderColor)
                        }
                        NekoBasicTextField(
                            value = playlistId,
                            onValueChange = onIdChange,
                            modifier = Modifier.fillMaxWidth(),
                            textStyle = TextStyle(color = inputTextColor, fontSize = 18.sp),
                            singleLine = true,
                            cursorBrush = SolidColor(RoseRed),
                        )
                    }
                }

                Spacer(modifier = Modifier.height(20.dp))
                Text(text = destinationLabel, fontSize = 14.sp, color = mutedColor)
                Spacer(modifier = Modifier.height(8.dp))
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    destinationOptions.forEach { option ->
                        ImportDestinationRow(
                            label = option.label,
                            selected = selectedDestination?.let { it == option.destination } == true,
                            sampleBackdrop = sampleBackdrop,
                            optionGlass = inputGlass,
                            isDark = isDark,
                            textColor = titleColor,
                            mutedColor = mutedColor,
                            onClick = { onDestinationChange(option.destination) },
                        )
                    }
                }

                if (showNewPlaylistName) {
                    Spacer(modifier = Modifier.height(16.dp))
                    Text(text = newNameLabel, fontSize = 14.sp, color = mutedColor)
                    Spacer(modifier = Modifier.height(8.dp))
                    GlassSurface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(56.dp),
                        shape = RoundedCornerShape(14.dp),
                        sampleBackdrop = sampleBackdrop,
                        backgroundAlpha = inputGlass.tint.background(isDark),
                        borderAlpha = inputGlass.tint.border(isDark),
                        highlightAlpha = inputGlass.tint.highlight(isDark),
                        borderColor = if (isDark) Color.White.copy(alpha = 0.22f) else scheme.outline,
                        liquidBlur = inputGlass.liquid.blur,
                        liquidLensHeight = inputGlass.liquid.lensHeight,
                        liquidLensAmount = inputGlass.liquid.lensAmount,
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 16.dp),
                            contentAlignment = Alignment.CenterStart,
                        ) {
                            if (newPlaylistName.isEmpty()) {
                                Text(text = newNameHint, fontSize = 16.sp, color = placeholderColor)
                            }
                            NekoBasicTextField(
                                value = newPlaylistName,
                                onValueChange = onNewPlaylistNameChange,
                                modifier = Modifier.fillMaxWidth(),
                                textStyle = TextStyle(color = inputTextColor, fontSize = 16.sp),
                                singleLine = true,
                                cursorBrush = SolidColor(RoseRed),
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(24.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                ) {
                    TextButton(
                        onClick = onDismiss,
                        enabled = !isLoading,
                    ) {
                        Text(
                            text = cancelText,
                            fontSize = 17.sp,
                            color = mutedColor,
                            fontWeight = FontWeight.Medium,
                        )
                    }
                    Spacer(modifier = Modifier.width(14.dp))
                    GlassSurface(
                        modifier = Modifier
                            .height(48.dp)
                            .clickable(
                                enabled = canConfirm,
                                onClick = onConfirm,
                            ),
                        shape = RoundedCornerShape(14.dp),
                        sampleBackdrop = sampleBackdrop,
                        backgroundAlpha = confirmGlass.background(isDark),
                        borderAlpha = confirmGlass.border(isDark),
                        highlightAlpha = confirmGlass.highlight(isDark),
                        liquidBlur = dialogGlass.liquid.blur,
                        liquidLensHeight = dialogGlass.liquid.lensHeight,
                        liquidLensAmount = dialogGlass.liquid.lensAmount,
                    ) {
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = confirmText,
                                fontSize = 17.sp,
                                color = if (isDark) {
                                    if (canConfirm) {
                                        MyPlaylistsDarkPrimaryText
                                    } else {
                                        SakuraPink.copy(alpha = 0.45f)
                                    }
                                } else {
                                    if (canConfirm) scheme.onSurface else Color.Gray
                                },
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier.padding(horizontal = 20.dp),
                            )
                        }
                    }
                }
                }
                if (isLoading) {
                    Box(
                        modifier = Modifier
                            .matchParentSize()
                            .background(Color.Black.copy(alpha = 0.45f))
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = {},
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(14.dp),
                            modifier = Modifier.padding(horizontal = 40.dp),
                        ) {
                            if (progressFraction != null) {
                                LinearProgressIndicator(
                                    progress = { progressFraction.coerceIn(0f, 1f) },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(8.dp),
                                    color = RoseRed,
                                )
                            } else {
                                NekoInlineSkeleton(width = 160.dp, height = 8.dp)
                            }
                            Text(
                                text = loadingText,
                                fontSize = 15.sp,
                                color = titleColor,
                                fontWeight = FontWeight.Medium,
                            )
                            if (detailText.isNotBlank()) {
                                Text(
                                    text = detailText,
                                    fontSize = 13.sp,
                                    color = titleColor.copy(alpha = 0.75f),
                                    textAlign = TextAlign.Center,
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
private fun ImportDestinationRow(
    label: String,
    selected: Boolean,
    sampleBackdrop: LayerBackdrop,
    optionGlass: com.neko.music.ui.components.LiquidGlassPanel,
    isDark: Boolean,
    textColor: Color,
    mutedColor: Color,
    onClick: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    GlassSurface(
        modifier = Modifier
            .fillMaxWidth()
            .height(48.dp)
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(14.dp),
        sampleBackdrop = sampleBackdrop,
        backgroundAlpha = optionGlass.tint.background(isDark),
        borderAlpha = if (selected) 0.55f else optionGlass.tint.border(isDark),
        highlightAlpha = optionGlass.tint.highlight(isDark),
        borderColor = if (selected) {
            RoseRed.copy(alpha = if (isDark) 0.85f else 0.75f)
        } else if (isDark) {
            Color.White.copy(alpha = 0.22f)
        } else {
            scheme.outline
        },
        liquidBlur = optionGlass.liquid.blur,
        liquidLensHeight = optionGlass.liquid.lensHeight,
        liquidLensAmount = optionGlass.liquid.lensAmount,
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = label,
                fontSize = 15.sp,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                color = if (selected) textColor else mutedColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (selected) {
                NekoIcon(
                    imageVector = Icons.Default.Check,
                    contentDescription = null,
                    tint = RoseRed,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
}

@Composable
private fun PlaylistDeleteConfirmDialog(
    playlistName: String,
    sampleBackdrop: LayerBackdrop,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val isDark = isAppDarkTheme()
    val dialogGlass = LiquidGlassDefaults.myPlaylistsDialog
    val confirmGlass = LiquidGlassDefaults.myPlaylistsDialogPrimaryButton
    val mutedColor = if (isDark) Color(0xFFB8B8D1).copy(alpha = 0.85f) else scheme.onSurfaceVariant

    GlassDialogOverlay(sampleBackdrop = sampleBackdrop, onDismiss = onDismiss) {
        GlassSurface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(24.dp),
            sampleBackdrop = sampleBackdrop,
            backgroundAlpha = dialogGlass.tint.background(isDark),
            borderAlpha = dialogGlass.tint.border(isDark),
            highlightAlpha = dialogGlass.tint.highlight(isDark),
            borderColor = if (isDark) {
                SakuraPink.copy(alpha = LiquidGlassDefaults.appUpdateDialogDarkBorderSakuraAlpha)
            } else {
                scheme.outline
            },
            liquidBlur = dialogGlass.liquid.blur,
            liquidLensHeight = dialogGlass.liquid.lensHeight,
            liquidLensAmount = dialogGlass.liquid.lensAmount,
        ) {
            Column(modifier = Modifier.padding(28.dp)) {
                Text(
                    text = stringResource(id = R.string.delete_playlist_title),
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold,
                    color = RoseRed,
                )
                Spacer(modifier = Modifier.height(14.dp))
                Text(
                    text = stringResource(id = R.string.delete_playlist_confirm_message, playlistName),
                    fontSize = 16.sp,
                    color = mutedColor,
                    lineHeight = 22.sp,
                )
                Spacer(modifier = Modifier.height(28.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                ) {
                    TextButton(onClick = onDismiss) {
                        Text(
                            text = stringResource(id = R.string.cancel),
                            fontSize = 16.sp,
                            color = mutedColor,
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    GlassSurface(
                        modifier = Modifier
                            .height(44.dp)
                            .clickable(onClick = onConfirm),
                        shape = RoundedCornerShape(14.dp),
                        sampleBackdrop = sampleBackdrop,
                        backgroundAlpha = confirmGlass.background(isDark),
                        borderAlpha = confirmGlass.border(isDark),
                        highlightAlpha = confirmGlass.highlight(isDark),
                        borderColor = RoseRed.copy(alpha = if (isDark) 0.55f else 0.35f),
                        liquidBlur = dialogGlass.liquid.blur,
                        liquidLensHeight = dialogGlass.liquid.lensHeight,
                        liquidLensAmount = dialogGlass.liquid.lensAmount,
                        surfaceTint = RoseRed.copy(alpha = 0.62f),
                    ) {
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = stringResource(id = R.string.delete),
                                fontSize = 16.sp,
                                color = Color.White.copy(alpha = 0.96f),
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier.padding(horizontal = 20.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun PlaylistDialog(
    title: String,
    playlistName: String,
    sampleBackdrop: LayerBackdrop,
    onNameChange: (String) -> Unit,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    val playlistNameText = stringResource(id = R.string.playlist_name)
    val cancelText = stringResource(id = R.string.cancel)
    val confirmText = stringResource(id = R.string.confirm)

    val scheme = MaterialTheme.colorScheme
    val isDarkTheme = isAppDarkTheme()
    val dialogGlass = LiquidGlassDefaults.myPlaylistsDialog
    val inputGlass = LiquidGlassDefaults.myPlaylistsDialogInput
    val confirmGlass = LiquidGlassDefaults.myPlaylistsDialogPrimaryButton
    val titleColor = if (isDarkTheme) MyPlaylistsDarkPrimaryText else scheme.onSurface
    val mutedColor = if (isDarkTheme) MyPlaylistsDarkSecondaryText else scheme.onSurfaceVariant
    val inputTextColor = if (isDarkTheme) MyPlaylistsDarkPrimaryText else scheme.onSurface
    val placeholderColor = if (isDarkTheme) MyPlaylistsDarkPlaceholderText else scheme.onSurfaceVariant

    BackHandler(onBack = onDismiss)

    Box(modifier = Modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onDismiss,
                ),
        )
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center,
        ) {
            GlassSurface(
                modifier = Modifier
                    .widthIn(max = 560.dp)
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {},
                    ),
                shape = RoundedCornerShape(24.dp),
                sampleBackdrop = sampleBackdrop,
                backgroundAlpha = dialogGlass.tint.background(isDarkTheme),
                borderAlpha = dialogGlass.tint.border(isDarkTheme),
                highlightAlpha = dialogGlass.tint.highlight(isDarkTheme),
                borderColor = if (isDarkTheme) {
                    SakuraPink.copy(alpha = LiquidGlassDefaults.appUpdateDialogDarkBorderSakuraAlpha)
                } else {
                    scheme.outline
                },
                liquidBlur = dialogGlass.liquid.blur,
                liquidLensHeight = dialogGlass.liquid.lensHeight,
                liquidLensAmount = dialogGlass.liquid.lensAmount,
            ) {
                Column(modifier = Modifier.padding(32.dp)) {
                    Text(
                        text = title,
                        fontSize = 24.sp,
                        fontWeight = FontWeight.Bold,
                        color = titleColor,
                        letterSpacing = 0.3.sp,
                    )

                    Spacer(modifier = Modifier.height(24.dp))

                    Text(
                        text = playlistNameText,
                        fontSize = 14.sp,
                        color = mutedColor,
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    GlassSurface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp),
                        shape = RoundedCornerShape(14.dp),
                        sampleBackdrop = sampleBackdrop,
                        backgroundAlpha = inputGlass.tint.background(isDarkTheme),
                        borderAlpha = inputGlass.tint.border(isDarkTheme),
                        highlightAlpha = inputGlass.tint.highlight(isDarkTheme),
                        borderColor = if (isDarkTheme) Color.White.copy(alpha = 0.22f) else scheme.outline,
                        liquidBlur = inputGlass.liquid.blur,
                        liquidLensHeight = inputGlass.liquid.lensHeight,
                        liquidLensAmount = inputGlass.liquid.lensAmount,
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 16.dp),
                            contentAlignment = Alignment.CenterStart,
                        ) {
                            if (playlistName.isEmpty()) {
                                Text(
                                    text = playlistNameText,
                                    fontSize = 16.sp,
                                    color = placeholderColor,
                                )
                            }
                            NekoBasicTextField(
                                value = playlistName,
                                onValueChange = onNameChange,
                                modifier = Modifier.fillMaxWidth(),
                                textStyle = TextStyle(
                                    color = inputTextColor,
                                    fontSize = 16.sp,
                                ),
                                singleLine = true,
                                cursorBrush = SolidColor(RoseRed),
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(32.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                    ) {
                        TextButton(onClick = onDismiss) {
                            Text(
                                text = cancelText,
                                fontSize = 17.sp,
                                color = mutedColor,
                                fontWeight = FontWeight.Medium,
                            )
                        }

                        Spacer(modifier = Modifier.width(14.dp))

                        GlassSurface(
                            modifier = Modifier
                                .height(48.dp)
                                .clickable(
                                    enabled = playlistName.isNotBlank(),
                                    onClick = onConfirm,
                                ),
                            shape = RoundedCornerShape(14.dp),
                            sampleBackdrop = sampleBackdrop,
                            backgroundAlpha = confirmGlass.background(isDarkTheme),
                            borderAlpha = confirmGlass.border(isDarkTheme),
                            highlightAlpha = confirmGlass.highlight(isDarkTheme),
                            liquidBlur = dialogGlass.liquid.blur,
                            liquidLensHeight = dialogGlass.liquid.lensHeight,
                            liquidLensAmount = dialogGlass.liquid.lensAmount,
                        ) {
                            Box(
                                modifier = Modifier.fillMaxSize(),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = confirmText,
                                    fontSize = 17.sp,
                                    color = if (isDarkTheme) {
                                        if (playlistName.isNotBlank()) {
                                            MyPlaylistsDarkPrimaryText
                                        } else {
                                            SakuraPink.copy(alpha = 0.45f)
                                        }
                                    } else {
                                        if (playlistName.isNotBlank()) scheme.onSurface else Color.Gray
                                    },
                                    fontWeight = FontWeight.Medium,
                                    modifier = Modifier.padding(horizontal = 20.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun showImportSummaryToast(
    context: android.content.Context,
    added: Int,
    failed: Int,
) {
    val text = when {
        failed > 0 && added > 0 ->
            context.getString(R.string.import_netease_import_partial, added, failed)
        added > 0 ->
            context.getString(R.string.import_netease_import_success, added)
        else ->
            context.getString(
                R.string.import_netease_import_failed,
                context.getString(R.string.import_netease_no_matched_to_import),
            )
    }
    Toast.makeText(context, text, Toast.LENGTH_LONG).show()
}
