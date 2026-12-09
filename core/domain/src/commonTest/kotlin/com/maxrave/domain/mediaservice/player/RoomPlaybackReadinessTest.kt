package com.maxrave.domain.mediaservice.player

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class RoomPlaybackReadinessTest {
    @Test fun bufferMustReachPastPlayhead() {
        assertFalse(hasRoomBufferedAudio(-1, 10_000, 10_000))
        assertFalse(hasRoomBufferedAudio(1_000, 10_000, 1_499))
        assertTrue(hasRoomBufferedAudio(1_000, 10_000, 1_500))
        assertFalse(hasRoomBufferedAudio(1_000, 0, -1))
        assertTrue(hasRoomBufferedAudio(1_000, 0, 1_500))
    }
    @Test fun lastFractionMustBeBufferedAndEndedTrackIsNotReady() {
        assertFalse(hasRoomBufferedAudio(9_800, 10_000, 9_999))
        assertTrue(hasRoomBufferedAudio(9_800, 10_000, 10_000))
        assertFalse(hasRoomBufferedAudio(10_000, 10_000, 10_000))
    }
}
