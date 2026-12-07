package com.neko.music

import com.neko.music.debug.NekoLog as Log
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import android.os.Build
import android.os.IBinder
import com.neko.music.data.manager.TogetherSessionManager
import com.neko.music.service.MusicPlayerManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.launch

class MusicPlayerService : Service() {

    private lateinit var playerManager: MusicPlayerManager
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val notificationManager by lazy {
        getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
    }
    private var isForeground = false
    
    // 防止快速连续点击桌面歌词按钮
    private var isProcessingLyricToggle = false

    companion object {
        private const val CHANNEL_ID = "music_player_channel"
        private const val NOTIFICATION_ID = 1

        fun startService(context: Context) {
            val intent = Intent(context, MusicPlayerService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        playerManager = MusicPlayerManager.getInstance(this)
        createNotificationChannel()

        // 确保 MediaSession 已初始化
        playerManager.ensureMediaSessionInitialized(this)

        // 初始化桌面歌词状态
        val lyricPrefs = getSharedPreferences("desktop_lyric", Context.MODE_PRIVATE)
        val lyricEnabled = lyricPrefs.getBoolean("desktop_lyric_enabled", false)
        playerManager.updateDesktopLyricState(lyricEnabled)

        // 初始化焦点锁定状态
        val focusLockPrefs = getSharedPreferences("player_prefs", Context.MODE_PRIVATE)
        val focusLockEnabled = focusLockPrefs.getBoolean("focus_lock_enabled", false)
        playerManager.updateAudioAttributes(focusLockEnabled)

        // HyperOS may render the foreground notification instead of reading the
        // MediaSession artwork URI. Refresh it when the decoded bitmap is ready.
        playerManager.setMediaArtworkChangedListener {
            updateMusicNotification()
        }

        // 启动前台服务以确保后台播放正常
        startForeground(NOTIFICATION_ID, createMusicNotification())

        // 如果是冷启动且没有当前音乐，尝试恢复最后播放
        if (playerManager.currentMusicId.value == null) {
            serviceScope.launch {
                playerManager.restoreLastPlayed(this@MusicPlayerService)
            }
        }

        // 监听定时关闭剩余时间变化
        serviceScope.launch {
            playerManager.sleepTimerRemainingSeconds.collect { remainingSeconds ->
                updateMusicNotification()
            }
        }

        // 监听播放状态变化
        serviceScope.launch {
            playerManager.isPlaying.collect { isPlaying ->
                updateMusicNotification()
                // 发送广播更新桌面组件
                val updateIntent = Intent(this@MusicPlayerService, com.neko.music.widget.MusicWidgetProvider::class.java).apply {
                    action = com.neko.music.widget.MusicWidgetProvider.ACTION_UPDATE_WIDGET
                }
                sendBroadcast(updateIntent)
            }
        }

        // 监听当前音乐变化
        serviceScope.launch {
            playerManager.currentMusicTitle.collect {
                updateMusicNotification()
                // 发送广播更新桌面组件
                val updateIntent = Intent(this@MusicPlayerService, com.neko.music.widget.MusicWidgetProvider::class.java).apply {
                    action = com.neko.music.widget.MusicWidgetProvider.ACTION_UPDATE_WIDGET
                }
                sendBroadcast(updateIntent)
            }
        }

        // 监听播放位置变化，实时更新进度条
        // 添加防抖机制，避免过于频繁的更新
        @OptIn(FlowPreview::class)
        serviceScope.launch {
            playerManager.currentPosition
                .debounce(1000) // 防抖1秒，限制通知栏更新频率
                .collect {
                    // 更新通知栏
                    updateMusicNotification()
                }
        }

        // 单独监听播放位置变化用于更新桌面组件和浮动窗口
        @OptIn(FlowPreview::class)
        serviceScope.launch {
            playerManager.currentPosition
                .debounce(200) // 缩短防抖时间，使进度条更平滑
                .collect {
                    // 发送广播更新桌面组件
                    val updateIntent = Intent(this@MusicPlayerService, com.neko.music.widget.MusicWidgetProvider::class.java).apply {
                        action = com.neko.music.widget.MusicWidgetProvider.ACTION_UPDATE_WIDGET
                    }
                    sendBroadcast(updateIntent)
                }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        intent?.action?.let { action ->
            when (action) {
                "ACTION_PLAY" -> {
                    if (!playerManager.isPlaying.value) {
                        playerManager.togglePlayPause()
                    }
                    // 更新通知栏
                    updateMusicNotification()
                }
                "ACTION_PAUSE" -> {
                    if (playerManager.isPlaying.value) {
                        playerManager.pause()
                    }
                    // 更新通知栏
                    updateMusicNotification()
                }
                "ACTION_PREVIOUS" -> {
                    playerManager.previous()
                    // 更新通知栏
                    updateMusicNotification()
                }
                "ACTION_NEXT" -> {
                    playerManager.next()
                    // 更新通知栏
                    updateMusicNotification()
                }
                "ACTION_TOGGLE_LYRIC" -> {
                    // 防止快速连续点击
                    if (isProcessingLyricToggle) {
                        Log.d("MusicPlayerService", "正在处理桌面歌词切换，忽略此次点击")
                        return@let
                    }
                    
                    isProcessingLyricToggle = true
                    
                    // 切换桌面歌词显示状态
                    val lyricPrefs = getSharedPreferences("desktop_lyric", Context.MODE_PRIVATE)
                    val isEnabled = lyricPrefs.getBoolean("desktop_lyric_enabled", false)
                    val newState = !isEnabled
                    
                    // 如果要开启但没有悬浮窗权限，先请求权限
                    if (newState && !android.provider.Settings.canDrawOverlays(this)) {
                        // 需要权限，但通知栏无法直接请求权限，所以先不开启
                        Log.d("MusicPlayerService", "桌面歌词需要悬浮窗权限")
                        isProcessingLyricToggle = false
                    } else {
                        // 直接切换状态
                        lyricPrefs.edit().putBoolean("desktop_lyric_enabled", newState).apply()
                        playerManager.updateDesktopLyricState(newState)

                        // 控制桌面歌词服务
                        val lyricServiceIntent = Intent(this, com.neko.music.desktoplyric.DesktopLyricService::class.java)
                        if (newState) {
                            lyricServiceIntent.action = com.neko.music.desktoplyric.DesktopLyricService.ACTION_SHOW
                            startService(lyricServiceIntent)
                        } else {
                            lyricServiceIntent.action = com.neko.music.desktoplyric.DesktopLyricService.ACTION_HIDE
                            startService(lyricServiceIntent)
                        }
                        
                        Log.d("MusicPlayerService", "桌面歌词已${if (newState) "开启" else "关闭"}")
                    }
                    
                    // 更新通知以反映当前状态
                    updateMusicNotification()
                    
                    // 延迟重置标志位，防止快速连续点击
                    serviceScope.launch {
                        kotlinx.coroutines.delay(500)
                        isProcessingLyricToggle = false
                    }
                }
            }
        }
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? {
        return null
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        // 用户划掉任务时不一定能走正常页面退出；立即撤销房间在线状态，服务端心跳再兜底异常断网。
        TogetherSessionManager.leave()
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        serviceScope.cancel()
        playerManager.releaseMusicExclusiveFocus()
        super.onDestroy()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            // 禁止 deleteNotificationChannel：前台服务正在使用该 channel 时系统会抛 SecurityException（如 Android 14+）。
            // 同 ID 再次 createNotificationChannel 即可（系统会按策略更新可变更字段）。
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.music_playback),
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = getString(R.string.music_playback_notification)
                setShowBadge(false)
                enableVibration(false)
                setSound(null, null)
                enableLights(true)
                lightColor = android.graphics.Color.BLUE
            }

            notificationManager.createNotificationChannel(channel)
        }
    }

    @Suppress("DEPRECATION") // Android 7.x 没有带 Channel 的通知构造器，仍须保留兼容分支。
    private fun createMusicNotification(): Notification {
        val title = playerManager.currentMusicTitle.value ?: "Neko歌姬计划"
        val artist = playerManager.currentMusicArtist.value ?: ""
        val isPlaying = playerManager.isPlaying.value
        val remainingSeconds = playerManager.sleepTimerRemainingSeconds.value

        // 创建点击通知打开应用的 PendingIntent
        val notificationIntent = Intent(this, MainActivity::class.java)
        notificationIntent.flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP

        val pendingIntent = PendingIntent.getActivity(
            this,
            0,
            notificationIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val contentText = if (remainingSeconds > 0) {
            val hours = remainingSeconds / 3600
            val minutes = (remainingSeconds % 3600) / 60
            val seconds = remainingSeconds % 60

            val timeText = buildString {
                if (hours > 0) append("${hours}小时")
                if (minutes > 0) append("${minutes}分钟")
                append("${seconds}${getString(R.string.sleep_timer_seconds)}")
            }

            "$artist - $timeText"
        } else {
            artist
        }

        // 创建播放控制按钮的 PendingIntent
        val playPauseIntent = Intent(this, MusicPlayerService::class.java).apply {
            action = if (isPlaying) "ACTION_PAUSE" else "ACTION_PLAY"
        }
        val playPausePendingIntent = PendingIntent.getService(
            this,
            1,
            playPauseIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val previousIntent = Intent(this, MusicPlayerService::class.java).apply {
            action = "ACTION_PREVIOUS"
        }
        val previousPendingIntent = PendingIntent.getService(
            this,
            2,
            previousIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val nextIntent = Intent(this, MusicPlayerService::class.java).apply {
            action = "ACTION_NEXT"
        }
        val nextPendingIntent = PendingIntent.getService(
            this,
            3,
            nextIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        // 创建桌面歌词切换按钮的 PendingIntent
        val lyricIntent = Intent(this, MusicPlayerService::class.java).apply {
            action = "ACTION_TOGGLE_LYRIC"
        }
        val lyricPendingIntent = PendingIntent.getService(
            this,
            4,
            lyricIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        // 获取 MediaSession Token
        val mediaSessionToken = playerManager.getMediaSessionToken()
        val mediaStyle = Notification.MediaStyle()
            .setShowActionsInCompactView(0, 1, 2)
        (mediaSessionToken?.token as? android.media.session.MediaSession.Token)
            ?.let(mediaStyle::setMediaSession)

        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, CHANNEL_ID)
        } else {
            Notification.Builder(this)
        }
        // HyperOS lock-screen media controls reliably consume the notification
        // large icon, while remote album-art URIs are not always fetched.
        playerManager.getCurrentMediaArtwork()?.let(builder::setLargeIcon)

        return builder
            .setContentTitle(title)
            .setContentText(contentText)
            .setSmallIcon(R.drawable.music)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setContentIntent(pendingIntent)
            .setCategory(android.app.Notification.CATEGORY_TRANSPORT)
            // 添加 MediaStyle 以显示播放控制按钮
            .setStyle(mediaStyle)
            // 添加播放控制按钮
            .addAction(
                Notification.Action.Builder(
                    Icon.createWithResource(this, android.R.drawable.ic_media_previous),
                    "上一首",
                    previousPendingIntent,
                ).build()
            )
            .addAction(
                Notification.Action.Builder(
                    Icon.createWithResource(
                        this,
                        if (isPlaying) {
                            android.R.drawable.ic_media_pause
                        } else {
                            android.R.drawable.ic_media_play
                        },
                    ),
                    if (isPlaying) "暂停" else "播放",
                    playPausePendingIntent,
                ).build()
            )
            .addAction(
                Notification.Action.Builder(
                    Icon.createWithResource(this, android.R.drawable.ic_media_next),
                    "下一首",
                    nextPendingIntent,
                ).build()
            )
            .addAction(
                Notification.Action.Builder(
                    Icon.createWithResource(this, R.drawable.ic_lyric_toggle),
                    "词",
                    lyricPendingIntent,
                ).build()
            )
            .build()
    }

    fun updateMusicNotification() {
        notificationManager.notify(NOTIFICATION_ID, createMusicNotification())
    }

}
