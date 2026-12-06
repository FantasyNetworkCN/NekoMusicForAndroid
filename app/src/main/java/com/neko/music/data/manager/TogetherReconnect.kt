package com.neko.music.data.manager

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive

internal fun isTerminalTogetherJoinStatus(status: Int): Boolean = when (status) {
    401, 403, 404 -> true
    else -> false
}

/** 每次断线重新加入取一次性凭证，只有收到房间快照才重置重试间隔。 */
internal suspend fun runTogetherReconnectLoop(
    initialTicket: String,
    rejoin: suspend () -> String,
    connect: suspend (String, onSnapshot: () -> Unit) -> Unit,
    retryOnFailure: (Exception) -> Boolean,
    wait: suspend (Long) -> Unit = { delay(it) },
) {
    var firstTicket: String? = initialTicket
    var retryDelayMs = 1_000L
    while (true) {
        currentCoroutineContext().ensureActive()
        try {
            val ticket = firstTicket ?: rejoin()
            firstTicket = null
            connect(ticket) { retryDelayMs = 1_000L }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            currentCoroutineContext().ensureActive()
            if (!retryOnFailure(e)) return
        }
        currentCoroutineContext().ensureActive()
        wait(retryDelayMs)
        retryDelayMs = (retryDelayMs * 2).coerceAtMost(15_000L)
    }
}
