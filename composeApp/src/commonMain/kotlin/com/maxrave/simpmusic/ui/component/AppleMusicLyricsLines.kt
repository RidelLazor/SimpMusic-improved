package com.maxrave.simpmusic.ui.component

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.maxrave.simpmusic.ui.theme.typo
import kotlin.math.abs

/** Stable, readable lyric tokens and focus treatment shared by player and fullscreen lyrics. */
// A gradual fade keeps nearby lines legible while putting clear emphasis on the sung line.
private const val ACTIVE_LINE_ALPHA = 1f
// Past three lines, keep a small amount of contrast so lyrics remain discoverable.
private const val ALPHA_FALLOFF_PER_LINE = 0.25f
private const val MIN_LINE_ALPHA = 0.25f

// Before the FIRST line is due — an intro, a long instrumental opening — there is no sung line for
// anything to be near, so distance is meaningless and every line is equally "not yet". They are
// dimmed uniformly. It also has to stay readable, since this is exactly when someone
// glances down to see what is coming. One flat value, deliberately not the distance falloff, or
// the top of the sheet would read as the active line by being the brightest thing on it.
private const val PRE_ROLL_LINE_ALPHA = 0.6f

// The unsung REMAINDER of the line currently being sung — "ce" in "dan|ce". It has to be clearly
// grey against the white of words already sung, so the timed highlight remains clear.
// Classic's DimRichPendingColor is LightGray at 60%, far too
// close to white for that.
internal val AppleMusicPendingWordColor = Color(0xFF8E8E8E)

/**
 * Apple sets lyrics far larger than body copy — a line fills most of the width and wraps after a
 * few words, which is what makes the page readable at arm's length while the phone sits on a desk.
 * The app's own headlineLarge is 23sp, sized for list headers rather than for this, so the size is
 * overridden here while the weight and font family still come from the theme.
 */
internal val AppleMusicLyricFontSize = 28.sp
// Taken from AMLL's stylesheet (packages/core/src/styles/lyric-player.module.css) rather than
// measured off a screenshot. Everything there is expressed in `em`, so it scales with whatever
// font size the host picks — these are those ratios resolved against AppleMusicLyricFontSize.
//
//   .lyricLineWrapper { padding: 0.4em <x> }  -> 0.4 * 32 = 12.8dp above AND below each line
//   .lyricMainLine    — no line-height at all -> the browser default, ~1.2em
//
// Note which one is bigger: the leading INSIDE a wrapped line is tighter than the padding between
// two lines, and that is what makes a wrapped lyric read as one thought instead of two.
internal val AppleMusicLyricLineHeight = 34.sp
internal val AppleMusicLyricGap = 20.dp

// Sizing from .lyricSubLine { font-size: max(0.5em, 10px); line-height: 1.5em } plus the flex
// `gap: 0.3em` above it.
//
// Its `opacity: 0.3` is deliberately NOT copied. That rule dresses AMLL's romanisation/ruby row —
// a pronunciation aid you glance at — whereas this row is the TRANSLATION, which the user turned
// on specifically to read. At 0.3 it was unreadable even on the line being sung. It follows the
// line's own colour instead: white-ish while sung, grey with the rest.
internal val AppleMusicSubLineFontSize = 14.sp
internal val AppleMusicSubLineHeight = 21.sp
internal val AppleMusicMainToSubGap = 12.dp

// .lyricLineWrapper { border-radius: 0.25em } plus its :hover / :active background. There is no
// hover on a phone, so the press state takes the more visible of the two (#fff1). Note it is a
// tinted panel behind the WHOLE wrapper — original line and translation together — not a ripple:
// AMLL never uses one, and a ripple centred on a tap point reads as a button press.
// --lyric-line-padding-x: 20px on a narrow viewport. It lives on .lyricLineWrapper in AMLL, i.e.
// on the LINE, not on whatever screen happens to host the list — which is why LyricsView applies
// it itself rather than trusting each caller. FullscreenLyricsSheet passes a bare fillMaxSize(),
// so a caller-supplied gutter would have left the fullscreen sheet's text flush against both
// edges while the Now Playing tab looked right.
internal val AppleMusicLyricPaddingX = 20.dp

internal val AppleMusicLyricCornerRadius = 8.dp
internal val AppleMusicLyricPressedBackground = Color.White.copy(alpha = 0.067f)

// FlowRow lays wrapped words out itself and ignores lineHeight entirely, so the rich-sync path
// needs the same leading expressed as explicit spacing between its rows — and it has to stay
// TIGHTER than AppleMusicLyricGap, for the same reason: rows here are one lyric wrapping, while
// the gap separates two different lyrics. 38sp of leading over the ~37sp a 32sp line occupies
// leaves almost nothing, which matches AMLL letting the default leading stand.
internal val AppleMusicWrappedLineSpacing = 2.dp

// White, like Apple — NOT the Classic renderer's yellow. Slightly under full opacity so the
// translation still reads as secondary to the line it translates.
internal val AppleMusicTranslatedColor = Color.White.copy(alpha = 0.78f)

// A shade under the translation's: on a line carrying original + reading + translation, the
// reading is the one you stop needing once you know the song, so it recedes first.
internal val AppleMusicRomanizedColor = Color.White.copy(alpha = 0.62f)

