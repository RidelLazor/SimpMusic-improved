package com.maxrave.simpmusic.viewModel

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class TimelineRefreshKeyTest {
    @Test fun progressTicksDoNotRefreshTrackMetadata() {
        assertTrue(sameTimelineRefreshKey(1000, false, "track", 1000, false, "track"))
        assertFalse(sameTimelineRefreshKey(1000, false, "track", 2000, false, "track"))
        assertFalse(sameTimelineRefreshKey(1000, false, "track", 1000, false, "next"))
    }

    @Test fun liveWindowGrowthIsNotANewDuration() {
        assertTrue(sameTimelineRefreshKey(1000, true, "live", 2000, true, "live"))
        assertFalse(sameTimelineRefreshKey(1000, true, "live", 2000, false, "live"))
        assertFalse(sameTimelineRefreshKey(1000, true, "live", 1000, false, "live"))
        assertFalse(sameTimelineRefreshKey(1000, true, "live", 2000, true, "other"))
    }

    @Test fun keysDoNotCollideWhenNumbersAndIdsJoinToTheSameString() {
        assertFalse(sameTimelineRefreshKey(12, false, "34", 123, false, "4"))
    }
}
