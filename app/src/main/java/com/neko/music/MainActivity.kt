package com.neko.music

import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import com.neko.music.debug.NekoLog as Log
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.lifecycleScope
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.Alignment
import androidx.compose.foundation.background
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.shadow
import androidx.compose.foundation.layout.offset

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.TextButton
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import androidx.compose.ui.unit.sp
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.core.SeekableTransitionState
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.rememberTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.ui.zIndex
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.size.Precision
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberCombinedBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.neko.music.data.model.Music
import com.neko.music.service.MusicPlayerManager
import com.neko.music.ui.components.BottomNavigationBar
import com.neko.music.ui.components.BottomSearchButton
import com.neko.music.ui.components.BottomNavItem
import com.neko.music.ui.components.LocalLiquidLayerBackdrop
import com.neko.music.ui.components.LocalNavHostRecordingBackdrop
import com.neko.music.ui.components.MarkdownContent
import com.neko.music.ui.components.MeloXMiniPlayer
import com.neko.music.ui.components.NekoMediaContentWidth
import com.neko.music.ui.components.NekoReadableContentWidth
import com.neko.music.ui.components.PlayerPresentationHost
import com.neko.music.ui.components.nekoPlayerSettlementSpec
import com.neko.music.ui.components.reboundPlayerToClosed
import com.neko.music.ui.components.reboundPlayerToOpen
import com.neko.music.ui.home.HomeLiquidHeroOverlay
import com.neko.music.ui.home.HomeLiquidHeroState
import com.neko.music.ui.list.LatestLiquidBarState
import com.neko.music.ui.list.LatestLiquidTopBarOverlay
import com.neko.music.ui.list.RankingLiquidBarState
import com.neko.music.ui.list.RankingLiquidTopBarOverlay
import com.neko.music.ui.search.SearchLiquidBarState
import com.neko.music.ui.screens.HomeScreen
import com.neko.music.navigation.AuthRoutes
import com.neko.music.ui.screens.LocalMusicScreen
import com.neko.music.ui.screens.LoginScreen
import com.neko.music.ui.screens.ArtistDetailScreen
import com.neko.music.ui.screens.MineScreen
import com.neko.music.ui.screens.NotificationInboxScreen
import com.neko.music.ui.screens.PlaylistScreen
import com.neko.music.ui.screens.LegalDocumentScreen
import com.neko.music.ui.screens.RecentPlayScreen
import com.neko.music.ui.screens.MusicRecognitionScreen
import com.neko.music.ui.screens.QrScanScreen
import com.neko.music.ui.screens.SearchResultScreen
import com.neko.music.ui.screens.FavoriteScreen
import com.neko.music.ui.screens.AboutScreen
import com.neko.music.ui.screens.SettingsScreen
import com.neko.music.ui.screens.PersonalizationScreen
import com.neko.music.ui.screens.LyricsPersonalizationScreen
import com.neko.music.ui.screens.CacheManagementScreen
import com.neko.music.ui.screens.AccountInfoScreen
import com.neko.music.ui.screens.LiquidCenterModalTransitions
import com.neko.music.ui.components.LogoutGlassDialog
import com.neko.music.ui.screens.VipScreen
import com.neko.music.ui.screens.MyPlaylistsScreen
import com.neko.music.ui.screens.PlaylistDetailScreen
import com.neko.music.ui.screens.RankingScreen
import com.neko.music.ui.screens.LatestScreen
import com.neko.music.ui.screens.UploadedMusicScreen
import com.neko.music.ui.screens.DailyRecommendationScreen
import com.neko.music.config.AppConfig
import com.neko.music.debug.DebugLogOverlayService
import com.neko.music.data.lan.LanDeviceManager
import com.neko.music.data.manager.PlaylistManager
import com.neko.music.data.manager.PrivacyConsentManager
import com.neko.music.data.manager.LegalRepository
import com.neko.music.data.manager.SelectedLegalDocument
import com.neko.music.data.manager.TogetherQueueAppendResult
import com.neko.music.data.manager.TogetherSessionManager
import com.neko.music.util.UrlConfig
import com.neko.music.util.AppHaptics
import com.neko.music.util.PlayerCoverPrefetchSizePx
import com.neko.music.util.playerCoverMemoryKey
import com.neko.music.ui.theme.Neko歌姬计划
import com.neko.music.ui.theme.RoseRed
import com.neko.music.ui.components.LocalLiquidGlassHardwareEffectsEnabled
import com.neko.music.ui.components.LocalLiquidGlassUiScale
import com.neko.music.ui.components.isLiquidGlassEffectActive
import com.neko.music.ui.components.readLiquidGlassUiScale
import com.neko.music.ui.components.rememberLiquidPageBackdrop
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.receiveAsFlow
import java.net.URLEncoder

internal fun playerGestureDeltaFraction(
    deltaY: Float,
    dragOriginMini: Boolean,
    travelPx: Float,
): Float {
    val distance = travelPx.coerceAtLeast(1f)
    return (if (dragOriginMini) -deltaY else deltaY) / distance
}

class MainActivity : ComponentActivity() {
    private val PREFS_NAME = "app_prefs"
    private val KEY_FIRST_LAUNCH = "first_launch"

    // 启动页状态
    private var showSplash by mutableStateOf(false)
    private var privacyAccepted by mutableStateOf(false)
    private var pendingIntentAfterConsent: Intent? = null
    private var appServicesStarted = false
    internal var ssoSessionVersion by mutableIntStateOf(0)
        private set

    override fun attachBaseContext(base: Context) {
        super.attachBaseContext(updateBaseContextLocale(base))
    }