// The line NOT being sung is grey, full stop — white at reduced opacity is still white on a dark
// page. This is the main signal separating the sung line from the rest.
internal val AppleMusicInactiveLineColor = Color(0xFF9B9B9B)

/**
 * Crisp focus treatment for one lyric line. [distanceFromCurrent] is the signed line distance
 * from the line being sung; nearby context fades gently without being blurred or transformed.
 */
@Composable
fun Modifier.appleMusicLyricFocus(
    distanceFromCurrent: Int,
    hasActiveLine: Boolean = true,
    allLinesCurrent: Boolean = false,
): Modifier {
    // A simple opacity hierarchy keeps context readable without blur layers, hard edges, or
    // platform-dependent clipping. Fade the focus change over a short, predictable interval.
    val distance =
        when {
            distanceFromCurrent < 0 -> abs(distanceFromCurrent) + 1
            else -> distanceFromCurrent
        }
    val targetAlpha =
        when {
            allLinesCurrent -> ACTIVE_LINE_ALPHA
            !hasActiveLine -> PRE_ROLL_LINE_ALPHA
            distanceFromCurrent == 0 -> ACTIVE_LINE_ALPHA
            else -> (1f - distance * ALPHA_FALLOFF_PER_LINE).coerceAtLeast(MIN_LINE_ALPHA)
        }
    val lineAlpha by animateFloatAsState(
        targetValue = targetAlpha,
        animationSpec = tween(260),
        label = "lyricFocusAlpha",
    )
    return this.alpha(lineAlpha)
}

/**
 * One line-synced lyric line, Apple Music style: same size for every line (the Classic renderer
 * swaps headlineLarge/headlineMedium instead), white, aligned to its text direction, with the translation underneath.
 * Focus is applied by the caller through [appleMusicLyricFocus] to the whole line, including its
 * translation.
 */
@Composable
fun AppleMusicLyricsLineItem(
    originalWords: String,
    translatedWords: String?,
    isCurrent: Boolean,
    // Sits between the original and the translation. Shares the sub-line type scale with the
    // translation, since both are secondary to the lyric itself and a second size at this scale
    // would just look like a mistake.
    romanizedWords: String? = null,
    backingWords: String? = null,
    isBacking: Boolean = false,
    hasFollowingBacking: Boolean = false,
    modifier: Modifier = Modifier,
    fontSize: TextUnit = AppleMusicLyricFontSize,
    lineHeight: TextUnit = AppleMusicLyricLineHeight,
) {
    val lyricColor by animateColorAsState(
        targetValue = if (isCurrent) Color.White else AppleMusicInactiveLineColor,
        animationSpec = tween(220),
        label = "lyricLineColor",
    )
    val glowAlpha by animateFloatAsState(
        targetValue = if (isCurrent) 0.20f else 0f,
        animationSpec = tween(220),
        label = "lyricLineGlow",
    )
    val lineGlow =
        if (glowAlpha > 0.01f) {
            Shadow(color = Color.White.copy(alpha = glowAlpha), blurRadius = 8f)
        } else {
            null
        }

    Column(modifier = modifier.fillMaxWidth()) {
        Spacer(modifier = Modifier.height(if (isBacking) 2.dp else AppleMusicLyricGap))
        LyricText(
            text = originalWords,
            modifier = Modifier.fillMaxWidth(),
            color = lyricColor,
            style =
                typo().headlineLarge.copy(
                    fontSize = if (isBacking) 18.sp else fontSize,
                    lineHeight = if (isBacking) 24.sp else lineHeight,
                    shadow = if (isBacking) null else lineGlow,
                ),
        )
        if (backingWords != null) {
            LyricText(text = backingWords, alignmentText = originalWords, modifier = Modifier.fillMaxWidth(),
                style = typo().headlineLarge.copy(fontSize = 18.sp, lineHeight = 24.sp),
                color = lyricColor)
        }
        if (romanizedWords != null) {
            Spacer(modifier = Modifier.height(AppleMusicMainToSubGap))
            LyricText(
                text = romanizedWords,
                alignmentText = originalWords,
                modifier = Modifier.fillMaxWidth(),
                style =
                    typo().bodyMedium.copy(
                        fontSize = AppleMusicSubLineFontSize,
                        lineHeight = AppleMusicSubLineHeight,
                    ),
                // Follows the line's own state exactly as the translation does: readable white-ish
                // on the sung line, the same grey as the lyric everywhere else.
                color = if (isCurrent) AppleMusicRomanizedColor else AppleMusicInactiveLineColor,
            )
        }
        if (translatedWords != null) {
            Spacer(modifier = Modifier.height(AppleMusicMainToSubGap))
            LyricText(
                text = translatedWords,
                alignmentText = originalWords,
                modifier = Modifier.fillMaxWidth(),
                style =
                    typo().bodyMedium.copy(
                        fontSize = AppleMusicSubLineFontSize,
                        lineHeight = AppleMusicSubLineHeight,
                    ),
                // The colour still follows the line's own state; AMLL carries the whole sub-line at
                // a flat 0.3 opacity on top of that, which is applied as a modifier so it composes
                // with appleMusicLyricFocus's own dimming instead of fighting it.
                color = if (isCurrent) AppleMusicTranslatedColor else AppleMusicInactiveLineColor,
            )
        }
        Spacer(modifier = Modifier.height(if (hasFollowingBacking) 0.dp else AppleMusicLyricGap))
    }
}
