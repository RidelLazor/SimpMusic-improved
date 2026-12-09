package com.maxrave.domain.mediaservice.handler

import com.maxrave.domain.mediaservice.player.canRemoveRoomPlayerItem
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
    fun allGuestsCannotSeekOrSkipButSharedGuestsCanPause() {
        listOf(PlayerEvent.Backward, PlayerEvent.Forward, PlayerEvent.Next, PlayerEvent.Previous,
            PlayerEvent.SkipToPrevious, PlayerEvent.Stop, PlayerEvent.UpdateProgress(0.5f),
            PlayerEvent.Shuffle, PlayerEvent.Repeat)
            .forEach { assertTrue(isRoomGuestTrackEvent(it), "$it must be blocked for every guest") }
        listOf(PlayerEvent.PlayPause, PlayerEvent.UpdateVolume(0.5f), PlayerEvent.ToggleLike)
            .forEach { assertFalse(isRoomGuestTrackEvent(it), "$it is not a direct track or seek action") }
    }

    @Test
    fun guestsCanChangeTheirLocalVolumeAndLike() {
        assertTrue(isRoomGuestEventAllowed(PlayerEvent.UpdateVolume(0f)))
        assertTrue(isRoomGuestEventAllowed(PlayerEvent.ToggleLike))
    }
    @Test fun guestsMayRemoveUpcomingTracksButNotCurrentOrUnknownItems() {
        val queue = listOf("previous", "current", "next", "current")
        assertTrue(canRemoveRoomQueueItem(true, false, queue, "current", 2))
        assertTrue(canRemoveRoomQueueItem(true, false, queue, "current", 0))
        assertFalse(canRemoveRoomQueueItem(true, false, queue, "current", 1))
        assertFalse(canRemoveRoomQueueItem(true, false, queue, "current", 3))
        assertFalse(canRemoveRoomQueueItem(true, false, queue, null, 2))
        assertFalse(canRemoveRoomQueueItem(true, false, queue, "", 2))
        assertFalse(canRemoveRoomQueueItem(true, false, queue, "current", 10))
        assertFalse(canRemoveRoomQueueItem(true, true, queue, "current", 2))
        assertTrue(canRemoveRoomQueueItem(false, false, queue, "current", 1))
    }

    @Test fun playerThreadRemovalRechecksIdentityAndCurrentIndex() {
        val ids = listOf("old", "now", "next")
        assertTrue(canRemoveRoomPlayerItem(ids, 1, 2, "next"))
        assertFalse(canRemoveRoomPlayerItem(ids, 2, 2, "next")) // track advanced before mutation
        assertFalse(canRemoveRoomPlayerItem(ids, 1, 2, "old")) // stale/reordered row
        assertFalse(canRemoveRoomPlayerItem(ids, -1, 2, "next"))
        assertFalse(canRemoveRoomPlayerItem(ids, 1, 9, "next"))
        assertFalse(canRemoveRoomPlayerItem(ids, 1, 2, ""))
    }

}