    /**
     * 更新 baseContext 的语言设置
     */
    private fun updateBaseContextLocale(context: Context): Context {
        val languagePrefs = context.getSharedPreferences("app_settings", Context.MODE_PRIVATE)
        val language = languagePrefs.getString("language", "system") ?: "system"
        
        val locale = when (language) {
            "zh" -> java.util.Locale.SIMPLIFIED_CHINESE
            "nya" -> java.util.Locale.ROOT
            "en" -> java.util.Locale.ENGLISH
            else -> java.util.Locale.getDefault() // 跟随系统
        }
        
        java.util.Locale.setDefault(locale)
        
        val config = context.resources.configuration
        config.setLocale(locale)
        
        return context.createConfigurationContext(config)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        // 先切回正常主题，避免原生 Splash 背景一直显示
        setTheme(R.style.Theme_Neko歌姬计划)
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            navigationBarStyle = SystemBarStyle.auto(
                android.graphics.Color.TRANSPARENT,
                android.graphics.Color.TRANSPARENT,
            )
        )
        // 播放页与底部渐隐层需要真正延伸到系统导航栏区域，避免系统自动添加白色对比度遮罩。
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            window.isNavigationBarContrastEnforced = false
        }
        privacyAccepted = PrivacyConsentManager.hasAccepted(this)
        pendingIntentAfterConsent = intent

        // 检查是否是首次启动
        val prefs = getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val isFirstLaunch = prefs.getBoolean(KEY_FIRST_LAUNCH, true)

        if (isFirstLaunch) {
            // 首次启动，显示开屏
            prefs.edit().putBoolean(KEY_FIRST_LAUNCH, false).apply()
            showSplash = true
        }

        if (privacyAccepted) {
            startAppServicesAfterPrivacyAccepted()
        }

        setContent {
            AppThemeWrapper {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = Color.Transparent
                ) {
                    if (showSplash) {
                        SplashScreen(onAnimationComplete = {
                            showSplash = false
                        })
                    } else if (!privacyAccepted) {
                        PrivacyConsentScreen(
                            onAgree = { revision ->
                                PrivacyConsentManager.accept(this@MainActivity, revision)
                                privacyAccepted = true
                                startAppServicesAfterPrivacyAccepted()
                            },
                            onDisagree = {
                                finishAffinity()
                            }
                        )
                    } else {
                        MainScreen()
                    }
                }
            }
        }
    }

    private fun startAppServicesAfterPrivacyAccepted() {
        if (!appServicesStarted) {
            MusicPlayerService.startService(this)
            checkAndStartServices()
            appServicesStarted = true
        }
        if (BuildConfig.DEBUG) {
            window.decorView.post {
                DebugLogOverlayService.ensureRunning(this, requestPermission = true)
            }
        }
        pendingIntentAfterConsent?.let {
            handleIntent(it)
            pendingIntentAfterConsent = null
        }
    }

    /**
     * 解析外部传入的 Deep Link Intent
     * 只解析ID，标题和歌手由应用内部通过API获取
     */
    private fun handleIntent(intent: Intent?) {
        intent?.data?.let { uri ->
            Log.d("MainActivity", "收到 Deep Link: $uri")
            when (uri.host) {
                "sso" -> {
                    if (uri.path == "/complete") {
                        handleSsoHandoff(uri.getQueryParameter("handoff"))
                    }
                }
                "search" -> {
                    com.neko.music.util.DeepLinkHandler.deepLinkEvent.trySend(
                        com.neko.music.util.DeepLinkHandler.DeepLinkRoute.Search
                    )
                }
                "qr" -> {
                    com.neko.music.util.DeepLinkHandler.deepLinkEvent.trySend(
                        com.neko.music.util.DeepLinkHandler.DeepLinkRoute.QrScan
                    )
                }
                "recognition" -> {
                    com.neko.music.util.DeepLinkHandler.deepLinkEvent.trySend(
                        com.neko.music.util.DeepLinkHandler.DeepLinkRoute.Recognition
                    )
                }
                "player" -> {
                    val id = uri.pathSegments.getOrNull(0)?.toIntOrNull()
                    if (id != null) {
                        com.neko.music.util.DeepLinkHandler.deepLinkEvent.trySend(
                            com.neko.music.util.DeepLinkHandler.DeepLinkRoute.Player(id)
                        )
                        Log.d("MainActivity", "Deep Link -> Player: id=$id")
                    }
                }
                "playlist" -> {
                    val id = uri.pathSegments.getOrNull(0)?.toIntOrNull()
                    if (id != null) {
                        com.neko.music.util.DeepLinkHandler.deepLinkEvent.trySend(
                            com.neko.music.util.DeepLinkHandler.DeepLinkRoute.Playlist(id)
                        )
                        Log.d("MainActivity", "Deep Link -> Playlist: id=$id")
                    }
                }
                "together" -> {
                    val token = uri.pathSegments.firstOrNull()?.trim().orEmpty()
                    if (token.isNotBlank()) {
                        com.neko.music.util.DeepLinkHandler.deepLinkEvent.trySend(
                            com.neko.music.util.DeepLinkHandler.DeepLinkRoute.Together(token)
                        )
                        Log.d("MainActivity", "Deep Link -> Together room")
                    }
                }
                else -> {
                    if (uri.host == "music.nekocore.cn" && isNativeSsoCompleteLink(uri)) {
                        handleSsoHandoff(uri.getQueryParameter("handoff"))
                        return@let
                    }
                    // 兼容 https://music.nekocore.cn/detail/{id}（站点实际路径）
                    // 以及 https://…/player/{id}、https://…/playlist/{id}
                    val path = uri.path ?: return@let
                    when {
                        path.startsWith("/detail/") -> {
                            val id = path.removePrefix("/detail/").substringBefore("/").substringBefore("?").toIntOrNull()
                            if (id != null) {
                                com.neko.music.util.DeepLinkHandler.deepLinkEvent.trySend(
                                    com.neko.music.util.DeepLinkHandler.DeepLinkRoute.Player(id)
                                )
                                Log.d("MainActivity", "Deep Link HTTPS -> Player (detail): id=$id")
                            }
                        }
                        path.startsWith("/player/") -> {
                            val id = path.removePrefix("/player/").substringBefore("/").substringBefore("?").toIntOrNull()
                            if (id != null) {
                                com.neko.music.util.DeepLinkHandler.deepLinkEvent.trySend(
                                    com.neko.music.util.DeepLinkHandler.DeepLinkRoute.Player(id)
                                )
                                Log.d("MainActivity", "Deep Link HTTPS -> Player: id=$id")
                            }
                        }
                        path.startsWith("/playlist/") -> {
                            val id = path.removePrefix("/playlist/").substringBefore("/").substringBefore("?").toIntOrNull()
                            if (id != null) {
                                com.neko.music.util.DeepLinkHandler.deepLinkEvent.trySend(
                                    com.neko.music.util.DeepLinkHandler.DeepLinkRoute.Playlist(id)
                                )
                                Log.d("MainActivity", "Deep Link HTTPS -> Playlist: id=$id")
                            }
                        }
                        path.startsWith("/together/") -> {
                            val token = path.removePrefix("/together/")
                                .substringBefore("/")
                                .substringBefore("?")
                                .trim()
                            if (token.isNotBlank()) {
                                com.neko.music.util.DeepLinkHandler.deepLinkEvent.trySend(
                                    com.neko.music.util.DeepLinkHandler.DeepLinkRoute.Together(token)
                                )
                                Log.d("MainActivity", "Deep Link HTTPS -> Together room")
                            }
                        }
                        path == "/privacy" || path == "/privacy/" -> {
                            com.neko.music.util.DeepLinkHandler.deepLinkEvent.trySend(
                                com.neko.music.util.DeepLinkHandler.DeepLinkRoute.PrivacyPolicy
                            )
                            Log.d("MainActivity", "Deep Link HTTPS -> PrivacyPolicy")
                        }
                    }
                }
            }
        }
    }

    private fun isNativeSsoCompleteLink(uri: android.net.Uri): Boolean =
        uri.path == "/sso/native-complete"
            && uri.getQueryParameter("client") == "android"

    internal fun handleSsoHandoff(handoff: String?) {
        if (handoff.isNullOrBlank()) {
            Log.w("MainActivity", "SSO 回跳缺少 handoff")
            android.widget.Toast.makeText(this, "登录交接参数缺失，请重新登录", android.widget.Toast.LENGTH_LONG).show()
            return
        }
        Log.d("MainActivity", "开始领取 SSO handoff")
        lifecycleScope.launch {
            val response = com.neko.music.data.api.UserApi().claimSso(handoff)
            val data = response.data
            if (response.success && data != null) {
                com.neko.music.data.manager.TokenManager(this@MainActivity).saveToken(
                    token = data.token,
                    userId = data.user.id,
                    nickname = data.user.nickname,
                    email = data.user.email,
                    isVip = data.user.isVip,
                    vipExpiresAt = data.user.vipExpiresAt,
                    idToken = data.idToken,
                )
                ssoSessionVersion += 1
                Log.i("MainActivity", "SSO 登录成功: userId=${data.user.id}")
                android.widget.Toast.makeText(this@MainActivity, "NekoAuth 登录成功", android.widget.Toast.LENGTH_SHORT).show()
            } else {
                Log.w("MainActivity", "SSO 登录交接失败: ${response.message}")
                android.widget.Toast.makeText(
                    this@MainActivity,
                    response.message.ifBlank { "登录交接失败，请重新登录" },
                    android.widget.Toast.LENGTH_LONG,
                ).show()
            }
        }
    }
    
    /**
     * 检查所有开关状态并启动相应的服务
     */
    private fun checkAndStartServices() {
        // 检查桌面歌词开关
        val desktopLyricPrefs = getSharedPreferences("desktop_lyric", Context.MODE_PRIVATE)
        val isDesktopLyricEnabled = desktopLyricPrefs.getBoolean("desktop_lyric_enabled", false)
        
        if (isDesktopLyricEnabled) {
            // 检查悬浮窗权限
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                if (Settings.canDrawOverlays(this)) {
                    val intent = Intent(this, com.neko.music.desktoplyric.DesktopLyricService::class.java)
                    intent.action = com.neko.music.desktoplyric.DesktopLyricService.ACTION_SHOW
                    startService(intent)
                    Log.d("MainActivity", "桌面歌词已开启，启动桌面歌词服务")
                } else {
                    Log.d("MainActivity", "桌面歌词已开启但没有悬浮窗权限")
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        if (privacyAccepted && BuildConfig.DEBUG) {
            DebugLogOverlayService.ensureRunning(this, requestPermission = false)
        }
    }

    override fun onPause() {
        super.onPause()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (!PrivacyConsentManager.hasAccepted(this)) {
            pendingIntentAfterConsent = intent
            return
        }
        // 处理 Deep Link（应用在后台时被唤醒）
        handleIntent(intent)
        // 从后台返回，不需要恢复播放，只检查收藏状态
        val context = this
        val playerManager = MusicPlayerManager.getInstance(context)
        playerManager.checkFavoriteStatus()
    }

}

@Composable
private fun PrivacyConsentScreen(
    onAgree: (String) -> Unit,
    onDisagree: () -> Unit,
) {
    val context = LocalContext.current
    var loading by remember { mutableStateOf(true) }
    var errorMessage by remember { mutableStateOf("") }
    var revision by remember { mutableStateOf("") }
    var privacy by remember { mutableStateOf<SelectedLegalDocument?>(null) }
    var terms by remember { mutableStateOf<SelectedLegalDocument?>(null) }
    var expanded by remember { mutableStateOf("") }
    var reloadToken by remember { mutableStateOf(0) }

    LaunchedEffect(reloadToken) {
        loading = true
        errorMessage = ""
        try {
            val data = LegalRepository.load(
                context = context,
            )
            val privacyDoc = LegalRepository.select(data.privacyPolicy)
            val termsDoc = LegalRepository.select(data.userAgreement)
            if (privacyDoc == null || termsDoc == null || data.revision.isBlank()) {
                privacy = null
                terms = null
                revision = ""
                errorMessage = context.getString(R.string.legal_load_failed)
            } else {
                privacy = privacyDoc
                terms = termsDoc
                revision = data.revision
            }
        } catch (e: Exception) {
            privacy = null
            terms = null
            revision = ""
            errorMessage = e.message?.takeIf { it.isNotBlank() }
                ?: context.getString(R.string.legal_load_failed)
        } finally {
            loading = false
        }
    }

    androidx.activity.compose.BackHandler(enabled = true) {
        onDisagree()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(24.dp)
            .verticalScroll(rememberScrollState()),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            when {
                loading -> {
                    CircularProgressIndicator(color = RoseRed, strokeWidth = 2.dp)
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = context.getString(R.string.legal_loading),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 13.sp,
                    )
                }

                errorMessage.isNotBlank() -> {
                    Text(
                        text = context.getString(R.string.legal_load_failed),
                        color = MaterialTheme.colorScheme.onSurface,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = errorMessage,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 13.sp,
                        lineHeight = 21.sp,
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    TextButton(onClick = { reloadToken += 1 }) {
                        Text(
                            text = context.getString(R.string.legal_retry),
                            color = RoseRed,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }

                privacy != null && terms != null -> {
                    val privacyDoc = privacy!!
                    val termsDoc = terms!!
                    Text(
                        text = privacyDoc.title.ifBlank { "Neko歌姬计划隐私政策" },
                        color = MaterialTheme.colorScheme.onSurface,
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center,
                    )
                    if (privacyDoc.summary.isNotBlank()) {
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            text = privacyDoc.summary,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = 14.sp,
                            lineHeight = 22.sp,
                        )
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = "请阅读并同意《用户协议》与《隐私政策》后继续使用。如果您不同意，我们将不会进入应用主界面。",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 14.sp,
                        lineHeight = 22.sp,
                    )
                    Spacer(modifier = Modifier.height(14.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(
                            onClick = { expanded = if (expanded == "privacy") "" else "privacy" }
                        ) {
                            Text(
                                text = if (expanded == "privacy") "收起隐私政策" else "查看隐私政策",
                                color = RoseRed,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                        TextButton(
                            onClick = { expanded = if (expanded == "terms") "" else "terms" }
                        ) {
                            Text(
                                text = if (expanded == "terms") "收起用户协议" else "查看用户协议",
                                color = RoseRed,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                    if (expanded == "privacy") {
                        Spacer(modifier = Modifier.height(10.dp))
                        MarkdownContent(
                            markdown = privacyDoc.content,
                            modifier = Modifier.fillMaxWidth(),
                            textColor = MaterialTheme.colorScheme.onSurface,
                            mutedColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            accent = RoseRed,
                        )
                    } else if (expanded == "terms") {
                        Spacer(modifier = Modifier.height(10.dp))
                        MarkdownContent(
                            markdown = termsDoc.content,
                            modifier = Modifier.fillMaxWidth(),
                            textColor = MaterialTheme.colorScheme.onSurface,
                            mutedColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            accent = RoseRed,
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(20.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                TextButton(
                    modifier = Modifier.weight(1f),
                    onClick = onDisagree,
                ) {
                    Text(text = "不同意并退出")
                }
                androidx.compose.material3.Button(
                    modifier = Modifier.weight(1f),
                    enabled = !loading && privacy != null && terms != null && revision.isNotBlank(),
                    onClick = { onAgree(revision) },
                ) {
                    Text(text = "同意并继续")
                }
            }
        }
    }
}

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun MainScreen() {
    val context = androidx.compose.ui.platform.LocalContext.current
    val playerManager = MusicPlayerManager.getInstance(context)
    val scope = rememberCoroutineScope()
    val togetherState by TogetherSessionManager.state.collectAsState()
    val togetherActive = togetherState != null

    fun addToPlaybackQueue(musicList: List<Music>) {
        if (musicList.isEmpty()) return
        scope.launch {
            val message = when (val result = TogetherSessionManager.appendMusic(musicList)) {
                is TogetherQueueAppendResult.Submitted ->
                    context.getString(R.string.together_queue_submitted_format, result.count)
                TogetherQueueAppendResult.NoTracks ->
                    context.getString(R.string.together_queue_no_tracks)
                TogetherQueueAppendResult.Unavailable ->
                    context.getString(R.string.together_operation_failed)
                null -> {
                    val playable = musicList.filter { it.playable }
                    if (playable.isEmpty()) {
                        context.getString(R.string.music_not_playable)
                    } else {
                        val playlistManager = PlaylistManager.getInstance(context)
                        playable.forEach { playlistManager.addToPlaylist(it) }
                        context.getString(R.string.playlist_added_to_queue_format, playable.size)
                    }
                }
            }
            Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
        }
    }

    val navController = rememberNavController()
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route

    // 检查是否在播放页面
    val isPlayerScreen = currentRoute?.startsWith("player") == true
    val isAuthScreen = AuthRoutes.isAuthRoute(currentRoute)

    // 获取播放器状态
    val isPlaying by playerManager.isPlaying.collectAsState()
    val currentMusicUrl by playerManager.currentMusicUrl.collectAsState()
    val currentMusicTitle by playerManager.currentMusicTitle.collectAsState()
    val currentMusicArtist by playerManager.currentMusicArtist.collectAsState()
    val currentMusicCover by playerManager.currentMusicCover.collectAsState()
    val currentMusicId by playerManager.currentMusicId.collectAsState()
    val duration by playerManager.duration.collectAsState()

    androidx.compose.runtime.LaunchedEffect(currentMusicCover) {
        val url = currentMusicCover?.takeIf { it.isNotBlank() } ?: return@LaunchedEffect
        val request = ImageRequest.Builder(context)
            .data(url)
            .size(PlayerCoverPrefetchSizePx)
            .precision(Precision.INEXACT)
            .memoryCacheKey(playerCoverMemoryKey(url))
            .build()
        SingletonImageLoader.get(context).enqueue(request)
    }

    // 点击、拖动、回弹和反向打断全部驱动同一个 SeekableTransitionState，
    // 迷你栏与全屏页因此始终处在同一条连续时间线上。
    val playerTransitionState = rememberSaveable(
        saver = Saver<SeekableTransitionState<Boolean>, Boolean>(
            save = { it.targetState },
            restore = { SeekableTransitionState(it) },
        ),
    ) { SeekableTransitionState(false) }
    val playerTransition = rememberTransition(
        transitionState = playerTransitionState,
        label = "player_presentation_transition",
    )
    var playerPresentationMusic by remember { mutableStateOf<Music?>(null) }
    var playerPresentationRouteCommitted by remember { mutableStateOf(false) }
    var playerPresentationDeepLinkStyle by remember { mutableStateOf(false) }
    var playerTransitionGeneration by remember { mutableIntStateOf(0) }
    var playerDragOriginMini by remember { mutableStateOf(false) }
    var playerGestureProgress by remember { mutableFloatStateOf(0f) }
    var playerTransitionTargetOpen by remember { mutableStateOf(true) }
    var playerClosingIntent by remember { mutableStateOf(false) }
    var playerTransitionJob by remember { mutableStateOf<Job?>(null) }
    val playerTravelPx = with(LocalDensity.current) {
        (LocalConfiguration.current.screenHeightDp * 0.86f).dp.toPx()
    }.coerceAtLeast(1f)

    fun buildPlayerRoute(music: Music): String {
        val encodedTitle = URLEncoder.encode(music.title, "UTF-8")
        val encodedArtist = URLEncoder.encode(music.artist, "UTF-8")
        return "player/${music.id}/$encodedTitle/$encodedArtist"
    }

    fun openSearch() {
        if (navController.currentDestination?.route?.startsWith("search") == true) return
        Log.d("MainActivity", "导航到搜索页面")
        context.getSharedPreferences("search_state", Context.MODE_PRIVATE)
            .edit()
            .remove("last_search_query")
            .remove("last_search_type")
            .apply()
        navController.navigate("search") {
            launchSingleTop = true
        }
    }

    fun currentMusicForPresentation(): Music = Music(
        id = currentMusicId ?: 0,
        title = currentMusicTitle ?: "未知歌曲",
        artist = currentMusicArtist ?: "未知歌手",
        album = "",
        duration = duration.toInt(),
        coverFilePath = currentMusicCover ?: "",
    )

    fun isCurrentPlayerRoute(): Boolean =
        navController.currentDestination?.route?.startsWith("player") == true

    fun commitPlayerRoute() {
        val music = playerPresentationMusic ?: return
        val route = buildPlayerRoute(music)
        val onPlayerRoute = isCurrentPlayerRoute()
        val routeMusicId = navController.currentBackStackEntry?.arguments?.getInt("id")
        if (onPlayerRoute && routeMusicId == music.id) {
            playerPresentationRouteCommitted = true
            return
        }

        if (playerPresentationDeepLinkStyle) {
            navController.navigate(route) {
                popUpTo(navController.graph.startDestinationId) {
                    saveState = true
                }
                launchSingleTop = true
                restoreState = true
            }
        } else {
            navController.navigate(route) {
                launchSingleTop = true
            }
        }
        playerPresentationRouteCommitted = true
    }

    fun clearPlayerPresentation() {
        playerPresentationMusic = null
        playerPresentationRouteCommitted = false
        playerPresentationDeepLinkStyle = false
    }

    fun currentPlayerExpansion(): Float = when {
        playerTransitionState.currentState == playerTransitionState.targetState ->
            if (playerTransitionState.currentState) 1f else 0f
        !playerTransitionState.currentState ->
            playerTransitionState.fraction.coerceIn(0f, 1f)
        else ->
            (1f - playerTransitionState.fraction).coerceIn(0f, 1f)
    }

    fun cancelPlayerTransitionJob() {
        playerTransitionJob?.cancel()
        playerTransitionJob = null
    }

    fun popPlayerRouteIfNeeded() {
        if (!playerPresentationRouteCommitted) return
        playerPresentationRouteCommitted = false
        if (isCurrentPlayerRoute()) {
            navController.popBackStack()
        }
    }

    fun settlePlayerPresentation(open: Boolean) {
        if (open && playerPresentationMusic == null) return
        val generation = ++playerTransitionGeneration
        playerTransitionTargetOpen = open
        playerClosingIntent = !open
        if (!open) popPlayerRouteIfNeeded()
        cancelPlayerTransitionJob()
        val originMini = playerDragOriginMini
        playerTransitionJob = scope.launch {
            if (open) {
                if (originMini) {
                    playerTransitionState.animateTo(
                        targetState = true,
                        animationSpec = nekoPlayerSettlementSpec(),
                    )
                } else {
                    reboundPlayerToOpen(playerTransitionState)
                }
            } else {
                if (originMini) {
                    reboundPlayerToClosed(playerTransitionState)
                } else {
                    playerTransitionState.animateTo(
                        targetState = false,
                        animationSpec = nekoPlayerSettlementSpec(),
                    )
                }
            }
            if (generation != playerTransitionGeneration) return@launch
            if (open) {
                commitPlayerRoute()
            } else {
                playerTransitionState.snapTo(false)
                clearPlayerPresentation()
            }
            playerTransitionJob = null
        }
    }

    fun openPlayer(music: Music, deepLinkStyle: Boolean = false) {
        playerPresentationMusic = music
        playerPresentationDeepLinkStyle = deepLinkStyle
        playerDragOriginMini = false
        playerClosingIntent = false
        playerTransitionTargetOpen = true
        val generation = ++playerTransitionGeneration
        if (currentPlayerExpansion() >= 0.999f && playerPresentationRouteCommitted) {
            commitPlayerRoute()
            return
        }
        cancelPlayerTransitionJob()
        playerTransitionJob = scope.launch {
            playerTransitionState.animateTo(
                targetState = true,
                animationSpec = nekoPlayerSettlementSpec(),
            )
            if (generation == playerTransitionGeneration) {
                commitPlayerRoute()
            }
            playerTransitionJob = null
        }
    }

    fun closePlayerPresentation() {
        playerDragOriginMini = false
        playerClosingIntent = true
        playerTransitionTargetOpen = false
        val generation = ++playerTransitionGeneration
        popPlayerRouteIfNeeded()
        cancelPlayerTransitionJob()
        playerTransitionJob = scope.launch {
            if (
                playerTransitionState.currentState == false &&
                playerTransitionState.targetState == true
            ) {
                reboundPlayerToClosed(playerTransitionState)
            } else {
                playerTransitionState.animateTo(
                    targetState = false,
                    animationSpec = nekoPlayerSettlementSpec(),
                )
            }
            if (generation == playerTransitionGeneration) {
                playerTransitionState.snapTo(false)
                clearPlayerPresentation()
            }
            playerTransitionJob = null
        }
    }

    fun beginPlayerOpenDrag() {
        val generation = ++playerTransitionGeneration
        cancelPlayerTransitionJob()
        playerDragOriginMini = true
        playerClosingIntent = false
        playerTransitionTargetOpen = true
        if (playerPresentationMusic == null) {
            playerPresentationMusic = currentMusicForPresentation()
            playerPresentationDeepLinkStyle = false
        }
        playerGestureProgress = currentPlayerExpansion().coerceIn(0f, 0.999f)
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            if (generation == playerTransitionGeneration) {
                playerTransitionState.seekTo(
                    fraction = playerGestureProgress,
                    targetState = true,
                )
            }
        }
    }

    fun beginPlayerCloseDrag() {
        ++playerTransitionGeneration
        cancelPlayerTransitionJob()
        playerDragOriginMini = false
        playerClosingIntent = false
        playerTransitionTargetOpen = false
        popPlayerRouteIfNeeded()
        playerGestureProgress = (1f - currentPlayerExpansion()).coerceIn(0f, 0.999f)
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            playerTransitionState.seekTo(
                fraction = playerGestureProgress,
                targetState = false,
            )
        }
    }

    fun dragPlayerBy(deltaY: Float) {
        // 迷你栏上滑使用“展开进度”，播放页下滑使用“收起进度”，两者方向相反。
        val deltaFraction = playerGestureDeltaFraction(
            deltaY = deltaY,
            dragOriginMini = playerDragOriginMini,
            travelPx = playerTravelPx,
        )
        playerGestureProgress =
            (playerGestureProgress + deltaFraction).coerceIn(0f, 0.999f)
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            playerTransitionState.seekTo(
                fraction = playerGestureProgress,
                targetState = playerDragOriginMini,
            )
        }
    }

    fun finishPlayerDrag(velocityY: Float = 0f) {
        val progressNow = if (playerDragOriginMini) {
            playerGestureProgress
        } else {
            1f - playerGestureProgress
        }
        val velocityProgress = -velocityY / playerTravelPx
        val shouldOpen = when {
            velocityProgress > 0.55f -> true
            velocityProgress < -0.55f -> false
            playerDragOriginMini -> progressNow >= 0.3f
            else -> progressNow >= 0.58f
        }
        settlePlayerPresentation(open = shouldOpen)
    }

    androidx.compose.runtime.LaunchedEffect(isPlayerScreen, navBackStackEntry?.id) {
        if (!isPlayerScreen || playerPresentationMusic != null) return@LaunchedEffect
        val entry = navBackStackEntry ?: return@LaunchedEffect
        val id = entry.arguments?.getInt("id") ?: 0
        val title = java.net.URLDecoder.decode(
            entry.arguments?.getString("title") ?: "",
            "UTF-8",
        )
        val artist = java.net.URLDecoder.decode(
            entry.arguments?.getString("artist") ?: "",
            "UTF-8",
        )
        playerPresentationMusic = Music(id, title, artist, "", 0, "", "", 0, "")
        playerPresentationDeepLinkStyle = false
        playerPresentationRouteCommitted = true
        playerClosingIntent = false
        playerTransitionTargetOpen = true
        playerTransitionState.snapTo(true)
    }

    // 播放列表显示状态
    var showPlaylist by androidx.compose.runtime.remember { mutableStateOf(false) }

    // 底部控件可见性（账号页等可置 false）；播放页用 [isPlayerScreen] 驱动进出场动画，不再延迟 500ms
    var showBottomControls by androidx.compose.runtime.remember { mutableStateOf(true) }
    var bottomChromeCollapsed by remember { mutableStateOf(false) }
    var bottomChromeScrollAccumulator by remember { mutableFloatStateOf(0f) }
    val keepBottomChromeExpanded = LocalConfiguration.current.smallestScreenWidthDp >= 600
    val bottomChromeCompactProgress by animateFloatAsState(
        targetValue = if (bottomChromeCollapsed && !keepBottomChromeExpanded) 1f else 0f,
        animationSpec = spring(
            dampingRatio = 0.82f,
            stiffness = 320f,
            visibilityThreshold = 0.001f,
        ),
        label = "bottom_chrome_compact",
    )
    val bottomChromeCollapseThresholdPx = with(LocalDensity.current) { 18.dp.toPx() }
    val bottomChromeScrollConnection = remember(
        bottomChromeCollapseThresholdPx,
        keepBottomChromeExpanded,
    ) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (source != NestedScrollSource.UserInput) return Offset.Zero
                if (keepBottomChromeExpanded) return Offset.Zero
                if (available.y < 0f) {
                    if (bottomChromeScrollAccumulator > 0f) bottomChromeScrollAccumulator = 0f
                    bottomChromeScrollAccumulator += available.y
                    if (bottomChromeScrollAccumulator <= -bottomChromeCollapseThresholdPx) {
                        bottomChromeCollapsed = true
                        bottomChromeScrollAccumulator = 0f
                    }
                } else if (available.y > 0f) {
                    if (bottomChromeScrollAccumulator < 0f) bottomChromeScrollAccumulator = 0f
                    bottomChromeScrollAccumulator += available.y
                    if (bottomChromeScrollAccumulator >= bottomChromeCollapseThresholdPx) {
                        bottomChromeCollapsed = false
                        bottomChromeScrollAccumulator = 0f
                    }
                }
                return Offset.Zero
            }
        }
    }
    /** 歌单详情「批量」编辑时，暂时隐藏迷你播放器与底栏（由 [PlaylistDetailScreen] 驱动） */
    var playlistBatchHidingChrome by androidx.compose.runtime.remember { mutableStateOf(false) }

    androidx.compose.runtime.LaunchedEffect(currentRoute) {
        if (currentRoute?.startsWith("playlist_detail") != true) {
            playlistBatchHidingChrome = false
        }
        bottomChromeCollapsed = false
        bottomChromeScrollAccumulator = 0f
    }

    var showLogoutDialog by androidx.compose.runtime.remember { mutableStateOf(false) }

    androidx.compose.runtime.LaunchedEffect(isAuthScreen, showLogoutDialog) {
        showBottomControls = !isAuthScreen && !showLogoutDialog
    }

    // 登录状态，用于触发界面更新
    var isLoggedIn by androidx.compose.runtime.remember { mutableStateOf(false) }
    var currentNickname by androidx.compose.runtime.remember { mutableStateOf<String?>(null) }
    var currentUserId by androidx.compose.runtime.remember { mutableStateOf(-1) }
    var currentUserToken by androidx.compose.runtime.remember { mutableStateOf<String?>(null) }
    var currentUserIsVip by androidx.compose.runtime.remember { mutableStateOf(false) }
    var currentVipExpiresAt by androidx.compose.runtime.remember { mutableStateOf<String?>(null) }
    var pendingTogetherToken by androidx.compose.runtime.remember { mutableStateOf<String?>(null) }

    fun refreshUserSessionFromDisk() {
        val tokenManager = com.neko.music.data.manager.TokenManager(context)
        isLoggedIn = tokenManager.isLoggedIn()
        currentNickname = tokenManager.getNickname()
        currentUserId = tokenManager.getUserId()
        currentUserToken = tokenManager.getToken()
        currentUserIsVip = tokenManager.isVip()
        currentVipExpiresAt = tokenManager.getVipExpiresAt()
    }

    // 初始化登录状态
    androidx.compose.runtime.LaunchedEffect(Unit) {
        refreshUserSessionFromDisk()

        // 初始化收藏管理器
        playerManager.initializeFavoriteManager()

        // 清理历史遗留的重复曲目行（重复行会让随机播放偏向重复的那几首）
        com.neko.music.data.manager.PlaylistManager.getInstance(context).dedupePlaylist()
    }

    androidx.compose.runtime.LaunchedEffect(Unit) {
        com.neko.music.data.manager.TokenManager.sessionChanges.collect {
            refreshUserSessionFromDisk()
        }
    }

    val ssoVersion = (context as? MainActivity)?.ssoSessionVersion ?: 0
    androidx.compose.runtime.LaunchedEffect(ssoVersion) {
        if (ssoVersion <= 0) return@LaunchedEffect
        refreshUserSessionFromDisk()
        navController.navigate(BottomNavItem.Home.route) {
            popUpTo(navController.graph.startDestinationId) {
                saveState = false
            }
            launchSingleTop = true
        }
    }

    androidx.compose.runtime.LaunchedEffect(isLoggedIn, currentUserToken, pendingTogetherToken) {
        val roomToken = pendingTogetherToken ?: return@LaunchedEffect
        val userToken = currentUserToken ?: return@LaunchedEffect
        TogetherSessionManager.join(context, userToken, roomToken)
            .onSuccess {
                pendingTogetherToken = null
                Toast.makeText(context, R.string.together_joined, Toast.LENGTH_SHORT).show()
            }
            .onFailure {
                pendingTogetherToken = null
                Toast.makeText(
                    context,
                    it.message ?: context.getString(R.string.together_join_failed),
                    Toast.LENGTH_SHORT,
                ).show()
            }
    }

    // 前台期间周期校验登录态，回到前台时 repeatOnLifecycle 会立即重新执行一次。
    // 服务端明确返回 401/403 才清除本地会话；断网、字段异常等保留登录态。
    val lifecycleOwner = LocalLifecycleOwner.current
    androidx.compose.runtime.LaunchedEffect(isLoggedIn, currentUserToken, lifecycleOwner) {
        val t = currentUserToken
        if (!isLoggedIn || t.isNullOrBlank()) return@LaunchedEffect
        val tokenManager = com.neko.music.data.manager.TokenManager(context)
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) {
                when (val result = com.neko.music.data.api.UserApi(t).getUserInfo()) {
                    is com.neko.music.data.api.UserInfoResult.Ok -> {
                        val user = result.user
                        tokenManager.updateProfile(
                            userId = user.id,
                            nickname = user.nickname,
                            email = user.email,
                            isVip = user.isVip,
                            vipExpiresAt = user.vipExpiresAt,
                        )
                        refreshUserSessionFromDisk()
                    }
                    is com.neko.music.data.api.UserInfoResult.Unauthorized -> {
                        Log.w(
                            "MainActivity",
                            "登录态失效（HTTP 401），清理本地会话: ${result.message}",
                        )
                        tokenManager.clearToken()
                        refreshUserSessionFromDisk()
                        android.widget.Toast.makeText(
                            context,
                            context.getString(R.string.auth_expired),
                            android.widget.Toast.LENGTH_LONG,
                        ).show()
                        break
                    }
                    is com.neko.music.data.api.UserInfoResult.Err -> {
                        Log.w(
                            "MainActivity",
                            "刷新用户信息失败，保留本地会话: ${result.message}",
                        )
                    }
                }
                delay(60_000)
            }
        }
    }

    // 局域网共享属于登录会话级服务，不能只在播放列表抽屉打开时运行。
    androidx.compose.runtime.LaunchedEffect(isLoggedIn, currentUserId) {
        val lanManager = LanDeviceManager.getInstance(context)
        if (isLoggedIn && currentUserId >= 0) {
            lanManager.start()
        } else {
            lanManager.stop()
        }
    }

    androidx.compose.runtime.DisposableEffect(Unit) {
        onDispose { LanDeviceManager.getInstance(context).stop() }
    }

    // 监听 Deep Link 事件并导航
    androidx.compose.runtime.LaunchedEffect(navController) {
        com.neko.music.util.DeepLinkHandler.deepLinkEvent.receiveAsFlow().collect { route ->
            when (route) {
                is com.neko.music.util.DeepLinkHandler.DeepLinkRoute.Player -> {
                    // 通过API获取音乐详情后再跳转，不依赖外部传入标题和歌手
                    scope.launch {
                        try {
                            val musicApi = com.neko.music.data.api.MusicApi(context)
                            val result = musicApi.getMusicInfo(route.id)
                            result.fold(
                                onSuccess = { music ->
                                    openPlayer(music, deepLinkStyle = true)
                                },
                                onFailure = {
                                    // 获取失败时降级为占位符导航
                                    openPlayer(
                                        Music(route.id, "未知歌曲", "未知歌手", "", 0, "", "", 0, ""),
                                        deepLinkStyle = true,
                                    )
                                    android.widget.Toast.makeText(
                                        context,
                                        "无法获取音乐信息",
                                        android.widget.Toast.LENGTH_SHORT
                                    ).show()
                                }
                            )
                        } catch (e: Exception) {
                            Log.e("MainActivity", "Deep Link 获取音乐详情失败", e)
                        }
                    }
                }
                is com.neko.music.util.DeepLinkHandler.DeepLinkRoute.Playlist -> {
                    // 通过API获取歌单详情后再跳转，不使用硬编码名称
                    scope.launch {
                        try {
                            val playlistApi = com.neko.music.data.api.PlaylistApi(null, context)
                            val response = playlistApi.getPlaylistDetail(route.id)
                            if (response.success && response.playlist != null) {
                                val playlist = response.playlist
                                val encodedName = java.net.URLEncoder.encode(playlist.name, "UTF-8")
                                val encodedDescription = java.net.URLEncoder.encode(playlist.description ?: "", "UTF-8")
                                navController.navigate(
                                    "playlist_detail/${route.id}/$encodedName/null/$encodedDescription/null/${playlist.userId ?: -1}/false"
                                ) {
                                    popUpTo(navController.graph.startDestinationId) {
                                        saveState = true
                                    }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            } else {
                                // 获取失败时降级为硬编码名称
                                navController.navigate("playlist_detail/${route.id}/歌单/null/null/null/-1/false") {
                                    popUpTo(navController.graph.startDestinationId) {
                                        saveState = true
                                    }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                                android.widget.Toast.makeText(
                                    context,
                                    "无法获取歌单信息",
                                    android.widget.Toast.LENGTH_SHORT
                                ).show()
                            }
                        } catch (e: Exception) {
                            Log.e("MainActivity", "Deep Link 获取歌单详情失败", e)
                            // 异常时降级导航
                            navController.navigate("playlist_detail/${route.id}/歌单/null/null/null/-1/false") {
                                popUpTo(navController.graph.startDestinationId) {
                                    saveState = true
                                }
                                launchSingleTop = true
                                restoreState = true
                            }
                        }
                    }
                }
                com.neko.music.util.DeepLinkHandler.DeepLinkRoute.PrivacyPolicy -> {
                    navController.navigate("privacy_policy") {
                        launchSingleTop = true
                    }
                }
                com.neko.music.util.DeepLinkHandler.DeepLinkRoute.Search -> {
                    context.getSharedPreferences("search_state", Context.MODE_PRIVATE)
                        .edit()
                        .remove("last_search_query")
                        .remove("last_search_type")
                        .apply()
                    navController.navigate("search") {
                        popUpTo(navController.graph.startDestinationId) {
                            saveState = true
                        }
                        launchSingleTop = true
                        restoreState = true
                    }
                }
                com.neko.music.util.DeepLinkHandler.DeepLinkRoute.QrScan -> {
                    navController.navigate("qr_login_scan") {
                        launchSingleTop = true
                    }
                }
                com.neko.music.util.DeepLinkHandler.DeepLinkRoute.Recognition -> {
                    navController.navigate("music_recognition") {
                        launchSingleTop = true
                    }
                }
                is com.neko.music.util.DeepLinkHandler.DeepLinkRoute.Together -> {
                    val userToken = currentUserToken
                        ?: com.neko.music.data.manager.TokenManager(context).getToken()
                    if (userToken.isNullOrBlank()) {
                        pendingTogetherToken = route.token
                        navController.navigate(AuthRoutes.LOGIN) {
                            launchSingleTop = true
                        }
                    } else {
                        scope.launch {
                            TogetherSessionManager.join(context, userToken, route.token)
                                .onSuccess {
                                    Toast.makeText(
                                        context,
                                        R.string.together_joined,
                                        Toast.LENGTH_SHORT,
                                    ).show()
                                }
                                .onFailure {
                                    Toast.makeText(
                                        context,
                                        it.message ?: context.getString(R.string.together_join_failed),
                                        Toast.LENGTH_SHORT,
                                    ).show()
                                }
                        }
                    }
                }
            }
        }
    }

    // 启动时恢复上次播放的音乐
    androidx.compose.runtime.LaunchedEffect(Unit) {
        scope.launch {
            // 检查是否已经有音乐在播放
            val currentMusicId = playerManager.currentMusicId.value
            val currentMusicTitle = playerManager.currentMusicTitle.value

            // 如果没有音乐信息，才恢复上次播放
            if (currentMusicId == null || currentMusicTitle == null || currentMusicTitle == "未知歌曲") {
                playerManager.restoreLastPlayed(context)
                // 等待音乐恢复播放后再检查收藏状态
                kotlinx.coroutines.delay(1000) // 等待1秒确保音乐信息已加载
            }

            // 检查收藏状态
            playerManager.checkFavoriteStatus()
        }
    }

    // 检查是否在底部导航的三个主页面之一
    val isBottomNavItem = currentRoute == BottomNavItem.Home.route ||
                          currentRoute == BottomNavItem.Mine.route ||
                          currentRoute == BottomNavItem.MyPlaylists.route

    // 播放页由 PlayerPresentationHost 在其所在层级处理返回，避免被 NavHost 抢先弹栈。
    androidx.activity.compose.BackHandler(enabled = android.os.Build.VERSION.SDK_INT <= 16) {
        if (isBottomNavItem) {
            // 在主页、我的、我的歌单页面按返回键，退出到桌面（挂起到后台）
            (context as MainActivity).moveTaskToBack(false)
        } else {
            // 其他页面正常返回上一级
            navController.popBackStack()
        }
    }

    // 与官方教程一致：主 Nav 区域铺主题底色并录屏，供底栏/迷你播放器与「页外」玻璃同一采样。
    // 纯播放路由时不套主 layerBackdrop，避免与 PlayerScreen 内 [layerBackdrop(pageBackdrop)] 双录屏冲突；
    // 但播放列表浮层依赖 [liquidBackdrop] 录 NavHost 内容做真液态，故 showPlaylist 时仍开启主录屏（与 page 为不同 LayerBackdrop）。
    val backdropFill = MaterialTheme.colorScheme.background
    val liquidBackdrop = rememberLiquidPageBackdrop(backdropFill)
    // 首页可见内容由 NavHost 外的 HomeLiquidHeroOverlay 绘制。底栏必须同时采样底图与
    // 这层前景，否则迷你播放器的玻璃只会映射到壁纸，无法映射其正后方的首页内容。
    val homeContentBackdrop = rememberLayerBackdrop()
    val bottomChromeBackdrop = rememberCombinedBackdrop(liquidBackdrop, homeContentBackdrop)
    val homeLiquidHeroState = remember { HomeLiquidHeroState() }
    var homeHeroInsetPx by remember { mutableIntStateOf(0) }
    val rankingLiquidBarState = remember { RankingLiquidBarState() }
    val latestLiquidBarState = remember { LatestLiquidBarState() }
    val searchLiquidBarState = remember { SearchLiquidBarState() }
    SharedTransitionLayout(modifier = Modifier.fillMaxSize()) {
        val sharedScope = this
        Box(modifier = Modifier.fillMaxSize()) {
        CompositionLocalProvider(LocalNavHostRecordingBackdrop provides liquidBackdrop) {
            NavHost(
            navController = navController,
            startDestination = BottomNavItem.Home.route,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .widthIn(max = NekoMediaContentWidth)
                .fillMaxSize()
                .nestedScroll(bottomChromeScrollConnection)
                .then(
                    if (!isPlayerScreen || showPlaylist) {
                        Modifier.layerBackdrop(liquidBackdrop)
                    } else {
                        Modifier
                    }
                ),
            enterTransition = {
                if (playerPresentationMusic != null) {
                    EnterTransition.None
                } else {
                    androidx.compose.animation.scaleIn(
                        initialScale = 0.95f,
                        animationSpec = tween(
                            durationMillis = 280,
                            easing = androidx.compose.animation.core.FastOutSlowInEasing
                        )
                    ) + fadeIn(
                        animationSpec = tween(
                            durationMillis = 280,
                            easing = androidx.compose.animation.core.FastOutSlowInEasing
                        )
                    )
                }
            },
            exitTransition = {
                if (playerPresentationMusic != null) {
                    ExitTransition.None
                } else {
                    androidx.compose.animation.scaleOut(
                        targetScale = 1.05f,
                        animationSpec = tween(
                            durationMillis = 240,
                            easing = androidx.compose.animation.core.FastOutSlowInEasing
                        )
                    ) + fadeOut(
                        animationSpec = tween(
                            durationMillis = 240,
                            easing = androidx.compose.animation.core.FastOutSlowInEasing
                        )
                    )
                }
            },
            popEnterTransition = {
                if (playerPresentationMusic != null) {
                    EnterTransition.None
                } else {
                    androidx.compose.animation.scaleIn(
                        initialScale = 1.05f,
                        animationSpec = tween(
                            durationMillis = 240,
                            easing = androidx.compose.animation.core.FastOutSlowInEasing
                        )
                    ) + fadeIn(
                        animationSpec = tween(
                            durationMillis = 240,
                            easing = androidx.compose.animation.core.FastOutSlowInEasing
                        )
                    )
                }
            },
            popExitTransition = {
                if (playerPresentationMusic != null) {
                    ExitTransition.None
                } else {
                    androidx.compose.animation.scaleOut(
                        targetScale = 0.95f,
                        animationSpec = tween(
                            durationMillis = 280,
                            easing = androidx.compose.animation.core.FastOutSlowInEasing
                        )
                    ) + fadeOut(
                        animationSpec = tween(
                            durationMillis = 280,
                            easing = androidx.compose.animation.core.FastOutSlowInEasing
                        )
                    )
                }
            },
            predictivePopEnterTransition = {
                if (playerPresentationMusic != null) {
                    EnterTransition.None
                } else {
                    fadeIn(animationSpec = tween(durationMillis = 180))
                }
            },
            predictivePopExitTransition = {
                if (playerPresentationMusic != null) {
                    ExitTransition.None
                } else {
                    fadeOut(animationSpec = tween(durationMillis = 180))
                }
            },
        ) {
            composable(BottomNavItem.Home.route) {
                HomeScreen(
                    liquidHeroState = homeLiquidHeroState,
                    heroInsetPx = homeHeroInsetPx,
                    onSearchClick = {
                        Log.d("MainActivity", "导航到搜索页面")
                        // 清除保存的搜索状态，让用户看到一个干净的搜索界面
                        val searchStatePrefs = context.getSharedPreferences("search_state", android.content.Context.MODE_PRIVATE)
                        searchStatePrefs.edit()
                            .remove("last_search_query")
                            .remove("last_search_type")
                            .apply()
                        navController.navigate("search")
                    },
                    onNavigateToFavorite = {
                        navController.navigate("favorites")
                    },
                    onNavigateToPlaylist = { playlistId ->
                        Log.d("MainActivity", "导航到歌单详情: $playlistId")
                        // 获取歌单详情信息
                        val playlistManager = com.neko.music.data.manager.PlaylistManager.getInstance(context)
                        // 这里简化处理，直接导航到歌单详情页
                        // 实际应该先获取歌单信息再导航
                        navController.navigate("playlist_detail/$playlistId/歌单/null/null/null/-1/false")
                    },
                    onNavigateToRanking = {
                        Log.d("MainActivity", "导航到排行榜页面")
                        navController.navigate("ranking")
                    },
                    onNavigateToLatest = {
                        Log.d("MainActivity", "导航到最新音乐页面")
                        navController.navigate("latest")
                    }
                )
            }
            composable(BottomNavItem.Mine.route) {
                MineScreen(
                    onRecentPlayClick = {
                        navController.navigate("recent_play")
                    },
                    onLoginClick = {
                        navController.navigate(AuthRoutes.LOGIN)
                    },
                    onLogoutClick = {
                        showLogoutDialog = true
                    },
                    onLocalMusicClick = {
                        if (togetherActive) {
                            Toast.makeText(
                                context,
                                R.string.together_local_playback_disabled,
                                Toast.LENGTH_SHORT,
                            ).show()
                        } else {
                            navController.navigate("local_music")
                        }
                    },
                    onAboutClick = {
                        navController.navigate("about")
                    },
                    onNavigateToSettings = {
                        navController.navigate("settings")
                    },
                    onAccountInfoClick = {
                        navController.navigate("account_info")
                    },
                    onUploadClick = {
                        if (isLoggedIn) {
                            navController.navigate("uploaded_music")
                        } else {
                            navController.navigate(AuthRoutes.LOGIN)
                        }
                    },
                    onVipCenterClick = {
                        if (isLoggedIn) {
                            navController.navigate("vip")
                        } else {
                            navController.navigate(AuthRoutes.LOGIN)
                        }
                    },
                    onQrScanClick = {
                        if (isLoggedIn) {
                            navController.navigate("qr_login_scan")
                        } else {
                            navController.navigate(AuthRoutes.LOGIN)
                        }
                    },
                    onNotificationsClick = {
                        navController.navigate("notifications")
                    },
                    isLoggedIn = isLoggedIn,
                    nickname = currentNickname,
                    userId = currentUserId,
                    isVip = currentUserIsVip,
                    vipExpiresAt = currentVipExpiresAt,
                    onLoginSuccess = { refreshUserSessionFromDisk() },
                    token = currentUserToken
                )
            }
            composable(BottomNavItem.MyPlaylists.route) {
                MyPlaylistsScreen(
                    onNavigateToPlaylistDetail = { playlistId, playlistName, playlistCover, playlistDescription, creatorNickname, creatorUserId ->
                        val encodedName = java.net.URLEncoder.encode(playlistName, "UTF-8")
                        val encodedCover = if (playlistCover != null) java.net.URLEncoder.encode(playlistCover, "UTF-8") else "null"
                        val encodedDescription = java.net.URLEncoder.encode(playlistDescription ?: "", "UTF-8")
                        val encodedCreatorNickname = java.net.URLEncoder.encode(creatorNickname ?: "", "UTF-8")
                        navController.navigate("playlist_detail/$playlistId/$encodedName/$encodedCover/$encodedDescription/$encodedCreatorNickname/${creatorUserId ?: -1}/true")
                    },
                    onNavigateToFavorite = {
                        navController.navigate("favorites")
                    }
                )
            }
            composable("notifications") {
                NotificationInboxScreen(
                    onBackClick = {
                        navController.popBackStack()
                    },
                    onMessageClick = { item ->
                        // 与通知栏点击同一条路径：发 Deep Link 事件，由 MainActivity 取详情后进播放页
                        val musicId = item.link
                            .removePrefix("/detail/")
                            .substringBefore("/")
                            .substringBefore("?")
                            .toIntOrNull()
                        if (musicId != null) {
                            com.neko.music.util.DeepLinkHandler.deepLinkEvent.trySend(
                                com.neko.music.util.DeepLinkHandler.DeepLinkRoute.Player(musicId)
                            )
                        }
                    },
                    onLoginClick = {
                        navController.navigate(AuthRoutes.LOGIN)
                    },
                    isLoggedIn = isLoggedIn,
                    token = currentUserToken
                )
            }
            composable("recent_play") {
                RecentPlayScreen(
                    onBackClick = {
                        navController.popBackStack()
                    },
                    onAddAllToPlaylist = ::addToPlaybackQueue,
                )
            }
            composable("local_music") {
                LocalMusicScreen(
                    onBackClick = {
                        navController.popBackStack()
                    },
                    onNavigateToPlayer = { music ->
                        openPlayer(music)
                    }
                )
            }
            composable("favorites") {
                FavoriteScreen(
                    onBackClick = {
                        navController.popBackStack()
                    },
                    onAddAllToPlaylist = ::addToPlaybackQueue,
                )
            }
            composable("ranking") {
                RankingScreen(
                    liquidBarState = rankingLiquidBarState,
                    onBackClick = {
                        navController.popBackStack()
                    },
                    onNavigateToPlayer = { music ->
                        openPlayer(music)
                    }
                )
            }
            composable("latest") {
                LatestScreen(
                    liquidBarState = latestLiquidBarState,
                    onBackClick = {
                        navController.popBackStack()
                    },
                    onNavigateToPlayer = { music ->
                        openPlayer(music)
                    }
                )
            }
            composable("daily_recommendations") {
                DailyRecommendationScreen(
                    onBackClick = {
                        navController.popBackStack()
                    },
                    onNavigateToPlayer = { music ->
                        openPlayer(music)
                    }
                )
            }
            composable("uploaded_music") {
                val tokenManager = com.neko.music.data.manager.TokenManager(context)
                UploadedMusicScreen(
                    onBackClick = {
                        navController.popBackStack()
                    },
                    onMusicClick = { music ->
                        openPlayer(
                            Music(
                                id = music.id,
                                title = music.title,
                                artist = music.artist,
                                album = music.album,
                                duration = music.duration,
                                filePath = music.filePath,
                                coverFilePath = music.coverPath,
                                createdAt = music.createdAt,
                            )
                        )
                    },
                    onShowBottomControls = { show ->
                        showBottomControls = show
                    },
                    token = tokenManager.getToken(),
                    userId = tokenManager.getUserId()
                )
            }
            composable(
                route = "playlist_detail/{playlistId}/{playlistName}/{playlistCover}/{playlistDescription}/{creatorNickname}/{creatorUserId}/{isOwner}",
                arguments = listOf(
                    navArgument("playlistId") { type = NavType.IntType },
                    navArgument("playlistName") { type = NavType.StringType },
                    navArgument("playlistCover") {
                        type = NavType.StringType
                        nullable = true
                        defaultValue = null
                    },
                    navArgument("playlistDescription") {
                        type = NavType.StringType
                        nullable = true
                        defaultValue = null
                    },
                    navArgument("creatorNickname") {
                        type = NavType.StringType
                        nullable = true
                        defaultValue = null
                    },
                    navArgument("creatorUserId") {
                        type = NavType.IntType
                        defaultValue = -1
                    },
                    navArgument("isOwner") {
                        type = NavType.BoolType
                        defaultValue = true
                    }
                )
            ) { backStackEntry ->
                val playlistId = backStackEntry.arguments?.getInt("playlistId") ?: 0
                val playlistName = backStackEntry.arguments?.getString("playlistName") ?: ""
                val playlistCover = backStackEntry.arguments?.getString("playlistCover")
                val playlistDescription = backStackEntry.arguments?.getString("playlistDescription")
                val creatorNickname = backStackEntry.arguments?.getString("creatorNickname")
                val creatorUserId = backStackEntry.arguments?.getInt("creatorUserId")
                val isOwner = backStackEntry.arguments?.getBoolean("isOwner") ?: true
                PlaylistDetailScreen(
                    playlistId = playlistId,
                    playlistName = java.net.URLDecoder.decode(playlistName, "UTF-8"),
                    playlistCover = if (!playlistCover.isNullOrEmpty() && playlistCover != "null") {
                        java.net.URLDecoder.decode(playlistCover, "UTF-8")
                    } else {
                        null
                    },
                    playlistDescription = if (!playlistDescription.isNullOrEmpty()) {
                        java.net.URLDecoder.decode(playlistDescription, "UTF-8")
                    } else {
                        ""
                    },
                    creatorNickname = creatorNickname,
                    creatorUserId = if (creatorUserId == -1) null else creatorUserId,
                    isOwner = isOwner,
                    onBackClick = {
                        navController.popBackStack()
                    },
                    onPlayNext = { music ->
                        Log.d("MainActivity", "下一首播放: ${music.title}")
                        playerManager.playNext(music)
                        android.widget.Toast.makeText(
                            context,
                            context.getString(R.string.play_next_added_format, music.title),
                            Toast.LENGTH_SHORT
                        ).show()
                    },
                    onMusicClick = { music ->
                        scope.launch {
                            PlaylistManager.getInstance(context).addToPlaylist(music)
                            val musicApi = com.neko.music.data.api.MusicApi(context)
                            val url = musicApi.getMusicFileUrl(music)
                            val fullCoverUrl = if (!music.coverFilePath.isNullOrEmpty()) {
                                UrlConfig.buildFullUrl(music.coverFilePath)
                            } else {
                                UrlConfig.getMusicCoverUrl(music.id)
                            }
                            playerManager.playMusic(
                                url,
                                music.id,
                                music.title,
                                music.artist,
                                music.coverFilePath ?: "",
                                fullCoverUrl
                            )
                        }
                    },
                    onAddAllToPlaylist = ::addToPlaybackQueue,
                    onPlayAll = { musicList, startIndex ->
                        val clicked = musicList.getOrNull(startIndex)
                        val queue = musicList.filter { it.playable }.map { playlistMusic ->
                            Music(
                                id = playlistMusic.id,
                                title = playlistMusic.title,
                                artist = playlistMusic.artist,
                                album = playlistMusic.album,
                                duration = playlistMusic.duration,
                                filePath = playlistMusic.filePath,
                                coverFilePath = playlistMusic.coverPath ?: "",
                                uploadUserId = 0,
                                createdAt = "",
                                playable = playlistMusic.playable
                            )
                        }
                        if (queue.isEmpty()) {
                            android.widget.Toast.makeText(
                                context,
                                context.getString(R.string.music_not_playable),
                                Toast.LENGTH_SHORT
                            ).show()
                        } else {
                            val playableStart = clicked?.let { track ->
                                queue.indexOfFirst { it.id == track.id }
                            }?.takeIf { it >= 0 } ?: 0
                            playerManager.playMusicList(queue, playableStart)
                            Toast.makeText(
                                context,
                                "已添加 ${queue.size} 首歌曲到播放列表",
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                    },
                    onPlaylistBatchModeChange = { inBatch ->
                        playlistBatchHidingChrome = inBatch
                    }
                )
            }
            composable(AuthRoutes.LOGIN) {
                LoginScreen(
                    onBackClick = { navController.popBackStack() },
                    onPrivacyClick = { navController.navigate("privacy_policy") },
                )
            }
            composable("about") {
                AboutScreen(
                    onBackClick = {
                        navController.popBackStack()
                    }
                )
            }
            composable("settings") {
                SettingsScreen(
                    onBackClick = {
                        navController.popBackStack()
                    },
                    onNavigateToCache = {
                        navController.navigate("cache_management")
                    },
                    onNavigateToPersonalization = {
                        navController.navigate("personalization")
                    },
                    onNavigateToLyricsStyle = {
                        navController.navigate("lyrics_personalization")
                    },
                    onNavigateToPrivacyPolicy = {
                        navController.navigate("privacy_policy")
                    },
                    onNavigateToTerms = {
                        navController.navigate("terms")
                    }
                )
            }
            composable("privacy_policy") {
                LegalDocumentScreen(
                    docType = "privacy_policy",
                    onBackClick = { navController.popBackStack() }
                )
            }
            composable("terms") {
                LegalDocumentScreen(
                    docType = "user_agreement",
                    onBackClick = { navController.popBackStack() }
                )
            }
            composable("personalization") {
                PersonalizationScreen(
                    onBackClick = { navController.popBackStack() }
                )
            }
            composable("lyrics_personalization") {
                LyricsPersonalizationScreen(
                    onBackClick = { navController.popBackStack() }
                )
            }
            composable("cache_management") {
                CacheManagementScreen(
                    onBackClick = {
                        navController.popBackStack()
                    }
                )
            }
            composable("vip") {
                val token = currentUserToken
                if (token.isNullOrBlank()) {
                    androidx.compose.runtime.LaunchedEffect(Unit) {
                        navController.navigate(AuthRoutes.LOGIN) {
                            popUpTo("vip") { inclusive = true }
                        }
                    }
                } else {
                    VipScreen(
                        token = token,
                        onBackClick = { navController.popBackStack() },
                        onVipStatusUpdated = { refreshUserSessionFromDisk() }
                    )
                }
            }
            composable("account_info") {
                AccountInfoScreen(
                    onBackClick = {
                        navController.popBackStack()
                    },
                    userId = currentUserId,
                    nickname = currentNickname ?: "",
                    email = com.neko.music.data.manager.TokenManager(context).getEmail()
                        ?: "",
                    isVip = currentUserIsVip,
                    vipExpiresAt = currentVipExpiresAt,
                    onVipCenterClick = { navController.navigate("vip") },
                    onShowBottomControls = { show ->
                        showBottomControls = show
                    },
                    onManageAccountClick = {
                        scope.launch {
                            when (val result = com.neko.music.data.api.UserApi().fetchPortalUrl("account")) {
                                is com.neko.music.data.api.SsoStartResult.Ok -> {
                                    try {
                                        context.startActivity(
                                            Intent(
                                                Intent.ACTION_VIEW,
                                                android.net.Uri.parse(result.url),
                                            )
                                        )
                                    } catch (e: Exception) {
                                        Toast.makeText(
                                            context,
                                            "无法打开浏览器：${e.message}",
                                            Toast.LENGTH_LONG,
                                        ).show()
                                    }
                                }
                                is com.neko.music.data.api.SsoStartResult.Err -> {
                                    android.widget.Toast.makeText(
                                        context,
                                        result.message,
                                        android.widget.Toast.LENGTH_LONG,
                                    ).show()
                                }
                            }
                        }
                    }
                )
            }
            composable(
                route = "search?query={query}",
                arguments = listOf(
                    navArgument("query") {
                        type = NavType.StringType
                        defaultValue = ""
                    }
                )
            ) { backStackEntry ->
                val query = backStackEntry.arguments?.getString("query") ?: ""
                Log.d("MainActivity", "搜索页面加载，查询: $query")
                SearchResultScreen(
                    liquidBarState = searchLiquidBarState,
                    initialQuery = query,
                    onRecognitionClick = {
                        navController.navigate("music_recognition") {
                            launchSingleTop = true
                        }
                    },
                    onMusicClick = { music ->
                        Log.d("MainActivity", "点击音乐: ${music.title}")
                        openPlayer(music)
                    },
                    onPlayNext = { music ->
                        Log.d("MainActivity", "搜索结果下一首播放: ${music.title}")
                        playerManager.playNext(music)
                        android.widget.Toast.makeText(
                            context,
                            context.getString(R.string.play_next_added_format, music.title),
                            android.widget.Toast.LENGTH_SHORT
                        ).show()
                    },
                    onPlaylistClick = { playlistId, playlistName, playlistCover, playlistDescription, creatorNickname, creatorUserId ->
                        Log.d("MainActivity", "点击歌单: $playlistName (ID: $playlistId)")
                        val encodedName = java.net.URLEncoder.encode(playlistName, "UTF-8")
                        val encodedCover = if (playlistCover != null) java.net.URLEncoder.encode(playlistCover, "UTF-8") else "null"
                        val encodedDescription = java.net.URLEncoder.encode(playlistDescription ?: "", "UTF-8")
                        val encodedCreatorNickname = java.net.URLEncoder.encode(creatorNickname ?: "", "UTF-8")
                        navController.navigate("playlist_detail/$playlistId/$encodedName/$encodedCover/$encodedDescription/$encodedCreatorNickname/${creatorUserId ?: -1}/false")
                    },
                    onArtistClick = { artistName, musicCount, coverPath ->
                        Log.d("MainActivity", "点击歌手: $artistName")
                        val encodedName = java.net.URLEncoder.encode(artistName, "UTF-8")
                        val encodedCover = if (coverPath != null) java.net.URLEncoder.encode(coverPath, "UTF-8") else "null"
                        navController.navigate("artist_detail/$encodedName/$musicCount/$encodedCover")
                    }
                )
            }
            composable("qr_login_scan") {
                QrScanScreen(
                    onBackClick = { navController.popBackStack() },
                )
            }
            composable("music_recognition") {
                MusicRecognitionScreen(
                    onBackClick = { navController.popBackStack() },
                    onMusicClick = { music ->
                        openPlayer(music)
                    },
                )
            }
            composable(
                route = "artist_detail/{artistName}/{musicCount}/{coverPath}",
                arguments = listOf(
                    navArgument("artistName") { type = NavType.StringType },
                    navArgument("musicCount") { type = NavType.IntType },
                    navArgument("coverPath") {
                        type = NavType.StringType
                        nullable = true
                        defaultValue = null
                    }
                )
            ) { backStackEntry ->
                val artistName = java.net.URLDecoder.decode(
                    backStackEntry.arguments?.getString("artistName") ?: "", "UTF-8"
                )
                val musicCount = backStackEntry.arguments?.getInt("musicCount") ?: 0
                val coverPath = backStackEntry.arguments?.getString("coverPath")
                val decodedCoverPath = if (!coverPath.isNullOrEmpty() && coverPath != "null") {
                    java.net.URLDecoder.decode(coverPath, "UTF-8")
                } else {
                    null
                }
                Log.d("MainActivity", "歌手详情页面加载: $artistName")
                ArtistDetailScreen(
                    artistName = artistName,
                    musicCount = musicCount,
                    coverPath = decodedCoverPath,
                    onBackClick = {
                        Log.d("MainActivity", "从歌手详情页面返回")
                        navController.popBackStack()
                    },
                    onMusicClick = { music ->
                        openPlayer(music)
                    }
                )
            }
            composable(
                route = "player/{id}/{title}/{artist}",
                arguments = listOf(
                    navArgument("id") { type = NavType.IntType },
                    navArgument("title") { type = NavType.StringType },
                    navArgument("artist") { type = NavType.StringType }
                )
            ) {
                // 真正的播放页由 NavHost 之外的 PlayerPresentationHost 绘制，
                // 这样上滑进入和下滑退出都能直接跟随手势，并保留路由返回语义。
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.background),
                )
            }
        }
        }

        playerTransition.AnimatedVisibility(
            visible = { value -> value },
            enter = EnterTransition.None,
            exit = ExitTransition.None,
            modifier = Modifier
                .fillMaxSize()
                .zIndex(12f),
        ) {
            val playerAnimatedVisibilityScope = this
            playerPresentationMusic?.let { playerMusic ->
                PlayerPresentationHost(
                    music = playerMusic,
                    sharedTransitionScope = sharedScope,
                    animatedVisibilityScope = playerAnimatedVisibilityScope,
                    transitionTargetOpen = playerTransitionTargetOpen,
                    closingIntent = playerClosingIntent,
                    onDragStart = { beginPlayerCloseDrag() },
                    onDrag = { deltaY -> dragPlayerBy(deltaY) },
                    onDragEnd = { velocityY -> finishPlayerDrag(velocityY) },
                    onDragCancel = { finishPlayerDrag() },
                    onBackClick = {
                        Log.d("MainActivity", "从播放页面返回")
                        closePlayerPresentation()
                    },
                    onPlaylistClick = { showPlaylist = true },
                )
            }
        }

        // 首页搜索/推荐：与迷你播放器/底栏一致，在 NavHost 之外采样主 [liquidBackdrop]。
        // NavHost 内再套独立 pageBackdrop 时，嵌套录屏在部分机型上折射/模糊无效，看起来像「假磨砂」。
        if (currentRoute == BottomNavItem.Home.route && !isPlayerScreen) {
            Box(
                modifier = Modifier
                    .align(androidx.compose.ui.Alignment.TopCenter)
                    .widthIn(max = NekoMediaContentWidth)
                    .fillMaxSize()
                    .zIndex(1f)
                    .layerBackdrop(homeContentBackdrop)
            ) {
                CompositionLocalProvider(LocalLiquidLayerBackdrop provides liquidBackdrop) {
                    HomeLiquidHeroOverlay(
                        state = homeLiquidHeroState,
                        liquidBackdrop = liquidBackdrop,
                        onNavigateToPlaylist = { playlistId ->
                            Log.d("MainActivity", "导航到歌单详情: $playlistId")
                            navController.navigate(
                                "playlist_detail/$playlistId/歌单/null/null/null/-1/false"
                            )
                        },
                        onNavigateToDailyRecommendations = {
                            navController.navigate("daily_recommendations")
                        },
                        onNavigateToRanking = {
                            Log.d("MainActivity", "导航到排行榜页面")
                            navController.navigate("ranking")
                        },
                        onNavigateToLatest = {
                            Log.d("MainActivity", "导航到最新音乐页面")
                            navController.navigate("latest")
                        },
                        onHeroHeightChanged = { homeHeroInsetPx = it },
                        modifier = Modifier
                            .fillMaxWidth()
                            .nestedScroll(bottomChromeScrollConnection)
                    )
                }
            }
        }

        // 热门/最新顶栏：与首页 Hero 一致，在 NavHost 外采主 liquidBackdrop，玻璃随列表滚动取色；列表行仍在页内采 pageBackdrop 以保留 Kyant 液态。
        if (currentRoute == "ranking" && !isPlayerScreen) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .widthIn(max = NekoReadableContentWidth)
                    .fillMaxSize()
                    .zIndex(1f)
            ) {
                RankingLiquidTopBarOverlay(
                    state = rankingLiquidBarState,
                    onBackClick = { navController.popBackStack() },
                    onBarHeightChanged = { h -> rankingLiquidBarState.barInsetPx = h },
                    modifier = Modifier.fillMaxWidth(),
                    sampleBackdrop = liquidBackdrop
                )
            }
        }
        if (currentRoute == "latest" && !isPlayerScreen) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .widthIn(max = NekoReadableContentWidth)
                    .fillMaxSize()
                    .zIndex(1f)
            ) {
                LatestLiquidTopBarOverlay(
                    state = latestLiquidBarState,
                    onBackClick = { navController.popBackStack() },
                    onBarHeightChanged = { h -> latestLiquidBarState.barInsetPx = h },
                    modifier = Modifier.fillMaxWidth(),
                    sampleBackdrop = liquidBackdrop
                )
            }
        }

        // 播放列表 zIndex 须高于底栏浮层；勿在 showPlaylist 时卸掉底栏/迷你条，否则会瞬间消失且与播放列表动画不同步

        // 迷你播放器 + 底栏：底部对齐后整体做 AnimatedVisibility，避免自定义 Layout 把内容画在测量区域外导致动画被裁切
        val isLandscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
        val bottomChromeVisible = showBottomControls &&
            !isAuthScreen &&
            !playlistBatchHidingChrome
        val bottomChromeEnter = remember {
            slideInVertically(
                initialOffsetY = { it },
                animationSpec = tween(durationMillis = 320, easing = FastOutSlowInEasing),
            ) + fadeIn(animationSpec = tween(durationMillis = 300, easing = FastOutSlowInEasing))
        }
        val bottomChromeExit = remember {
            slideOutVertically(
                targetOffsetY = { it },
                animationSpec = tween(durationMillis = 280, easing = FastOutSlowInEasing),
            ) + fadeOut(animationSpec = tween(durationMillis = 240, easing = FastOutSlowInEasing))
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .zIndex(8f),
        ) {
            CompositionLocalProvider(LocalLiquidLayerBackdrop provides liquidBackdrop) {
                val useLiquidBottomChrome = isLiquidGlassEffectActive(bottomChromeBackdrop)
                AnimatedVisibility(
                    visible = bottomChromeVisible,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth(),
                    enter = bottomChromeEnter,
                    exit = bottomChromeExit,
                    label = "bottomChrome",
                ) {
                    if (isLandscape) {
                        val compactProgress = bottomChromeCompactProgress
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .navigationBarsPadding()
                                .padding(start = 12.dp, end = 12.dp, bottom = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(7.dp),
                            verticalAlignment = Alignment.Bottom,
                        ) {
                            playerTransition.AnimatedVisibility(
                                visible = { value -> !value },
                                enter = EnterTransition.None,
                                exit = ExitTransition.None,
                                modifier = Modifier.weight(1f),
                            ) {
                                val miniAnimatedVisibilityScope = this
                                MeloXMiniPlayer(
                                    isPlaying = isPlaying,
                                    songTitle = currentMusicTitle ?: "暂无播放",
                                    artist = currentMusicArtist ?: "",
                                    coverUrl = currentMusicCover,
                                    onPlayPauseClick = {
                                        if (togetherActive) TogetherSessionManager.toggle()
                                        else playerManager.togglePlayPause()
                                    },
                                    onNextClick = {
                                        if (togetherActive) TogetherSessionManager.next()
                                        else playerManager.next()
                                    },
                                    onPlayerClick = {
                                        openPlayer(currentMusicForPresentation())
                                    },
                                    onPlayerDragStart = { beginPlayerOpenDrag() },
                                    onPlayerDrag = { deltaY -> dragPlayerBy(deltaY) },
                                    onPlayerDragEnd = { velocityY -> finishPlayerDrag(velocityY) },
                                    onPlayerDragCancel = { finishPlayerDrag() },
                                    sampleBackdrop = bottomChromeBackdrop,
                                    sharedTransitionScope = sharedScope,
                                    animatedVisibilityScope = miniAnimatedVisibilityScope,
                                    sharedArtworkMediaId = currentMusicId,
                                    closingIntent = playerClosingIntent,
                                )
                            }
                            BottomNavigationBar(
                                navController = navController,
                                modifier = Modifier.width(lerp(220.dp, 48.dp, compactProgress)),
                                sampleBackdrop = bottomChromeBackdrop,
                                height = 48.dp,
                                compactProgress = compactProgress,
                                onExpand = {
                                    bottomChromeCollapsed = false
                                    bottomChromeScrollAccumulator = 0f
                                },
                            )
                            BottomSearchButton(
                                onClick = ::openSearch,
                                sampleBackdrop = bottomChromeBackdrop,
                                size = lerp(48.dp, 46.dp, compactProgress),
                            )
                        }
                    } else {
                        BoxWithConstraints(
                            modifier = Modifier
                                .fillMaxWidth()
                                .navigationBarsPadding()
                                .padding(
                                    start = 12.dp,
                                    end = 12.dp,
                                    bottom = 8.dp,
                                ),
                        ) {
                            val compactProgress = bottomChromeCompactProgress
                            val availableWidth = maxWidth
                            val expandedNavWidth =
                                (availableWidth - 57.dp - 7.dp).coerceAtLeast(80.dp)
                            val navWidth = lerp(expandedNavWidth, 46.dp, compactProgress)
                            val navHeight = lerp(57.dp, 46.dp, compactProgress)
                            val searchSize = lerp(57.dp, 46.dp, compactProgress)
                            val chromeRowTop = lerp(57.dp, 1.dp, compactProgress)
                            val collapsedMiniWidth =
                                (availableWidth - 46.dp - 46.dp - 16.dp).coerceAtLeast(80.dp)
                            val miniWidth = lerp(availableWidth, collapsedMiniWidth, compactProgress)
                            val miniX = lerp(0.dp, 54.dp, compactProgress)
                            val chromeHeight = lerp(114.dp, 48.dp, compactProgress)
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(chromeHeight),
                            ) {
                                playerTransition.AnimatedVisibility(
                                    visible = { value -> !value },
                                    enter = EnterTransition.None,
                                    exit = ExitTransition.None,
                                    modifier = Modifier
                                        .offset(x = miniX)
                                        .width(miniWidth),
                                ) {
                                    val miniAnimatedVisibilityScope = this
                                    MeloXMiniPlayer(
                                        isPlaying = isPlaying,
                                        songTitle = currentMusicTitle ?: "暂无播放",
                                        artist = currentMusicArtist ?: "",
                                        coverUrl = currentMusicCover,
                                        onPlayPauseClick = {
                                            if (togetherActive) TogetherSessionManager.toggle()
                                            else playerManager.togglePlayPause()
                                        },
                                        onNextClick = {
                                            if (togetherActive) TogetherSessionManager.next()
                                            else playerManager.next()
                                        },
                                        onPlayerClick = {
                                            openPlayer(currentMusicForPresentation())
                                        },
                                        onPlayerDragStart = { beginPlayerOpenDrag() },
                                        onPlayerDrag = { deltaY -> dragPlayerBy(deltaY) },
                                        onPlayerDragEnd = { velocityY -> finishPlayerDrag(velocityY) },
                                        onPlayerDragCancel = { finishPlayerDrag() },
                                        sampleBackdrop = bottomChromeBackdrop,
                                        sharedTransitionScope = sharedScope,
                                        animatedVisibilityScope = miniAnimatedVisibilityScope,
                                        sharedArtworkMediaId = currentMusicId,
                                        closingIntent = playerClosingIntent,
                                    )
                                }
                                BottomNavigationBar(
                                    navController = navController,
                                    modifier = Modifier
                                        .offset(y = chromeRowTop)
                                        .width(navWidth)
                                        .height(navHeight)
                                        .zIndex(2f),
                                    sampleBackdrop = bottomChromeBackdrop,
                                    height = navHeight,
                                    compactProgress = compactProgress,
                                    onExpand = {
                                        bottomChromeCollapsed = false
                                        bottomChromeScrollAccumulator = 0f
                                    },
                                )
                                BottomSearchButton(
                                    onClick = ::openSearch,
                                    modifier = Modifier
                                        .offset(
                                            x = availableWidth - searchSize,
                                            y = chromeRowTop,
                                        )
                                        .zIndex(2f),
                                    sampleBackdrop = bottomChromeBackdrop,
                                    size = searchSize,
                                )
                            }
                        }
                    }
                }
            }
        }

        // 播放列表：须高于首页液态浮层 (z=2)、底栏等，否则搜索/推荐会叠在列表之上
                Box(modifier = Modifier.zIndex(20f)) {
                    CompositionLocalProvider(LocalLiquidLayerBackdrop provides liquidBackdrop) {
                    PlaylistScreen(
                        isVisible = showPlaylist,
                        currentMusicId = currentMusicId,
                        togetherState = togetherState,
                        onTogetherSelect = { entryId ->
                            TogetherSessionManager.select(entryId)
                        },
                        onTogetherRemove = { entryId ->
                            TogetherSessionManager.remove(entryId)
                        },
                        onBackClick = {
                            showPlaylist = false
                        },
                        onMusicClick = { music ->
                            // 播放选中的音乐
                            scope.launch {
                                val musicApi = com.neko.music.data.api.MusicApi(context)
                                val url = musicApi.getMusicFileUrl(music)
                                val fullCoverUrl = if (!music.coverFilePath.isNullOrEmpty()) {
                                    UrlConfig.buildFullUrl("${music.coverFilePath}")
                                } else {
                                    UrlConfig.getMusicCoverUrl(music.id)
                                }
                                playerManager.playMusic(
                                    url,
                                    music.id,
                                    music.title,
                                    music.artist,
                                    music.coverFilePath ?: "",
                                    fullCoverUrl
                                )
                            }
                            showPlaylist = false
                        }
                    )
                    }
                }                        
            AnimatedVisibility(
                visible = showLogoutDialog,
                enter = LiquidCenterModalTransitions.Enter,
                exit = LiquidCenterModalTransitions.Exit,
                modifier = Modifier
                    .fillMaxSize()
                    .zIndex(46f),
            ) {
                LogoutGlassDialog(
                    sampleBackdrop = liquidBackdrop,
                    onDismiss = { showLogoutDialog = false },
                    onConfirm = {
                        val tokenManager = com.neko.music.data.manager.TokenManager(context)
                        showLogoutDialog = false
                        val accessToken = tokenManager.getToken()
                        scope.launch {
                            if (!accessToken.isNullOrBlank()) {
                                com.neko.music.data.api.UserApi().logout(accessToken)
                            }
                            tokenManager.clearToken()
                            refreshUserSessionFromDisk()
                        }
                    },
                )
            }

        }
    }
}

