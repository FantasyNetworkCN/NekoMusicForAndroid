package com.neko.music.data.manager

import android.content.Context
import com.neko.music.debug.NekoLog as Log
import com.neko.music.data.api.MusicApi
import com.neko.music.data.api.TogetherApi
import com.neko.music.data.api.TogetherEvent
import com.neko.music.data.api.TogetherHttpException
import com.neko.music.data.api.TogetherPlayback
import com.neko.music.data.api.TogetherPlaylist
import com.neko.music.data.api.TogetherPlaylistItem
import com.neko.music.data.api.TogetherTrack
import com.neko.music.data.model.Music
import com.neko.music.service.MusicPlayerManager
import com.neko.music.service.RoomPlaybackDelegate
import com.neko.music.util.UrlConfig
import java.net.URI
import java.util.UUID
import kotlin.math.abs
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

private const val MAX_ROOM_PLAYLIST_ITEMS = 65_535

internal sealed interface TogetherQueueAppendResult {
    data class Submitted(val count: Int) : TogetherQueueAppendResult
    data object NoTracks : TogetherQueueAppendResult
    data object Unavailable : TogetherQueueAppendResult
}

internal fun TogetherPlaylist.appendableTrackIds(musicList: List<Music>): List<Int> {
    val existingIds = items.mapTo(mutableSetOf()) { it.track.id }
    return musicList.asSequence()
        .filter { it.playable && it.id > 0 && existingIds.add(it.id) }
        .take((MAX_ROOM_PLAYLIST_ITEMS - items.size).coerceAtLeast(0))
        .map { it.id }
        .toList()
}

data class TogetherRoomViewState(
    val token: String,
    val ownerUserId: Int = 0,
    val memberCount: Int = 0,
    val maxMembers: Int = 10,
    val members: List<com.neko.music.data.api.TogetherMember> = emptyList(),
    val playlist: TogetherPlaylist = TogetherPlaylist(),
    val playback: TogetherPlayback = TogetherPlayback(),
) {
    val currentItem: TogetherPlaylistItem?
        get() = playlist.items.firstOrNull { it.entryId == playback.currentEntryId }
}

/**
 * 全局一起听会话。
 *
 * 房间不再拥有独立页面和独立播放器。WebSocket 状态在这里持续存在，现有
 * PlayerScreen / 系统播放器始终是唯一播放引擎，播放页只把控制意图转成 WS 操作。
 */
object TogetherSessionManager {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val _state = MutableStateFlow<TogetherRoomViewState?>(null)
    private val _connected = MutableStateFlow(false)
    private val _lastError = MutableStateFlow<String?>(null)

    val state: StateFlow<TogetherRoomViewState?> = _state.asStateFlow()
    val connected: StateFlow<Boolean> = _connected.asStateFlow()
    val lastError: StateFlow<String?> = _lastError.asStateFlow()

    private var appContext: Context? = null
    private var api: TogetherApi? = null
    private var musicApi: MusicApi? = null
    private var playerManager: MusicPlayerManager? = null
    private var connectionJob: Job? = null
    private var outgoing: Channel<String>? = null
    private var sessionVersion = 0L
    private var serverOffsetMs = 0L
    private var bestClockRttMs = Long.MAX_VALUE
    private val clockSentAt = mutableMapOf<String, Long>()

    val isActive: Boolean
        get() = _state.value != null

    fun roomUrl(): String? = _state.value?.token?.let(UrlConfig::getTogetherRoomUrl)

    private fun ensure(context: Context) {
        if (appContext == null) {
            val app = context.applicationContext
            appContext = app
            api = TogetherApi()
            musicApi = MusicApi(app)
            playerManager = MusicPlayerManager.getInstance(app)
        }
    }

    private fun installPlaybackDelegate() {
        playerManager?.setRoomPlaybackDelegate(object : RoomPlaybackDelegate {
            override fun playTrack(musicId: Int) {
                sendControl("playback.playTrack") { put("trackId", musicId) }
            }

            override fun playTracks(musicIds: List<Int>, startIndex: Int) {
                val ids = musicIds.asSequence()
                    .filter { it > 0 }
                    .distinct()
                    .take(MAX_ROOM_PLAYLIST_ITEMS)
                    .toList()
                if (ids.isEmpty()) return
                val selectedId = musicIds[startIndex.coerceIn(0, musicIds.lastIndex)]
                val start = ids.indexOf(selectedId).takeIf { it >= 0 } ?: startIndex.coerceIn(0, ids.lastIndex)
                sendControl("playlist.playList") {
                    put("trackIds", JsonArray(ids.map { JsonPrimitive(it) }))
                    put("startIndex", start)
                }
            }

            override fun playNext(musicId: Int) {
                sendControl("playlist.addNext") { put("trackId", musicId) }
            }

            override fun toggle() = TogetherSessionManager.toggle()
            override fun pause() {
                sendControl("playback.pause")
            }
            override fun next() = TogetherSessionManager.next()
            override fun previous() = TogetherSessionManager.previous()
            override fun seekTo(positionMs: Long) =
                TogetherSessionManager.seekTo(positionMs)
            override fun togglePlayMode() = TogetherSessionManager.cyclePlayMode()
        })
    }

