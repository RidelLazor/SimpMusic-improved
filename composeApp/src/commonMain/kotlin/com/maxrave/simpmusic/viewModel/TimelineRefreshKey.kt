package com.maxrave.simpmusic.viewModel

/** Whether a progress update can skip refreshing duration-dependent lyrics and canvas. */
internal fun sameTimelineRefreshKey(
    previousDuration: Long,
    previousIsLive: Boolean,
    previousTrackId: String?,
    nextDuration: Long,
    nextIsLive: Boolean,
    nextTrackId: String?,
): Boolean =
    previousTrackId == nextTrackId && previousIsLive == nextIsLive &&
        (previousDuration == nextDuration || previousIsLive)
