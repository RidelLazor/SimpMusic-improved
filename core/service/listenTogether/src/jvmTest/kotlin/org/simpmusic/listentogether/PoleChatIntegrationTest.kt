package org.simpmusic.listentogether

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlin.test.Ignore
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** Requires the separate, disposable chat test server at localhost:24632. */
class PoleChatIntegrationTest {
    @Ignore
    @Test
    fun liveChatStaysInRoomAndUsesAuthenticatedIdentity() = runBlocking {
        fun session() = ListenTogetherSession(ListenTogetherClient(
            clientVersion = "PoleMusic-chat-test",
            userAgent = "PoleMusic integration test",
            serverUrl = { "ws://127.0.0.1:24632/ws" },
            requestedFeatures = listOf("pole_chat_v1", "pole_wait_for_all_v3"),
        ))
        val host = session()
        val guest = session()
        try {
            host.connect(); guest.connect()
            assertTrue("pole_chat_v1" in withTimeout(15000) { host.state.first { it.isConnected } }.serverFeatures)
            withTimeout(15000) { guest.state.first { it.isConnected } }
            host.createRoom("Host")
            val room = withTimeout(15000) { host.state.first { it.inRoom } }
            guest.joinRoom(assertNotNull(room.roomCode), "Guest")
            val request = withTimeout(15000) { host.state.first { it.joinRequests.isNotEmpty() }.joinRequests.first() }
            host.approveJoin(request.userId)
            val joined = withTimeout(15000) { guest.state.first { it.inRoom } }
            guest.sendChat("Hello from the guest")
            val received = withTimeout(15000) { host.state.first { it.chatMessages.isNotEmpty() }.chatMessages.last() }
            assertEquals(joined.selfUserId, received.userId)
            assertEquals("Guest", received.username)
            assertEquals("Hello from the guest", received.text)
            withTimeout(15000) { guest.state.first { it.chatMessages.size == 1 } }
            guest.leaveRoom()
            val left = withTimeout(15000) { guest.state.first { !it.inRoom } }
            assertTrue(left.chatMessages.isEmpty())
        } finally {
            host.release(); guest.release()
        }
    }
}