    /**
     * 从播放页分享菜单创建房间，并把当前歌曲加入空临时列表后开始播放。
     * 返回可分享的房间 URL。
     */
    suspend fun startWithCurrentMusic(
        context: Context,
        userToken: String,
        music: Music,
    ): Result<String> = changeRoom(context, leavePreviousRoom = true) { version ->
        val created = api!!.createRoom(userToken).getOrThrow()
        val roomToken = URI(created).path.substringAfterLast('/')
        connect(roomToken, userToken, version, initialMusicId = music.id.takeIf { it > 0 })
        created
    }

    /** 分享链接进入房间；不创建独立页面，现有播放页继续作为唯一操控入口。 */
    suspend fun join(
        context: Context,
        userToken: String,
        roomToken: String,
    ): Result<Unit> = changeRoom(context, leavePreviousRoom = false) { version ->
        connect(roomToken, userToken, version)
    }

    private suspend fun <T> changeRoom(
        context: Context,
        leavePreviousRoom: Boolean,
        block: suspend (Long) -> T,
    ): Result<T> {
        ensure(context)
        stopInternal(leaveServer = leavePreviousRoom)
        val version = sessionVersion
        return runCatching { block(version) }.onFailure {
            if (version == sessionVersion) stopInternal(leaveServer = false)
            if (it is CancellationException) throw it
        }
    }

    /** 只追加到房间播放列表，不清空曲目或发送播放指令。未加入房间时返回 null。 */
    internal fun appendMusic(musicList: List<Music>): TogetherQueueAppendResult? {
        val playlist = _state.value?.playlist ?: return null
        val ids = playlist.appendableTrackIds(musicList)
        if (ids.isEmpty()) return TogetherQueueAppendResult.NoTracks
        if (!_connected.value) return TogetherQueueAppendResult.Unavailable

        val submitted = sendControl("playlist.addTracks") {
            put("trackIds", JsonArray(ids.map { JsonPrimitive(it) }))
        }
        return if (submitted) TogetherQueueAppendResult.Submitted(ids.size)
        else TogetherQueueAppendResult.Unavailable
    }

    fun toggle() {
        val playback = _state.value?.playback ?: return
        if (playback.playing) {
            sendControl("playback.pause")
        } else {
            sendControl("playback.play") {
                _state.value?.playback?.currentEntryId?.let { put("entryId", it) }
            }
        }
    }

    fun next() {
        sendControl("playback.next")
    }

    fun previous() {
        sendControl("playback.prev")
    }

    fun seekTo(positionMs: Long) {
        sendControl("playback.seek") { put("positionMs", positionMs.coerceAtLeast(0L)) }
    }

    fun cyclePlayMode() {
        val next = when (_state.value?.playlist?.repeatMode) {
            "list_repeat" -> "single_repeat"
            "single_repeat" -> "shuffle"
            else -> "list_repeat"
        }
        sendControl("playlist.mode") { put("mode", next) }
    }

    fun select(entryId: String) {
        sendControl("playback.select") { put("entryId", entryId) }
    }

    fun remove(entryId: String) {
        val revision = _state.value?.playlist?.revision ?: return
        sendControl("playlist.remove") {
            put("entryId", entryId)
            put("playlistRevision", revision)
        }
    }

    fun leave() {
        stopInternal(leaveServer = true)
    }

