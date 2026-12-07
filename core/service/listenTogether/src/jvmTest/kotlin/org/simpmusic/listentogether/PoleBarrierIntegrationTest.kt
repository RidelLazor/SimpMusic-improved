package org.simpmusic.listentogether

import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlin.test.Ignore
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** Transport-only test; requires a disposable server on loopback port 24632. */
class PoleBarrierIntegrationTest {
    @Ignore
    @Test
    fun hostAndGuestWaitForExactGenerationThenReceiveSameScheduledStart() = runBlocking {
        fun newSession() = ListenTogetherSession(ListenTogetherClient(
            clientVersion = "PoleMusic-barrier-test",
            userAgent = "PoleMusic isolated integration test",
            serverUrl = { "ws://127.0.0.1:24632/ws" },
            requestedFeatures = listOf("pole_wait_for_all_v3", "pole_shared_control_v1", "origin_tag", "pole_chat_v1"),
        ))
        val host = newSession()
        val guest = newSession()
        try {
            host.connect(); guest.connect()
            assertTrue("pole_wait_for_all_v3" in withTimeout(15000) { host.state.first { it.isConnected } }.serverFeatures)
            withTimeout(15000) { guest.state.first { it.isConnected } }
            host.createRoom("Host")
            val room = withTimeout(15000) { host.state.first { it.inRoom && it.waitForAll } }
            guest.joinRoom(assertNotNull(room.roomCode), "Guest")
            val request = withTimeout(15000) { host.state.first { it.joinRequests.isNotEmpty() }.joinRequests.first() }
            host.approveJoin(request.userId)
            val joined = withTimeout(15000) { guest.state.first { it.inRoom && it.waitForAll } }
            host.sendPlaybackAction(PlaybackActions.CHANGE_TRACK, "song", 0L, TrackInfo(id = "song", title = "Song"), trackPlayIntent = true)
            val h = withTimeout(15000) { host.state.first { it.barrierActive && it.barrierGeneration > 0 && it.waitingFor.size == 2 } }
            val g = withTimeout(15000) { guest.state.first { it.barrierActive && it.barrierGeneration == h.barrierGeneration } }
            assertFalse(g.isPlaying)
            assertTrue(h.serverRevision > 0L)
            assertEquals(h.serverRevision, g.serverRevision)
            guest.requestSync()
            delay(400)
            assertTrue(guest.state.value.barrierActive, "sync snapshot must not release an active barrier")
            assertEquals(h.barrierGeneration, guest.state.value.barrierGeneration)
            assertTrue(host.reportPoleReady("song", h.barrierGeneration))
            withTimeout(15000) { guest.state.first { it.barrierActive && it.waitingFor == listOf(joined.selfUserId) } }
            delay(400)
            assertFalse(host.state.value.isPlaying, "room must keep waiting for guest")
            host.sendPlaybackAction(PlaybackActions.SEEK, "song", 4000L, null)
            val seekBarrier = withTimeout(15000) { host.state.first { it.barrierActive && it.barrierGeneration > h.barrierGeneration && it.position == 4000L && it.waitingFor.size == 2 } }
            withTimeout(15000) { guest.state.first { it.barrierGeneration == seekBarrier.barrierGeneration && it.waitingFor.size == 2 } }
            assertTrue(host.reportPoleReady("song", seekBarrier.barrierGeneration))
            withTimeout(15000) { guest.state.first { it.barrierGeneration == seekBarrier.barrierGeneration && it.waitingFor == listOf(joined.selfUserId) } }
            assertTrue(guest.reportPoleReady("song", seekBarrier.barrierGeneration))
            val hr = withTimeout(15000) { host.state.first { !it.barrierActive && it.barrierGeneration == seekBarrier.barrierGeneration && it.barrierStartAt > 0 } }
            val gr = withTimeout(15000) { guest.state.first { !it.barrierActive && it.barrierGeneration == seekBarrier.barrierGeneration && it.barrierStartAt > 0 } }
            assertTrue(hr.isPlaying); assertTrue(gr.isPlaying)
            assertEquals(4000L, hr.position)
            assertEquals(hr.barrierStartAt, gr.barrierStartAt)
            assertEquals(hr.barrierGeneration, gr.barrierGeneration)
            assertTrue(hr.serverRevision > h.serverRevision)
            assertEquals(hr.serverRevision, gr.serverRevision)
            host.sendQueue(listOf(TrackInfo(id = "next", title = "Next")), "Test queue")
            val queueUpdated = withTimeout(15000) { host.state.first { it.queue.any { track -> track.id == "next" } } }
            assertEquals(hr.position, queueUpdated.position, "queue edits must not reset the playback position")
            assertEquals(hr.lastActionServerTime, queueUpdated.lastActionServerTime, "queue edits must not reset the playback clock")
            host.sendPlaybackAction(PlaybackActions.QUEUE_ADD, "", 0L, TrackInfo(id = "extra", title = "Extra"))
            val added = withTimeout(15000) { host.state.first { it.queue.any { track -> track.id == "extra" } } }
            assertEquals("song", added.currentTrack?.id, "adding to the queue must not change the playing track")
            assertEquals(hr.position, added.position)
            assertEquals(hr.lastActionServerTime, added.lastActionServerTime)
            guest.sendChat("Barrier chat check")
            assertEquals("Barrier chat check", withTimeout(15000) { host.state.first { it.chatMessages.isNotEmpty() }.chatMessages.last().text })
        } finally { host.release(); guest.release() }
    }
    @Ignore
    @Test
    fun soloTrackChangeCarriesIntentAtomically() = runBlocking {
        val host = ListenTogetherSession(ListenTogetherClient(
            clientVersion = "PoleMusic-barrier-test",
            userAgent = "PoleMusic isolated integration test",
            serverUrl = { "ws://127.0.0.1:24632/ws" },
            requestedFeatures = listOf("pole_wait_for_all_v3"),
        ))
        try {
            host.connect()
            withTimeout(15000) { host.state.first { it.isConnected } }
            host.createRoom("Host")
            withTimeout(15000) { host.state.first { it.inRoom && it.waitForAll } }
            host.sendPlaybackAction(PlaybackActions.CHANGE_TRACK, "song1", 23000L,
                TrackInfo(id = "song1", title = "Song One"), trackPlayIntent = true)
            val first = withTimeout(15000) { host.state.first { it.barrierActive && it.currentTrack?.id == "song1" && it.barrierGeneration > 0L } }
            assertTrue(host.reportPoleReady("song1", first.barrierGeneration))
            val release = withTimeout(15000) { host.state.first { !it.barrierActive && it.barrierGeneration == first.barrierGeneration && it.barrierStartAt > 0L } }
            assertTrue(release.isPlaying)
            assertEquals(23000L, release.position)
            assertTrue(release.barrierStartAt > (host.serverNow() ?: 0L))
            host.sendPlaybackAction(PlaybackActions.CHANGE_TRACK, "song2", 0L,
                TrackInfo(id = "song2", title = "Song Two"), trackPlayIntent = false)
            val second = withTimeout(15000) { host.state.first { it.barrierActive && it.currentTrack?.id == "song2" && it.barrierGeneration > first.barrierGeneration } }
            assertTrue(host.reportPoleReady("song2", second.barrierGeneration))
            val paused = withTimeout(15000) { host.state.first { !it.barrierActive && it.barrierGeneration == second.barrierGeneration && it.barrierStartAt > 0L } }
            assertFalse(paused.isPlaying)
        } finally { host.release() }
    }

