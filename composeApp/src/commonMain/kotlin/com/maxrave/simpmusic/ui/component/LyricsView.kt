package com.maxrave.simpmusic.ui.component

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.withInfiniteAnimationFrameNanos
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.maxrave.domain.manager.DataStoreManager
import com.maxrave.domain.data.model.lyrics.RomanizationDictionaryState
import com.maxrave.domain.data.model.lyrics.RomanizationLanguage
import com.maxrave.domain.repository.LyricsRomanizerRepository
import com.maxrave.domain.data.model.metadata.Line
import com.maxrave.simpmusic.ui.screen.player.content.NowPlayingContentActions
import com.maxrave.simpmusic.ui.screen.player.content.NowPlayingContentState
import com.maxrave.simpmusic.ui.screen.player.content.stripRichSyncTimestamps
import org.koin.compose.koinInject
import androidx.navigation.NavController
import com.maxrave.domain.data.model.streams.TimeLine
import com.maxrave.simpmusic.extension.ParsedRichSyncLine
import com.maxrave.simpmusic.extension.animateScrollAndCentralizeItem
import com.maxrave.simpmusic.extension.getScreenSizeInfo
import com.maxrave.simpmusic.extension.parseRichSyncWords
import com.maxrave.simpmusic.extension.richSyncText
import com.maxrave.simpmusic.extension.richSyncDisplayGroups
import com.maxrave.simpmusic.extension.richSyncPieceProgress
import com.maxrave.simpmusic.extension.RichSyncDisplayPiece
import com.maxrave.simpmusic.ui.theme.typo
import com.maxrave.simpmusic.viewModel.NowPlayingScreenData
import com.maxrave.simpmusic.viewModel.SharedViewModel
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.painterResource
import java.text.Bidi
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.sqrt
import kotlin.math.min
import kotlin.math.max

private const val TAG = "LyricsView"

// The interval the player publishes its position on, on BOTH platforms (MediaServiceHandlerImpl
// and JvmMediaPlayerHandlerImpl both tick on `tickIntervalMs`). It is the ceiling on how far the interpolated
// playhead below is allowed to run ahead of the last real tick, so a stalled tick — paused
// playback, a wedged player — can never drift further than the granularity we already live with.
private const val PLAYHEAD_TICK_MS = 50L

/** Convert a lyric timestamp to the player’s 0–100 seek value; null means seeking is unavailable. */
internal fun lyricSeekPercent(startTimeMs: String, totalMs: Long): Float? {
    val start = startTimeMs.toLongOrNull() ?: return null
    if (totalMs <= 0L) return null
    return ((start.toDouble() / totalMs.toDouble()) * 100.0).coerceIn(0.0, 100.0).toFloat()
}


// After a rich-synced line's last fragment has been playing this long, show dots until the
// next line starts. A long held vocal can still be playing: dots and lyrics animate together.
private const val INTERLUDE_MIN_GAP_MS = 3_000L

// Three dots, each owning an equal third of the silence: the first fills over the first third, and
// the row is full exactly as the next line begins.
private const val INTERLUDE_DOT_COUNT = 3
private const val INTERLUDE_DOT = "\u2022"

private const val FOOTER_ALPHA = 0.45f

private const val SUNG_BASE_GLOW_ALPHA = 0.95f
private const val SUNG_BASE_GLOW_EM = 0.26f


// Repeated lyrics palette tokens hoisted to file scope: avoids re-allocating
// the same Color() objects on every recomposition of every line item.
private val DimOriginalColor = Color.LightGray.copy(alpha = 0.35f)
private val DimTranslatedColor = Color(0xFF97971A).copy(alpha = 0.3f)

// A pronunciation guide sits BETWEEN the original and its translation in meaning, so it does the
// same visually: neutral grey rather than the translation's yellow, dimmer than the original it
// belongs to. Two values because the sung line lifts everything on it.
private val DimRomanizedCurrentColor = Color.White.copy(alpha = 0.7f)
private val DimRomanizedColor = Color.LightGray.copy(alpha = 0.3f)
private val DimRichPendingColor = Color.LightGray.copy(alpha = 0.6f)

/**
 * The sheet's lines as they are RENDERED, plus the indices of the dots lines that were inserted
 * into them.
 *
 * One list, one index space. The sung line, focus distance, the scroll target and the
 * translation lookup are all line INDICES, so a display-only list running alongside the real one
 * would leave four call sites quietly disagreeing about which line is which.
 */
internal data class DisplayLines(
    val lines: List<Line>,
    val interludeIndices: Set<Int>,
)

/**
 * Inserts a dots line after a long final fragment, until the next line starts.
 *
 * The inserted line is an ordinary rich-synced [Line] carrying three dots, one timestamp each,
 * dividing the silence into equal thirds. Written as real markup rather than handled by a special
 * case in the renderer: it then goes through the same parser, the same wipe and the same layout as
 * a sung line, which is the only way its dots land on the same baseline and left edge as the words
 * above them.
 *
 * Rich sync only. The dots can overlap the preceding lyric; they do not imply that it has ended.
 */
internal fun buildDisplayLines(
    lines: List<Line>?,
    syncType: String?,
): DisplayLines {
    val source = lines.orEmpty()
    if (syncType != "RICH_SYNCED" || source.size < 2) return DisplayLines(source, emptySet())

    val out = ArrayList<Line>(source.size)
    val inserted = mutableSetOf<Int>()
    source.forEachIndexed { index, line ->
        out += line
        val nextStartMs = source.getOrNull(index + 1)?.startTimeMs?.toLongOrNull() ?: return@forEachIndexed
        // Start the dots three seconds into the last timed fragment, without interrupting
        // its own animation. They run until the next lyric starts, even over a sustained note.
        val lastWordStartMs =
            parseRichSyncWords(line.words, line.startTimeMs, line.endTimeMs)
                ?.words
                ?.lastOrNull()
                ?.startTimeMs
                ?: return@forEachIndexed
        val dotsStartMs = lastWordStartMs + INTERLUDE_MIN_GAP_MS
        if (nextStartMs <= dotsStartMs) return@forEachIndexed
        val interlude = interludeLine(dotsStartMs, nextStartMs) ?: return@forEachIndexed
        inserted += out.size
        out += interlude
    }
    return DisplayLines(out, inserted)
}

