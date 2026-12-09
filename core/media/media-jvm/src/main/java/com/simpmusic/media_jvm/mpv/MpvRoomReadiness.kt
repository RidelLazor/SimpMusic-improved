package com.simpmusic.media_jvm.mpv

import kotlin.math.abs

/**
 * Fail-closed snapshot of native mpv events, separate from UI's optimistic position and
 * adapter READY state. A seek is not ready until mpv restarts and reports its real position
 * and buffered data again. Missing/unavailable properties never count as ready.
 * All methods are safe across mpv's event pump and the service thread.
 */
internal class MpvRoomReadiness {
    private var loaded = false
    private var restarted = false
    private var paused: Boolean? = null
    private var pausedForCache: Boolean? = null
    private var seeking: Boolean? = null
    private var bufferPercent: Int? = null
    private var bufferedMs: Long? = null
    private var positionMs: Long? = null
    private var durationMs: Long? = null

    @Synchronized fun startFile() {
        loaded = false
        restarted = false
        pausedForCache = null
        seeking = null
        bufferPercent = null
        bufferedMs = null
        positionMs = null
        durationMs = null
        // pause persists across loadfile and may not be re-emitted if unchanged.
    }
    @Synchronized fun endFile() { loaded = false; restarted = false }
    @Synchronized fun fileLoaded() { loaded = true }
    @Synchronized fun restart() { restarted = true }
    @Synchronized fun beginSeek() { restarted = false; bufferedMs = null }
    @Synchronized fun setPause(value: Boolean?) { paused = value }
    @Synchronized fun setPausedForCache(value: Boolean?) { pausedForCache = value }
    @Synchronized fun setSeeking(value: Boolean?) { seeking = value }
    @Synchronized fun setBufferPercent(value: Int?) { bufferPercent = value }
    @Synchronized fun setBufferedMs(value: Long?) { bufferedMs = value?.coerceAtLeast(0L) }
    @Synchronized fun setPositionMs(value: Long?) { positionMs = value?.coerceAtLeast(0L) }
    @Synchronized fun setDurationMs(value: Long?) { durationMs = value?.takeIf { it > 0L } }

    @Synchronized fun isPrepared(): Boolean {
        val position = positionMs ?: return false
        val buffered = bufferedMs ?: return false
        if (!loaded || !restarted || paused != true || pausedForCache != false || seeking != false || bufferPercent != 100) return false
        val remaining = durationMs?.let { (it - position).coerceAtLeast(0L) }
        if (remaining != null && remaining == 0L) return false
        val needed = if (remaining != null) minOf(500L, remaining) else 500L
        return buffered >= needed
    }

    @Synchronized fun isReadyAt(expectedPositionMs: Long): Boolean {
        val position = positionMs ?: return false
        return isPrepared() && abs(position - expectedPositionMs) <= 250L
    }
}
