package com.maxrave.domain.mediaservice.handler

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class RoomGuestEventTest {
    @Test
    fun hostOnlyGuestsCannotControlTheRoomThroughHandlerEvents() {
        listOf(
            PlayerEvent.PlayPause, PlayerEvent.Stop, PlayerEvent.Next, PlayerEvent.Previous,
            PlayerEvent.SkipToPrevious, PlayerEvent.Backward, PlayerEvent.Forward,
            PlayerEvent.Shuffle, PlayerEvent.Repeat, PlayerEvent.UpdateProgress(0.5f),
        ).forEach { assertFalse(isRoomGuestEventAllowed(it), "$it should be blocked") }
    }

    @Test
    fun guestsCanChangeTheirLocalVolumeAndLike() {
        assertTrue(isRoomGuestEventAllowed(PlayerEvent.UpdateVolume(0f)))
        assertTrue(isRoomGuestEventAllowed(PlayerEvent.ToggleLike))
    }
}