/** Null when a timestamp will not fit the `MM:SS.cc` shape the rich-sync parser reads. */
private fun interludeLine(
    startMs: Long,
    endMs: Long,
): Line? {
    val stepMs = (endMs - startMs) / INTERLUDE_DOT_COUNT
    val words =
        buildString {
            repeat(INTERLUDE_DOT_COUNT) { dot ->
                if (dot > 0) append(' ')
                append(richSyncTimestamp(startMs + stepMs * dot) ?: return null)
                append(INTERLUDE_DOT)
            }
        }
    return Line(
        startTimeMs = startMs.toString(),
        endTimeMs = endMs.toString(),
        syllables = null,
        words = words,
    )
}

private fun richSyncTimestamp(ms: Long): String? {
    val centis = ms / 10
    val minutes = centis / 6000
    // The parser's regex reads exactly two digits of minutes, so anything past 99:59 has no
    // spelling here. Only reachable on a track over an hour and a half long.
    if (minutes > 99) return null
    return "<${twoDigits(minutes)}:${twoDigits((centis / 100) % 60)}.${twoDigits(centis % 100)}>"
}

private fun twoDigits(value: Long): String = if (value < 10) "0$value" else value.toString()

internal data class TimedLineIndex(
    val index: Int,
    val startTimeMs: Long,
)

/**
 * Returns the original line index of the last [TimedLineIndex] whose [TimedLineIndex.startTimeMs]
 * is `<= nowMs`. Assumes the receiver is sorted ascending by [TimedLineIndex.startTimeMs].
 *
 * Rules:
 *  - empty list -> -1
 *  - nowMs strictly before the first start time -> -1
 *  - nowMs after the last start time -> the last entry's original index (sticky last line)
 */
internal fun List<TimedLineIndex>.activeIndexAt(nowMs: Long): Int {
    if (isEmpty()) return -1
    if (nowMs < first().startTimeMs) return -1
    // Binary search for the last item whose startTimeMs <= nowMs.
    var lo = 0
    var hi = size - 1
    var ans = -1
    while (lo <= hi) {
        val mid = (lo + hi) ushr 1
        if (this[mid].startTimeMs <= nowMs) {
            ans = mid
            lo = mid + 1
        } else {
            hi = mid - 1
        }
    }
    return if (ans >= 0) this[ans].index else -1
}

/**
 * Builds a [Map] from each ORIGINAL line index to its closest synced translated `words`
 * within [thresholdMs]. Two-pointer over both sorted lists; on ties an earlier translated
 * line (smaller startTimeMs in the sorted list) wins for determinism.
 *
 * Lines with invalid `startTimeMs` on either side are skipped.
 */
private fun buildSyncedTranslatedWordsByLineIndex(
    originalLines: List<com.maxrave.domain.data.model.metadata.Line>,
    translatedLines: List<com.maxrave.domain.data.model.metadata.Line>,
    thresholdMs: Long = 1000L,
): Map<Int, String> {
    if (originalLines.isEmpty() || translatedLines.isEmpty()) return emptyMap()

    // Sort translated entries by start time. We keep the original list order as a
    // tie-breaker via stable sort: the FIRST translated line in the SORTED list wins
    // when the time delta is equal.
    val sortedTranslated =
        translatedLines
            .mapNotNull { line ->
                val ts = line.startTimeMs.toLongOrNull() ?: return@mapNotNull null
                ts to line.words
            }.sortedBy { it.first }

    if (sortedTranslated.isEmpty()) return emptyMap()

    // Original lines paired with their parsed timestamp + original index, sorted by time.
    data class OriginalEntry(val index: Int, val ts: Long)

    val sortedOriginal =
        originalLines
            .mapIndexedNotNull { index, line ->
                val ts = line.startTimeMs.toLongOrNull() ?: return@mapIndexedNotNull null
                OriginalEntry(index, ts)
            }.sortedBy { it.ts }

    if (sortedOriginal.isEmpty()) return emptyMap()

    val result = HashMap<Int, String>(sortedOriginal.size)
    var j = 0
    for (orig in sortedOriginal) {
        // Advance j so that sortedTranslated[j] is the first translated entry with ts >= orig.ts,
        // or the last entry if everything is smaller.
        while (j + 1 < sortedTranslated.size && sortedTranslated[j + 1].first <= orig.ts) {
            j++
        }
        // Candidate window: j and j+1 (the next one), pick whichever is closer.
        val candA = sortedTranslated[j]
        val diffA = abs(candA.first - orig.ts)
        var bestTs = candA.first
        var bestWords = candA.second
        var bestDiff = diffA
        if (j + 1 < sortedTranslated.size) {
            val candB = sortedTranslated[j + 1]
            val diffB = abs(candB.first - orig.ts)
            // Tie-break: prefer earlier (smaller startTimeMs) translated line.
            if (diffB < bestDiff) {
                bestTs = candB.first
                bestWords = candB.second
                bestDiff = diffB
            }
        }
        if (bestDiff < thresholdMs) {
            result[orig.index] = bestWords
            // Suppress unused warning while keeping the chosen ts visible for future tweaks.
            @Suppress("UNUSED_VARIABLE")
            val _bt = bestTs
        }
    }
    return result
}

