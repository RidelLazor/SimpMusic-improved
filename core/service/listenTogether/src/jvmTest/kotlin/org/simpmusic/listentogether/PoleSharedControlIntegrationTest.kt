package org.simpmusic.listentogether

import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlin.test.Ignore
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** Manual integration test: start the PoleMusic test server on loopback and remove @Ignore.
 * No real user data or public server is involved. This tests transport, not audio playback. */
class PoleSharedControlIntegrationTest {
    @Ignore
    @Test
    fun hostOnlyRejectsGuestControlsAndOrderedTrackPlayWorks() = runBlocking {
        fun session() = ListenTogetherSession(ListenTogetherClient(
            clientVersion = "polemusic-session-test",
            userAgent = "PoleMusic integration test",
            serverUrl = { "ws://127.0.0.1:24632/ws" },
            requestedFeatures = listOf("pole_shared_control_v1", "origin_tag", "pole_chat_v1", "pole_wait_for_all_v3"),
        ))
        val host = session()
        val guest = session()
        try {
            host.connect(); guest.connect()
            withTimeout(15000) { host.state.first { it.isConnected } }
            withTimeout(15000) { guest.state.first { it.isConnected } }
            host.createRoom("Host", sharedControl = false)
            val hosted = withTimeout(15000) { host.state.first { it.roomCode != null } }
            assertFalse(hosted.sharedControl)
            assertFalse(hosted.waitForAll, "the live-compatible server does not support strict loading")
            guest.joinRoom(assertNotNull(hosted.roomCode), "Guest")
            val request = withTimeout(15000) { host.state.first { it.joinRequests.isNotEmpty() }.joinRequests.first() }
            host.approveJoin(request.userId)
            withTimeout(15000) { guest.state.first { it.roomCode != null } }
            // Enqueue in immediate succession; the track must be applied before its PLAY.
            host.sendPlaybackAction(PlaybackActions.CHANGE_TRACK, "song", 0, TrackInfo(id = "song", title = "Song"))
            host.sendPlaybackAction(PlaybackActions.PLAY, "song", 0, null)
            withTimeout(15000) { guest.state.first { it.currentTrack?.id == "song" && it.isPlaying } }
            guest.sendPlaybackAction(PlaybackActions.SEEK, "song", 123456, null)
            delay(600)
            assertTrue(host.state.value.position != 123456L, "host-only guest must not control room")
        } finally {
            host.release(); guest.release()
        }
    }

    @Ignore
    @Test
    fun sessionTracksSharedModeAndGuestActions() = runBlocking {
        fun session() = ListenTogetherSession(ListenTogetherClient(
            clientVersion = "polemusic-session-test",
            userAgent = "PoleMusic integration test",
            serverUrl = { "ws://127.0.0.1:24632/ws" },
            requestedFeatures = listOf("pole_shared_control_v1", "origin_tag", "pole_chat_v1", "pole_wait_for_all_v3"),
        ))
        val host = session()
        val guest = session()
        try {
            host.connect(); guest.connect()
            withTimeout(15000) { host.state.first { it.isConnected } }
            withTimeout(15000) { guest.state.first { it.isConnected } }
            host.createRoom("Host", sharedControl = true)
            val hosted = withTimeout(15000) { host.state.first { it.roomCode != null } }
            assertTrue(hosted.sharedControl)
            assertFalse(hosted.waitForAll, "the live-compatible server does not support strict loading")
            guest.joinRoom(assertNotNull(hosted.roomCode), "Guest")
            val request = withTimeout(15000) { host.state.first { it.joinRequests.isNotEmpty() }.joinRequests.first() }
            host.approveJoin(request.userId)
            val joined = withTimeout(15000) { guest.state.first { it.roomCode != null } }
            assertTrue(joined.sharedControl)
            host.sendPlaybackAction(PlaybackActions.CHANGE_TRACK, "song", 0, TrackInfo(id = "song", title = "Song"))
            withTimeout(15000) { guest.state.first { it.currentTrack?.id == "song" } }
            guest.sendPlaybackAction(PlaybackActions.SEEK, "song", 30000, null)
            val updated = withTimeout(15000) { host.state.first { it.lastActionOriginUserId == joined.selfUserId && it.position == 30000L } }
            assertEquals("song", updated.currentTrack?.id)
        } finally {
            host.release(); guest.release()
        }
    }