// ==================== 启动页相关组件 ====================

@Composable
fun SplashScreen(onAnimationComplete: () -> Unit) {
    val scale = androidx.compose.runtime.remember { androidx.compose.animation.core.Animatable(0f) }
    val alpha = androidx.compose.runtime.remember { androidx.compose.animation.core.Animatable(0f) }
    val infiniteTransition = androidx.compose.animation.core.rememberInfiniteTransition(label = "splash")
    val orb1Offset by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 30f,
        animationSpec = androidx.compose.animation.core.infiniteRepeatable(
            animation = androidx.compose.animation.core.tween(4000, easing = androidx.compose.animation.core.EaseInOutSine),
            repeatMode = androidx.compose.animation.core.RepeatMode.Reverse
        ),
        label = "orb1"
    )
    val orb2Offset by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = -25f,
        animationSpec = androidx.compose.animation.core.infiniteRepeatable(
            animation = androidx.compose.animation.core.tween(5000, easing = androidx.compose.animation.core.EaseInOutSine),
            repeatMode = androidx.compose.animation.core.RepeatMode.Reverse
        ),
        label = "orb2"
    )
    val orb3Offset by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 20f,
        animationSpec = androidx.compose.animation.core.infiniteRepeatable(
            animation = androidx.compose.animation.core.tween(6000, easing = androidx.compose.animation.core.EaseInOutSine),
            repeatMode = androidx.compose.animation.core.RepeatMode.Reverse
        ),
        label = "orb3"
    )
    val logoGlow by infiniteTransition.animateFloat(
        initialValue = 0.3f,
        targetValue = 0.6f,
        animationSpec = androidx.compose.animation.core.infiniteRepeatable(
            animation = androidx.compose.animation.core.tween(2000, easing = androidx.compose.animation.core.EaseInOutSine),
            repeatMode = androidx.compose.animation.core.RepeatMode.Reverse
        ),
        label = "logoGlow"
    )

    androidx.compose.runtime.LaunchedEffect(Unit) {
        scale.animateTo(
            targetValue = 1f,
            animationSpec = androidx.compose.animation.core.tween(durationMillis = 600, easing = androidx.compose.animation.core.FastOutSlowInEasing)
        )
        alpha.animateTo(
            targetValue = 1f,
            animationSpec = androidx.compose.animation.core.tween(durationMillis = 600, easing = androidx.compose.animation.core.FastOutSlowInEasing)
        )
        kotlinx.coroutines.delay(1500)
        onAnimationComplete()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                brush = androidx.compose.ui.graphics.Brush.radialGradient(
                    colors = listOf(
                        com.neko.music.ui.theme.DeepBlue,
                        Color(0xFF2D1B4E),
                        Color(0xFF1A1A3E)
                    ),
                    center = androidx.compose.ui.geometry.Offset(0.5f, 0.4f),
                    radius = 1000f
                )
            ),
        contentAlignment = androidx.compose.ui.Alignment.Center
    ) {
        SplashThemeLayer(orb1Offset, orb2Offset, orb3Offset)

        Column(
            horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally,
            verticalArrangement = androidx.compose.foundation.layout.Arrangement.Center
        ) {
            LogoIcon(
                scale = scale.value,
                alpha = alpha.value,
                glowAlpha = logoGlow
            )

            Spacer(modifier = Modifier.height(32.dp))

            AppTitle(
                alpha = alpha.value
            )

            Spacer(modifier = Modifier.height(16.dp))

            AppSubtitle(
                alpha = alpha.value
            )

            Spacer(modifier = Modifier.height(24.dp))

            LoadingDots(
                alpha = alpha.value
            )
        }
    }
}