@Composable
fun LyricsView(
    lyricsData: NowPlayingScreenData.LyricsData,
    timeLine: StateFlow<TimeLine>,
    onLineClick: (Float) -> Unit,
    modifier: Modifier = Modifier,
    showScrollShadows: Boolean = false,
    backgroundColor: Color = Color(0xFF242424),
    // Cinematic focus treatment is used in both the player card and fullscreen lyrics.
    // Immersive only controls fullscreen positioning and size.
    cinematic: Boolean = true,
    immersive: Boolean = false,
    // Optional trailing slot rendered as the LAST list item, so a caller's caption scrolls with
    // the lyrics instead of sitting anchored below them.
    footerContent: (@Composable () -> Unit)? = null,
    dataStoreManager: DataStoreManager = koinInject(),
    romanizer: LyricsRomanizerRepository = koinInject(),
) {
    val listState = rememberLazyListState()
    val sharedViewModel: SharedViewModel = koinInject()
    val nowPlayingScreenData by sharedViewModel.nowPlayingScreenData.collectAsStateWithLifecycle()
    val lyricControllerState by sharedViewModel.controllerState.collectAsStateWithLifecycle()
    val current by timeLine.collectAsStateWithLifecycle()

    // The listener's audio-delay correction, applied HERE rather than to the lyric rows: the rows
    // are cached in Room and shared with the community lyrics database, so a local correction must
    // never be written into them. Reading it at this end also means a change lands on the next
    // frame instead of the next track.
    //
    // SUBTRACTED. Bluetooth buffers, so at player position P the ear is hearing P - offset; that
    // earlier moment is the one the sheet must light up for. Early in a track this can go negative,
    // which the `now <= 0L` guard below already reads as "no line yet" — correct, since in heard
    // time the song has not reached its first line.
    val lyricsOffsetMs by dataStoreManager.lyricsOffsetMs.collectAsStateWithLifecycle(0)

    // The cinematic treatment is shared across player surfaces; keep the stored style as a
    // fallback for any legacy caller that explicitly opts out.
    val lyricsStyle by dataStoreManager.lyricsStyle.collectAsStateWithLifecycle(DataStoreManager.LYRICS_STYLE_CLASSIC)
    val appleStyle = cinematic || immersive || lyricsStyle == DataStoreManager.LYRICS_STYLE_APPLE_MUSIC

    // Read here for the same reason the style is: all four call sites want the user's one choice,
    // so threading it through each of them would be four copies of the same lookup. The stored
    // value is a comma-separated list of enum names; parsing it per RECOMPOSITION would rebuild the
    // set on every frame of the sung-line animation, hence the remember on the raw string.
    val romanizationStored by dataStoreManager.romanizationLanguages.collectAsStateWithLifecycle("")
    val romanizationLanguages =
        remember(romanizationStored) { RomanizationLanguage.parse(romanizationStored) }
    // Lyrics on screen with Japanese selected is when the dictionary pack is needed, so a missing
    // one is fetched from here: after a reinstall that restored a backup the selection is back but
    // the pack is not, and before this only the settings dialog ever started a download. Keyed on
    // the lyrics too, so a failed attempt is tried again on a later song (the repository spaces
    // those retries out).
    LaunchedEffect(romanizationLanguages, lyricsData.lyrics) {
        if (RomanizationLanguage.JAPANESE in romanizationLanguages) romanizer.ensureJapaneseDictionary()
    }
    // A Japanese line read before the pack is on disk comes back null, and the remember on each
    // line would keep that null for as long as the line stays on screen. Keyed on this, the
    // visible lines are read again the moment the pack lands — usually with these lyrics open,
    // since the effect above is what started the download. Derived, so the other state changes
    // (downloading, failed) do not touch the lines at all.
    val japaneseDictionaryState by romanizer.japaneseDictionaryState.collectAsStateWithLifecycle()
    val japaneseDictionaryReady by remember {
        derivedStateOf { japaneseDictionaryState == RomanizationDictionaryState.READY }
    }

    // The lines this sheet actually renders: the sheet's own, plus a dots line inserted into every
    // long silence. Everything below counts indices against THIS list — the sung line, its focus
    // distance, the scroll target and the translation lookup — so the dots line is a line like any
    // other rather than something drawn on top of one.
    val displayLines =
        remember(lyricsData.lyrics.lines, lyricsData.lyrics.syncType) {
            buildDisplayLines(lyricsData.lyrics.lines, lyricsData.lyrics.syncType)
        }

    val timedLineIndexes =
        remember(displayLines, lyricsData.lyrics.syncType) {
            val timed =
                displayLines.lines
                    .mapIndexedNotNull { index, line ->
                        line.startTimeMs.toLongOrNull()?.let { TimedLineIndex(index, it) }
                    }
            // An unsynced sheet still carries a startTimeMs on every line — the literal "0", on all
            // 307 unsynced rows of the author's own library. Those parse perfectly well, so this
            // list came out full of zeros and [activeIndexAt], asked for "the last line at or before
            // now", answered with the LAST LINE OF THE SONG from the first second onward. Every
            // other line then sat at a huge focus distance, leaving the sheet unreadable and the
            // one sharp line parked off the bottom of the screen.
            //
            // Tested on the timestamps rather than on syncType because it is the timestamps the
            // search actually reads: one distinct value cannot order anything, whatever the sheet
            // calls itself. With the list empty, currentLineIndex stays -1, and the renderer's
            // no-active-line branch dims every line uniformly.
            val hasExplicitDuration = displayLines.lines.any { line ->
                val start = line.startTimeMs.toLongOrNull()
                val end = line.endTimeMs.toLongOrNull()
                start != null && end != null && end > start
            }
            if (lyricsData.lyrics.syncType == "UNSYNCED" ||
                (timed.distinctBy { it.startTimeMs }.size <= 1 && !hasExplicitDuration)
            ) {
                emptyList()
            } else {
                timed.sortedBy { it.startTimeMs }
            }
        }

    val currentLineIndex by remember(timedLineIndexes) {
        derivedStateOf {
            val now = current.current - lyricsOffsetMs
            if (now <= 0L) -1 else timedLineIndexes.activeIndexAt(now)
        }
    }

    // Keep older lines active until their explicit end, even after a later line starts.
    // Missing/invalid end times never invent an overlap; the primary line stays sticky.
    val overlappingLineIndexes by remember(displayLines, lyricsData.lyrics.syncType) {
        derivedStateOf {
            val now = current.current - lyricsOffsetMs
            if (now < 0L || lyricsData.lyrics.syncType != "RICH_SYNCED") emptySet() else {
                activeRichLineIndexes(displayLines.lines, now)
            }
        }
    }

    // Read off the SAME list the focus logic built, not off syncType: it is the timestamps that decide
    // whether a line can ever be "the sung one", and [timedLineIndexes] is already empty exactly
    // when they cannot order anything. Every line then renders as the current line — white, fully
    // opaque — because a sheet with no sung line has no line to contrast one against.
    // Distinct from a SYNCED sheet's pre-roll, where currentLineIndex is also -1 but a sung line is
    // on its way and PRE_ROLL_LINE_ALPHA deliberately keeps the page dimmer than it.
    val allLinesCurrent = timedLineIndexes.isEmpty()

    val syncedTranslatedWordsByLineIndex =
        remember(
            displayLines,
            lyricsData.translatedLyrics?.first?.lines,
        ) {
            buildSyncedTranslatedWordsByLineIndex(
                originalLines = displayLines.lines,
                translatedLines = lyricsData.translatedLyrics?.first?.lines.orEmpty(),
                thresholdMs = 1000L,
            )
        }
    // A synthetic dots row must not push the preceding lyric out of view. That lyric
    // keeps its own animation while its timing is active, then stays visible as completed.
    val heldLyricIndex = heldLyricIndexDuringInterlude(currentLineIndex, displayLines.interludeIndices)
    val backingParents = remember(displayLines) {
        displayLines.lines.indices.mapNotNull { index ->
            backingVocalParent(displayLines.lines, index, displayLines.interludeIndices)?.let { index to it }
        }.toMap()
    }
    val backingAnchor = backingParents[currentLineIndex] ?: heldLyricIndex?.let { backingParents[it] }
    val scrollLineIndex = listOfNotNull(heldLyricIndex, overlappingLineIndexes.minOrNull(), backingAnchor).minOrNull() ?: currentLineIndex
    LaunchedEffect(scrollLineIndex, lyricsData.lyrics.syncType) {
        if (scrollLineIndex > -1 &&
            (lyricsData.lyrics.syncType == "LINE_SYNCED" || lyricsData.lyrics.syncType == "RICH_SYNCED")
        ) {
            // Keep the active passage near the visual center without per-row lag or spring offsets.
            listState.animateScrollAndCentralizeItem(scrollLineIndex)
        }
    }

    BoxWithConstraints(modifier = modifier) {
        // Apple keeps the sung line at the TOP even when it is the last line of the song — which
        // is only possible if there is empty space below it to scroll into. Without this tail the
        // list simply runs out of content and the closing lines pile up against the bottom edge,
        // so the final third of every song reads bottom-anchored instead of top-anchored.
        val tailPadding = if (appleStyle) maxHeight * 0.72f else 0.dp
        val immersiveFontSize = if (immersive && maxWidth >= 600.dp) 36.sp else AppleMusicLyricFontSize
        val immersiveLineHeight = if (immersive && maxWidth >= 600.dp) 44.sp else AppleMusicLyricLineHeight
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                top = if (immersive && !allLinesCurrent) maxHeight * 0.35f else 0.dp,
                bottom = tailPadding,
            ),
        ) {
            items(displayLines.lines.size) { index ->
                val line = displayLines.lines.getOrNull(index)
                // A dots line stands for silence, so it has nothing to translate or romanize. Worth
                // saying out loud for the translation: that map matches by TIME, and the silence
                // begins close enough to the line before it that it would otherwise pick up that
                // line's translation and print it under the dots.
                val isInterlude = index in displayLines.interludeIndices
                val isBacking = index in backingParents
                val hasFollowingBacking = backingParents[index + 1] == index
                // Translated lyrics: synced -> precomputed map by line index, unsynced -> by index.
                val translatedWords =
                    when {
                        isInterlude -> null
                        lyricsData.lyrics.syncType == "LINE_SYNCED" || lyricsData.lyrics.syncType == "RICH_SYNCED" ->
                            syncedTranslatedWordsByLineIndex[index]
                        else ->
                            lyricsData.translatedLyrics
                                ?.first
                                ?.lines
                                ?.getOrNull(index)
                                ?.words
                    }

                line?.words?.let { words ->
                    // Signed distance from the line being sung. The shell is the only place that
                    // knows it, and it is the ONLY extra input the Apple Music renderer needs —
                    // which is why the split lives here and not inside the line items.
                    val validEnd = line.endTimeMs.toLongOrNull()?.let { end ->
                        line.startTimeMs.toLongOrNull()?.let { start -> end > start }
                    } == true
                    val isHeldLyric = index == heldLyricIndex
                    val isActiveLine = isHeldLyric || index in overlappingLineIndexes || backingAnchor == index ||
                        (index == currentLineIndex && (overlappingLineIndexes.isEmpty() || !validEnd))
                    val distanceFromCurrent = if (isActiveLine || currentLineIndex < 0) 0 else index - currentLineIndex

                    // Romanization is its OWN row, between the original and the translation, so the
                    // reader can follow the original script and still know how to pronounce it.
                    //
                    // Being a separate row is also what makes rich sync painless: the original
                    // keeps its <mm:ss.xx> markers untouched and goes on lighting up word by word,
                    // while this row is plain static text. It only has to have the markers STRIPPED
                    // before romanizing, or the timestamps themselves would be transliterated.
                    val romanizedWords =
                        if (isInterlude || romanizationLanguages.isEmpty()) {
                            null
                        } else {
                            remember(words, romanizationLanguages, japaneseDictionaryReady) {
                                val source =
                                    if (lyricsData.lyrics.syncType == "RICH_SYNCED") words.stripRichSyncTimestamps() else words
                                romanizer.romanize(source, romanizationLanguages)
                            }
                        }

                    val backingScale by animateFloatAsState(
                        targetValue = if (!isBacking || isActiveLine || allLinesCurrent) 1f else 0.96f,
                        animationSpec = tween(240, easing = FastOutSlowInEasing),
                        label = "backingVocalPop",
                    )
                    // Keep tap-to-seek without a rectangular press or selection overlay.
                    val lineInteraction = remember { MutableInteractionSource() }
                    val displayWords = if (isBacking) backingVocalText(words) ?: words else words
                    val plainParts = if (!isBacking) splitTrailingBackingVocal(displayWords) else null
                    val renderLine: @Composable () -> Unit = {
                        when {
                            // Rich sync: parse and use RichSyncLyricsLineItem
                            lyricsData.lyrics.syncType == "RICH_SYNCED" -> {
                                val parsedLine =
                                    remember(words, line.startTimeMs, line.endTimeMs) {
                                        val result = parseRichSyncWords(words, line.startTimeMs, line.endTimeMs)
                                        if (isBacking && result != null) unwrapRichBackingVocal(result) else result
                                    }

                                if (parsedLine != null) {
                                    // Reused verbatim by BOTH styles: word-by-word highlighting is
                                    // already what Apple does with a rich-synced line, so there is
                                    // nothing to re-implement — only the focus treatment differs,
                                    // and that is applied by the wrapper below.
                                    val split = remember(parsedLine, isBacking) {
                                        if (isBacking) null else splitRichBackingVocal(parsedLine)
                                    }
                                    // The lead and inline backing vocal must share a measured vertical
                                    // layout. renderLine is hosted by a Box; emitting them as siblings
                                    // there draws both at the same origin and overlaps the lyrics.
                                    Column(modifier = Modifier.fillMaxWidth()) {
                                        RichSyncLyricsLineItem(
                                            parsedLine = split?.first ?: parsedLine,
                                            translatedWords = translatedWords,
                                            romanizedWords = romanizedWords,
                                            currentTimeMs = current.current - lyricsOffsetMs,
                                            isCurrent = isActiveLine,
                                            heldAsComplete = isHeldLyric && index !in overlappingLineIndexes,
                                            customFontSize = if (isBacking) 18.sp else if (appleStyle) immersiveFontSize else null,
                                            pendingColorOverride = if (appleStyle) AppleMusicPendingWordColor else null,
                                            translatedColorOverride = if (appleStyle) AppleMusicTranslatedColor else null,
                                            translatedStyleOverride =
                                                if (appleStyle) {
                                                    typo().bodyMedium.copy(
                                                        fontSize = AppleMusicSubLineFontSize,
                                                        lineHeight = AppleMusicSubLineHeight,
                                                    )
                                                } else {
                                                    null
                                                },
                                            customPadding = if (appleStyle) AppleMusicLyricGap else 12.dp,
                                            topPadding = if (isBacking) 2.dp else null,
                                            bottomPadding = if (hasFollowingBacking || split != null) 0.dp else null,
                                            wrappedLineSpacing = if (appleStyle) AppleMusicWrappedLineSpacing else 0.dp,
                                            // Apple takes its click from the wrapper Column below, which
                                            // covers the translation too; a click here as well would put
                                            // a second, smaller target on top of it.
                                            modifier =
                                                if (appleStyle) {
                                                    Modifier
                                                } else {
                                                    Modifier.clickable(interactionSource = lineInteraction, indication = null) {
                                                        lyricSeekPercent(line.startTimeMs, timeLine.value.total)?.let(onLineClick)
                                                    }
                                                },
                                        )
                                        if (split != null) {
                                            val inlineBackingScale by animateFloatAsState(
                                                targetValue = if (isActiveLine && current.current - lyricsOffsetMs >= split.second.words.first().startTimeMs) 1f else 0.96f,
                                                animationSpec = tween(240, easing = FastOutSlowInEasing),
                                                label = "inlineBackingVocalPop",
                                            )
                                            RichSyncLyricsLineItem(
                                                modifier = Modifier.graphicsLayer { scaleX = inlineBackingScale; scaleY = inlineBackingScale },
                                                parsedLine = split.second,
                                                translatedWords = null,
                                                currentTimeMs = current.current - lyricsOffsetMs,
                                                isCurrent = isActiveLine,
                                                customFontSize = 18.sp,
                                                customPadding = if (appleStyle) AppleMusicLyricGap else 12.dp,
                                                topPadding = 2.dp,
                                                    pendingColorOverride = if (appleStyle) AppleMusicPendingWordColor else null,
                                            )
                                        }
                                    }
                                } else if (appleStyle) {
                                    // Parsing failed — fall back to a plain line, but still the
                                    // Apple-shaped one, or a single unparsable line would render
                                    // at a different size than every line around it.
                                    AppleMusicLyricsLineItem(
                                        originalWords = plainParts?.first ?: displayWords,
                                        translatedWords = translatedWords,
                                        backingWords = plainParts?.second,
                                        isBacking = isBacking,
                                        hasFollowingBacking = hasFollowingBacking,
                                        // Same clause as the line-synced branch below, and it has to
                                        // be here too: [allLinesCurrent] already lifts this line's
                                        // opacity to full through appleMusicLyricFocus, so without it
                                        // the line would come out fully opaque in grey ink.
                                        isCurrent = isActiveLine || allLinesCurrent,
                                        romanizedWords = romanizedWords,
                                        fontSize = immersiveFontSize,
                                        lineHeight = immersiveLineHeight,
                                    )
                                } else {
                                    // Fallback to regular line item if parsing fails
                                    LyricsLineItem(
                                        originalWords = plainParts?.first ?: displayWords,
                                        translatedWords = translatedWords,
                                        backingWords = plainParts?.second,
                                        isBacking = isBacking,
                                        hasFollowingBacking = hasFollowingBacking,
                                        isBold = index <= currentLineIndex,
                                        isCurrent = isActiveLine,
                                        romanizedWords = romanizedWords,
                                        modifier =
                                            Modifier
                                                .clickable(interactionSource = lineInteraction, indication = null) {
                                                    lyricSeekPercent(line.startTimeMs, timeLine.value.total)?.let(onLineClick)
                                                },
                                    )
                                }
                            }

                            // Line sync or unsynced
                            appleStyle -> {
                                AppleMusicLyricsLineItem(
                                    originalWords = plainParts?.first ?: displayWords,
                                    translatedWords = translatedWords,
                                    backingWords = plainParts?.second,
                                    isBacking = isBacking,
                                    hasFollowingBacking = hasFollowingBacking,
                                    romanizedWords = romanizedWords,
                                    fontSize = immersiveFontSize,
                                    lineHeight = immersiveLineHeight,
                                    // Strictly the sung line — NOT Classic's `|| syncType != LINE_SYNCED`.
                                    // That clause keys off syncType, which lit every line of a
                                    // LINE_SYNCED sheet too and put two lit lines on screen at once.
                                    // [allLinesCurrent] is the narrow version: it fires only when the
                                    // timestamps genuinely cannot order anything, i.e. an unsynced
                                    // sheet, where every line being current is the wanted result.
                                    isCurrent = isActiveLine || allLinesCurrent,
                                )
                            }

                            // Line sync or unsynced: use existing LyricsLineItem
                            else -> {
                                LyricsLineItem(
                                    originalWords = plainParts?.first ?: displayWords,
                                    translatedWords = translatedWords,
                                    backingWords = plainParts?.second,
                                    isBacking = isBacking,
                                    hasFollowingBacking = hasFollowingBacking,
                                    romanizedWords = romanizedWords,
                                    isBold = index <= currentLineIndex || lyricsData.lyrics.syncType != "LINE_SYNCED",
                                    isCurrent = isActiveLine || lyricsData.lyrics.syncType != "LINE_SYNCED",
                                    modifier =
                                        Modifier
                                            .clickable(
                                                interactionSource = lineInteraction,
                                                indication = null,
                                                enabled = lyricsData.lyrics.syncType == "LINE_SYNCED",
                                            ) {
                                                lyricSeekPercent(line.startTimeMs, timeLine.value.total)?.let(onLineClick)
                                            },
                                )
                            }
                        }
                    }

                    Box(Modifier.graphicsLayer { scaleX = backingScale; scaleY = backingScale }) {
                    if (appleStyle) {
                        // The original line and translation share a tap target, without a box.
                        Column(
                            modifier =
                                Modifier
                                    .clickable(
                                        interactionSource = lineInteraction,
                                        indication = null,
                                        enabled = lyricsData.lyrics.syncType == "LINE_SYNCED" ||
                                            lyricsData.lyrics.syncType == "RICH_SYNCED",
                                    ) {
                                        lyricSeekPercent(line.startTimeMs, timeLine.value.total)?.let(onLineClick)
                                    },
                        ) {
                            // Apply focus to the full-width line wrapper so translations and
                            // romanization follow the original lyric's opacity.
                            Box(
                                modifier =
                                    Modifier
                                        .fillMaxWidth()
                                        .appleMusicLyricFocus(
                                            distanceFromCurrent,
                                            hasActiveLine = currentLineIndex >= 0,
                                            allLinesCurrent = allLinesCurrent,
                                        ),
                            ) {
                                Box(modifier = Modifier.padding(horizontal = AppleMusicLyricPaddingX)) {
                                    renderLine()
                                }
                            }
                        }
                    } else {
                        renderLine()
                    }
                    }
                }
            }
            footerContent?.let { footer ->
                item {
                    if (appleStyle) {
                        // Same gutter as the lyrics, and dimmed. The caption is not part of the
                        // song; it is a note about where the words came from. Keep it legible, not
                        // like a lyric line the reader had lost, and it is meant to stay legible
                        // when someone actually goes looking for it.
                        Box(
                            modifier =
                                Modifier
                                    .padding(horizontal = AppleMusicLyricPaddingX)
                                    .alpha(FOOTER_ALPHA),
                        ) {
                            footer()
                        }
                    } else {
                        footer()
                    }
                }
            }
        }
        ChristmasLyricsOverlay(
            title = nowPlayingScreenData.nowPlayingTitle,
            playing = lyricControllerState.isPlaying,
            modifier = Modifier.fillMaxSize(),
        )
    }
}