    private suspend fun connect(roomToken: String, userToken: String, version: Long, initialMusicId: Int? = null) {
        currentCoroutineContext().ensureActive()
        if (version != sessionVersion) throw CancellationException()
        val tokenManager = TokenManager(checkNotNull(appContext))
        val userId = tokenManager.getUserId()
        val server = UrlConfig.getBaseUrl()
        val joined = api!!.joinRoom(roomToken, userToken).getOrThrow()
        currentCoroutineContext().ensureActive()
        if (version != sessionVersion) throw CancellationException()
        _state.value = joined.room.toUiState()
        _lastError.value = null
        installPlaybackDelegate()
        var pendingMusicId = initialMusicId
        connectionJob = scope.launch {
            runTogetherReconnectLoop(
                initialTicket = joined.ticket,
                rejoin = {
                    val token = tokenManager.getToken()
                    if (token == null || userId != tokenManager.getUserId() || server != UrlConfig.getBaseUrl()) {
                        throw TogetherHttpException(401, "登录已失效")
                    }
                    api!!.joinRoom(roomToken, token).getOrThrow().ticket
                },
                connect = { ticket, onSnapshot ->
                    runRoomSocket(roomToken, ticket, version) {
                        onSnapshot()
                        pendingMusicId?.let { id -> sendControl("playback.playTrack") { put("trackId", id) } }
                        pendingMusicId = null
                    }
                },
                retryOnFailure = { error ->
                    val status = (error as? TogetherHttpException)?.status
                    _lastError.value = error.message
                    Log.w("TogetherSession", "一起听连接失败：${status?.toString() ?: error.javaClass.simpleName}")
                    status == null || !isTerminalTogetherJoinStatus(status)
                },
            )
            if (version == sessionVersion) stopInternal(leaveServer = false)
        }
    }

    private suspend fun runRoomSocket(
        roomToken: String,
        ticket: String,
        version: Long,
        onSnapshot: () -> Unit,
    ) = coroutineScope {
        // 控制命令只对当前连接有效，断线后不把旧进度或切歌操作带进新连接。
        val controls = Channel<String>(Channel.UNLIMITED)
        val syncRequests = Channel<Unit>(Channel.CONFLATED)
        val clockJob = launch {
            while (isActive) {
                delay(15_000)
                if (outgoing === controls) sendClockPing(controls)
            }
        }
        val syncJob = launch {
            syncRequests.receive()
            while (isActive) {
                try {
                    syncPlayer()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w("TogetherSession", "一起听播放状态同步失败：${e.javaClass.simpleName}")
                }
                withTimeoutOrNull(1_500) { syncRequests.receive() }
            }
        }
        try {
            api!!.runSocket(ticket, controls) { event ->
                ensureActive()
                if (version != sessionVersion) throw CancellationException()
                if (outgoing !== controls) {
                    if (event.type != "snapshot" || event.token != roomToken) return@runSocket
                    bestClockRttMs = Long.MAX_VALUE
                    serverOffsetMs = 0L
                    clockSentAt.clear()
                    applyEvent(event)
                    outgoing = controls
                    _connected.value = true
                    _lastError.value = null
                    onSnapshot()
                    sendClockPing(controls)
                } else {
                    applyEvent(event)
                }
                if (outgoing === controls) syncRequests.trySend(Unit)
            }
        } finally {
            if (outgoing === controls) {
                outgoing = null
                _connected.value = false
                clockSentAt.clear()
            }
            clockJob.cancel()
            syncJob.cancel()
            controls.cancel()
            syncRequests.cancel()
        }
    }

    private fun applyEvent(event: TogetherEvent) {
        if (event.type != "clock" && event.serverTime > 0) {
            serverOffsetMs = event.serverTime - System.currentTimeMillis()
        }
        when (event.type) {
            "snapshot" -> _state.value = event.toUiState()
            "room.updated" -> _state.value?.let { current ->
                _state.value = current.copy(
                    ownerUserId = event.ownerUserId.takeIf { it > 0 } ?: current.ownerUserId,
                    memberCount = event.memberCount.takeIf { it > 0 } ?: current.memberCount,
                    maxMembers = event.maxMembers.takeIf { it > 0 } ?: current.maxMembers,
                    members = event.members ?: current.members,
                )
            }
            "playlist.updated" -> _state.value?.let { current ->
                _state.value = current.copy(playlist = event.playlist ?: current.playlist)
            }
            "playback.updated" -> _state.value?.let { current ->
                _state.value = current.copy(
                    playlist = event.playlist ?: current.playlist,
                    playback = event.playback ?: current.playback,
                )
            }
            "clock" -> {
                applyClockSample(event)
            }
            "room.closed" -> {
                _lastError.value = event.message ?: "房间已关闭"
                stopInternal(leaveServer = false)
            }
            "error" -> _lastError.value = event.message ?: event.code
        }
    }

