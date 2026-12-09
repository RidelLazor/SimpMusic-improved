package org.simpmusic.listentogether

import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.Collections
import kotlin.concurrent.thread
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assume.assumeTrue
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** Requires the disposable Pole test server; never points at a public service. Not an audio test. */
class BetaRoomIntegrationTest {
    private fun newSession(features: List<String> = BetaRoomPolicy.required.toList(), port: Int = 24632) = ListenTogetherSession(
        ListenTogetherClient("PoleMusic-beta-test", "PoleMusic isolated beta test",
            serverUrl = { "ws://127.0.0.1:$port/ws" }, requestedFeatures = features),
    )
    private fun enabled() = assumeTrue("Set POLE_ROOM_TEST=1 with the disposable loopback server running", System.getenv("POLE_ROOM_TEST") == "1")

    @Test fun betaJoinRejectsHostOnlyRoomEvenOnCapableServer() = runBlocking {
        enabled()
        val host = newSession(); val guest = newSession()
        try {
            host.connect(); guest.connect()
            withTimeout(15000) { host.state.first { it.isConnected } }
            withTimeout(15000) { guest.state.first { it.isConnected } }
            host.createRoom("Host", sharedControl = false)
            val room = withTimeout(15000) { host.state.first { it.inRoom } }
            assertFalse(room.sharedControl)
            guest.joinRoom(assertNotNull(room.roomCode), "Guest", requireBetaFeatures = true)
            val request = withTimeout(15000) { host.state.first { it.joinRequests.isNotEmpty() }.joinRequests.first() }
            host.approveJoin(request.userId)
            val rejected = withTimeout(15000) { guest.state.first { it.connection is ConnectionState.Failed } }
            assertFalse(rejected.inRoom)
            assertNotNull(rejected.error)
        } finally { host.release(); guest.release() }
        Unit
    }

    @Test fun betaCreateJoinAndGuestQueueMutationReachBothClients() = runBlocking {
        enabled()
        val host = newSession(); val guest = newSession()
        try {
            host.connect(); guest.connect()
            withTimeout(15000) { host.state.first { it.isConnected } }
            withTimeout(15000) { guest.state.first { it.isConnected } }
            host.createRoom("Host", sharedControl = true, requireBetaFeatures = true)
            val room = withTimeout(15000) { host.state.first { it.inRoom } }
            assertTrue(room.sharedControl); assertTrue(room.waitForAll)
            guest.joinRoom(assertNotNull(room.roomCode), "Guest", requireBetaFeatures = true)
            val request = withTimeout(15000) { host.state.first { it.joinRequests.isNotEmpty() }.joinRequests.first() }
            host.approveJoin(request.userId)
            val joined = withTimeout(15000) { guest.state.first { it.inRoom } }
            assertTrue(joined.sharedControl); assertTrue(joined.waitForAll)
            guest.sendQueue(listOf(TrackInfo(id = "next", title = "Next")), "Test")
            withTimeout(15000) { host.state.first { it.queue.map { t -> t.id } == listOf("next") } }
            withTimeout(15000) { guest.state.first { it.queue.map { t -> t.id } == listOf("next") } }
            guest.sendQueue(emptyList(), "Test")
            withTimeout(15000) { host.state.first { it.queue.isEmpty() && it.serverRevision > 1 } }
            withTimeout(15000) { guest.state.first { it.queue.isEmpty() && it.serverRevision > 1 } }
        } finally { host.release(); guest.release() }
        Unit
    }

    @Test fun betaCreationAndJoinFailOnMissingCapabilityBeforeSending() = runBlocking {
        enabled()
        val session = newSession(BetaRoomPolicy.required.filterNot { it == "pole_chat_v1" })
        try {
            session.connect(); withTimeout(15000) { session.state.first { it.isConnected } }
            session.createRoom("Host", sharedControl = true, requireBetaFeatures = true)
            val createFailure = withTimeout(15000) { session.state.first { it.error != null } }
            assertFalse(createFailure.inRoom)
            session.clearError()
            session.joinRoom("ABCDEFGH", "Guest", requireBetaFeatures = true)
            val joinFailure = withTimeout(15000) { session.state.first { it.error != null } }
            assertFalse(joinFailure.inRoom); assertEquals(null, joinFailure.pendingJoinCode)
        } finally { session.release() }
    }

