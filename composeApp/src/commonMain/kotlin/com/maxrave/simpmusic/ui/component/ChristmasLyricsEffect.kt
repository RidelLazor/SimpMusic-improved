package com.maxrave.simpmusic.ui.component

import androidx.compose.animation.core.withInfiniteAnimationFrameNanos
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.isActive
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Best-effort title matcher for well-known holiday song naming conventions. Uses the track title,
 * not the artist, so a Christmas track by a non-holiday artist is still recognized without
 * turning every track by a holiday artist into a winter scene.
 */
internal fun isChristmasSongTitle(title: String): Boolean {
    val normalized = normalizeHolidayTitle(title)
    if (normalized.isBlank()) return false

    val padded = " $normalized "
    if (HOLIDAY_WORDS.any { " $it " in padded }) return true
    return KNOWN_HOLIDAY_TITLES.any { phrase -> padded.contains(" $phrase ") }
}

private val HOLIDAY_WORDS = setOf("christmas", "xmas", "hanukkah", "hanukah", "chanukah", "kwanzaa")
private val KNOWN_HOLIDAY_TITLES = listOf(
    "all i want for christmas is you",
    "last christmas",
    "white christmas",
    "blue christmas",
    "merry christmas",
    "happy xmas war is over",
    "jingle bells",
    "jingle bell rock",
    "let it snow",
    "santa baby",
    "santa tell me",
    "mistletoe",
    "holly jolly christmas",
    "have yourself a merry little christmas",
    "rockin around the christmas tree",
    "rocking around the christmas tree",
    "its beginning to look a lot like christmas",
    "rudolph the red nosed reindeer",
    "frosty the snowman",
    "silver bells",
    "sleigh ride",
    "carol of the bells",
    "silent night",
    "o holy night",
    "deck the halls",
    "the christmas song",
    "feliz navidad",
    "little drummer boy",
    "do they know its christmas",
    "step into christmas",
    "underneath the tree",
    "christmas wrapping",
    "fairytale of new york",
    "please come home for christmas",
    "run rudolph run",
    "merry xmas everybody",
    "wonderful christmastime",
    "its the most wonderful time of the year",
).map(::normalizeHolidayTitle)

private fun normalizeHolidayTitle(value: String): String = buildString(value.length) {
    var previousWasSpace = true
    value.lowercase().forEach { ch ->
        if (ch in 'a'..'z' || ch in '0'..'9') {
            append(ch)
            previousWasSpace = false
        } else if (!previousWasSpace) {
            append(' ')
            previousWasSpace = true
        }
    }
}.trim()

/** A low-contrast, non-interactive snowfall layer for lyric pages. */
@Composable
internal fun ChristmasLyricsOverlay(
    title: String,
    playing: Boolean,
    modifier: Modifier = Modifier,
) {
    val isChristmas = remember(title) { isChristmasSongTitle(title) }
    if (!isChristmas) return

    val density = LocalDensity.current.density
    var phase by remember(title) { mutableFloatStateOf(0f) }
    LaunchedEffect(title, playing) {
        if (!playing) return@LaunchedEffect
        var previousFrame = 0L
        while (isActive) {
            withInfiniteAnimationFrameNanos { frame ->
                if (previousFrame != 0L) {
                    val deltaSeconds = (frame - previousFrame).coerceAtLeast(0L) / 1_000_000_000f
                    phase = (phase + deltaSeconds / SNOW_CYCLE_SECONDS) % 1f
                }
                previousFrame = frame
            }
        }
    }

    Canvas(modifier = modifier.fillMaxSize()) {
        // Only draw the flakes. A previous edge wash painted a hard-edged rectangle over the
        // lyric pane; leaving the canvas transparent keeps the artwork and text unobscured.
        for (index in 0 until FLAKE_COUNT) {
            val seed = index * GOLDEN_RATIO_FRACTION
            // Keep the seasonal detail in the outer gutters, away from the lyric text column.
            val laneWidth = size.width * 0.055f
            val lanePosition = (seed * 1.73f) % 1f
            val xBase =
                if (index % 2 == 0) lanePosition * laneWidth
                else size.width - laneWidth + lanePosition * laneWidth
            val speed = 0.28f + (index % 5) * 0.035f
            val y = ((seed + phase * speed) % 1f) * size.height
            val sway = sin((phase * 2f * PI.toFloat() + index) * 0.65f) * 2f * density
            val center = Offset((xBase + sway).coerceIn(0f, size.width), y)
            val isSnowflake = index % 3 == 0
            val radius = if (isSnowflake) (1.8f + (index % 2) * 0.35f) * density else (0.65f + (index % 3) * 0.12f) * density
            val alpha = if (isSnowflake) 0.14f else 0.10f
            val ink = ICE.copy(alpha = alpha)

            if (isSnowflake) {
                drawSnowflake(center = center, radius = radius, color = ink, rotation = (index % 6) * 0.13f)
            } else {
                drawCircle(color = ink, radius = radius, center = center)
            }
        }
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawSnowflake(
    center: Offset,
    radius: Float,
    color: Color,
    rotation: Float,
) {
    val arm = radius * 2.15f
    val spokeWidth = 1.05.dp.toPx()
    for (spoke in 0 until 3) {
        val angle = rotation + spoke * PI.toFloat() / 3f
        val direction = Offset(cos(angle), sin(angle))
        drawLine(
            color = color,
            start = center - direction * arm,
            end = center + direction * arm,
            strokeWidth = spokeWidth,
            cap = androidx.compose.ui.graphics.StrokeCap.Round,
        )
        val perpendicular = Offset(-direction.y, direction.x)
        for (side in listOf(-1f, 1f)) {
            val branchPoint = center + direction * (arm * 0.63f * side)
            val back = direction * (-arm * 0.22f * side)
            val branch = perpendicular * (arm * 0.23f)
            drawLine(color, branchPoint, branchPoint + back + branch, spokeWidth, cap = androidx.compose.ui.graphics.StrokeCap.Round)
            drawLine(color, branchPoint, branchPoint + back - branch, spokeWidth, cap = androidx.compose.ui.graphics.StrokeCap.Round)
        }
    }
}

private const val FLAKE_COUNT = 10
private const val SNOW_CYCLE_SECONDS = 22f
private const val GOLDEN_RATIO_FRACTION = 0.6180339f
private val ICE = Color(0xFFEAF8FF)