    @Ignore
    @Test
    fun twoClientsNegotiateCreateJoinAndControl() = runBlocking {
        fun client() = ListenTogetherClient(
            clientVersion = "polemusic-integration-test",
            userAgent = "PoleMusic integration test",
            serverUrl = { "ws://127.0.0.1:24632/ws" },
            requestedFeatures = listOf("pole_shared_control_v1", "origin_tag", "pole_chat_v1", "pole_wait_for_all_v3"),
        )
        val host = client()
        val guest = client()
        val hostEvents = Channel<ListenTogetherEvent>(Channel.UNLIMITED)
        val guestEvents = Channel<ListenTogetherEvent>(Channel.UNLIMITED)
        val hc = launch { host.events.collect { hostEvents.send(it) } }
        val gc = launch { guest.events.collect { guestEvents.send(it) } }
        suspend fun connected(channel: Channel<ListenTogetherEvent>): ListenTogetherEvent.Connected = withTimeout(15000) {
            while (true) {
                val event = channel.receive()
                if (event is ListenTogetherEvent.Connected) return@withTimeout event
                if (event is ListenTogetherEvent.Disconnected && !event.willRetry) error("Connection failed: ${event.reason}")
            }
            error("unreachable")
        }
        suspend fun message(channel: Channel<ListenTogetherEvent>, wanted: String): Any? = withTimeout(15000) {
            while (true) {
                val event = channel.receive()
                if (event is ListenTogetherEvent.Message) {
                    if (event.type == MessageTypes.ERROR) error("Server error: ${event.payload}")
                    if (event.type == wanted) return@withTimeout event.payload
                }
            }
            error("unreachable")
        }
        try {
            delay(200) // SharedFlow does not replay events before collectors subscribe.
            host.connect(); guest.connect()
            assertTrue("pole_shared_control_v1" in connected(hostEvents).features)
            assertTrue("pole_shared_control_v1" in connected(guestEvents).features)
            assertTrue(host.send(MessageTypes.CREATE_ROOM, CreateRoomPayload("Host", true)))
            val created = assertNotNull(message(hostEvents, MessageTypes.ROOM_CREATED) as? RoomCreatedPayload)
            assertTrue(created.poleSharedControl)
            assertTrue(guest.send(MessageTypes.JOIN_ROOM, JoinRoomPayload(created.roomCode, "Guest")))
            val request = assertNotNull(message(hostEvents, MessageTypes.JOIN_REQUEST) as? JoinRequestPayload)
            assertTrue(host.send(MessageTypes.APPROVE_JOIN, ApproveJoinPayload(request.userId)))
            val joined = assertNotNull(message(guestEvents, MessageTypes.JOIN_APPROVED) as? JoinApprovedPayload)
            assertTrue(joined.state?.poleSharedControl == true)
            assertTrue(host.send(MessageTypes.PLAYBACK_ACTION, PlaybackActionPayload(action = PlaybackActions.CHANGE_TRACK, trackInfo = TrackInfo(id = "song", title = "Song"))))
            message(hostEvents, MessageTypes.SYNC_PLAYBACK)
            message(guestEvents, MessageTypes.SYNC_PLAYBACK)
            assertTrue(guest.send(MessageTypes.PLAYBACK_ACTION, PlaybackActionPayload(action = PlaybackActions.SEEK, position = 30_000)))
            val seek = assertNotNull(message(hostEvents, MessageTypes.SYNC_PLAYBACK) as? PlaybackActionPayload)
            assertEquals(PlaybackActions.SEEK, seek.action)
            assertEquals(30_000L, seek.position)
            assertEquals(joined.userId, seek.originUserId)
        } finally {
            hc.cancel(); gc.cancel()
            host.release(); guest.release()
        }
    }
}
