package com.maxrave.simpmusic.ui.mini_player

/** A display's bounds in desktop logical coordinates, including negative multi-monitor positions. */
internal data class MiniPlayerScreen(val x: Int, val y: Int, val width: Int, val height: Int)

/**
 * A saved floating window must leave a usable area on at least one current display. Display layouts
 * change when monitors are unplugged; stale coordinates must not make the player disappear.
 */
internal fun miniPlayerPositionVisible(
    x: Float,
    y: Float,
    width: Float,
    height: Float,
    screens: List<MiniPlayerScreen>,
): Boolean {
    if (!x.isFinite() || !y.isFinite() || !width.isFinite() || !height.isFinite() || width <= 0f || height <= 0f) return false
    return screens.any { screen ->
        if (screen.width <= 0 || screen.height <= 0) return@any false
        val intersectionWidth = minOf(x + width, screen.x.toFloat() + screen.width) - maxOf(x, screen.x.toFloat())
        val intersectionHeight = minOf(y + height, screen.y.toFloat() + screen.height) - maxOf(y, screen.y.toFloat())
        intersectionWidth >= 48f && intersectionHeight >= 32f
    }
}

internal fun safeMiniPlayerDimension(saved: Float, default: Float, minimum: Float): Float =
    if (saved.isFinite()) saved.coerceIn(minimum, 4000f) else default
