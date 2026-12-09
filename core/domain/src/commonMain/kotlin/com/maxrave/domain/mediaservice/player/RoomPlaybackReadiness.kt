package com.maxrave.domain.mediaservice.player

/**
 * Conservative buffer check for a paused synchronized-room player. The player's
 * own buffered end must be at least half a second ahead, or cover the remaining
 * part of a short track. Unknown positions and an already-ended track fail closed.
 */
fun hasRoomBufferedAudio(positionMs: Long, durationMs: Long, bufferedEndMs: Long): Boolean {
    if (positionMs < 0L || bufferedEndMs < positionMs) return false
    val remaining = if (durationMs > 0L) (durationMs - positionMs).coerceAtLeast(0L) else null
    if (remaining == 0L) return false
    val needed = remaining?.coerceAtMost(500L) ?: 500L
    return bufferedEndMs - positionMs >= needed
}