@Composable
fun LyricsLineItem(
    originalWords: String,
    translatedWords: String?,
    isBold: Boolean,
    isCurrent: Boolean = false,
    // Between the original and the translation, never in place of either: the point is to read the
    // original script AND know how to say it. Null when romanization is off for this language.
    romanizedWords: String? = null,
    backingWords: String? = null,
    isBacking: Boolean = false,
    hasFollowingBacking: Boolean = false,
    modifier: Modifier = Modifier,
) {
    // Both halves live INSIDE the Crossfade. They did not before: the large one was in here and the
    // small one sat outside behind a plain `if`, so the small one was removed the instant the state
    // flipped while the large one was still fading in — the line appeared to blink out and come
    // back. Overlapped, one fades down as the other fades up.
    //
    // What this does NOT fix, and cannot: the two halves are different FONT SIZES, so they wrap
    // differently, and a Crossfade composes both during the transition — the box takes the taller
    // of the two the moment the transition starts. Re-wrapping is a measurement, and a crossfade
    // only touches opacity.
    Crossfade(targetState = isBold) { bold ->
        Column(
            modifier = modifier,
        ) {
            Spacer(modifier = Modifier.height(if (isBacking) 2.dp else 12.dp))
            LyricText(
                text = originalWords,
                modifier = Modifier.fillMaxWidth(),
                style = if (isBacking) typo().headlineMedium.copy(fontSize = 18.sp) else if (bold) typo().headlineLarge else typo().headlineMedium,
                color = if (bold && isCurrent) androidx.compose.material3.MaterialTheme.colorScheme.onSurface else androidx.compose.material3.MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.82f),
            )
            if (backingWords != null) {
                LyricText(text = backingWords, alignmentText = originalWords, modifier = Modifier.fillMaxWidth(),
                    style = typo().headlineMedium.copy(fontSize = 18.sp), color = if (isCurrent) androidx.compose.material3.MaterialTheme.colorScheme.onSurface else androidx.compose.material3.MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.82f))
            }
            if (romanizedWords != null) {
                LyricText(
                    text = romanizedWords,
                    alignmentText = originalWords,
                    modifier = Modifier.fillMaxWidth(),
                    style = typo().bodyMedium,
                    // Neither the original's white nor the translation's yellow: a reading is a
                    // third KIND of thing, and giving it the translation's colour would read as
                    // two translations stacked.
                    color = if (bold && isCurrent) DimRomanizedCurrentColor else DimRomanizedColor,
                )
            }
            if (translatedWords != null) {
                LyricText(
                    text = translatedWords,
                    alignmentText = originalWords,
                    modifier = Modifier.fillMaxWidth(),
                    style = typo().bodyMedium,
                    color = if (bold && isCurrent) androidx.compose.material3.MaterialTheme.colorScheme.secondary else androidx.compose.material3.MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.9f),
                )
            }
            Spacer(modifier = Modifier.height(if (hasFollowingBacking) 0.dp else 12.dp))
        }
    }
}

