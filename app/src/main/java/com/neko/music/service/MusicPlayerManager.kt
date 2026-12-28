package com.neko.music.service

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.graphics.Bitmap
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Build
import android.os.PowerManager
import android.support.v4.media.MediaMetadataCompat
import android.support.v4.media.session.MediaSessionCompat
import android.support.v4.media.session.PlaybackStateCompat
import com.neko.music.debug.NekoLog as Log
import com.neko.music.config.AppConfig
import coil3.ImageLoader
import coil3.network.ktor3.KtorNetworkFetcherFactory
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.asDrawable
import com.neko.music.data.cache.MusicCacheManager
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import androidx.core.graphics.drawable.toBitmap
import com.google.android.exoplayer2.ExoPlayer
import com.google.android.exoplayer2.DefaultRenderersFactory
import com.google.android.exoplayer2.audio.AudioSink
import com.google.android.exoplayer2.audio.DefaultAudioSink
import com.google.android.exoplayer2.audio.ForwardingAudioSink
import com.google.android.exoplayer2.extractor.DefaultExtractorsFactory
import com.google.android.exoplayer2.extractor.ExtractorsFactory
import com.google.android.exoplayer2.extractor.mp4.FragmentedMp4Extractor
import com.google.android.exoplayer2.MediaItem
import com.google.android.exoplayer2.Player
import com.google.android.exoplayer2.source.DefaultMediaSourceFactory
import com.neko.music.data.manager.PlaylistManager
import com.neko.music.data.manager.ShuffleBag
import com.neko.music.data.model.Music
import com.neko.music.ui.screens.baseUrl
import com.neko.music.util.UrlConfig
import com.neko.music.util.installNekoClientHeader
import com.neko.music.util.nekoMediaDataSourceFactory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class PlayMode {
    LIST_LOOP,    // 列表循环
    SINGLE_LOOP,  // 单曲循环
    SHUFFLE       // 随机播放
}

enum class AudioQuality(val id: String) {
    STANDARD("standard"), HQ("hq"), SQ("sq"), HIRES("hires"), DOLBY("dolby");

    companion object {
        fun from(value: String?): AudioQuality = entries.firstOrNull { it.id == value?.trim()?.lowercase() } ?: HQ
    }
}

/** 当前可用的 USB 音频输出设备。 */
data class UsbDacOutput(
    val id: Int,
    val name: String,
)

/** 一起听房间接管播放器用户操作时使用；内部应用服务端状态时必须绕过。 */
interface RoomPlaybackDelegate {
    fun playTrack(musicId: Int)
    fun playTracks(musicIds: List<Int>, startIndex: Int)
    fun playNext(musicId: Int)
    fun toggle()
    fun pause()
    fun next()
    fun previous()
    fun seekTo(positionMs: Long)
    fun togglePlayMode()
}

@Suppress("DEPRECATION")
class MusicPlayerManager private constructor(context: Context) {
    
    private val playlistManager = PlaylistManager.getInstance(context)
    private val appContext = context.applicationContext
    private val mediaDataSourceFactory = nekoMediaDataSourceFactory(appContext)
    private val defaultExtractorsFactory = DefaultExtractorsFactory()

    /** 当前曲目的 fMP4 跳转索引句柄；索引就绪前暂存用户的跳转目标，避免被 ExoPlayer 拉回 0。 */
    @Volatile
    private var currentFmp4SeekHandle: Fmp4SeekIndexHandle? = null
    @Volatile
    private var pendingFmp4SeekMs: Long? = null

    /** Coil 3 自定义 ImageLoader 必须注册网络 Fetcher，否则 https 封面无法解码（已缓存的本地文件不依赖网络故能显示）。 */
    private val playerCoverHttpClient by lazy {
        HttpClient(OkHttp) {
            installNekoClientHeader()
        }
    }

    private val imageLoader = ImageLoader.Builder(appContext)
        .components {
            add(KtorNetworkFetcherFactory(httpClient = { playerCoverHttpClient }))
        }
        // 关闭 Coil 磁盘/内存缓存：设置里 MusicCacheManager 已负责音乐与封面持久化，此处仅用 Coil 做网络拉取与解码
        .diskCache(null)
        .memoryCache(null)
        .build()
    
    // SharedPreferences 用于持久化播放模式
    private val prefs = appContext.getSharedPreferences("player_prefs", Context.MODE_PRIVATE)
    private val KEY_PLAY_MODE = "play_mode"
    private val KEY_SHUFFLE_STATE = "shuffle_state"
    private val KEY_AUDIO_QUALITY = "audio_quality"
    private val KEY_PREFERRED_AUDIO_QUALITY = "preferred_audio_quality"

    internal val stemSeparation = StemSeparationController(appContext)
    internal val equalizer = EqualizerController(appContext)

    private val _musicExclusiveEnabled = MutableStateFlow(
        prefs.getBoolean(AppConfig.PrefConfig.KEY_MUSIC_EXCLUSIVE, false)
    )
    val musicExclusiveEnabled: StateFlow<Boolean> = _musicExclusiveEnabled.asStateFlow()
    private val _usbDacOutputs = MutableStateFlow<List<UsbDacOutput>>(emptyList())
    val usbDacOutputs: StateFlow<List<UsbDacOutput>> = _usbDacOutputs.asStateFlow()
    
    private val player = createPlayer(context)
    private var activePlayer: ExoPlayer = player

    @Volatile
    private var roomPlaybackDelegate: RoomPlaybackDelegate? = null

    @Volatile
    private var applyingRoomState = false

    fun setRoomPlaybackDelegate(delegate: RoomPlaybackDelegate?) {
        roomPlaybackDelegate = delegate
        stemSeparation.setRoomPlaybackActive(delegate != null)
    }

    /** 房间同步写入真实播放器时临时关闭路由，避免再次把服务端状态发回服务器。 */
    fun applyRoomPlayback(block: () -> Unit) {
        applyingRoomState = true
        try {
            block()
        } finally {
            applyingRoomState = false
        }
    }

    private fun activeRoomDelegate(): RoomPlaybackDelegate? =
        roomPlaybackDelegate?.takeIf { !applyingRoomState }

    /** 音频属性（USAGE_MEDIA / CONTENT_TYPE_MUSIC），创建与接管播放器时复用同一份。 */
    private fun buildAudioAttributes(): com.google.android.exoplayer2.audio.AudioAttributes =
        com.google.android.exoplayer2.audio.AudioAttributes.Builder()
            .setContentType(com.google.android.exoplayer2.C.AUDIO_CONTENT_TYPE_MUSIC)
            .setUsage(com.google.android.exoplayer2.C.USAGE_MEDIA)
            .build()

    /**
     * 是否交给 ExoPlayer 处理音频焦点：「焦点锁定」开启时为 false，表示忽略其他应用的打断。
     *
     * 记录它是为了让切歌 / 音质无感切换后接管播放的播放器保持同一套焦点策略——否则新播放器
     * 可能全程不持有焦点，其他应用抢走焦点时我们既收不到通知也不会暂停。
     */
    private var handleAudioFocusByPlayer = true
    private var focusLockEnabled = prefs.getBoolean(AppConfig.PrefConfig.KEY_FOCUS_LOCK, false)