@Composable
fun SplashThemeLayer(orb1Offset: Float, orb2Offset: Float, orb3Offset: Float) {
    Box(modifier = Modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .size(200.dp)
                .offset(x = (-50).dp, y = (100 + orb1Offset).dp)
                .background(
                    brush = androidx.compose.ui.graphics.Brush.radialGradient(
                        colors = listOf(com.neko.music.ui.theme.SakuraPink.copy(alpha = 0.2f), Color.Transparent)
                    ),
                    shape = androidx.compose.foundation.shape.CircleShape
                )
        )
        Box(
            modifier = Modifier
                .size(180.dp)
                .align(androidx.compose.ui.Alignment.TopEnd)
                .offset(x = 40.dp, y = (150 + orb2Offset).dp)
                .background(
                    brush = androidx.compose.ui.graphics.Brush.radialGradient(
                        colors = listOf(com.neko.music.ui.theme.SkyBlue.copy(alpha = 0.15f), Color.Transparent)
                    ),
                    shape = androidx.compose.foundation.shape.CircleShape
                )
        )
        Box(
            modifier = Modifier
                .size(220.dp)
                .align(androidx.compose.ui.Alignment.BottomStart)
                .offset(x = (-60).dp, y = (-120 + orb3Offset).dp)
                .background(
                    brush = androidx.compose.ui.graphics.Brush.radialGradient(
                        colors = listOf(com.neko.music.ui.theme.Lilac.copy(alpha = 0.15f), Color.Transparent)
                    ),
                    shape = androidx.compose.foundation.shape.CircleShape
                )
        )
        Box(
            modifier = Modifier
                .size(150.dp)
                .align(androidx.compose.ui.Alignment.BottomEnd)
                .offset(x = 30.dp, y = (-80 + orb1Offset * 0.5f).dp)
                .background(
                    brush = androidx.compose.ui.graphics.Brush.radialGradient(
                        colors = listOf(com.neko.music.ui.theme.RoseRed.copy(alpha = 0.12f), Color.Transparent)
                    ),
                    shape = androidx.compose.foundation.shape.CircleShape
                )
        )
    }
}