    @Test fun cancellingBetaJoinDisconnectsBeforeAHostCanApproveIt() = runBlocking {
        enabled()
        val host = newSession(); val guest = newSession()
        try {
            host.connect(); guest.connect()
            withTimeout(15000) { host.state.first { it.isConnected } }
            withTimeout(15000) { guest.state.first { it.isConnected } }
            host.createRoom("Host", sharedControl = true, requireBetaFeatures = true)
            val room = withTimeout(15000) { host.state.first { it.inRoom } }
            guest.joinRoom(assertNotNull(room.roomCode), "Guest", requireBetaFeatures = true)
            val request = withTimeout(15000) { host.state.first { it.joinRequests.isNotEmpty() }.joinRequests.first() }
            guest.cancelJoin()
            host.approveJoin(request.userId)
            delay(400)
            assertFalse(guest.state.value.inRoom)
            assertFalse(guest.state.value.isConnected)
        } finally { host.release(); guest.release() }
        Unit
    }
    @Test fun betaJoinRejectsSharedRoomWithoutStrictWaiting() = runBlocking {
        enabled()
        val host = newSession(BetaRoomPolicy.required.filterNot { it == "pole_wait_for_all_v3" })
        val guest = newSession()
        try {
            host.connect(); guest.connect()
            withTimeout(15000) { host.state.first { it.isConnected } }
            withTimeout(15000) { guest.state.first { it.isConnected } }
            host.createRoom("Host", sharedControl = true)
            val room = withTimeout(15000) { host.state.first { it.inRoom } }
            assertTrue(room.sharedControl); assertFalse(room.waitForAll)
            guest.joinRoom(assertNotNull(room.roomCode), "Guest", requireBetaFeatures = true)
            val request = withTimeout(15000) { host.state.first { it.joinRequests.isNotEmpty() }.joinRequests.first() }
            host.approveJoin(request.userId)
            val rejected = withTimeout(15000) { guest.state.first { it.connection is ConnectionState.Failed } }
            assertFalse(rejected.inRoom)
        } finally { host.release(); guest.release() }
        Unit
    }

    private class CuttableProxy : AutoCloseable {
        private val listener = ServerSocket(0, 20, InetAddress.getByName("127.0.0.1"))
        private val sockets = Collections.synchronizedList(mutableListOf<Socket>())
        val port: Int get() = listener.localPort
        private val thread = thread(isDaemon = true, name = "beta-room-proxy") {
            while (!listener.isClosed) {
                val downstream = try { listener.accept() } catch (_: Exception) { break }
                val upstream = try { Socket("127.0.0.1", 24632) } catch (_: Exception) { downstream.close(); continue }
                sockets.add(downstream); sockets.add(upstream)
                fun pump(a: Socket, b: Socket) = thread(isDaemon = true) {
                    try { a.getInputStream().copyTo(b.getOutputStream()) } catch (_: Exception) { }
                    finally { runCatching { a.close() }; runCatching { b.close() } }
                }
                pump(downstream, upstream); pump(upstream, downstream)
            }
        }
        fun cut() = synchronized(sockets) { sockets.forEach { runCatching { it.close() } }; sockets.clear() }
        override fun close() { listener.close(); cut(); thread.join(1000) }
    }

    @Test fun betaRoomReconnectUsesNewHandshakeBeforeRestoringRoom() = runBlocking {
        enabled()
        CuttableProxy().use { proxy ->
            val host = newSession(); val guest = newSession(port = proxy.port)
            try {
                host.connect(); guest.connect()
                withTimeout(15000) { host.state.first { it.isConnected } }
                withTimeout(15000) { guest.state.first { it.isConnected } }
                host.createRoom("Host", sharedControl = true, requireBetaFeatures = true)
                val room = withTimeout(15000) { host.state.first { it.inRoom } }
                guest.joinRoom(assertNotNull(room.roomCode), "Guest", requireBetaFeatures = true)
                val request = withTimeout(15000) { host.state.first { it.joinRequests.isNotEmpty() }.joinRequests.first() }
                host.approveJoin(request.userId)
                val joined = withTimeout(15000) { guest.state.first { it.inRoom } }
                proxy.cut()
                val restored = withTimeout(30000) { guest.state.first { it.isConnected && it.roomEpoch > joined.roomEpoch } }
                assertEquals(joined.roomCode, restored.roomCode)
                assertTrue(restored.sharedControl); assertTrue(restored.waitForAll)
                assertTrue(BetaRoomPolicy.supports(restored.serverFeatures))
            } finally { host.release(); guest.release() }
        }
        Unit
    }

}
