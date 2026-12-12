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
import androidx.compose.ui.graphics.drawscope.Stroke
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
        // The faint edge wash suggests cold glass without dimming or tinting the lyric ink.
        drawRect(
            brush = androidx.compose.ui.graphics.Brush.verticalGradient(
                0f to ICE.copy(alpha = 0.16f),
                0.18f to Color.Transparent,
                0.82f to Color.Transparent,
                1f to ICE.copy(alpha = 0.17f),
                startY = 0f,
                endY = size.height,
            ),
        )

        for (index in 0 until FLAKE_COUNT) {
            val seed = index * GOLDEN_RATIO_FRACTION
            val xBase = ((seed * 1.73f) % 1f) * size.width
            val y = ((seed + phase * (0.45f + (index % 5) * 0.09f)) % 1f) * size.height
            val sway = sin((phase * 2f * PI.toFloat() + index) * 0.9f) * (8f + (index % 4) * 4f)
            // Values are density-scaled: the first pass drew 1–3 *pixels*, which vanished at
            // normal desktop viewing distance. Larger layered flakes now read as snowfall while
            // remaining translucent enough to keep the words clear.
            val radiusDp = if (index % 4 == 0) 4.2f + (index % 3) * 1.2f else 2.1f + (index % 4) * 0.6f
            val radius = radiusDp * density
            val alpha = if (index % 4 == 0) 0.52f + (index % 3) * 0.08f else 0.30f + (index % 3) * 0.08f
            val center = Offset((xBase + sway).coerceIn(0f, size.width), y)
            drawCircle(ICE.copy(alpha = alpha), radius = radius, center = center)

            if (index % 4 == 0) {
                val arm = radius * 2.4f
                for (armIndex in 0 until 3) {
                    val angle = armIndex * PI.toFloat() / 3f
                    val dx = cos(angle) * arm
                    val dy = sin(angle) * arm
                    drawLine(ICE.copy(alpha = alpha * 0.75f), center - Offset(dx, dy), center + Offset(dx, dy), strokeWidth = 1.05.dp.toPx(), cap = androidx.compose.ui.graphics.StrokeCap.Round)
                }
                drawCircle(ICE.copy(alpha = alpha * 0.5f), radius = arm * 1.2f, center = center, style = Stroke(width = 0.45.dp.toPx()))
            }
        }
    }
}

private const val FLAKE_COUNT = 44
private const val SNOW_CYCLE_SECONDS = 16f
private const val GOLDEN_RATIO_FRACTION = 0.6180339f
private val ICE = Color(0xFFBDEBFF)