/**
 * The playback position, carried forward between the player's 100 ms position ticks so that it
 * advances once per FRAME instead of ten times a second.
 *
 * Rich sync needs this and a line-level sheet does not. Word timings routinely sit tens of
 * milliseconds apart — the parser's own doc example is `<00:16.62> Và <00:16.64> em`, a gap of 20 ms
 * — so several words can begin inside one tick. Picking the sung word straight off the tick jumps
 * over every one of them but the last, and a word that is jumped over skips its visual highlight.
 * This frame-bounded interpolation keeps word changes ordered until the next real playback tick.
 *
 * Returned as [State] rather than as a value on purpose. Reading it during composition would
 * recompose the caller, and every word in the line with it, sixty times a second; feeding a
 * `derivedStateOf` instead means the caller only recomposes when the sung word actually changes.
 *
 * Drift is bounded by [PLAYHEAD_TICK_MS]: while the ticks keep coming this never runs more than one
 * tick ahead, and when they stop — paused playback — it settles one tick ahead and stays there.
 */
@Composable
private fun rememberSmoothPlayhead(
    rawMs: Long,
    enabled: Boolean,
): State<Long> {
    val playhead = remember { mutableLongStateOf(rawMs) }
    LaunchedEffect(rawMs, enabled) {
        if (!enabled) {
            playhead.longValue = rawMs
            return@LaunchedEffect
        }
        // Keyed on rawMs, so the next real tick cancels this loop and restarts it from the truth —
        // the interpolation can accumulate error for at most one tick before being corrected.
        var baseNanos = -1L
        while (true) {
            withInfiniteAnimationFrameNanos { frameNanos ->
                if (baseNanos < 0L) baseNanos = frameNanos
                val elapsedMs = (frameNanos - baseNanos) / 1_000_000L
                playhead.longValue = rawMs + elapsedMs.coerceIn(0L, PLAYHEAD_TICK_MS)
            }
        }
    }
    return playhead
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RichSyncLyricsLineItem(
    parsedLine: ParsedRichSyncLine,
    translatedWords: String?,
    // Static text under a line that lights up word by word. Keeping it out of the FlowRow above is
    // deliberate: the wipe is driven by per-word timings this row does not have and must not fake.
    romanizedWords: String? = null,
    currentTimeMs: Long,
    isCurrent: Boolean,
    heldAsComplete: Boolean = false,
    customFontSize: TextUnit? = null,
    customPadding: Dp = 12.dp,
    topPadding: Dp? = null,
    bottomPadding: Dp? = null,
    pendingColorOverride: Color? = null,
    // Same deal: null keeps Classic's yellow (and its dimmed variant) exactly as it was. Apple
    // renders translations in white, and this is a SHARED composable — hardcoding white here
    // would repaint the Classic style too.
    translatedColorOverride: Color? = null,
    // Null / 1f keep Classic's bodyMedium at full opacity. Apple Music passes AMLL's sub-line
    // ratios (0.5em, 1.5em leading, 0.3 opacity) — again as parameters, because this composable is
    // shared and hardcoding them would resize Classic's translations too.
    translatedStyleOverride: TextStyle? = null,
    // Zero keeps FlowRow's original Arrangement.Center, so Classic wraps exactly as it always has.
    // Apple Music passes real spacing because its lines are large enough to wrap often, and
    // FlowRow ignores the lineHeight that spaces the non-wrapped renderer's lines.
    wrappedLineSpacing: Dp = 0.dp,
    modifier: Modifier = Modifier,
) {
    val playhead = rememberSmoothPlayhead(currentTimeMs, enabled = isCurrent)
    val originalWords = remember(parsedLine.words) { parsedLine.words.richSyncText() }
    val lineDirection = rememberLyricLayoutDirection(originalWords)

    // Remembered on the LINE rather than on the clock. The previous `remember(currentTimeMs, …)`
    // rebuilt this derived state on every tick, which gave away the one thing derivedStateOf is
    // for: it notifies only when the RESULT changes. Keyed this way, the playhead can move sixty
    // times a second inside it while this composable recomposes only when the sung word changes.
    val currentWordIndex by remember(parsedLine.words, isCurrent, heldAsComplete) {
        derivedStateOf {
            if (!isCurrent) return@derivedStateOf -1
            if (heldAsComplete) return@derivedStateOf parsedLine.words.size
            parsedLine.words.indexOfLast { it.startTimeMs <= playhead.value }
        }
    }

    Column(
        modifier = modifier,
    ) {
        Spacer(modifier = Modifier.height(topPadding ?: customPadding))

        // Word order follows the original; subtitles share its edge but keep their own reading direction.
        CompositionLocalProvider(LocalLayoutDirection provides lineDirection) {
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalArrangement =
                    if (wrappedLineSpacing > 0.dp) Arrangement.spacedBy(wrappedLineSpacing) else Arrangement.Center,
            ) {
                // A provider may timestamp an entire phrase as ONE fragment. Split only for
                // layout at real spaces, while every piece retains that fragment's one timing.
                val groups = remember(parsedLine.words) { richSyncDisplayGroups(parsedLine.words) }
                groups.forEach { group ->
                    Row {
                        group.forEach { piece ->
                            val index = piece.timingIndex
                            val wordStartMs = parsedLine.words[index].startTimeMs
                            val nextStartMs = parsedLine.words.getOrNull(index + 1)?.startTimeMs
                            val wordEndMs =
                                nextStartMs
                                    ?: parsedLine.lineEndTimeMs.takeIf { it > wordStartMs && it != Long.MAX_VALUE }
                                    ?: (wordStartMs + 500L)
                            AnimatedWord(
                                word = piece.text,
                                lineDirection = lineDirection,
                                playheadMs = playhead,
                                wordStartTimeMs = wordStartMs,
                                wordEndTimeMs = wordEndMs,
                                isActive = isCurrent && index == currentWordIndex,
                                isPast = isCurrent && index < currentWordIndex,
                                isCurrent = isCurrent,
                                customFontSize = customFontSize,
                                pendingColorOverride = pendingColorOverride,
                            )
                        }
                    }
                }
            }
        }

        if (romanizedWords != null) {
            LyricText(
                text = romanizedWords,
                alignmentText = originalWords,
                modifier = Modifier.fillMaxWidth(),
                style = translatedStyleOverride ?: typo().bodyMedium,
                color = if (isCurrent) DimRomanizedCurrentColor else DimRomanizedColor,
            )
        }

        // Translated lyrics (line-level, no word sync)
        if (translatedWords != null) {
            LyricText(
                text = translatedWords,
                alignmentText = originalWords,
                modifier = Modifier.fillMaxWidth(),
                style = translatedStyleOverride ?: typo().bodyMedium,
                color = translatedColorOverride ?: if (isCurrent) Color.Yellow else DimTranslatedColor,
            )
        }

        Spacer(modifier = Modifier.height(bottomPadding ?: customPadding))
    }
}

