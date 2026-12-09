package org.simpmusic.listentogether

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class RoomStateOrderingTest {
    private val song = TrackInfo(id = "song", title = "Song")
    private val next = TrackInfo(id = "next", title = "Next")
    private fun waiting() = ListenTogetherState(roomCode = "ROOM", waitForAll = true,
        currentTrack = song, barrierActive = true, barrierGeneration = 2, serverRevision = 12,
        position = 3000, waitingFor = listOf("guest"))

    @Test fun activeBarrierKeepsPlayIntentWithoutStartingTheTimeline() {
        val waiting = waiting().applyPoleBarrier(PoleBarrierPayload(trackId = "song", generation = 2,
            active = true, playing = true, position = 3000, revision = 13))
        assertTrue(waiting.barrierPlayIntent)
        assertFalse(waiting.isPlaying)
        val paused = waiting.applyPoleBarrier(PoleBarrierPayload(trackId = "song", generation = 2,
            active = true, playing = false, position = 3000, revision = 14))
        assertFalse(paused.barrierPlayIntent)
        assertFalse(paused.isPlaying)
        assertEquals(paused, paused.applyPoleBarrier(PoleBarrierPayload(trackId = "song", generation = 2,
            active = true, playing = true, position = 3000, revision = 13)))
        val release = paused.applyPoleBarrier(PoleBarrierPayload(trackId = "song", generation = 2,
            active = false, playing = false, position = 3000, revision = 15))
        assertFalse(release.barrierActive)
        assertFalse(release.isPlaying)
    }

    @Test fun staleAndFutureSnapshotsCannotOverwriteAnActiveBarrier() {
        val s = waiting()
        val older = SyncStatePayload(currentTrack = next, isPlaying = true, position = 20_000, revision = 11)
        val newer = older.copy(revision = 13)
        assertEquals(s, s.applySyncSnapshot(older))
        assertEquals(s, s.applySyncSnapshot(newer))
        assertEquals(s, s.applySyncSnapshot(older.copy(revision = 12)))
    }

    @Test fun releaseCannotBeUndoneByAnOlderReadyUpdateOrSnapshot() {
        val active = waiting()
        val released = active.applyPoleBarrier(PoleBarrierPayload(trackId = "song", generation = 2,
            active = false, playing = true, position = 3000, startAt = 20000, revision = 14))
        assertFalse(released.barrierActive)
        assertTrue(released.isPlaying)
        assertEquals(released, released.applyPoleBarrier(PoleBarrierPayload(trackId = "song", generation = 2,
            active = true, waitingFor = listOf("guest"), revision = 13)))
        assertEquals(released, released.applySyncSnapshot(SyncStatePayload(currentTrack = song,
            isPlaying = false, position = 3000, revision = 13)))
        assertEquals(released, released.applyPlaybackUpdate(PlaybackActionPayload(action = PlaybackActions.PAUSE,
            revision = 13, position = 4000)))
        val refreshed = released.applySyncSnapshot(SyncStatePayload(currentTrack = song, isPlaying = true,
            position = 3100, lastUpdate = 20100, revision = 14))
        assertEquals(3100L, refreshed.position)
        assertEquals(20100L, refreshed.lastActionServerTime)
    }

    @Test fun snapshotCannotSkipAnUnseenBarrierOrChangePlaybackState() {
        val released = waiting().applyPoleBarrier(PoleBarrierPayload(trackId = "song", generation = 2,
            active = false, playing = true, position = 3000, startAt = 20000, revision = 14))
        val laterTrack = SyncStatePayload(currentTrack = next, isPlaying = true, position = 0, revision = 16)
        assertEquals(released, released.applySyncSnapshot(laterTrack))
        assertEquals(released, released.applySyncSnapshot(laterTrack.copy(revision = 14)))
        assertEquals(released, released.applySyncSnapshot(laterTrack.copy(currentTrack = song, isPlaying = false, revision = 14)))
    }

    @Test fun rejectsStaleTrackAndOldGenerationAndRequiresRevision() {
        val s = waiting()
        assertEquals(s, s.applyPoleBarrier(PoleBarrierPayload(trackId = "song", generation = 2, revision = 0)))
        assertEquals(s, s.applyPoleBarrier(PoleBarrierPayload(trackId = "next", generation = 3, revision = 13)))
        assertEquals(s, s.applyPoleBarrier(PoleBarrierPayload(trackId = "song", generation = 1, revision = 13)))
        assertEquals(s, s.applyPlaybackUpdate(PlaybackActionPayload(action = PlaybackActions.CHANGE_TRACK,
            trackInfo = next, revision = 11)))
        val changed = s.applyPlaybackUpdate(PlaybackActionPayload(action = PlaybackActions.CHANGE_TRACK,
            trackInfo = next, revision = 13))
        assertEquals("next", changed.currentTrack?.id)
        assertTrue(changed.barrierActive)
        assertEquals(emptyList(), changed.waitingFor)
    }

    @Test fun noUnversionedTransportOrLegacyBufferMessageCanReleaseTheBarrier() {
        val s = waiting()
        assertEquals(s, s.applyPlaybackUpdate(PlaybackActionPayload(action = PlaybackActions.PLAY, revision = 0)))
        assertEquals(s, s.applyPlaybackUpdate(PlaybackActionPayload(action = PlaybackActions.PLAY, revision = 13)))
    }

    @Test fun joinBaselineAcceptsMatchingRevisionBarrier() {
        val baseline = ListenTogetherState(roomCode = "ROOM", waitForAll = true, barrierActive = true,
            currentTrack = song, barrierGeneration = 0, serverRevision = 20)
        val barrier = baseline.applyPoleBarrier(PoleBarrierPayload(trackId = "song", active = true,
            generation = 3, revision = 20, waitingFor = listOf("me")))
        assertEquals(3L, barrier.barrierGeneration)
        assertEquals(listOf("me"), barrier.waitingFor)
    }

    @Test fun legacySnapshotsRemainCompatibleWithoutRevisions() {
        val legacy = ListenTogetherState(roomCode = "ROOM", currentTrack = song)
        val updated = legacy.applySyncSnapshot(SyncStatePayload(currentTrack = next, isPlaying = true, position = 42))
        assertEquals("next", updated.currentTrack?.id)
        assertTrue(updated.isPlaying)
        assertEquals(42L, updated.position)
    }
}
