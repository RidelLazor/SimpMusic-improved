package com.maxrave.simpmusic.viewModel

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import kotlin.test.Test
import kotlin.test.assertEquals

class LatestLyricsRequestTest {
    @Test
    fun olderProviderFallbackCannotReplaceTheNewerLyrics() = runBlocking {
        val request = LatestLyricsRequest(this)
        val fallbackStarted = CompletableDeferred<Unit>()
        val allowFallback = CompletableDeferred<Unit>()
        val published = mutableListOf<String>()
        request.launch {
            // A failing provider is already trying its fallback when a new request starts.
            fallbackStarted.complete(Unit)
            allowFallback.await()
            published += "old fallback"
        }
        fallbackStarted.await()
        request.launch { published += "new BetterLyrics" }
        yield()
        allowFallback.complete(Unit)
        yield()
        assertEquals(listOf("new BetterLyrics"), published)
        request.cancel()
    }

    @Test
    fun changingTracksCancelsPendingFallback() = runBlocking {
        val request = LatestLyricsRequest(this)
        val started = CompletableDeferred<Unit>()
        val finish = CompletableDeferred<Unit>()
        val published = mutableListOf<String>()
        request.launch {
            started.complete(Unit)
            finish.await()
            published += "old track"
        }
        started.await()
        request.cancel()
        finish.complete(Unit)
        yield()
        assertEquals(emptyList(), published)
    }
}