@Composable
private fun AnimatedWord(
    word: String,
    lineDirection: LayoutDirection,
    playheadMs: State<Long>,
    wordStartTimeMs: Long,
    wordEndTimeMs: Long,
    isActive: Boolean,
    isPast: Boolean,
    isCurrent: Boolean,
    customFontSize: TextUnit? = null,
    pendingColorOverride: Color? = null,
) {
    // Keep each word as a single shaped text run. Only the active word gets a lightweight reveal
    // clip and soft text shadow—no per-character nodes, glyph transforms, or offscreen glow layers.
    val wordDirection = remember(word, lineDirection) {
        val fallback =
            if (lineDirection == LayoutDirection.Rtl) Bidi.DIRECTION_DEFAULT_RIGHT_TO_LEFT
            else Bidi.DIRECTION_DEFAULT_LEFT_TO_RIGHT
        if (Bidi(word, fallback).baseIsLeftToRight()) TextDirection.Ltr else TextDirection.Rtl
    }
    val style = typo().headlineLarge.copy(
        fontSize = customFontSize ?: typo().headlineLarge.fontSize,
        textDirection = wordDirection,
    )
    val restingColor = pendingColorOverride ?: DimRichPendingColor

    when {
        !isCurrent -> {
            Text(text = word, style = style, color = DimOriginalColor)
            return
        }
        isPast -> {
            Text(text = word, style = style, color = Color.White)
            return
        }
        !isActive -> {
            Text(text = word, style = style, color = restingColor)
            return
        }
    }

    // The frame-interpolated playhead advances only this active word. The wipe follows lyric timing
    // smoothly between player ticks, but remains bounded to the word's own interval.
    val progress by remember(playheadMs, wordStartTimeMs, wordEndTimeMs, isActive, isPast) {
        derivedStateOf {
            val duration = (wordEndTimeMs - wordStartTimeMs).coerceAtLeast(1L)
            ((playheadMs.value - wordStartTimeMs).toFloat() / duration.toFloat()).coerceIn(0f, 1f)
        }
    }
    Box {
        Text(text = word, style = style, color = restingColor)
        Text(
            text = word,
            modifier = Modifier.drawWithContent {
                val edge = size.width * progress
                if (wordDirection == TextDirection.Rtl) {
                    clipRect(left = size.width - edge, right = size.width) { this@drawWithContent.drawContent() }
                } else {
                    clipRect(left = 0f, right = edge) { this@drawWithContent.drawContent() }
                }
            },
            style = style.copy(shadow = Shadow(color = Color.White.copy(alpha = 0.28f), blurRadius = 8f)),
            color = Color.White,
        )
    }
}

