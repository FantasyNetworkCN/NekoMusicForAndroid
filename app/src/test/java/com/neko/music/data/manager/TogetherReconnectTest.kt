package com.neko.music.data.manager

import com.neko.music.data.api.TogetherHttpException
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TogetherReconnectTest {
    @Test
    fun `连续重连失败仍会重试且收到快照后恢复短间隔`() = runBlocking {
        val tickets = mutableListOf<String>()
        val waits = mutableListOf<Long>()
        var joins = 0

        runTogetherReconnectLoop(
            initialTicket = "first",
            rejoin = {
                when (++joins) {
                    in 1..6 -> throw IOException("网络未恢复")
                    7 -> "rejoined"
                    else -> throw TogetherHttpException(404, "房间已结束")
                }
            },
            connect = { ticket, onSnapshot ->
                tickets += ticket
                onSnapshot()
            },
            retryOnFailure = { it !is TogetherHttpException || !isTerminalTogetherJoinStatus(it.status) },
            wait = { waits += it },
        )

        assertEquals(listOf("first", "rejoined"), tickets)
        assertEquals(listOf(1000L, 2000L, 4000L, 8000L, 15000L, 15000L, 15000L, 1000L), waits)
    }

    @Test
    fun `握手未收到快照时不重置重连间隔`() = runBlocking {
        val waits = mutableListOf<Long>()
        var joins = 0
        runTogetherReconnectLoop(
            initialTicket = "first",
            rejoin = {
                if (++joins <= 2) "ticket-$joins" else throw TogetherHttpException(404, "房间已结束")
            },
            connect = { _, _ -> },
            retryOnFailure = { false },
            wait = { waits += it },
        )
        assertEquals(listOf(1000L, 2000L, 4000L), waits)
    }

    @Test
    fun `取消连接时不申请新凭证也不进入退避`() = runBlocking {
        val cancellation = CancellationException("主动退出")
        val failure = runCatching {
            runTogetherReconnectLoop(
                initialTicket = "first",
                rejoin = { error("不应重新加入") },
                connect = { _, _ -> throw cancellation },
                retryOnFailure = { error("不应拦截取消") },
                wait = { error("不应等待重试") },
            )
        }.exceptionOrNull()
        assertEquals(cancellation, failure)
    }

    @Test
    fun `房间过期或授权无效时终止而房间满和服务故障可以重试`() {
        listOf(401, 403, 404).forEach { assertTrue(isTerminalTogetherJoinStatus(it)) }
        listOf(409, 429, 502, 503).forEach { assertFalse(isTerminalTogetherJoinStatus(it)) }
    }
}
