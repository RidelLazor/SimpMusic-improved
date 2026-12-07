package org.simpmusic.listentogether

import java.net.ServerSocket
import java.net.Socket
import java.util.Collections
import kotlin.concurrent.thread
import kotlin.test.Ignore
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout

/** TCP fault injection: the isolated v3 server must be listening on 24632. */
class PoleReconnectIntegrationTest {
    private class CuttableProxy : AutoCloseable {
        private val listener = ServerSocket(0, 20, java.net.InetAddress.getByName("127.0.0.1"))
        private val sockets = Collections.synchronizedList(mutableListOf<Socket>())
        val port get() = listener.localPort
        private val accepting = thread(isDaemon = true, name = "room-test-proxy") {
            while (!listener.isClosed) {
                val client = try { listener.accept() } catch (_: Exception) { break }
                val upstream = try { Socket("127.0.0.1", 24632) } catch (_: Exception) { client.close(); continue }
                sockets.add(client); sockets.add(upstream)
                fun pump(a: Socket, b: Socket) = thread(isDaemon = true) {
                    try { a.getInputStream().copyTo(b.getOutputStream()) } catch (_: Exception) { }
                    finally { runCatching { a.close() }; runCatching { b.close() } }
                }
                pump(client, upstream); pump(upstream, client)
            }
        }
        fun cut() = synchronized(sockets) {
            sockets.forEach { runCatching { it.close() } }
            sockets.clear()
        }
        override fun close() { listener.close(); cut(); accepting.join(1000) }
    }

    @Ignore
    @Test fun reconnectStartsANewBarrierAndBothMembersMustConfirmAgain() = runBlocking {
        CuttableProxy().use { proxy ->
            fun session(port: Int) = ListenTogetherSession(ListenTogetherClient(
                clientVersion = "PoleMusic-reconnect-test", userAgent = "PoleMusic isolated test",
                serverUrl = { "ws://127.0.0.1:$port/ws" }, requestedFeatures = listOf("pole_wait_for_all_v3"),
            ))
            val host = session(24632)
            val guest = session(proxy.port)
            try {
                host.connect(); guest.connect()
                withTimeout(15000) { host.state.first { it.isConnected } }
                withTimeout(15000) { guest.state.first { it.isConnected } }
                host.createRoom("Host")
                val room = withTimeout(15000) { host.state.first { it.inRoom && it.waitForAll } }
                guest.joinRoom(assertNotNull(room.roomCode), "Guest")
                val pending = withTimeout(15000) { host.state.first { it.joinRequests.isNotEmpty() }.joinRequests.first() }
                host.approveJoin(pending.userId)
                val joined = withTimeout(15000) { guest.state.first { it.inRoom } }
                host.sendPlaybackAction(PlaybackActions.CHANGE_TRACK, "song", 0L,
                    TrackInfo(id = "song", title = "Song"), trackPlayIntent = true)
                val first = withTimeout(15000) { host.state.first { it.barrierActive && it.waitingFor.size == 2 } }
                withTimeout(15000) { guest.state.first { it.barrierGeneration == first.barrierGeneration } }
                host.reportPoleReady("song", first.barrierGeneration)
                guest.reportPoleReady("song", first.barrierGeneration)
                withTimeout(15000) { host.state.first { !it.barrierActive && it.barrierGeneration == first.barrierGeneration } }
                withTimeout(15000) { guest.state.first { !it.barrierActive && it.barrierGeneration == first.barrierGeneration } }
                proxy.cut()
                val reconnect = withTimeout(20000) { guest.state.first { it.roomEpoch > joined.roomEpoch && it.barrierActive && it.barrierGeneration > first.barrierGeneration } }
                val hostWaiting = withTimeout(15000) { host.state.first { it.barrierActive && it.barrierGeneration == reconnect.barrierGeneration && it.waitingFor.size == 2 } }
                assertFalse(reconnect.isPlaying)
                assertEquals(hostWaiting.serverRevision, reconnect.serverRevision)
                assertTrue(hostWaiting.waitingFor.contains(joined.selfUserId))
                host.reportPoleReady("song", reconnect.barrierGeneration)
                withTimeout(15000) { host.state.first { it.barrierActive && it.waitingFor == listOf(joined.selfUserId) } }
                assertFalse(host.state.value.isPlaying, "one acknowledgement must not release the room")
                guest.reportPoleReady("song", reconnect.barrierGeneration)
                val released = withTimeout(15000) { guest.state.first { !it.barrierActive && it.barrierGeneration == reconnect.barrierGeneration } }
                assertTrue(released.isPlaying)
            } finally { host.release(); guest.release() }
        }
    }
}