@Composable
fun LogoIcon(scale: Float, alpha: Float, glowAlpha: Float = 0.4f) {
    Box(
        modifier = Modifier
            .size(140.dp)
            .scale(scale)
            .alpha(alpha),
        contentAlignment = androidx.compose.ui.Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .matchParentSize()
                .background(
                    brush = androidx.compose.ui.graphics.Brush.radialGradient(
                        colors = listOf(
                            com.neko.music.ui.theme.SakuraPink.copy(alpha = glowAlpha),
                            com.neko.music.ui.theme.SkyBlue.copy(alpha = glowAlpha * 0.5f),
                            Color.Transparent
                        )
                    ),
                    shape = androidx.compose.foundation.shape.CircleShape
                )
        )
        Box(
            modifier = Modifier
                .size(120.dp)
                .background(
                    brush = androidx.compose.ui.graphics.Brush.linearGradient(
                        colors = listOf(
                            Color.White,
                            Color(0xFFFFF5F5)
                        )
                    ),
                    shape = androidx.compose.foundation.shape.CircleShape
                )
                .shadow(
                    elevation = 24.dp,
                    shape = androidx.compose.foundation.shape.CircleShape,
                    spotColor = com.neko.music.ui.theme.SakuraPink.copy(alpha = 0.5f)
                ),
            contentAlignment = androidx.compose.ui.Alignment.Center
        ) {
            Text(
                text = "♪",
                fontSize = 72.sp,
                color = com.neko.music.ui.theme.RoseRed
            )
        }
    }
}

