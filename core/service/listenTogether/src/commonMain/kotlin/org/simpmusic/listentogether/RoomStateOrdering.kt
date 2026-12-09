package org.simpmusic.listentogether

/**
 * Strict rooms negotiate v3: every playback mutation and every published barrier
 * view has a room revision. A join/reconnect snapshot establishes a new baseline.
 * Legacy rooms deliberately keep their existing unversioned behavior.
 *
 * A strict sync snapshot cannot represent barrier membership or generation. It
 * must never open, move, or replace an active barrier, even if its revision is
 * newer. The ordered barrier/action frames are the only source of those changes.
 */
internal fun ListenTogetherState.applyPoleBarrier(p: PoleBarrierPayload): ListenTogetherState {
    if (!inRoom || !waitForAll || p.trackId.isBlank() || p.generation <= 0L || p.revision <= 0L ||
        p.revision < serverRevision || currentTrack?.id != p.trackId || p.generation < barrierGeneration) return this
    return copy(
        barrierActive = p.active,
        barrierPlayIntent = p.active && p.playing,
        barrierGeneration = p.generation,
        barrierStartAt = p.startAt,
        serverRevision = p.revision,
        waitingFor = p.waitingFor,
        isPlaying = if (p.active) false else p.playing,
        position = p.position,
        lastActionServerTime = p.startAt,
        lastActionOriginUserId = "",
        members = members.map { it.copy(isBuffering = it.userId in p.waitingFor) },
    )
}

internal fun ListenTogetherState.applySyncSnapshot(p: SyncStatePayload): ListenTogetherState {
    if (!inRoom) return this
    // A snapshot cannot communicate barrier state. A newer snapshot may have
    // been taken after an unseen release or track change, so accepting it could
    // start early or skip the loading barrier. Use it only to refresh the exact
    // already-released revision and same transport state.
    if (waitForAll && (barrierActive || barrierGeneration <= 0L || p.revision != serverRevision ||
            currentTrack?.id != p.currentTrack?.id || isPlaying != p.isPlaying)) return this
    return copy(
        currentTrack = p.currentTrack,
        isPlaying = p.isPlaying,
        position = p.position,
        queue = p.queue,
        lastActionServerTime = p.lastUpdate,
        lastActionOriginUserId = "",
        serverRevision = if (waitForAll) p.revision else serverRevision,
    )
}

internal fun ListenTogetherState.applyPlaybackUpdate(p: PlaybackActionPayload): ListenTogetherState {
    if (!inRoom || (waitForAll && (p.revision <= 0L || p.revision < serverRevision))) return this
    // Server v3 does not emit ordinary play/pause/seek while loading. A
    // mismatched frame must not mutate a frozen timeline or release it.
    if (waitForAll && barrierActive && p.action in listOf(PlaybackActions.PLAY, PlaybackActions.PAUSE, PlaybackActions.SEEK)) return this
    val updatesTimeline = p.action in listOf(
        PlaybackActions.CHANGE_TRACK, PlaybackActions.UPDATE_TRACK,
        PlaybackActions.PLAY, PlaybackActions.PAUSE, PlaybackActions.SEEK,
    )
    return copy(
        currentTrack = if (p.action == PlaybackActions.CHANGE_TRACK || p.action == PlaybackActions.UPDATE_TRACK) p.trackInfo ?: currentTrack else currentTrack,
        isPlaying = when (p.action) {
            PlaybackActions.CHANGE_TRACK -> if (waitForAll) false else isPlaying
            PlaybackActions.PAUSE -> false
            // An action alone cannot release a strict loading barrier.
            PlaybackActions.PLAY -> if (waitForAll && barrierActive) false else true
            else -> isPlaying
        },
        barrierActive = if (waitForAll && p.action == PlaybackActions.CHANGE_TRACK) true else barrierActive,
        barrierPlayIntent = if (waitForAll && p.action == PlaybackActions.CHANGE_TRACK) false else barrierPlayIntent,
        waitingFor = if (waitForAll && p.action == PlaybackActions.CHANGE_TRACK) emptyList() else waitingFor,
        barrierStartAt = when {
            !waitForAll -> barrierStartAt
            p.action == PlaybackActions.CHANGE_TRACK -> 0L
            p.action in listOf(PlaybackActions.PLAY, PlaybackActions.PAUSE, PlaybackActions.SEEK) -> p.serverTime
            else -> barrierStartAt
        },
        position = if (updatesTimeline) p.position else position,
        queue = when (p.action) {
            PlaybackActions.SYNC_QUEUE, PlaybackActions.CHANGE_TRACK, PlaybackActions.QUEUE_ADD,
            PlaybackActions.QUEUE_REMOVE, PlaybackActions.QUEUE_CLEAR -> p.queue
            else -> queue
        },
        lastActionServerTime = if (updatesTimeline) p.serverTime else lastActionServerTime,
        lastActionOriginUserId = p.originUserId,
        serverRevision = if (waitForAll) p.revision else serverRevision,
    )
}