/**
 * Android's host for [FullscreenLyricsContent]: the page as a full-height bottom sheet. Desktop
 * hosts the same content in a full-window Popup instead (NowPlayingScreenContent).
 */
@ExperimentalMaterial3Api
@ExperimentalFoundationApi
@Composable
fun FullscreenLyricsSheet(
    sharedViewModel: SharedViewModel,
    navController: NavController,
    color: Color = Color(0xFF242424),
    state: NowPlayingContentState,
    actions: NowPlayingContentActions,
    nowPlayingStyle: String,
    onDismiss: () -> Unit,
) {
    val sheetState =
        rememberModalBottomSheetState(
            skipPartiallyExpanded = true,
        )
    val coroutineScope = rememberCoroutineScope()
    // ModalBottomSheet caps its width at 640dp by default, which would squeeze the two-column
    // landscape layout into a centred strip on a phone turned sideways. Portrait keeps the default.
    val screenInfo = getScreenSizeInfo()
    val isLandscape = screenInfo.wDP > screenInfo.hDP

    ModalBottomSheet(
        onDismissRequest = {
            onDismiss()
        },
        containerColor = Color.Black,
        contentColor = Color.Transparent,
        dragHandle = {},
        scrimColor = Color.Black.copy(alpha = .5f),
        sheetMaxWidth = if (isLandscape) Dp.Unspecified else BottomSheetDefaults.SheetMaxWidth,
        sheetState = sheetState,
        modifier =
            Modifier
                .fillMaxHeight(),
        contentWindowInsets = { WindowInsets(0, 0, 0, 0) },
        shape = RectangleShape,
    ) {
        FullscreenLyricsContent(
            sharedViewModel = sharedViewModel,
            navController = navController,
            color = color,
            state = state,
            actions = actions,
            nowPlayingStyle = nowPlayingStyle,
            // A dismiss the page asks for itself slides the sheet away before it leaves
            // composition, instead of cutting it off mid-screen.
            onDismiss = {
                coroutineScope.launch {
                    sheetState.hide()
                    onDismiss()
                }
            },
        )
    }
}