@Composable
fun AppTitle(alpha: Float) {
    Text(
        text = "Neko歌姬计划",
        fontSize = 36.sp,
        fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
        color = Color.White,
        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        modifier = Modifier.alpha(alpha),
        style = androidx.compose.ui.text.TextStyle(
            shadow = androidx.compose.ui.graphics.Shadow(
                color = com.neko.music.ui.theme.SakuraPink.copy(alpha = 0.4f),
                offset = androidx.compose.ui.geometry.Offset(0f, 0f),
                blurRadius = 12f
            )
        )
    )
}

@Composable
fun AppSubtitle(alpha: Float) {
    Text(
        text = androidx.compose.ui.res.stringResource(id = R.string.splash_slogan),
        fontSize = 16.sp,
        fontWeight = androidx.compose.ui.text.font.FontWeight.Normal,
        color = Color.White.copy(alpha = 0.7f),
        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        modifier = Modifier.alpha(alpha)
    )
}

@Composable
fun LoadingDots(alpha: Float) {
    val infiniteTransition = androidx.compose.animation.core.rememberInfiniteTransition(label = "loadingDots")
    val dot1 by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = androidx.compose.animation.core.infiniteRepeatable(
            animation = androidx.compose.animation.core.tween(600, easing = androidx.compose.animation.core.FastOutSlowInEasing),
            repeatMode = androidx.compose.animation.core.RepeatMode.Reverse
        ),
        label = "dot1"
    )
    val dot2 by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = androidx.compose.animation.core.infiniteRepeatable(
            animation = androidx.compose.animation.core.tween(600, delayMillis = 200, easing = androidx.compose.animation.core.FastOutSlowInEasing),
            repeatMode = androidx.compose.animation.core.RepeatMode.Reverse
        ),
        label = "dot2"
    )
    val dot3 by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = androidx.compose.animation.core.infiniteRepeatable(
            animation = androidx.compose.animation.core.tween(600, delayMillis = 400, easing = androidx.compose.animation.core.FastOutSlowInEasing),
            repeatMode = androidx.compose.animation.core.RepeatMode.Reverse
        ),
        label = "dot3"
    )

    androidx.compose.foundation.layout.Row(
        horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp),
        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(6.dp)
                .background(
                    color = com.neko.music.ui.theme.SakuraPink.copy(alpha = dot1),
                    shape = androidx.compose.foundation.shape.CircleShape
                )
        )
        Box(
            modifier = Modifier
                .size(6.dp)
                .background(
                    color = com.neko.music.ui.theme.SkyBlue.copy(alpha = dot2),
                    shape = androidx.compose.foundation.shape.CircleShape
                )
        )
        Box(
            modifier = Modifier
                .size(6.dp)
                .background(
                    color = com.neko.music.ui.theme.Lilac.copy(alpha = dot3),
                    shape = androidx.compose.foundation.shape.CircleShape
                )
        )
    }
}