    @Ignore
    @Test
    fun joiningAnAlreadyPlayingRoomRequiresBothToConfirmAgain() = runBlocking {
        fun session() = ListenTogetherSession(ListenTogetherClient(
            clientVersion = "PoleMusic-join-test", userAgent = "PoleMusic isolated test",
            serverUrl = { "ws://127.0.0.1:24632/ws" }, requestedFeatures = listOf("pole_wait_for_all_v3"),
        ))
        val host = session(); val guest = session()
        try {
            host.connect(); guest.connect()
            withTimeout(15000) { host.state.first { it.isConnected } }
            withTimeout(15000) { guest.state.first { it.isConnected } }
            host.createRoom("Host")
            val room = withTimeout(15000) { host.state.first { it.inRoom && it.waitForAll } }
            host.sendPlaybackAction(PlaybackActions.CHANGE_TRACK, "song", 1000L,
                TrackInfo(id = "song", title = "Song"), trackPlayIntent = true)
            val initial = withTimeout(15000) { host.state.first { it.barrierActive && it.barrierGeneration > 0 } }
            host.reportPoleReady("song", initial.barrierGeneration)
            withTimeout(15000) { host.state.first { !it.barrierActive && it.barrierGeneration == initial.barrierGeneration } }
            guest.joinRoom(assertNotNull(room.roomCode), "Guest")
            val request = withTimeout(15000) { host.state.first { it.joinRequests.isNotEmpty() }.joinRequests.first() }
            host.approveJoin(request.userId)
            val joined = withTimeout(15000) { guest.state.first { it.inRoom && it.barrierActive && it.barrierGeneration > initial.barrierGeneration } }
            val waiting = withTimeout(15000) { host.state.first { it.barrierActive && it.barrierGeneration == joined.barrierGeneration && it.waitingFor.size == 2 } }
            assertEquals(waiting.serverRevision, joined.serverRevision)
            assertEquals("song", joined.currentTrack?.id)
            assertFalse(joined.isPlaying)
            host.reportPoleReady("song", joined.barrierGeneration)
            withTimeout(15000) { guest.state.first { it.barrierActive && it.waitingFor == listOf(joined.selfUserId) } }
            assertFalse(host.state.value.isPlaying)
            guest.reportPoleReady("song", joined.barrierGeneration)
            val release = withTimeout(15000) { guest.state.first { !it.barrierActive && it.barrierGeneration == joined.barrierGeneration } }
            assertTrue(release.isPlaying)
        } finally { host.release(); guest.release() }
    }

}