    private val audioManager by lazy {
        appContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    }
    /** API 26+ 的 AudioFocusRequest；用 Any 保存，避免旧系统加载播放器类时解析不到新 API 类型。 */
    private var exclusiveAudioFocusRequest: Any? = null
    @Volatile
    private var exclusiveAudioFocusHeld = false
    private var routedUsbDacId: Int? = null
    private val exclusiveAudioFocusListener = AudioManager.OnAudioFocusChangeListener { focusChange ->
        mainHandler.post { handleExclusiveAudioFocusChange(focusChange) }
    }
    private val usbDacCallback = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>) {
            refreshUsbDacOutputs()
        }

        override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>) {
            refreshUsbDacOutputs()
        }
    }

    /** 淡出令牌：新一轮淡入/淡出会让上一轮 fadeOut 的 pause() 失效，避免"切歌时被上一轮淡出暂停"。 */
    private var fadeToken: Any? = null

    /** 播放意图：true = 想让播放器出声（播放/切歌/回控播放），false = 想让播放器停下（暂停/淡出）。 */
    @Volatile
    private var playIntent = false

    /** 最近一次主动 play() 的时刻，用来判断「playWhenReady 变 false」是不是我们刚请求过焦点导致的。 */
    private var lastPlayRequestAt = 0L

    /** 焦点申请失败后的连续重试次数；成功出声或用户重新点播放时清零，避免和其他应用无限抢焦点。 */
    private var focusRetryCount = 0

    /** 播放守护任务：处理「想播却不出声」的音频焦点抑制。 */
    private var playbackGuardJob: kotlinx.coroutines.Job? = null

    private val MAX_SUPPRESSION_RECOVER = 2
    private val MAX_FOCUS_RETRY = 2
    private val SUPPRESSION_STALE_MS = 30_000L
    private val FOCUS_RETRY_GRACE_MS = 3_000L
    private val FOCUS_RETRY_DELAY_MS = 800L
    private val PLAYBACK_GUARD_INTERVAL_MS = 1_000L

    private fun createPlayer(context: Context, handleAudioFocus: Boolean = true): ExoPlayer =
        ExoPlayer.Builder(context, createRenderersFactory(context))
            .setMediaSourceFactory(
                com.google.android.exoplayer2.source.DefaultMediaSourceFactory(
                    nekoMediaDataSourceFactory(context)
                )
            )
            .build().apply {
                // 设置音频属性，确保后台播放
                setAudioAttributes(buildAudioAttributes(), handleAudioFocus)
                // 设置唤醒模式，确保播放时 CPU 不会休眠
                setHandleAudioBecomingNoisy(true)
            }

    private fun createRenderersFactory(context: Context): DefaultRenderersFactory =
        object : DefaultRenderersFactory(context) {
            override fun buildAudioSink(
                context: Context,
                enableFloatOutput: Boolean,
                enableAudioTrackPlaybackParams: Boolean,
                enableOffload: Boolean,
            ): AudioSink {
                val stemProcessor = StemAudioProcessor(stemSeparation)
                val sink = DefaultAudioSink.Builder(context)
                    .setAudioProcessors(arrayOf(
                        stemProcessor,
                        EqualizerAudioProcessor(equalizer),
                    ))
                    .setAudioTrackBufferSizeProvider(object : DefaultAudioSink.AudioTrackBufferSizeProvider {
                        override fun getBufferSizeInBytes(
                            minBufferSizeInBytes: Int,
                            encoding: Int,
                            outputMode: Int,
                            pcmFrameSize: Int,
                            sampleRate: Int,
                            bitrate: Int,
                            maxAudioTrackPlaybackSpeed: Double,
                        ): Int {
                            if (encoding != com.google.android.exoplayer2.C.ENCODING_PCM_16BIT || pcmFrameSize <= 0) {
                                return minBufferSizeInBytes
                            }
                            // 最终混音保持较短输出缓冲，滑条变动无需等待几秒旧增益音频播完。
                            val target = sampleRate.toLong() * pcmFrameSize / 4L
                            val size = maxOf(minBufferSizeInBytes.toLong(), target)
                                .coerceAtMost(Int.MAX_VALUE.toLong())
                            return (size - size % pcmFrameSize).toInt()
                        }
                    })
                    .build()
                return object : ForwardingAudioSink(sink) {
                    private var streamOffsetUs = 0L

                    override fun setOutputStreamOffsetUs(outputStreamOffsetUs: Long) {
                        streamOffsetUs = outputStreamOffsetUs
                        super.setOutputStreamOffsetUs(outputStreamOffsetUs)
                    }

                    override fun handleBuffer(
                        buffer: java.nio.ByteBuffer,
                        presentationTimeUs: Long,
                        encodedAccessUnitCount: Int,
                    ): Boolean {
                        stemProcessor.setInputTimestampUs(presentationTimeUs - streamOffsetUs)
                        return super.handleBuffer(buffer, presentationTimeUs, encodedAccessUnitCount)
                    }
                }
            }
        }.apply {
            // 全部音频优先交给 FFmpeg 软件解码，只有 FFmpeg 不支持的格式才回退系统解码器。
            setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_PREFER)
            setEnableDecoderFallback(true)
        }

    /**
     * 安装播放源：为缺少 sidx 索引的分片 MP4 注入自建跳转索引，其余格式保持 ExoPlayer 默认行为。
     *
     * @param resetPosition true 表示从 [startPositionMs] 或 0 重新开始；false 表示保留原播放位置。
     */
    private fun installPlaybackSource(
        player: ExoPlayer,
        url: String,
        resetPosition: Boolean,
        startPositionMs: Long? = null,
    ) {
        val handle = Fmp4SeekIndexLoader.load(appContext, url)
        currentFmp4SeekHandle = handle
        pendingFmp4SeekMs = null
        val extractorsFactory = ExtractorsFactory {
            defaultExtractorsFactory.createExtractors().map { extractor ->
                if (handle != null && extractor is FragmentedMp4Extractor) {
                    Fmp4SeekIndexExtractor(extractor, handle)
                } else {
                    extractor
                }
            }.toTypedArray()
        }
        val mediaSource = DefaultMediaSourceFactory(mediaDataSourceFactory, extractorsFactory)
            .createMediaSource(MediaItem.fromUri(url))
        player.setMediaSource(mediaSource, resetPosition)
        if (startPositionMs != null) {
            player.seekTo(startPositionMs)
        }
        if (handle != null) {
            if (startPositionMs != null && !handle.isApplied && !handle.isFinished) {
                pendingFmp4SeekMs = startPositionMs
            }
            val onIndexReady: () -> Unit = {
                mainHandler.post {
                    if (currentFmp4SeekHandle === handle) {
                        val target = pendingFmp4SeekMs
                        pendingFmp4SeekMs = null
                        if (target != null) {
                            player.seekTo(target)
                            stemSeparation.onPlaybackPosition(target)
                            _currentPosition.value = target
                            updatePlaybackState()
                        }
                    }
                }
            }
            handle.addOnAppliedListener(onIndexReady)
            handle.addOnFailedListener(onIndexReady)
        }
    }

    private val scope = CoroutineScope(Dispatchers.Main.immediate + Job())
    private val mainHandler = android.os.Handler(android.os.Looper.getMainLooper())

    // 播放器永远不会被释放，始终保持活跃状态
    private val isReleased = false

    // WakeLock 用于在播放时保持 CPU 唤醒
    private var wakeLock: PowerManager.WakeLock? = null
    private val wakeLockTag = "NekoMusic:WakeLock"

    // 预加载缓存
    private var preloadedNextMusic: com.neko.music.data.model.Music? = null
    private var preloadedNextMusicUrl: String? = null
    private var preloadedNextMusicFullCoverUrl: String? = null
    /** 预加载的下一首封面位图（与 [preloadedNextMusic] 对应），切歌时可立刻写入 MediaSession */
    private var preloadedSessionCoverBitmap: Bitmap? = null
    private var preloadedSessionCoverUrl: String? = null
    private var preloadedSessionCoverMusicId: Int? = null

    /**
     * 「下一首播放」插播队列（FIFO）。
     *
     * 与随机、单曲循环、列表循环等播放模式无关：只要队列非空，[next] 以及播完后的自动切歌
     * 都会先消费这里，保证用户标记的歌曲一定是接下来播放的那一首。
     */
    private val forcedNextQueue = java.util.concurrent.ConcurrentLinkedQueue<Music>()

    private fun isLocalMusicId(id: Int?): Boolean = id != null && id < 0

    /** 丢弃已预加载的「下一首」，避免它抢在插播曲目前面播放。 */
    private fun clearPreloadedNextCache() {
        preloadedNextMusic = null
        preloadedNextMusicUrl = null
        preloadedNextMusicFullCoverUrl = null
    }

    private fun buildPlayableCoverUrl(music: Music): String? {
        val cover = music.coverFilePath
        return when {
            cover.isNullOrBlank() -> if (isLocalMusicId(music.id)) null else UrlConfig.getMusicCoverUrl(music.id)
            UrlConfig.isLocalUri(cover) -> cover
            cover.startsWith("http") -> cover
            else -> UrlConfig.buildFullUrl(cover)
        }
    }

    /**
     * 音乐详情接口返回新的封面路径后，立即刷新当前播放状态。
     * 仅更新同一首曲目，避免详情请求较慢时覆盖已经切到的新歌。
     */
    fun updateCurrentMusicCover(musicId: Int, coverFilePath: String?) {
        if (_currentMusicId.value != musicId) return
        val target = when {
            coverFilePath.isNullOrBlank() -> UrlConfig.getMusicCoverUrl(musicId)
            UrlConfig.isLocalUri(coverFilePath) -> coverFilePath
            coverFilePath.startsWith("http") -> coverFilePath
            else -> UrlConfig.buildFullUrl(coverFilePath)
        }
        if (_currentMusicCover.value == target) return

        Log.d("MusicPlayerManager", "刷新当前曲目封面: id=$musicId, cover=$target")
        _currentMusicCover.value = target
        coverBitmap = null
        coverBitmapSourceUrl = null
        albumArtLoadJob?.cancel()
        albumArtLoadTargetUrl = null
        scheduleAlbumSessionArtLoad()
    }

    // 重试计数器 - 用于跟踪当前音乐的重试次数
    private var retryCount = 0
    private var retryPosition = 0L
    private val MAX_RETRY_COUNT = 2 // 最大重试次数
    private var playbackRequest = 0L
    private var pendingRetry: Runnable? = null
    private var playabilityWatchJob: Job? = null
    private val blockedMusicUntilMs = java.util.concurrent.ConcurrentHashMap<Int, Long>()
    private val BLOCKED_TRACK_TTL_MS = 30_000L

    private fun cancelPlaybackRetry() {
        pendingRetry?.let(mainHandler::removeCallbacks)
        pendingRetry = null
        playbackRequest++
    }

    private fun isBlockedNow(musicId: Int): Boolean {
        val until = blockedMusicUntilMs[musicId] ?: return false
        if (until > System.currentTimeMillis()) return true
        blockedMusicUntilMs.remove(musicId)
        return false
    }

    private fun markBlocked(musicId: Int) {
        if (musicId > 0)
            blockedMusicUntilMs[musicId] = System.currentTimeMillis() + BLOCKED_TRACK_TTL_MS
    }

    private fun isForbiddenPlaybackError(error: Throwable?): Boolean {
        var current = error
        while (current != null) {
            if (current is com.google.android.exoplayer2.upstream.HttpDataSource.InvalidResponseCodeException
                && current.responseCode == 403
            ) {
                return true
            }
            val message = current.message.orEmpty()
            if (message.contains("403") || message.contains("Forbidden", ignoreCase = true))
                return true
            current = current.cause
        }
        return false
    }

    /** 当前在线曲目每隔 10 秒复核一次播放权限；管理端禁播后无需重进页面即可生效。 */
    private fun startPlayabilityWatch(musicId: Int) {
        playabilityWatchJob?.cancel()
        if (musicId <= 0 || isLocalMusicId(musicId)) return
        playabilityWatchJob = scope.launch {
            delay(1_000)
            while (isActive && _currentMusicId.value == musicId) {
                val api = com.neko.music.data.api.MusicApi(appContext)
                val blocked = try {
                    when (api.checkMusicPlayable(musicId)) {
                        com.neko.music.data.api.PlayabilityProbeResult.PLAYABLE -> false
                        com.neko.music.data.api.PlayabilityProbeResult.BLOCKED -> true
                        com.neko.music.data.api.PlayabilityProbeResult.UNSUPPORTED ->
                            api.getMusicInfo(musicId).getOrNull()?.let { !it.playable } ?: false
                        com.neko.music.data.api.PlayabilityProbeResult.UNKNOWN -> false
                    }
                } finally {
                    api.close()
                }
                if (_currentMusicId.value != musicId) return@launch
                if (blocked) {
                    handleBlockedCurrentTrack(musicId)
                    return@launch
                }
                delay(10_000)
            }
        }
    }

    private fun handleBlockedCurrentTrack(musicId: Int) {
        if (_currentMusicId.value != musicId) return
        markBlocked(musicId)
        com.neko.music.data.cache.MusicCacheManager.getInstance(appContext)
            .deletePlaybackCache(musicId)
        android.widget.Toast.makeText(
            appContext,
            appContext.getString(com.neko.music.R.string.music_not_playable),
            android.widget.Toast.LENGTH_SHORT,
        ).show()
        playIntent = false
        activePlayer.pause()
        abandonExclusiveAudioFocus()
        syncPlayingState()
        next()
    }

    /** 所有起播/恢复/音质切换/错误重试共用本地缓存优先规则。 */
    private fun cachedPlaybackUrl(id: Int?, url: String, quality: String = _audioQuality.value.id): String =
        if (id != null && id > 0 && !UrlConfig.isLocalUri(url)) {
            MusicCacheManager.getInstance(appContext).getCachedMusicFile(id, quality)?.absolutePath ?: url
        } else url

    // 媒体会话 - 延迟初始化
    private var mediaSession: MediaSessionCompat? = null

    // 标记 MediaSession 是否已初始化
    private var isMediaSessionInitialized = false

    // 桌面歌词启用状态
    private var isDesktopLyricEnabled = false

    fun ensureMediaSessionInitialized(serviceContext: Context) {
        if (isMediaSessionInitialized) {
            return
        }

        try {
            // 创建 MediaSession，使用组件名以确保兼容性
            mediaSession = MediaSessionCompat(serviceContext, "MusicPlayerSession")

            // 设置 SessionActivity 以便系统将播放与 UI 关联，有助于后台启动豁免
            val activityIntent = Intent(serviceContext, com.neko.music.MainActivity::class.java)
            val pendingIntent = android.app.PendingIntent.getActivity(
                serviceContext,
                0,
                activityIntent,
                android.app.PendingIntent.FLAG_IMMUTABLE or android.app.PendingIntent.FLAG_UPDATE_CURRENT
            )
            mediaSession?.setSessionActivity(pendingIntent)

            // 设置 MediaSession 标志以兼容国产厂商
            mediaSession?.setFlags(
                MediaSessionCompat.FLAG_HANDLES_MEDIA_BUTTONS or
                MediaSessionCompat.FLAG_HANDLES_TRANSPORT_CONTROLS
            )

            // 激活 MediaSession
            mediaSession?.isActive = true

            // 延迟激活以确保系统完全准备好
            // 某些国产厂商 ROM 需要延迟激活
            scope.launch {
                delay(300) // 延迟 300ms
                mediaSession?.isActive = true
                Log.d("MusicPlayerManager", "MediaSession 延迟激活完成")
            }

            isMediaSessionInitialized = true
            Log.d("MusicPlayerManager", "MediaSession 初始化成功")
        } catch (e: Exception) {
            Log.e("MusicPlayerManager", "MediaSession 初始化失败", e)
        }
    }

    fun getMediaSessionToken(): android.support.v4.media.session.MediaSessionCompat.Token? {
        return mediaSession?.sessionToken
    }

    /**
     * Registers a callback for notification updates after the artwork bitmap is decoded.
     * Xiaomi HyperOS lock-screen controls generally prefer a concrete bitmap over a remote URI.
     */
    fun setMediaArtworkChangedListener(listener: (() -> Unit)?) {
        mediaArtworkChangedListener = listener
    }

    fun getCurrentMediaArtwork(): Bitmap? = coverBitmap

    fun updateDesktopLyricState(enabled: Boolean) {
        isDesktopLyricEnabled = enabled
        // 更新MediaSession以显示正确的歌词按钮状态
        updatePlaybackState()
    }

    private val _isPlaying = MutableStateFlow(false)
    val isPlaying: StateFlow<Boolean> = _isPlaying.asStateFlow()
    
    /** ExoPlayer 是否处于缓冲加载阶段（切歌/拖动进度/网络缓冲时）。 */
    private val _isBuffering = MutableStateFlow(false)
    val isBuffering: StateFlow<Boolean> = _isBuffering.asStateFlow()
    
    private val _currentPosition = MutableStateFlow(0L)
    val currentPosition: StateFlow<Long> = _currentPosition.asStateFlow()
    
    private val _duration = MutableStateFlow(0L)
    val duration: StateFlow<Long> = _duration.asStateFlow()
    
    private val _currentMusicUrl = MutableStateFlow<String?>(null)
    val currentMusicUrl: StateFlow<String?> = _currentMusicUrl.asStateFlow()
    
    private val _currentMusicTitle = MutableStateFlow<String?>(null)
    val currentMusicTitle: StateFlow<String?> = _currentMusicTitle.asStateFlow()
    
    private val _currentMusicArtist = MutableStateFlow<String?>(null)
    val currentMusicArtist: StateFlow<String?> = _currentMusicArtist.asStateFlow()
    
    private val _currentMusicCover = MutableStateFlow<String?>(null)
    val currentMusicCover: StateFlow<String?> = _currentMusicCover.asStateFlow()
    
    private val _currentMusicId = MutableStateFlow<Int?>(null)
    val currentMusicId: StateFlow<Int?> = _currentMusicId.asStateFlow()
    
    // 播放历史记录栈（用于上一曲）
    private val playHistory = mutableListOf<Int>()

    /**
     * 随机播放洗牌袋：把整个曲库洗成一轮后逐个消费，保证一轮之内每首歌只播一次，
     * 并把游标持久化到 [prefs]，重启/切后台回来后继续，而不是又从头几首开始。
     */
    private val shuffleBag = ShuffleBag().also {
        it.restore(prefs.getString(KEY_SHUFFLE_STATE, null))
    }

    /** 最近一次读取到的随机池（避免 playMusic 里重复查库）。 */
    @Volatile
    private var shufflePoolCache: List<Int> = emptyList()
    
    private val _isFavorite = MutableStateFlow(false)
    val isFavorite: StateFlow<Boolean> = _isFavorite.asStateFlow()

    private lateinit var tokenManager: com.neko.music.data.manager.TokenManager
    private lateinit var favoriteApi: com.neko.music.data.api.FavoriteApi

    fun initializeFavoriteManager() {
        tokenManager = com.neko.music.data.manager.TokenManager(appContext)
        favoriteApi = com.neko.music.data.api.FavoriteApi(appContext)
    }

    private val _playMode = MutableStateFlow(
        PlayMode.valueOf(
            prefs.getString(KEY_PLAY_MODE, PlayMode.LIST_LOOP.name) ?: PlayMode.LIST_LOOP.name
        )
    )
    val playMode: StateFlow<PlayMode> = _playMode.asStateFlow()
    
    private val _playModeChanged = MutableStateFlow(0)
    val playModeChanged: StateFlow<Int> = _playModeChanged.asStateFlow()

    private val _playbackSpeed = MutableStateFlow(1.0f)
    val playbackSpeed: StateFlow<Float> = _playbackSpeed.asStateFlow()

    private val initialQuality = AudioQuality.from(
        prefs.getString(KEY_PREFERRED_AUDIO_QUALITY, prefs.getString(KEY_AUDIO_QUALITY, AudioQuality.HQ.id))
    )
    private val _preferredAudioQuality = MutableStateFlow(
        AudioQuality.from(prefs.getString(KEY_PREFERRED_AUDIO_QUALITY, initialQuality.id))
    )
    private val _audioQuality = MutableStateFlow(initialQuality)
    val audioQuality: StateFlow<AudioQuality> = _audioQuality.asStateFlow()

    fun setAudioQuality(quality: AudioQuality) {
        _preferredAudioQuality.value = quality
        prefs.edit()
            .putString(KEY_PREFERRED_AUDIO_QUALITY, quality.id)
            .putString(KEY_AUDIO_QUALITY, quality.id)
            .apply()
        if (_audioQuality.value == quality)
            return
        val previousQuality = _audioQuality.value
        _audioQuality.value = quality

        val id = _currentMusicId.value
        if (id != null && id > 0) {
            switchAudioQualityWithoutRestart(id, quality, previousQuality)
        }
    }

    /** 根据当前歌曲支持的最高音质临时降级，歌曲能力恢复后自动回到用户偏好。 */
    fun updateMusicMaxQuality(maxQuality: String?) {
        if (maxQuality.isNullOrBlank()) return
        val max = AudioQuality.from(maxQuality)
        val preferred = _preferredAudioQuality.value
        val target = if (qualityRank(preferred) > qualityRank(max)) max else preferred
        if (_audioQuality.value == target) return

        val previousQuality = _audioQuality.value
        _audioQuality.value = target
        val id = _currentMusicId.value
        if (id != null && id > 0) {
            switchAudioQualityWithoutRestart(id, target, previousQuality)
        }
    }

    private fun qualityRank(quality: AudioQuality): Int = when (quality) {
        AudioQuality.STANDARD -> 0
        AudioQuality.HQ -> 1
        AudioQuality.SQ -> 2
        AudioQuality.HIRES -> 3
        AudioQuality.DOLBY -> 4
    }

    private fun qualityRank(value: String?): Int = qualityRank(AudioQuality.from(value))

    /**
     * 切换音质：在**同一个**播放器上原地换源，不新建第二个 ExoPlayer。
     *
     * 这里刻意不再使用「创建第二个播放器再无缝接管」的方案：那条路会在接管时重新申请音频焦点，
     * 一旦系统没有立刻把焦点交回来（返回 DELAYED / 被其它应用占用），ExoPlayer 会把新播放器的
     * playWhenReady 静默置回 false，结果是「界面显示播放中但一声不响」或直接停在暂停，
     * 并且旧播放器已经被释放、无法恢复。
     *
     * 原地换源只替换媒体源，playWhenReady 完全不动，因此既不会重新申请焦点，也不会出现无声暂停；
     * 代价只是切换瞬间要重新缓冲新音质的文件（通常几百毫秒）。
     */
    private fun switchAudioQualityWithoutRestart(
        musicId: Int,
        quality: AudioQuality,
        previousQuality: AudioQuality
    ) {
        cancelPlaybackRetry()
        val player = activePlayer
        val url = UrlConfig.getMusicFileUrl(musicId, quality.id)
        stemSeparation.onTrackChanged("music:$musicId:${quality.id}", musicId)
        val position = player.currentPosition.coerceAtLeast(0L)
        // 播放意图完全以 playWhenReady 为准：原地换源不会改动它，所以既不重新申请音频焦点，
        // 也不会出现"界面显示播放中但一声不响"（旧的双播放器接管方案正是在这里出的问题）。
        val intentPlaying = player.playWhenReady
        Log.d(
            "MusicPlayerManager",
            "音质切换（原地换源）: ${previousQuality.id} -> ${quality.id}, position=${position}ms, playWhenReady=$intentPlaying"
        )

        try {
            // resetPosition=false：位置由 installPlaybackSource 里的 seekTo 精确接管，避免回到 0
            installPlaybackSource(
                player,
                cachedPlaybackUrl(musicId, url, quality.id),
                resetPosition = false,
                startPositionMs = position,
            )
            player.prepare()
        } catch (e: Exception) {
            Log.w("MusicPlayerManager", "音质切换失败，继续使用当前音质: ${quality.id}", e)
            _audioQuality.value = previousQuality
            prefs.edit().putString(KEY_AUDIO_QUALITY, previousQuality.id).apply()
            return
        }

        _currentMusicUrl.value = url
        // 播放意图以切换前为准：本来在播就继续播，本来暂停就保持暂停（playWhenReady 未被改动，无需纠正）
        playIntent = intentPlaying
        if (intentPlaying) startPlaybackGuard() else stopPlaybackGuard()
        syncPlayingState()
    }

    fun setPlaybackSpeed(speed: Float) {
        if (isReleased) {
            Log.w("MusicPlayerManager", "ExoPlayer 已释放，忽略 setPlaybackSpeed 操作")
            return
        }
        _playbackSpeed.value = speed
        activePlayer.setPlaybackSpeed(speed)
        Log.d("MusicPlayerManager", "播放速度设置为: $speed")
    }

    /**
     * 更新音频属性，根据焦点锁定状态设置是否处理音频焦点
     * @param focusLockEnabled 是否启用焦点锁定
     */
    fun updateAudioAttributes(focusLockEnabled: Boolean) {
        if (isReleased) {
            Log.w("MusicPlayerManager", "ExoPlayer 已释放，忽略 updateAudioAttributes 操作")
            return
        }

        this.focusLockEnabled = focusLockEnabled
        if (_musicExclusiveEnabled.value && !applyUsbDacRoute()) {
            _musicExclusiveEnabled.value = false
            prefs.edit().putBoolean(AppConfig.PrefConfig.KEY_MUSIC_EXCLUSIVE, false).apply()
            clearUsbDacRoute()
        }
        applyAudioFocusPolicy()

        // 从「焦点锁定」切回「处理焦点」时，ExoPlayer 不会补申请焦点，要等下一次 play()/prepare() 才申请，
        // 而那时若申请未立即通过就会静默暂停。这里立刻补一次（play() 内部会重新 requestAudioFocus）。
        if (handleAudioFocusByPlayer && playIntent) {
            lastPlayRequestAt = android.os.SystemClock.elapsedRealtime()
            activePlayer.play()
        }
    }

    /**
     * 切换 USB DAC 独占。开启后把媒体输出固定到当前 USB DAC，并请求独占媒体音频焦点；
     * 关闭、暂停或拔出 DAC 时释放焦点并恢复默认音频输出。
     */
    fun setMusicExclusiveEnabled(enabled: Boolean) {
        if (isReleased) {
            Log.w("MusicPlayerManager", "ExoPlayer 已释放，忽略 USB DAC 独占设置")
            return
        }
        if (_musicExclusiveEnabled.value == enabled) return

        if (enabled && !applyUsbDacRoute()) {
            android.widget.Toast.makeText(
                appContext,
                appContext.getString(com.neko.music.R.string.player_exclusive_usb_required),
                android.widget.Toast.LENGTH_SHORT,
            ).show()
            return
        }

        _musicExclusiveEnabled.value = enabled
        prefs.edit().putBoolean(AppConfig.PrefConfig.KEY_MUSIC_EXCLUSIVE, enabled).apply()
        Log.d("MusicPlayerManager", "USB DAC 独占已${if (enabled) "开启" else "关闭"}")

        if (enabled) {
            applyAudioFocusPolicy()
            if (playIntent && _currentMusicId.value != null && !requestExclusiveAudioFocus()) {
                disableMusicExclusiveAfterFocusFailure()
            }
        } else {
            abandonExclusiveAudioFocus()
            clearUsbDacRoute()
            applyAudioFocusPolicy()
            if (handleAudioFocusByPlayer && playIntent) {
                lastPlayRequestAt = android.os.SystemClock.elapsedRealtime()
                activePlayer.play()
            }
        }
    }

    /** 停止前台播放服务时释放独占；下次起播会按用户设置重新申请。 */
    fun releaseMusicExclusiveFocus() {
        abandonExclusiveAudioFocus()
        clearUsbDacRoute()
    }

    /** 独占焦点与焦点锁定同时开启时，以独占请求为准，保证其他应用先让出媒体输出。 */
    private fun applyAudioFocusPolicy() {
        val handleAudioFocus = !focusLockEnabled && !_musicExclusiveEnabled.value
        handleAudioFocusByPlayer = handleAudioFocus
        Log.d(
            "MusicPlayerManager",
            "更新音频焦点策略: 焦点锁定=$focusLockEnabled, USB DAC 独占=${_musicExclusiveEnabled.value}, 处理音频焦点=$handleAudioFocus"
        )
        activePlayer.setAudioAttributes(buildAudioAttributes(), handleAudioFocus)
    }

    private fun currentUsbDacDevices(): List<AudioDeviceInfo> {
        val usbTypes = setOf(
            AudioDeviceInfo.TYPE_USB_DEVICE,
            AudioDeviceInfo.TYPE_USB_HEADSET,
            AudioDeviceInfo.TYPE_USB_ACCESSORY,
        )
        return try {
            audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
                .filter { it.type in usbTypes }
        } catch (e: Exception) {
            Log.w("MusicPlayerManager", "读取 USB 音频输出设备失败", e)
            emptyList()
        }
    }

    /** 选中当前 USB DAC 并把它设为 ExoPlayer 的首选输出设备。 */
    private fun applyUsbDacRoute(): Boolean {
        val current = currentUsbDacDevices()
        val device = current.firstOrNull { it.id == routedUsbDacId } ?: current.firstOrNull()
        if (device == null) {
            routedUsbDacId = null
            return false
        }
        return try {
            activePlayer.setPreferredAudioDevice(device)
            routedUsbDacId = device.id
            Log.d(
                "MusicPlayerManager",
                "USB DAC 输出已切换: ${device.productName} (id=${device.id}, type=${device.type})"
            )
            true
        } catch (e: Exception) {
            Log.w("MusicPlayerManager", "切换 USB DAC 输出失败", e)
            false
        }
    }

    private fun clearUsbDacRoute() {
        routedUsbDacId = null
        try {
            activePlayer.setPreferredAudioDevice(null)
        } catch (e: Exception) {
            Log.w("MusicPlayerManager", "恢复默认音频输出失败", e)
        }
    }

    private fun refreshUsbDacOutputs(initializing: Boolean = false) {
        val outputs = currentUsbDacDevices().map { device ->
            UsbDacOutput(
                id = device.id,
                name = device.productName?.toString()?.trim()?.takeIf { it.isNotEmpty() }
                    ?: appContext.getString(com.neko.music.R.string.player_exclusive_usb_dac),
            )
        }
        if (_usbDacOutputs.value == outputs) return

        _usbDacOutputs.value = outputs
        Log.d("MusicPlayerManager", "USB DAC 输出设备变化: ${outputs.map { it.name }}")

        if (outputs.isEmpty()) {
            if (_musicExclusiveEnabled.value) {
                if (initializing) {
                    _musicExclusiveEnabled.value = false
                    prefs.edit().putBoolean(AppConfig.PrefConfig.KEY_MUSIC_EXCLUSIVE, false).apply()
                } else {
                    handleUsbDacDisconnected()
                }
            }
        } else if (_musicExclusiveEnabled.value && !applyUsbDacRoute()) {
            Log.w("MusicPlayerManager", "USB DAC 已连接，但无法应用到播放器")
        }
    }

    /** USB DAC 被拔出时立即静音并暂停，避免声音突然从手机扬声器漏出。 */
    private fun handleUsbDacDisconnected() {
        if (!_musicExclusiveEnabled.value) return
        Log.w("MusicPlayerManager", "USB DAC 已断开，退出独占并暂停播放")

        fadeJob?.cancel()
        cancelPlaybackRetry()
        stopPlaybackGuard()
        stopPositionUpdate()
        activePlayer.volume = 0f
        playIntent = false
        activePlayer.pause()
        abandonExclusiveAudioFocus()
        clearUsbDacRoute()
        _musicExclusiveEnabled.value = false
        prefs.edit().putBoolean(AppConfig.PrefConfig.KEY_MUSIC_EXCLUSIVE, false).apply()
        applyAudioFocusPolicy()
        activePlayer.volume = 1f
        releaseWakeLock()
        syncPlayingState()
        android.widget.Toast.makeText(
            appContext,
            appContext.getString(com.neko.music.R.string.player_exclusive_usb_disconnected),
            android.widget.Toast.LENGTH_SHORT,
        ).show()
    }

    private fun buildPlatformAudioAttributes(): android.media.AudioAttributes =
        android.media.AudioAttributes.Builder()
            .setUsage(android.media.AudioAttributes.USAGE_MEDIA)
            .setContentType(android.media.AudioAttributes.CONTENT_TYPE_MUSIC)
            .build()

    private fun requestExclusiveAudioFocus(): Boolean {
        if (!_musicExclusiveEnabled.value || routedUsbDacId == null) return false
        if (exclusiveAudioFocusHeld) return true

        val result = try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val request = exclusiveAudioFocusRequest as? AudioFocusRequest ?: AudioFocusRequest.Builder(
                    AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_EXCLUSIVE
                )
                    .setAudioAttributes(buildPlatformAudioAttributes())
                    .setWillPauseWhenDucked(true)
                    .setOnAudioFocusChangeListener(exclusiveAudioFocusListener, mainHandler)
                    .build()
                    .also { exclusiveAudioFocusRequest = it }
                audioManager.requestAudioFocus(request)
            } else {
                @Suppress("DEPRECATION")
                audioManager.requestAudioFocus(
                    exclusiveAudioFocusListener,
                    AudioManager.STREAM_MUSIC,
                    AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_EXCLUSIVE,
                )
            }
        } catch (e: Exception) {
            Log.e("MusicPlayerManager", "请求 USB DAC 独占音频焦点失败", e)
            AudioManager.AUDIOFOCUS_REQUEST_FAILED
        }

        exclusiveAudioFocusHeld = result == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        Log.d(
            "MusicPlayerManager",
            "请求 USB DAC 独占音频焦点: ${if (exclusiveAudioFocusHeld) "已获得" else "未获得"} (result=$result)"
        )
        return exclusiveAudioFocusHeld
    }

    private fun abandonExclusiveAudioFocus() {
        if (exclusiveAudioFocusRequest == null && !exclusiveAudioFocusHeld) return
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                (exclusiveAudioFocusRequest as? AudioFocusRequest)?.let(audioManager::abandonAudioFocusRequest)
            } else {
                @Suppress("DEPRECATION")
                audioManager.abandonAudioFocus(exclusiveAudioFocusListener)
            }
        } catch (e: Exception) {
            Log.w("MusicPlayerManager", "释放 USB DAC 独占音频焦点失败", e)
        } finally {
            exclusiveAudioFocusHeld = false
        }
    }

    private fun handleExclusiveAudioFocusChange(focusChange: Int) {
        if (!_musicExclusiveEnabled.value) return
        when (focusChange) {
            AudioManager.AUDIOFOCUS_GAIN -> {
                exclusiveAudioFocusHeld = true
                Log.d("MusicPlayerManager", "USB DAC 独占音频焦点已恢复")
                if (playIntent && !activePlayer.playWhenReady) {
                    activePlayer.play()
                    syncPlayingState()
                }
            }
            AudioManager.AUDIOFOCUS_LOSS,
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT,
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> {
                exclusiveAudioFocusHeld = false
                Log.w("MusicPlayerManager", "USB DAC 独占音频焦点被系统或其他应用收回: $focusChange")
                if (playIntent && activePlayer.playWhenReady) {
                    activePlayer.pause()
                    syncPlayingState()
                }
            }
        }
    }

    private fun disableMusicExclusiveAfterFocusFailure() {
        fadeJob?.cancel()
        cancelPlaybackRetry()
        stopPlaybackGuard()
        stopPositionUpdate()
        activePlayer.volume = 0f
        playIntent = false
        activePlayer.pause()
        _musicExclusiveEnabled.value = false
        prefs.edit().putBoolean(AppConfig.PrefConfig.KEY_MUSIC_EXCLUSIVE, false).apply()
        abandonExclusiveAudioFocus()
        clearUsbDacRoute()
        applyAudioFocusPolicy()
        activePlayer.volume = 1f
        releaseWakeLock()
        syncPlayingState()
        android.widget.Toast.makeText(
            appContext,
            appContext.getString(com.neko.music.R.string.player_exclusive_focus_failed),
            android.widget.Toast.LENGTH_SHORT,
        ).show()
    }

    private var sleepTimerJob: kotlinx.coroutines.Job? = null
    private var sleepTimerEndTime: Long = 0
    /** 定时器已到期，但要等当前曲目自然播放完再停止。 */
    private var sleepTimerWaitingForTrackEnd = false

    private val _sleepTimerMinutes = MutableStateFlow(0)
    val sleepTimerMinutes: StateFlow<Int> = _sleepTimerMinutes.asStateFlow()

    private val _sleepTimerRemainingSeconds = MutableStateFlow(0)
    val sleepTimerRemainingSeconds: StateFlow<Int> = _sleepTimerRemainingSeconds.asStateFlow()

    fun setSleepTimer(minutes: Int) {
        sleepTimerJob?.cancel()
        sleepTimerWaitingForTrackEnd = false
        _sleepTimerMinutes.value = minutes

        if (minutes > 0) {
            sleepTimerEndTime = System.currentTimeMillis() + minutes * 60 * 1000L

            sleepTimerJob = scope.launch {
                while (true) {
                    val remaining = sleepTimerEndTime - System.currentTimeMillis()
                    if (remaining <= 0) {
                        sleepTimerWaitingForTrackEnd = activePlayer.isPlaying
                        if (!sleepTimerWaitingForTrackEnd) {
                            // 当前没有正在播放的曲目，不需要等待结束回调。
                            pause()
                        }
                        _sleepTimerMinutes.value = 0
                        _sleepTimerRemainingSeconds.value = 0
                        sleepTimerEndTime = 0
                        Log.d(
                            "MusicPlayerManager",
                            if (sleepTimerWaitingForTrackEnd) {
                                "定时关闭已触发，等待当前曲目播放完成"
                            } else {
                                "定时关闭已触发"
                            }
                        )
                        break
                    }
                    _sleepTimerRemainingSeconds.value = (remaining / 1000).toInt()
                    delay(1000)
                }
            }
            Log.d("MusicPlayerManager", "定时关闭设置为: $minutes 分钟")
        } else {
            sleepTimerEndTime = 0
            _sleepTimerRemainingSeconds.value = 0
            Log.d("MusicPlayerManager", "定时关闭已取消")
        }
    }

    fun toggleFavorite() {
        if (!::tokenManager.isInitialized) return
        val musicId = currentMusicId.value ?: return

        scope.launch {
            try {
                val currentFavorite = _isFavorite.value
                val token = tokenManager.getToken()
                if (token == null) {
                    Log.e("MusicPlayerManager", "Token 为空，无法切换收藏状态")
                    return@launch
                }

                val success = if (currentFavorite) {
                    // 取消收藏
                    favoriteApi.removeFavorite(token, musicId)
                } else {
                    // 添加收藏
                    favoriteApi.addFavorite(token, musicId)
                }
                _isFavorite.value = !_isFavorite.value
            } catch (e: Exception) {
                Log.e("MusicPlayerManager", "切换收藏状态失败", e)
            }
        }
    }

    /**
     * 检查当前音乐是否已收藏
     */
    fun checkFavoriteStatus() {
        if (!::tokenManager.isInitialized) {
            _isFavorite.value = false
            return
        }
        val token = tokenManager.getToken()
        val musicId = currentMusicId.value

        if (token == null || musicId == null) {
            // 未登录或没有音乐，设置为未收藏
            _isFavorite.value = false
            return
        }

        // 调用后端 API 获取收藏列表，检查当前音乐是否在列表中
        scope.launch {
            try {
                val response = favoriteApi.getFavorites(token)
                if (response.success) {
                    val isFav = response.favorites.any { it.id == musicId }
                    _isFavorite.value = isFav
                } else {
                    _isFavorite.value = false
                }
            } catch (e: Exception) {
                Log.e("MusicPlayerManager", "检查收藏状态失败", e)
                _isFavorite.value = false
            }
        }
    }
    
    fun setFavorite(isFavorite: Boolean) {
        _isFavorite.value = isFavorite
        updatePlaybackState()
    }
    
    fun togglePlayMode() {
        activeRoomDelegate()?.let {
            it.togglePlayMode()
            return
        }
        _playMode.value = when (_playMode.value) {
            PlayMode.LIST_LOOP -> PlayMode.SINGLE_LOOP
            PlayMode.SINGLE_LOOP -> PlayMode.SHUFFLE
            PlayMode.SHUFFLE -> PlayMode.LIST_LOOP
        }
        // 保存播放模式到 SharedPreferences
        prefs.edit().putString(KEY_PLAY_MODE, _playMode.value.name).apply()
        _playModeChanged.value++
        if (_playMode.value == PlayMode.SHUFFLE) registerShuffleStart()
    }
    
    fun setPlayMode(mode: PlayMode) {
        _playMode.value = mode
        // 保存播放模式到 SharedPreferences
        prefs.edit().putString(KEY_PLAY_MODE, _playMode.value.name).apply()
        if (mode == PlayMode.SHUFFLE) registerShuffleStart()
    }
    
    // 下一曲
    fun next() {
        activeRoomDelegate()?.let {
            it.next()
            return
        }
        // 「下一首播放」优先：插播队列非空时忽略播放模式，直接播用户指定的那一首
        if (playForcedNext()) return

        val currentId = _currentMusicId.value ?: return
        Log.d("MusicPlayerManager", "next() called, currentId: $currentId, playMode: ${_playMode.value}")

        // 随机播放：由洗牌袋顺序决定，一轮内不重复
        if (_playMode.value == PlayMode.SHUFFLE) {
            nextInShuffle()
            return
        }

        // 检查是否有预加载的下一首音乐
        if (preloadedNextMusic != null && preloadedNextMusicUrl != null && preloadedNextMusicFullCoverUrl != null) {
            Log.d("MusicPlayerManager", "使用预加载的下一首音乐: ${preloadedNextMusic!!.title}")
            playMusic(
                preloadedNextMusicUrl!!,
                preloadedNextMusic!!.id,
                preloadedNextMusic!!.title,
                preloadedNextMusic!!.artist,
                preloadedNextMusic!!.coverFilePath ?: "",
                preloadedNextMusicFullCoverUrl!!,
            )
            // 清空预加载缓存
            preloadedNextMusic = null
            preloadedNextMusicUrl = null
            preloadedNextMusicFullCoverUrl = null
            return
        }

        // 没有预加载，按正常流程获取下一首
        kotlinx.coroutines.runBlocking {
            when (_playMode.value) {
                PlayMode.LIST_LOOP -> {
                    // 列表循环：播放下一首，如果没有下一首则回到第一首
                    Log.d("MusicPlayerManager", "LIST_LOOP mode, getting next music")
                    val nextMusic = playlistManager.getNextMusic(currentId)
                    Log.d("MusicPlayerManager", "nextMusic: $nextMusic")
                    if (nextMusic != null) {
                                                    val fullCoverUrl = buildPlayableCoverUrl(nextMusic)
                                                    Log.d("MusicPlayerManager", "最终封面URL: $fullCoverUrl")
                                                    // 使用 MusicApi 获取正确的播放 URL（包括缓存逻辑）
                                                    val musicApi = com.neko.music.data.api.MusicApi(appContext)
                                                    val musicUrl = musicApi.getMusicFileUrl(nextMusic)
                                                    playMusic(musicUrl, nextMusic.id, nextMusic.title, nextMusic.artist, nextMusic.coverFilePath ?: "", fullCoverUrl)
                    } else {
                        // 没有下一首，回到第一首
                        Log.d("MusicPlayerManager", "No next music found, getting first music")
                        val firstMusic = playlistManager.getFirstMusic()
                        Log.d("MusicPlayerManager", "firstMusic: $firstMusic")
                        if (firstMusic != null) {
                            val fullCoverUrl = buildPlayableCoverUrl(firstMusic)
                            // 使用 MusicApi 获取正确的播放 URL（包括缓存逻辑）
                            val musicApi = com.neko.music.data.api.MusicApi(appContext)
                            val musicUrl = musicApi.getMusicFileUrl(firstMusic)
                            playMusic(musicUrl, firstMusic.id, firstMusic.title, firstMusic.artist, firstMusic.coverFilePath ?: "", fullCoverUrl)
                        }
                    }
                }
                PlayMode.SINGLE_LOOP -> {
                    // 单曲循环：用户手动点击下一首时，可以切换到下一首歌曲
                    // 只有在播放结束时才自动循环当前歌曲
                    Log.d("MusicPlayerManager", "SINGLE_LOOP mode, getting next music")
                    val nextMusic = playlistManager.getNextMusic(currentId)
                    Log.d("MusicPlayerManager", "nextMusic: $nextMusic")
                    if (nextMusic != null) {
                        val fullCoverUrl = buildPlayableCoverUrl(nextMusic)
                        Log.d("MusicPlayerManager", "最终封面URL: $fullCoverUrl")
                        // 使用 MusicApi 获取正确的播放 URL（包括缓存逻辑）
                        val musicApi = com.neko.music.data.api.MusicApi(appContext)
                        val musicUrl = musicApi.getMusicFileUrl(nextMusic)
                        playMusic(musicUrl, nextMusic.id, nextMusic.title, nextMusic.artist, nextMusic.coverFilePath ?: "", fullCoverUrl)
                    } else {
                        // 没有下一首，回到第一首
                        Log.d("MusicPlayerManager", "No next music found, getting first music")
                        val firstMusic = playlistManager.getFirstMusic()
                        Log.d("MusicPlayerManager", "firstMusic: $firstMusic")
                        if (firstMusic != null) {
                            val fullCoverUrl = buildPlayableCoverUrl(firstMusic)
                            // 使用 MusicApi 获取正确的播放 URL（包括缓存逻辑）
                            val musicApi = com.neko.music.data.api.MusicApi(appContext)
                            val musicUrl = musicApi.getMusicFileUrl(firstMusic)
                            playMusic(musicUrl, firstMusic.id, firstMusic.title, firstMusic.artist, firstMusic.coverFilePath ?: "", fullCoverUrl)
                        }
                    }
                }
                PlayMode.SHUFFLE -> {
                    // 随机播放：兜底路径（正常已在 next() 开头由 nextInShuffle 处理）
                    Log.d("MusicPlayerManager", "SHUFFLE mode, nextInShuffle")
                    nextInShuffle()
                }
            }
        }
    }
    
    // 上一曲
    fun previous() {
        activeRoomDelegate()?.let {
            it.previous()
            return
        }
        val currentId = _currentMusicId.value ?: return
        Log.d("MusicPlayerManager", "previous() called, currentId: $currentId, playHistory size: ${playHistory.size}")

        // 随机播放：沿洗牌袋历史回退，"上一首"后再按"下一首"可回到原曲
        if (_playMode.value == PlayMode.SHUFFLE) {
            previousInShuffle()
            return
        }

        // 使用 runBlocking 同步执行 suspend 函数
        kotlinx.coroutines.runBlocking {
            // 从历史记录中获取上一首
            if (playHistory.size > 1) {
                // 移除当前歌曲
                playHistory.removeAt(playHistory.size - 1)
                // 获取上一首
                val previousId = playHistory.lastOrNull()
                Log.d("MusicPlayerManager", "previousId: $previousId")
                if (previousId != null) {
                    // 从数据库中获取上一首歌曲信息
                    val previousMusic = playlistManager.getPlaylistMusicById(previousId)
                    Log.d("MusicPlayerManager", "previousMusic: $previousMusic")
                    if (previousMusic != null) {
                        val fullCoverUrl = buildPlayableCoverUrl(previousMusic)
                        // 使用 MusicApi 获取正确的播放 URL（包括缓存逻辑）
                        val musicApi = com.neko.music.data.api.MusicApi(appContext)
                        val musicUrl = musicApi.getMusicFileUrl(previousMusic)
                        playMusic(musicUrl, previousMusic.id, previousMusic.title, previousMusic.artist, previousMusic.coverFilePath ?: "", fullCoverUrl)
                        return@runBlocking
                    }
                }
            }

            // 历史记录中没有更多歌曲，按照列表顺序向上播放
            Log.d("MusicPlayerManager", "No more history, getting previous music by list order")
            val previousMusic = playlistManager.getPreviousMusic(currentId)
            Log.d("MusicPlayerManager", "previousMusic by list: $previousMusic")

            if (previousMusic != null) {
                val fullCoverUrl = buildPlayableCoverUrl(previousMusic)
                // 使用 MusicApi 获取正确的播放 URL（包括缓存逻辑）
                val musicApi = com.neko.music.data.api.MusicApi(appContext)
                val musicUrl = musicApi.getMusicFileUrl(previousMusic)
                playMusic(musicUrl, previousMusic.id, previousMusic.title, previousMusic.artist, previousMusic.coverFilePath ?: "", fullCoverUrl)
            } else {
                // 列表上面没有了，循环到最后一首
                Log.d("MusicPlayerManager", "No previous music in list, getting last music")
                val lastMusic = playlistManager.getLastMusic()
                Log.d("MusicPlayerManager", "lastMusic: $lastMusic")
                if (lastMusic != null) {
                    val fullCoverUrl = buildPlayableCoverUrl(lastMusic)
                    // 使用 MusicApi 获取正确的播放 URL（包括缓存逻辑）
                    val musicApi = com.neko.music.data.api.MusicApi(appContext)
                    val musicUrl = musicApi.getMusicFileUrl(lastMusic)
                    playMusic(musicUrl, lastMusic.id, lastMusic.title, lastMusic.artist, lastMusic.coverFilePath ?: "", fullCoverUrl)
                }
            }
        }
    }
    
    /**
     * 「下一首播放」：把 [music] 加入播放列表（歌单），并强制排在当前歌曲之后。
     *
     * 无论当前是随机播放、单曲循环还是列表循环，下一首都会先播这一首；
     * 若当前没有正在播放的歌曲，则直接开始播放。
     */
    fun playNext(music: Music) {
        activeRoomDelegate()?.let { delegate ->
            if (music.id > 0) delegate.playNext(music.id)
            return
        }
        if (_currentMusicId.value == null) {
            // 队列里还没有正在播放的歌曲，"下一首"就是现在这一首
            scope.launch {
                playlistManager.addToPlaylist(music)
                try {
                    val musicApi = com.neko.music.data.api.MusicApi(appContext)
                    val url = musicApi.getMusicFileUrl(music)
                    withContext(Dispatchers.Main.immediate) {
                        playMusic(url, music.id, music.title, music.artist, music.coverFilePath ?: "", buildPlayableCoverUrl(music))
                    }
                } catch (e: Exception) {
                    Log.e("MusicPlayerManager", "下一首播放失败: ${e.message}", e)
                }
            }
            return
        }

        // 先入队（同步），保证紧接着的切歌（通知栏/自动切歌）就能拿到这一首
        forcedNextQueue.add(music)
        // 旧的预加载是"按播放模式算出来的下一首"，作废，改预加载插播曲目
        clearPreloadedNextCache()

        scope.launch {
            try {
                // 直接写进播放列表，并排到当前歌曲之后，列表里看到的就是下一首要播的
                val currentId = _currentMusicId.value
                val queuedNext = currentId != null && playlistManager.addNextAfter(music, currentId)
                if (!queuedNext) playlistManager.addToPlaylist(music)
                Log.d("MusicPlayerManager", "下一首播放入队: ${music.title}(id=${music.id})，待插播=${forcedNextQueue.size}")
                preloadNextMusic()
            } catch (e: Exception) {
                Log.e("MusicPlayerManager", "下一首播放加入播放列表失败: ${e.message}", e)
            }
        }
    }

    /** 取消某首歌的插播标记（例如该曲目被移出播放列表时）。 */
    fun cancelForcedNext(musicId: Int) {
        forcedNextQueue.removeAll { it.id == musicId }
    }

    /** 清空插播队列（例如清空播放列表时）。 */
    fun clearForcedNextQueue() {
        forcedNextQueue.clear()
    }

    /**
     * 消费「下一首播放」队列：有插播曲目时立即切过去并返回 true。
     *
     * 命中预加载时直接复用，避免重复解析播放地址。
     */
    private fun playForcedNext(): Boolean {
        val forced = forcedNextQueue.poll() ?: return false

        val preloaded = preloadedNextMusic
        val preloadedUrl = preloadedNextMusicUrl
        val preloadedCoverUrl = preloadedNextMusicFullCoverUrl
        if (preloaded != null && preloadedUrl != null && preloadedCoverUrl != null && preloaded.id == forced.id) {
            Log.d("MusicPlayerManager", "下一首播放（复用预加载）: ${forced.title}")
            playMusic(
                preloadedUrl,
                preloaded.id,
                preloaded.title,
                preloaded.artist,
                preloaded.coverFilePath ?: "",
                preloadedCoverUrl,
            )
            return true
        }

        // playMusic 与 getMusicFileUrl 都是同步语义（与 next()/previous() 一致），这里统一在 runBlocking 内完成
        kotlinx.coroutines.runBlocking {
            try {
                val musicApi = com.neko.music.data.api.MusicApi(appContext)
                val musicUrl = musicApi.getMusicFileUrl(forced)
                Log.d("MusicPlayerManager", "下一首播放: ${forced.title}(id=${forced.id})")
                playMusic(
                    musicUrl,
                    forced.id,
                    forced.title,
                    forced.artist,
                    forced.coverFilePath ?: "",
                    buildPlayableCoverUrl(forced),
                )
            } catch (e: Exception) {
                Log.e("MusicPlayerManager", "下一首播放失败: ${e.message}", e)
            }
        }
        return true
    }

    private var updateJob: Job? = null
    private var fadeJob: Job? = null
    /** 为 MediaSession 拉取封面；勿在每次 updatePlaybackState 时无条件 cancel，否则系统媒体永远等不到位图 */
    private var albumArtLoadJob: Job? = null
    private var albumArtLoadTargetUrl: String? = null
    private var coverBitmap: Bitmap? = null
    /** 与 [coverBitmap] 对应的封面 URL，用于判断缓存位图是否仍适用于当前歌曲 */
    private var coverBitmapSourceUrl: String? = null
    private var mediaArtworkChangedListener: (() -> Unit)? = null
    private val playerListener: Player.Listener

    init {
        audioManager.registerAudioDeviceCallback(usbDacCallback, mainHandler)
        refreshUsbDacOutputs(initializing = true)

        // 设置 MediaSession 回调（如果 MediaSession 已初始化）
        setupMediaSessionCallback()

        playerListener = object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                Log.d("MusicPlayerManager", "onIsPlayingChanged: isPlaying = $isPlaying")
                if (isPlaying) {
                    // 真的出声了，音频焦点问题解决，重试计数清零
                    focusRetryCount = 0
                }
                if (!isReleased) {
                    syncPlayingState()
                }
            }

            override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                // 系统收回音频焦点时 ExoPlayer 会把 playWhenReady 静默置回 false（不抛 onPlayerError），
                // 这是"播放中被自动暂停"的典型形态。
                if (!playWhenReady && reason == Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_FOCUS_LOSS) {
                    handlePlayWhenReadyLostByFocus()
                }
                if (!isReleased) {
                    syncPlayingState()
                }
            }

            override fun onPlayerError(error: com.google.android.exoplayer2.PlaybackException) {
                Log.e("MusicPlayerManager", "播放错误: code = ${error.errorCode}, message = ${error.message}, 重试次数: $retryCount", error)
                val blockedId = _currentMusicId.value
                if (blockedId != null && blockedId > 0 && isForbiddenPlaybackError(error)) {
                    Log.w("MusicPlayerManager", "服务端返回 403，曲目禁播，自动切换下一首: id=$blockedId")
                    handleBlockedCurrentTrack(blockedId)
                    return
                }
                // 增加重试计数器
                retryCount++

                // 尝试重新播放当前歌曲
                val currentUrl = _currentMusicUrl.value
                val currentId = _currentMusicId.value
                val currentTitle = _currentMusicTitle.value
                val resumePosition = maxOf(activePlayer.currentPosition, _currentPosition.value).coerceAtLeast(0)
                val request = playbackRequest
                val intendedPlaying = playIntent
                val failedLocalFile = UrlConfig.isLocalUri(
                    activePlayer.currentMediaItem?.localConfiguration?.uri?.toString())
                pendingRetry?.let(mainHandler::removeCallbacks)

                if (currentUrl != null && retryCount < MAX_RETRY_COUNT) {
                    Log.d("MusicPlayerManager", "尝试重新播放: $currentTitle (第 $retryCount 次重试)")
                    // 延迟 500ms 后重试
                    val retry = Runnable {
                        if (request != playbackRequest || currentId != _currentMusicId.value ||
                            currentUrl != _currentMusicUrl.value) return@Runnable
                        try {
                            // 损坏的本地缓存回退网络，同一文件不能无限重试。
                            val retryUrl = if (failedLocalFile && !UrlConfig.isLocalUri(currentUrl)) {
                                currentUrl
                            } else cachedPlaybackUrl(currentId, currentUrl)
                            // 重试同样不能用 stop()：那会释放音频焦点，重试时焦点请求失败又会被静默暂停
                            installPlaybackSource(
                                activePlayer,
                                retryUrl,
                                resetPosition = true,
                                startPositionMs = resumePosition,
                            )
                            retryPosition = resumePosition
                            activePlayer.prepare()
                            if (intendedPlaying && playIntent) {
                                lastPlayRequestAt = android.os.SystemClock.elapsedRealtime()
                                activePlayer.play()
                            }
                        } catch (e: Exception) {
                            Log.e("MusicPlayerManager", "重试播放失败: ${e.message}", e)
                        }
                    }
                    pendingRetry = retry
                    mainHandler.postDelayed(retry, 500)
                } else {
                    // 网络/解码错误不等于曲目播放完成，保留当前曲目和进度供用户重试。
                    Log.w("MusicPlayerManager", "播放重试已达上限，保留当前曲目")
                    _isBuffering.value = false
                    cancelPlaybackRetry()
                    playIntent = false
                    activePlayer.pause()
                    abandonExclusiveAudioFocus()
                    syncPlayingState()
                }
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                if (isReleased) return
                Log.d("MusicPlayerManager", "onPlaybackStateChanged: state = $playbackState (IDLE = 1, BUFFERING = 2, READY = 3, ENDED = 4)")

                // 状态先同步一次：UI / 通知栏 / 媒体会话都从这里推导，避免出现"看起来在播其实没播"
                syncPlayingState()

                when (playbackState) {
                    Player.STATE_IDLE -> {
                        _isBuffering.value = false
                    }
                    Player.STATE_BUFFERING -> {
                        Log.d("MusicPlayerManager", "ExoPlayer 正在缓冲数据...")
                        _isBuffering.value = true
                    }
                    Player.STATE_READY -> {
                        Log.d("MusicPlayerManager", "ExoPlayer 准备就绪，开始播放。总时长: ${activePlayer.duration} ms")
                        // READY 只表示缓冲就绪；稳定播放后再清重试次数，避免坏源反复 READY/ERROR 无限重试。
                        if (!isReleased) {
                            _isBuffering.value = false
                            _duration.value = activePlayer.duration
                            if (pendingFmp4SeekMs == null) {
                                _currentPosition.value = activePlayer.currentPosition.coerceAtLeast(0L)
                            }
                            if (activePlayer.playWhenReady) startPositionUpdate()
                            // 音乐加载完成，预加载下一首
                            preloadNextMusic()
                        }
                    }

                    Player.STATE_ENDED -> {
                        if (isReleased) return

                        _isBuffering.value = false
                        if (activeRoomDelegate() != null) {
                            // 房间切歌由服务端统一推进，避免每个客户端都触发 next 造成连跳。
                            updatePlaybackState()
                            return
                        }
                        if (activePlayer.duration <= 0 || activePlayer.currentPosition <= 0 ||
                            activePlayer.currentPosition + 1_500L < activePlayer.duration) {
                            Log.w("MusicPlayerManager", "忽略未到曲尾的结束状态，保留当前曲目")
                            pause()
                            return
                        }
                        activePlayer.seekTo(0)
                        updatePlaybackState()

                        if (sleepTimerWaitingForTrackEnd) {
                            sleepTimerWaitingForTrackEnd = false
                            Log.d("MusicPlayerManager", "当前曲目播放完成，执行定时关闭")
                            pause()
                            return
                        }

                        // 根据播放模式自动切歌（直接调用 next() 方法）
                        when (_playMode.value) {
                            PlayMode.SINGLE_LOOP -> {
                                // 单曲循环：重新播放当前歌曲（有「下一首播放」插播时仍要先播插播曲目）
                                if (forcedNextQueue.isNotEmpty()) {
                                    Log.d("MusicPlayerManager", "单曲循环下检测到插播曲目，优先播放「下一首播放」")
                                    next()
                                } else {
                                    val currentUrl = _currentMusicUrl.value
                                    if (currentUrl != null) {
                                        activePlayer.seekTo(0)
                                        activePlayer.play()
                                    }
                                }
                            }

                            else -> {
                                // 列表循环和随机播放都调用 next()
                                next()
                            }
                        }
                    }
                }
            }
        }
        activePlayer.addListener(playerListener)

        updatePlaybackState()
    }

    private fun setupMediaSessionCallback() {
        // 延迟设置回调，等待 MediaSession 初始化
        scope.launch {
            // 等待 MediaSession 初始化
            while (mediaSession == null) {
                delay(100)
            }

            mediaSession?.setCallback(object : MediaSessionCompat.Callback() {
                override fun onPlay() {
                    if (!_isPlaying.value) togglePlayPause()
                }

                override fun onPause() {
                    // 系统 / 蓝牙 / 车机回控暂停：正常走淡出，并记一条日志便于排查"莫名暂停"
                    Log.d("MusicPlayerManager", "MediaSession.onPause（系统/蓝牙/车机回控）")
                    if (_isPlaying.value) togglePlayPause()
                }

                override fun onSeekTo(pos: Long) {
                    seekTo(pos)
                }

                override fun onSkipToNext() {
                    next()
                }

                override fun onSkipToPrevious() {
                    previous()
                }

                override fun onCustomAction(action: String, extras: android.os.Bundle?) {
                    when (action) {
                        "ACTION_TOGGLE_FAVORITE" -> {
                            toggleFavorite()
                        }
                        "ACTION_TOGGLE_LYRIC" -> {
                            // 切换桌面歌词状态
                            val context = appContext
                            if (context != null) {
                                val lyricPrefs = context.getSharedPreferences("desktop_lyric", Context.MODE_PRIVATE)
                                val newState = !isDesktopLyricEnabled

                                // 如果要开启但没有悬浮窗权限，先请求权限
                                if (newState && !android.provider.Settings.canDrawOverlays(context)) {
                                    Log.d("MusicPlayerManager", "桌面歌词需要悬浮窗权限")
                                    return
                                }

                                // 切换状态
                                lyricPrefs.edit().putBoolean("desktop_lyric_enabled", newState).apply()
                                isDesktopLyricEnabled = newState

                                // 控制桌面歌词服务
                                val lyricServiceIntent = Intent(context, com.neko.music.desktoplyric.DesktopLyricService::class.java)
                                if (newState) {
                                    lyricServiceIntent.action = com.neko.music.desktoplyric.DesktopLyricService.ACTION_SHOW
                                    context.startService(lyricServiceIntent)
                                } else {
                                    lyricServiceIntent.action = com.neko.music.desktoplyric.DesktopLyricService.ACTION_HIDE
                                    context.startService(lyricServiceIntent)
                                }

                                Log.d("MusicPlayerManager", "桌面歌词已${if (newState) "开启" else "关闭"}")
                            }
                        }
                    }
                }
            })

            // 设置完成后立即更新一次播放状态
            updatePlaybackState()
            Log.d("MusicPlayerManager", "MediaSession 回调设置完成")
        }
    }

    /**
     * 为 MediaSession 加载封面位图：优先 [MusicCacheManager.getExistingCoverCacheFile]（与设置里缓存封面相同路径），
     * 否则走网络 URL（需已注册 [KtorNetworkFetcherFactory]）。
     */
    private suspend fun loadCoverBitmap(coverUrl: String?, musicId: Int?): Bitmap? {
        val cacheManager = MusicCacheManager.getInstance(appContext)
        val cachedFile = musicId?.let { id ->
            if (isLocalMusicId(id)) null else cacheManager.getExistingCoverCacheFile(id)
        }
        val data: Any = when {
            cachedFile != null -> cachedFile
            !coverUrl.isNullOrEmpty() -> coverUrl
            else -> return null
        }
        return try {
            val request = ImageRequest.Builder(appContext)
                .data(data)
                // 锁屏/通知栏尺寸较小，缩小采样以加快下载与解码，缩短「无封面」空窗
                .size(480, 480)
                .build()
            val result = imageLoader.execute(request)
            if (result is SuccessResult) {
                val bitmap = result.image.asDrawable(appContext.resources).toBitmap()
                // Keep MediaSession artwork small enough for the Binder transaction used
                // by lock-screen providers. Notifications can handle a larger icon, but
                // HyperOS may drop MediaMetadataCompat artwork when this bitmap is large.
                val maxSide = maxOf(bitmap.width, bitmap.height)
                if (maxSide > 256) {
                    val scale = 256f / maxSide
                    Bitmap.createScaledBitmap(
                        bitmap,
                        (bitmap.width * scale).toInt().coerceAtLeast(1),
                        (bitmap.height * scale).toInt().coerceAtLeast(1),
                        true
                    )
                } else {
                    bitmap
                }
            } else {
                null
            }
        } catch (e: Exception) {
            Log.w("MusicPlayerManager", "封面加载失败: $data", e)
            null
        }
    }

    private fun buildSessionMetadataCompat(
        title: String,
        artist: String,
        cover: String?,
        durationMs: Long,
        bitmap: Bitmap?,
    ): android.support.v4.media.MediaMetadataCompat {
        val b = android.support.v4.media.MediaMetadataCompat.Builder()
            .putString(android.support.v4.media.MediaMetadataCompat.METADATA_KEY_TITLE, title)
            .putString(MediaMetadataCompat.METADATA_KEY_DISPLAY_TITLE, title)
            .putString(MediaMetadataCompat.METADATA_KEY_ARTIST, artist)
            .putString(MediaMetadataCompat.METADATA_KEY_DISPLAY_SUBTITLE, artist)
            .putString(MediaMetadataCompat.METADATA_KEY_ALBUM, title)
            .putLong(android.support.v4.media.MediaMetadataCompat.METADATA_KEY_DURATION, durationMs)
        if (!cover.isNullOrEmpty()) {
            // ART/ART_URI are the legacy lock-screen background keys. Some HyperOS
            // builds ignore ALBUM_ART and DISPLAY_ICON for the lock screen, while the
            // same keys are still used by notification rendering.
            b.putString(MediaMetadataCompat.METADATA_KEY_ALBUM_ART_URI, cover)
            b.putString(MediaMetadataCompat.METADATA_KEY_ART_URI, cover)
        }
        if (bitmap != null) {
            b.putBitmap(MediaMetadataCompat.METADATA_KEY_ALBUM_ART, bitmap)
            b.putBitmap(MediaMetadataCompat.METADATA_KEY_ART, bitmap)
            b.putBitmap(MediaMetadataCompat.METADATA_KEY_DISPLAY_ICON, bitmap)
        }
        return b.build()
    }

    /**
     * 异步拉取当前曲封面并写回 MediaSession。可在 [playMusic] 里尽早调用以与 ExoPlayer prepare 并行。
     * 若 [coverBitmapSourceUrl] 已与当前封面 URL 一致且有位图，则不再重复请求。
     */
    private fun scheduleAlbumSessionArtLoad() {
        if (mediaSession == null) return
        val coverUrl = _currentMusicCover.value?.takeIf { it.isNotEmpty() } ?: run {
            albumArtLoadJob?.cancel()
            albumArtLoadTargetUrl = null
            return
        }
        if (coverBitmapSourceUrl == coverUrl && coverBitmap != null) return
        val alreadyLoadingSame =
            albumArtLoadJob?.isActive == true && albumArtLoadTargetUrl == coverUrl
        if (alreadyLoadingSame) return
        albumArtLoadJob?.cancel()
        albumArtLoadTargetUrl = coverUrl
        albumArtLoadJob = scope.launch {
            val target = coverUrl
            val musicIdForArt = _currentMusicId.value
            val bitmap = withContext(Dispatchers.IO) {
                loadCoverBitmap(target, musicIdForArt)
            }
            if (!isActive) return@launch
            if (_currentMusicCover.value != target) return@launch
            coverBitmap = bitmap
            coverBitmapSourceUrl = target
            val t2 = _currentMusicTitle.value ?: ""
            val a2 = _currentMusicArtist.value ?: ""
            val d2 = activePlayer.duration.takeIf { it > 0 } ?: 0L
            mediaSession?.setMetadata(
                buildSessionMetadataCompat(t2, a2, target, d2, bitmap)
            )
            // Re-assert the active session after metadata changes. HyperOS can keep a
            // stale snapshot of an inactive compat session on the lock screen.
            mediaSession?.isActive = true
            // The foreground notification is what HyperOS often renders on the lock
            // screen. Refresh it after decoding so its largeIcon is available too.
            mediaArtworkChangedListener?.invoke()
        }
    }

    /**
     * 「用户是否希望处于播放中」——由 ExoPlayer 真实的 playWhenReady + playbackState 推导。
     *
     * 刻意不用 [ExoPlayer.isPlaying]：切歌后的缓冲期 isPlaying 仍为 false，会被误判成暂停；
     * 也不能用自己手写的标志位，那正是"界面显示播放中、实际没出声"的来源。
     */
    private fun isTransportPlaying(player: Player = activePlayer): Boolean {
        val playbackState = player.playbackState
        return player.playWhenReady &&
            playbackState != Player.STATE_IDLE &&
            playbackState != Player.STATE_ENDED &&
            // 被音频焦点抑制（其他应用临时占用焦点）时 playWhenReady 仍是 true，但实际不会出声；
            // 这里必须如实为 false，否则界面 / 通知栏 / 车机会显示"正在播放"而用户什么都听不到。
            player.playbackSuppressionReason == Player.PLAYBACK_SUPPRESSION_REASON_NONE
    }

    /**
     * 播放状态的唯一真源：只从播放器状态推导，任何回调（onIsPlayingChanged /
     * onPlayWhenReadyChanged / onPlaybackStateChanged）都走这里。
     */
    private fun syncPlayingState() {
        val playing = isTransportPlaying()
        if (_isPlaying.value != playing) {
            Log.d("MusicPlayerManager", "播放状态同步: isPlaying = $playing")
            _isPlaying.value = playing
        }
        updatePlaybackState()
    }

    private fun updatePlaybackState() {
        // 检查 MediaSession 是否已初始化
        if (mediaSession == null) {
            return
        }

        val publishingPlaying = isTransportPlaying()
        val stateBuilder = PlaybackStateCompat.Builder()
            .setActions(
                PlaybackStateCompat.ACTION_PLAY or
                PlaybackStateCompat.ACTION_PAUSE or
                PlaybackStateCompat.ACTION_PLAY_PAUSE or
                PlaybackStateCompat.ACTION_SEEK_TO or
                PlaybackStateCompat.ACTION_SKIP_TO_NEXT or
                PlaybackStateCompat.ACTION_SKIP_TO_PREVIOUS
            )
            .addCustomAction(
                PlaybackStateCompat.CustomAction.Builder(
                    "ACTION_TOGGLE_FAVORITE",
                    if (_isFavorite.value) "取消收藏" else "收藏",
                    if (_isFavorite.value) com.neko.music.R.drawable.ic_favorite_filled else com.neko.music.R.drawable.ic_favorite_border
                ).build()
            )
            .addCustomAction(
                PlaybackStateCompat.CustomAction.Builder(
                    "ACTION_TOGGLE_LYRIC",
                    "词",
                    if (isDesktopLyricEnabled) com.neko.music.R.drawable.ic_lyric_toggle else com.neko.music.R.drawable.ic_lyric_toggle
                ).build()
            )
            .setState(
                // 用播放意图而不是 isPlaying：切歌/缓冲期间 isPlaying 为 false，
                // 对外发布 STATE_PAUSED 会让通知栏、车机、蓝牙误判成"已被暂停"并回控暂停。
                if (publishingPlaying) PlaybackStateCompat.STATE_PLAYING else PlaybackStateCompat.STATE_PAUSED,
                activePlayer.currentPosition,
                1.0f
            )

        mediaSession?.setPlaybackState(stateBuilder.build())

        // MediaSession：先同步标题/时长/封面 URI；位图仅在已解码且与当前封面 URL 一致时附带。
        // 多数系统只认 METADATA_KEY_ALBUM_ART，位图需异步下载解码，故会短暂无图；通过 [scheduleAlbumSessionArtLoad] 尽早并行拉取与预加载下一首可缩短空窗。
        val title = _currentMusicTitle.value ?: ""
        val artist = _currentMusicArtist.value ?: ""
        val coverUrl = _currentMusicCover.value

        if (title.isNotEmpty() || artist.isNotEmpty()) {
            val durationMs = activePlayer.duration.takeIf { it > 0 } ?: 0L

            val bitmapForCover =
                if (!coverUrl.isNullOrEmpty() && coverBitmapSourceUrl == coverUrl) coverBitmap else null
            mediaSession?.setMetadata(
                buildSessionMetadataCompat(title, artist, coverUrl, durationMs, bitmapForCover)
            )

            scheduleAlbumSessionArtLoad()
        }
    }
    
    private fun startPositionUpdate() {
        updateJob?.cancel()
        updateJob = scope.launch {
            while (true) {
                delay(100)
                val actualPosition = activePlayer.currentPosition.coerceAtLeast(0L)
                stemSeparation.onPlaybackPosition(actualPosition)
                // 无索引 fMP4 的索引还在扫描时，先保留用户拖到的目标位置，避免被真实位置 0 覆盖。
                if (pendingFmp4SeekMs == null) {
                    _currentPosition.value = actualPosition
                    if (activePlayer.isPlaying && actualPosition >= retryPosition + 5_000L) {
                        retryCount = 0
                    }
                }
            }
        }
    }
    
    private fun stopPositionUpdate() {
        updateJob?.cancel()
        updateJob = null
    }
    
    // 淡入效果
    private fun fadeIn() {
        _currentMusicId.value?.let(::startPlayabilityWatch)
        if (activePlayer.playerError != null) {
            _currentMusicUrl.value?.let { url ->
                cancelPlaybackRetry()
                retryCount = 0
                installPlaybackSource(
                    activePlayer,
                    cachedPlaybackUrl(_currentMusicId.value, url),
                    resetPosition = true,
                    startPositionMs = _currentPosition.value.coerceAtLeast(0),
                )
                activePlayer.prepare()
            }
        }
        fadeToken = Any()
        playIntent = true
        lastPlayRequestAt = android.os.SystemClock.elapsedRealtime()
        if (_currentMusicId.value != null && _musicExclusiveEnabled.value) {
            if (!applyUsbDacRoute()) {
                handleUsbDacDisconnected()
                return
            }
            if (!requestExclusiveAudioFocus()) {
                disableMusicExclusiveAfterFocusFailure()
                return
            }
        }
        startPlaybackGuard()
        fadeJob?.cancel()
        fadeJob = scope.launch {
            // 获取 WakeLock 以保持 CPU 唤醒
            acquireWakeLock()

            activePlayer.volume = 0f
            activePlayer.play()
            startPositionUpdate()
            // 播放状态一律由播放器回调同步（syncPlayingState），这里不再手写 _isPlaying
            updatePlaybackState()

            val steps = 20
            val stepDelay = 300L / steps
            for (i in 1..steps) {
                delay(stepDelay)
                activePlayer.volume = i.toFloat() / steps
            }
            activePlayer.volume = 1f
        }
    }
    
    // 淡出效果
    private fun fadeOut(onComplete: () -> Unit) {
        val token = Any()
        fadeToken = token
        playIntent = false
        stopPlaybackGuard()
        fadeJob?.cancel()
        fadeJob = scope.launch {
            val steps = 20
            val stepDelay = 300L / steps
            for (i in steps downTo 1) {
                delay(stepDelay)
                activePlayer.volume = i.toFloat() / steps
            }
            activePlayer.volume = 0f
            // 令牌已过期说明期间又发生了淡入/切歌，这一轮淡出必须作废，
            // 否则 300ms 的淡出动画会在新歌起播之后又把它暂停掉（偶发"切歌后自动暂停"）。
            if (fadeToken !== token) return@launch
            activePlayer.pause()
            abandonExclusiveAudioFocus()
            stopPositionUpdate()
            activePlayer.volume = 1f
            // 播放状态一律由播放器回调同步（syncPlayingState），这里不再手写 _isPlaying
            updatePlaybackState()

            // 释放 WakeLock
            releaseWakeLock()

            onComplete()
        }
    }

    /**
     * 播放守护：只要「用户想播」，就周期性地检查有没有出现「想播却不出声」并自愈。
     *
     * 两种形态：
     * 1. 音频焦点被其他应用临时占用（ExoPlayer 的 playWhenReady 仍为 true、也收不到 onPlayerError，
     *    只是不出声，也就是"界面显示播放中但实际没播放"）。正常情况下系统会在对方释放焦点后
     *    自动把 GAIN 还给我们并恢复播放，所以这里**只在抑制明显过期（[SUPPRESSION_STALE_MS]）**、
     *    且没有别的应用在放音乐时才重新申请一次焦点——抑制期间贸然 play() 会把"暂时静音"变成
     *    "硬暂停"，反而破坏系统正常的自动恢复。
     * 2. playWhenReady 被焦点问题置回 false（见 [handlePlayWhenReadyLostByFocus]），由回调侧做有限重试。
     */
    private fun startPlaybackGuard() {
        playbackGuardJob?.cancel()
        playbackGuardJob = scope.launch {
            var suppressedSince = 0L
            var recoverAttempts = 0
            var gaveUp = false
            while (playIntent && !isReleased) {
                delay(PLAYBACK_GUARD_INTERVAL_MS)
                if (!playIntent) break
                val player = activePlayer
                val suppressed = player.playbackSuppressionReason != Player.PLAYBACK_SUPPRESSION_REASON_NONE
                if (player.playWhenReady && suppressed && player.playbackState != Player.STATE_IDLE) {
                    val now = android.os.SystemClock.elapsedRealtime()
                    if (suppressedSince == 0L) {
                        suppressedSince = now
                        Log.w("MusicPlayerManager", "播放守护：播放被音频焦点抑制，等待系统回收焦点")
                    }
                    val stale = now - suppressedSince >= SUPPRESSION_STALE_MS
                    if (stale && recoverAttempts < MAX_SUPPRESSION_RECOVER && !isAnotherAppPlayingMusic()) {
                        recoverAttempts++
                        Log.w(
                            "MusicPlayerManager",
                            "播放守护：焦点抑制已持续 ${(now - suppressedSince) / 1000}s，重新申请音频焦点（第 $recoverAttempts/$MAX_SUPPRESSION_RECOVER 次）"
                        )
                        player.play()
                    } else if (stale && recoverAttempts >= MAX_SUPPRESSION_RECOVER && !gaveUp) {
                        gaveUp = true
                        Log.w("MusicPlayerManager", "播放守护：音频焦点持续被其他应用占用，停止自愈")
                    }
                } else {
                    suppressedSince = 0L
                    recoverAttempts = 0
                    gaveUp = false
                }
            }
        }
    }

    private fun stopPlaybackGuard() {
        playbackGuardJob?.cancel()
        playbackGuardJob = null
    }

    /**
     * playWhenReady 因焦点问题被系统置回 false（切歌瞬间请求焦点未立即通过时的典型形态）。
     *
     * 这里只做有限次重试：确实被别的应用长期占用焦点时就不再纠缠，如实停在暂停态，
     * 避免出现"两个应用互相抢焦点"。
     */
    private fun handlePlayWhenReadyLostByFocus() {
        val sinceRequest = android.os.SystemClock.elapsedRealtime() - lastPlayRequestAt
        if (playIntent && sinceRequest in 0..FOCUS_RETRY_GRACE_MS && focusRetryCount < MAX_FOCUS_RETRY &&
            !isAnotherAppPlayingMusic()
        ) {
            focusRetryCount++
            Log.w(
                "MusicPlayerManager",
                "音频焦点申请未立即通过（请求后 ${sinceRequest}ms），${FOCUS_RETRY_DELAY_MS}ms 后重试（第 $focusRetryCount/$MAX_FOCUS_RETRY 次）"
            )
            mainHandler.postDelayed({
                if (playIntent && !activePlayer.playWhenReady && !isAnotherAppPlayingMusic()) {
                    activePlayer.play()
                }
            }, FOCUS_RETRY_DELAY_MS)
        } else {
            Log.w("MusicPlayerManager", "音频焦点被其他应用占用，播放已暂停（不自动抢回）")
        }
    }

    /** 是否已有其他应用在出声（用于避免和别的播放器互相抢焦点）。 */
    private fun isAnotherAppPlayingMusic(): Boolean = try {
        val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as android.media.AudioManager
        audioManager.isMusicActive
    } catch (e: Exception) {
        false
    }

    // 获取 WakeLock 以保持 CPU 唤醒
    private fun acquireWakeLock() {
        if (wakeLock == null || !wakeLock!!.isHeld) {
            val powerManager = appContext.getSystemService(Context.POWER_SERVICE) as PowerManager
            wakeLock = powerManager.newWakeLock(
                PowerManager.PARTIAL_WAKE_LOCK,
                wakeLockTag
            ).apply {
                setReferenceCounted(false)
                acquire(10 * 60 * 1000L) // 10分钟超时，防止永久持有
            }
            Log.d("MusicPlayerManager", "WakeLock 已获取")
        }
    }

    // 释放 WakeLock
    private fun releaseWakeLock() {
        wakeLock?.let {
            if (it.isHeld) {
                it.release()
                Log.d("MusicPlayerManager", "WakeLock 已释放")
            }
        }
        wakeLock = null
    }
    
    fun playMusic(
        url: String,
        id: Int? = null,
        title: String? = null,
        artist: String? = null,
        cover: String? = null,
        fullCoverUrl: String? = null,
    ) {
        activeRoomDelegate()?.let { delegate ->
            if (id != null && id > 0) {
                delegate.playTrack(id)
            }
            return
        }
        if (id != null && id > 0 && isBlockedNow(id)) {
            Log.w("MusicPlayerManager", "跳过本会话已确认禁播的曲目: id=$id")
            clearPreloadedNextCache()
            forcedNextQueue.removeAll { it.id == id }
            scope.launch {
                val total = playlistManager.getPlaylistCount()
                val blockedCount = blockedMusicUntilMs.keys.count { isBlockedNow(it) }
                if (total > 0 && blockedCount >= total) {
                    playIntent = false
                    activePlayer.pause()
                    abandonExclusiveAudioFocus()
                    syncPlayingState()
                } else {
                    next()
                }
            }
            return
        }
        val baseUrl = if (UrlConfig.isLocalUri(url)) url else UrlConfig.buildFullUrl(url)
        if (isLocalMusicId(id) && !UrlConfig.isLocalUri(baseUrl)) {
            Log.e("MusicPlayerManager", "拒绝为本地音乐使用非本地地址: id=$id, url=$baseUrl")
            return
        }
        val requestedQuality = _audioQuality.value.id
        val normalizedUrl = if (id != null && id > 0 && baseUrl.contains("/api/music/file/")) {
            UrlConfig.getMusicFileUrl(id, _audioQuality.value.id)
        } else {
            baseUrl
        }
        cancelPlaybackRetry()
        Log.d("MusicPlayerManager", "playMusic() 被调用: id=$id, title=$title, url=$normalizedUrl")
        stemSeparation.onTrackChanged(
            id?.let { "music:$it:${_audioQuality.value.id}" } ?: normalizedUrl,
            id,
        )
        // 重置重试计数器
        retryCount = 0

        val preloadedMusicSnapshot = preloadedNextMusic
        val preloadedCoverUrlSnapshot = preloadedNextMusicFullCoverUrl

        // 清空预加载缓存（因为要播放新音乐了）
        preloadedNextMusic = null
        preloadedNextMusicUrl = null
        preloadedNextMusicFullCoverUrl = null

        if (_currentMusicUrl.value != normalizedUrl) {
            _currentPosition.value = 0
            _duration.value = 0
            retryPosition = 0
            // 添加到历史记录（如果不是重复播放同一首歌）
            if (id != null && _currentMusicId.value != id) {
                playHistory.add(id)
            }

            // 随机播放：登记当前曲，用户手动点歌时从待播队列摘掉，避免本轮重复随到
            if (_playMode.value == PlayMode.SHUFFLE && id != null && shufflePoolCache.isNotEmpty()) {
                shuffleBag.onUserPicked(id, shufflePoolCache)
                persistShuffleBag()
            }

            // 立即更新 UI 状态
            _currentMusicUrl.value = normalizedUrl
            _currentMusicId.value = id
            _currentMusicTitle.value = title
            _currentMusicArtist.value = artist
            val coverVal = fullCoverUrl ?: cover
            _currentMusicCover.value = coverVal

            val canReusePreload = id != null &&
                preloadedMusicSnapshot?.id == id &&
                preloadedCoverUrlSnapshot != null &&
                preloadedCoverUrlSnapshot == coverVal &&
                preloadedSessionCoverMusicId == id &&
                preloadedSessionCoverUrl == coverVal &&
                preloadedSessionCoverBitmap != null

            if (canReusePreload) {
                coverBitmap = preloadedSessionCoverBitmap
                coverBitmapSourceUrl = coverVal
                albumArtLoadJob?.cancel()
                albumArtLoadTargetUrl = coverVal
            } else {
                coverBitmap = null
                coverBitmapSourceUrl = null
                albumArtLoadJob?.cancel()
                albumArtLoadTargetUrl = null
            }
            preloadedSessionCoverBitmap = null
            preloadedSessionCoverUrl = null
            preloadedSessionCoverMusicId = null

            scheduleAlbumSessionArtLoad()

            // 优先使用缓存文件
            val playUrl = cachedPlaybackUrl(id, normalizedUrl)

            // 直接替换媒体源，不要用 stop() + clearMediaItems()：
            // ExoPlayer 的 stop() 会把状态置为 IDLE，而 AudioFocusManager.updateAudioFocus(playWhenReady, STATE_IDLE)
            // 会真的调用 AudioManager.abandonAudioFocus() 释放音频焦点；紧接着 prepare() 重新请求焦点时，
            // 一旦系统未立即返回 GRANTED（返回 DELAYED / 此刻被其他应用抢占），ExoPlayer 会静默把
            // playWhenReady 置回 false 且不抛 onPlayerError，表现就是"切歌后偶发自动暂停"。
            // setMediaSource() 不经过 IDLE（旧媒体由内部播放器原子替换），音频焦点得以保持。
            try {
                Log.d("MusicPlayerManager", "正在设置媒体源并准备播放: $playUrl")
                // prepare() 到首个 BUFFERING 回调之间可能有一段空窗，提前进入加载态，
                // 避免播放页在这几秒里把“正在准备”误画成暂停按钮。
                _isBuffering.value = true
                installPlaybackSource(activePlayer, playUrl, resetPosition = true)
                activePlayer.prepare()
            } catch (e: Exception) {
                Log.e("MusicPlayerManager", "ExoPlayer 操作失败: ${e.message}", e)
                // 如果准备失败，尝试重新设置
                try {
                    Log.d("MusicPlayerManager", "尝试使用原始 URL 重试设置 MediaItem: $normalizedUrl")
                    installPlaybackSource(activePlayer, normalizedUrl, resetPosition = true)
                    activePlayer.prepare()
                } catch (e2: Exception) {
                    Log.e("MusicPlayerManager", "ExoPlayer 重试失败: ${e2.message}", e2)
                    _isBuffering.value = false
                }
            }

            // 淡入播放（立即执行）
            fadeIn()

            // 异步保存到播放列表（不阻塞切歌）
            if (id != null && title != null && artist != null && id > 0) {
                scope.launch {
                    val music = com.neko.music.data.model.Music(
                        id = id,
                        title = title,
                        artist = artist,
                        album = "",
                        duration = 0,
                        filePath = normalizedUrl,
                        coverFilePath = cover ?: "",
                        uploadUserId = 0,
                        createdAt = ""
                    )
                    playlistManager.addToPlaylist(music)
                    // 更新addedAt时间，标记为最近播放
                    playlistManager.updateAddedAt(id)

                    // 缓存管理 - 仅在缓存启用时执行
                    val cacheManager = com.neko.music.data.cache.MusicCacheManager.getInstance(appContext)
                    
                    if (cacheManager.isCacheEnabled()) {
                        // 原曲始终承担播放时钟，分离开关不影响原曲缓存读写。
                        if (cacheManager.getCachedMusicFile(id, requestedQuality) == null) {
                            cacheManager.cacheMusicFile(id, normalizedUrl, title, artist, requestedQuality)
                                .onFailure { Log.w("MusicPlayerManager", "音乐缓存失败: $title", it) }
                        } else {
                            cacheManager.updateMusicTitle(id, title)
                            cacheManager.updateMusicArtist(id, artist)
                        }

                        // 缓存封面
                        if (fullCoverUrl != null && fullCoverUrl.isNotEmpty()) {
                            if (cacheManager.getCachedCoverFile(id) == null) {
                                cacheManager.cacheCover(id, fullCoverUrl)
                                    .onSuccess {
                                        Log.d("MusicPlayerManager", "封面缓存成功: $title")
                                    }
                                    .onFailure { e ->
                                        Log.e("MusicPlayerManager", "封面缓存失败: $title", e)
                                    }
                            }
                        }
                    }

                    // 添加到最近播放列表
                    val recentPlayManager = com.neko.music.data.manager.RecentPlayManager(appContext)
                    recentPlayManager.addRecentPlay(music)
                }
            }

            // 异步检查收藏状态（不阻塞切歌）
            if (isLocalMusicId(id)) {
                _isFavorite.value = false
                updatePlaybackState()
            } else {
                checkFavoriteStatus()
            }
        } else {
            // 已有音乐，直接播放
            fadeIn()
        }
    }

    /**
     * 播放音乐列表：清空当前列表，添加新列表并从指定索引开始播放
     */
    fun playMusicList(musicList: List<com.neko.music.data.model.Music>, startIndex: Int = 0) {
        scope.launch {
            playMusicListAndAwait(musicList, startIndex)
        }
    }

    suspend fun playMusicListAndAwait(musicList: List<com.neko.music.data.model.Music>, startIndex: Int = 0) {
        if (musicList.isEmpty()) return
        activeRoomDelegate()?.let { delegate ->
            val ids = musicList.mapNotNull { it.id.takeIf { id -> id > 0 } }
            if (ids.isNotEmpty()) {
                delegate.playTracks(ids, startIndex.coerceIn(0, ids.lastIndex))
            }
            return
        }

        try {
            blockedMusicUntilMs.clear()
            playlistManager.replacePlaylist(musicList)
            // 播放列表被整体替换，之前排的「下一首播放」不再有效
            clearForcedNextQueue()

            // Play the requested item while keeping the imported order.
            val firstMusic = musicList[startIndex.coerceIn(0, musicList.size - 1)]
            val musicApi = com.neko.music.data.api.MusicApi(appContext)
            val url = musicApi.getMusicFileUrl(firstMusic)
            val fullCoverUrl = buildPlayableCoverUrl(firstMusic)

            withContext(Dispatchers.Main.immediate) {
                playMusic(
                    url,
                    firstMusic.id,
                    firstMusic.title,
                    firstMusic.artist,
                    firstMusic.coverFilePath ?: "",
                    fullCoverUrl
                )
            }
            playlistManager.updateAddedAt(firstMusic.id)
            com.neko.music.data.manager.RecentPlayManager(appContext).addRecentPlay(firstMusic)

            Log.d("MusicPlayerManager", "播放列表成功，共 ${musicList.size} 首，从第 $startIndex 首开始")
        } catch (e: Exception) {
            Log.e("MusicPlayerManager", "播放列表失败", e)
        }
    }
    
    fun pause() {
        activeRoomDelegate()?.let {
            it.pause()
            return
        }
        cancelPlaybackRetry()
        fadeOut {}
    }
    
    fun togglePlayPause() {
        activeRoomDelegate()?.let {
            it.toggle()
            return
        }
        if (_isPlaying.value) {
            fadeOut {}
        } else {
            fadeIn()
        }
    }
    
    fun seekTo(position: Long) {
        activeRoomDelegate()?.let {
            it.seekTo(position)
            return
        }
        val target = position.coerceAtLeast(0L)
        val handle = currentFmp4SeekHandle
        if (handle != null && handle.isAwaitingIndex && !activePlayer.isCurrentMediaItemSeekable) {
            // 无索引分片 MP4 的 SeekMap 还在扫描：暂存目标位置，索引生效后再真正跳转，
            // 避免 ExoPlayer 因不可 seek 把进度强制拉回 0。
            pendingFmp4SeekMs = target
            _currentPosition.value = target
            updatePlaybackState()
            return
        }
        pendingFmp4SeekMs = null
        activePlayer.seekTo(target)
        stemSeparation.onPlaybackPosition(target)
        _currentPosition.value = target
        updatePlaybackState()
    }
    
    // 注意：ExoPlayer 不再被释放，保持播放器始终活跃状态
    // 释放函数已被禁用以防止 "Ignoring messages sent after release" 错误
    
    /** 随机池：按曲目 id 去重，避免列表里的重复行把概率偏向某几首。 */
    private suspend fun shufflePool(): List<Int> {
        val all = playlistManager.getAllPlaylistList()
        val ids = all.map { it.id }.distinct()
        shufflePoolCache = ids
        if (all.size != ids.size) {
            Log.w(
                "MusicPlayerManager",
                "随机池存在重复行：总行数=${all.size}，去重后=${ids.size}，已按去重结果随机"
            )
        }
        return ids
    }

    private fun persistShuffleBag() {
        prefs.edit().putString(KEY_SHUFFLE_STATE, shuffleBag.serialize()).apply()
    }

    /** 随机播放：由洗牌袋顺序决定下一首。 */
    private fun nextInShuffle() {
        // playMusic 与 getMusicFileUrl 都是同步语义（与 next()/previous() 一致），这里统一在 runBlocking 内完成
        kotlinx.coroutines.runBlocking {
            val pool = shufflePool()
            if (pool.isEmpty()) {
                Log.d("MusicPlayerManager", "随机播放：曲库为空，忽略切歌")
                return@runBlocking
            }
            val nextId = shuffleBag.commitNext(pool)
            persistShuffleBag()
            if (nextId == null) {
                Log.w("MusicPlayerManager", "随机播放：洗牌袋未给出下一首（池大小=${pool.size}）")
                return@runBlocking
            }
            Log.d(
                "MusicPlayerManager",
                "随机播放：下一首 id=$nextId，池=${pool.size}，游标=${shuffleBag.cursorPosition}/${shuffleBag.totalSize}，待播=${shuffleBag.pendingCount}"
            )

            // 命中预加载时直接复用，避免重复解析播放地址
            val preloaded = preloadedNextMusic
            if (preloaded != null && preloaded.id == nextId &&
                preloadedNextMusicUrl != null && preloadedNextMusicFullCoverUrl != null
            ) {
                playMusic(
                    preloadedNextMusicUrl!!,
                    preloaded.id,
                    preloaded.title,
                    preloaded.artist,
                    preloaded.coverFilePath ?: "",
                    preloadedNextMusicFullCoverUrl!!,
                )
                return@runBlocking
            }

            val music = playlistManager.getPlaylistMusicById(nextId)
            if (music == null) {
                Log.w("MusicPlayerManager", "随机播放：曲库里已找不到 id=$nextId，忽略")
                return@runBlocking
            }
            val fullCoverUrl = buildPlayableCoverUrl(music)
            val musicApi = com.neko.music.data.api.MusicApi(appContext)
            val musicUrl = musicApi.getMusicFileUrl(music)
            playMusic(musicUrl, music.id, music.title, music.artist, music.coverFilePath ?: "", fullCoverUrl)
        }
    }

    /** 随机播放：沿洗牌袋历史回退到上一首。 */
    private fun previousInShuffle() {
        kotlinx.coroutines.runBlocking {
            val pool = shufflePool()
            val prevId = shuffleBag.previous(pool)
            persistShuffleBag()
            if (prevId == null) {
                Log.d("MusicPlayerManager", "随机播放：没有更早的历史，忽略上一首")
                return@runBlocking
            }
            val music = playlistManager.getPlaylistMusicById(prevId)
            if (music == null) {
                Log.w("MusicPlayerManager", "随机播放：曲库里已找不到 id=$prevId，忽略")
                return@runBlocking
            }
            Log.d("MusicPlayerManager", "随机播放：上一首 ${music.title}")
            val fullCoverUrl = buildPlayableCoverUrl(music)
            val musicApi = com.neko.music.data.api.MusicApi(appContext)
            val musicUrl = musicApi.getMusicFileUrl(music)
            playMusic(musicUrl, music.id, music.title, music.artist, music.coverFilePath ?: "", fullCoverUrl)
        }
    }

    /** 开始随机播放时把当前曲登记进洗牌袋，避免它立刻又被随到。 */
    private fun registerShuffleStart() {
        val currentId = _currentMusicId.value ?: return
        val pool = kotlinx.coroutines.runBlocking { shufflePool() }
        if (pool.isEmpty()) return
        shuffleBag.onUserPicked(currentId, pool)
        persistShuffleBag()
    }

    // 预加载下一首音乐
    private fun preloadNextMusic() {
        val currentId = _currentMusicId.value ?: return
        // 幂等：同一首歌的 STATE_READY 可能触发多次，避免重复抽取并覆盖已有预加载
        if (preloadedNextMusic != null) return

        scope.launch {
            try {
                // 有「下一首播放」插播时预加载插播曲目，保证预加载与实际播放是同一首
                val nextMusic = forcedNextQueue.peek() ?: when (_playMode.value) {
                    PlayMode.LIST_LOOP -> {
                        playlistManager.getNextMusic(currentId)
                    }
                    PlayMode.SHUFFLE -> {
                        // 只 peek 不消费：真正切歌时再 commit，保证预加载与实际播放是同一首
                        val pool = shufflePool()
                        val nextShuffleId = shuffleBag.peekNext(pool)
                        if (nextShuffleId == null) null else playlistManager.getPlaylistMusicById(nextShuffleId)
                    }
                    PlayMode.SINGLE_LOOP -> {
                        // 单曲循环不需要预加载
                        null
                    }
                }

                if (nextMusic != null) {
                    val musicApi = com.neko.music.data.api.MusicApi(appContext)
                    val nextUrl = musicApi.getMusicFileUrl(nextMusic)

                    val fullCoverUrl = buildPlayableCoverUrl(nextMusic)
                    // 缓存下一首音乐信息
                    preloadedNextMusic = nextMusic
                    preloadedNextMusicUrl = nextUrl
                    preloadedNextMusicFullCoverUrl = fullCoverUrl

                    val nextId = nextMusic.id
                    val nextCover = fullCoverUrl
                    launch(Dispatchers.IO) {
                        val bmp = loadCoverBitmap(nextCover, nextId)
                        withContext(Dispatchers.Main) {
                            if (preloadedNextMusic?.id == nextId && preloadedNextMusicFullCoverUrl == nextCover) {
                                preloadedSessionCoverBitmap = bmp
                                preloadedSessionCoverUrl = nextCover
                                preloadedSessionCoverMusicId = nextId
                            }
                        }
                    }

                    // 顺手把下一首的音质地址解析好（单飞去重），切歌时直接命中缓存，省掉 0.2~2.5s 空窗。
                    // 注意必须用「和切歌时完全一致的、带音质参数的地址」当 key：preload 里拿到的 nextUrl
                    // 不带 ?quality=，与真正播放用的地址不是同一个 key，预热会完全失效。
                    // 本地曲目没有可解析的服务端音质地址，不能为负数本地 ID 发起网络请求。
                    if (nextMusic.id > 0 && com.neko.music.util.MusicUrlResolver.isMusicFileApiUrl(nextUrl)) {
                        launch(Dispatchers.IO) {
                            com.neko.music.util.MusicUrlResolver.prefetch(
                                UrlConfig.getMusicFileUrl(nextMusic.id, _audioQuality.value.id)
                            )
                        }
                    }

                    Log.d("MusicPlayerManager", "预加载下一首音乐: ${nextMusic.title}")
                }
            } catch (e: Exception) {
                Log.e("MusicPlayerManager", "预加载下一首音乐失败: ${e.message}", e)
            }
        }
    }

    suspend fun restoreLastPlayed(context: Context) {
        val lastPlayed = playlistManager.getLastPlayed()
        lastPlayed?.let { music ->
            val musicApi = com.neko.music.data.api.MusicApi(appContext)
            val url = musicApi.getMusicFileUrl(music)
            stemSeparation.onTrackChanged("music:${music.id}:${_audioQuality.value.id}", music.id)
            val fullCoverUrl = buildPlayableCoverUrl(music)
            
            _currentMusicUrl.value = url
            _currentMusicId.value = music.id
            _currentMusicTitle.value = music.title
            _currentMusicArtist.value = music.artist
            _currentMusicCover.value = fullCoverUrl
            coverBitmap = null
            coverBitmapSourceUrl = null
            albumArtLoadJob?.cancel()
            albumArtLoadTargetUrl = null

            scheduleAlbumSessionArtLoad()
            
            // 准备但不自动播放（必须在主线程操作 ExoPlayer）
            withContext(Dispatchers.Main) {
                try {
                    Log.d("MusicPlayerManager", "正在主线程恢复最后播放的媒体源: $url")
                    cancelPlaybackRetry()
                    installPlaybackSource(
                        activePlayer,
                        cachedPlaybackUrl(music.id, url),
                        resetPosition = true,
                    )
                    activePlayer.prepare()
                } catch (e: Exception) {
                    Log.e("MusicPlayerManager", "恢复最后播放失败", e)
                }
            }
        }
    }
    
    // 获取最近播放的历史记录
    suspend fun getPlayHistory(): List<Music> {
        val historyIds = playHistory.toList().reversed() // 反转，最新的在前面
        val result = mutableListOf<Music>()
        for (id in historyIds) {
            val music = playlistManager.getPlaylistMusicById(id)
            if (music != null) {
                result.add(music)
            }
        }
        return result
    }
    
    companion object {
        @Volatile
        private var instance: MusicPlayerManager? = null
        
        fun getInstance(context: Context): MusicPlayerManager {
            return instance ?: synchronized(this) {
                instance ?: MusicPlayerManager(context.applicationContext).also { instance = it }
            }
        }
    }
}