@Composable
private fun AppThemeWrapper(content: @Composable () -> Unit) {
    val context = LocalContext.current
    val hapticFeedback = remember(context) {
        object : HapticFeedback {
            override fun performHapticFeedback(hapticFeedbackType: HapticFeedbackType) {
                AppHaptics.pulse(context, longPress = hapticFeedbackType == HapticFeedbackType.LongPress)
            }
        }
    }
    val prefs = remember {
        context.getSharedPreferences("app_settings", Context.MODE_PRIVATE)
    }
    val systemDark = isSystemInDarkTheme()
    val themeMode =
        prefs.getString(AppConfig.PrefConfig.KEY_THEME, AppConfig.PrefConfig.DEFAULT_THEME)
            ?: AppConfig.PrefConfig.DEFAULT_THEME
    val dynamicColor = prefs.getBoolean(
        AppConfig.PrefConfig.KEY_DYNAMIC_COLOR,
        AppConfig.PrefConfig.DEFAULT_DYNAMIC_COLOR
    )
    val darkTheme = com.neko.music.ui.theme.resolveAppDarkTheme(themeMode, systemDark)
    Neko歌姬计划(darkTheme = darkTheme, dynamicColor = dynamicColor) {
        val liquidScale = remember(prefs) { mutableStateOf(prefs.readLiquidGlassUiScale()) }
        val liquidHardware = remember(prefs) {
            mutableStateOf(
                prefs.getBoolean(
                    AppConfig.PrefConfig.KEY_LIQUID_GLASS_HARDWARE_EFFECTS,
                    AppConfig.PrefConfig.DEFAULT_LIQUID_GLASS_HARDWARE_EFFECTS,
                ),
            )
        }
        DisposableEffect(prefs) {
            val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
                when (key) {
                    AppConfig.PrefConfig.KEY_LIQUID_GLASS_TINT,
                    AppConfig.PrefConfig.KEY_LIQUID_GLASS_BLUR,
                    AppConfig.PrefConfig.KEY_LIQUID_GLASS_LENS_HEIGHT,
                    AppConfig.PrefConfig.KEY_LIQUID_GLASS_LENS_AMOUNT -> {
                        liquidScale.value = prefs.readLiquidGlassUiScale()
                    }

                    AppConfig.PrefConfig.KEY_LIQUID_GLASS_HARDWARE_EFFECTS -> {
                        liquidHardware.value = prefs.getBoolean(
                            AppConfig.PrefConfig.KEY_LIQUID_GLASS_HARDWARE_EFFECTS,
                            AppConfig.PrefConfig.DEFAULT_LIQUID_GLASS_HARDWARE_EFFECTS,
                        )
                    }
                }
            }
            prefs.registerOnSharedPreferenceChangeListener(listener)
            onDispose {
                prefs.unregisterOnSharedPreferenceChangeListener(listener)
            }
        }
        CompositionLocalProvider(
            LocalHapticFeedback provides hapticFeedback,
            LocalLiquidGlassUiScale provides liquidScale.value,
            LocalLiquidGlassHardwareEffectsEnabled provides liquidHardware.value,
        ) {
            content()
        }
    }
}