    private suspend fun syncPlayer() {
        val current = _state.value ?: return
        val player = playerManager ?: return
        val item = current.currentItem
        val track = item?.track
        if (track == null) {
            if (player.isPlaying.value) {
                player.applyRoomPlayback { player.pause() }
            }
            return
        }
        if (player.currentMusicId.value != track.id) {
            val music = track.toMusic()
            val url = musicApi!!.getMusicFileUrl(music)
            currentCoroutineContext().ensureActive()
            if (_state.value?.currentItem?.entryId != item.entryId) return
            player.applyRoomPlayback {
                player.playMusic(
                    url,
                    track.id,
                    track.title,
                    track.artist,
                    "",
                    UrlConfig.getMusicCoverUrl(track.id),
                )
            }
            for (attempt in 0 until 20) {
                if (player.currentMusicId.value == track.id && player.duration.value > 0) {
                    break
                }
                delay(100)
            }
        }
        // 切歌/加载会耗时，必须拿最新的房间状态重新计算目标进度，不能复用加载前的值。
        val latest = _state.value ?: return
        val latestItem = latest.currentItem ?: return
        if (latestItem.entryId != item.entryId || player.currentMusicId.value != latestItem.track.id) return
        val nowServer = System.currentTimeMillis() + serverOffsetMs
        val target = if (latest.playback.playing) {
            latest.playback.positionMs +
                (nowServer - latest.playback.effectiveAt).coerceAtLeast(0L)
        } else {
            latest.playback.positionMs
        }.coerceIn(0L, latestItem.track.duration.coerceAtLeast(0) * 1000L)

        if (abs(player.currentPosition.value - target) > 500L) {
            player.applyRoomPlayback { player.seekTo(target) }
        }
        if (player.isPlaying.value != latest.playback.playing) {
            player.applyRoomPlayback { player.togglePlayPause() }
        }
    }

    private fun sendClockPing(channel: Channel<String>) {
        val requestId = UUID.randomUUID().toString()
        val sentAt = System.currentTimeMillis()
        clockSentAt[requestId] = sentAt
        if (clockSentAt.size > 8) {
            clockSentAt.keys.firstOrNull()?.let(clockSentAt::remove)
        }
        channel.trySend(
            buildJsonObject {
                put("type", "clock")
                put("requestId", requestId)
                put("clientTime", sentAt)
            }.toString()
        )
    }

    private fun applyClockSample(event: TogetherEvent) {
        val requestId = event.requestId ?: return
        val sentAt = clockSentAt.remove(requestId) ?: return
        val receivedAt = System.currentTimeMillis()
        val rtt = (receivedAt - sentAt).coerceAtLeast(0L)
        val sampleOffset = event.serverTime - (sentAt + rtt / 2)
        if (rtt <= bestClockRttMs || rtt <= bestClockRttMs + 20L) {
            bestClockRttMs = minOf(bestClockRttMs, rtt)
            serverOffsetMs = sampleOffset
        }
    }

    private fun sendControl(action: String, extra: JsonObjectBuilder.() -> Unit = {}): Boolean {
        val channel = outgoing ?: return false
        val body = buildJsonObject {
            put("type", "control")
            put("action", action)
            put("opId", UUID.randomUUID().toString())
            extra()
        }
        return channel.trySend(body.toString()).isSuccess
    }

    private fun stopInternal(leaveServer: Boolean) {
        sessionVersion++
        val token = _state.value?.token
        val userToken = appContext?.let { TokenManager(it).getToken() }
        if (leaveServer && token != null && userToken != null) {
            val leaveApi = TogetherApi()
            scope.launch {
                try {
                    leaveApi.leaveRoom(token, userToken)
                } finally {
                    leaveApi.close()
                }
            }
        }
        outgoing?.cancel()
        outgoing = null
        connectionJob?.cancel()
        connectionJob = null
        clockSentAt.clear()
        _connected.value = false
        _state.value = null
        playerManager?.setRoomPlaybackDelegate(null)
    }

    private fun TogetherEvent.toUiState(): TogetherRoomViewState = TogetherRoomViewState(
        token = token.orEmpty(),
        ownerUserId = ownerUserId,
        memberCount = memberCount,
        maxMembers = maxMembers,
        members = members.orEmpty(),
        playlist = playlist ?: TogetherPlaylist(),
        playback = playback ?: TogetherPlayback(),
    )

    private fun TogetherTrack.toMusic(): Music = Music(
        id = id,
        title = title,
        artist = artist,
        album = album,
        duration = duration,
        maxQuality = maxQuality,
    )
}
