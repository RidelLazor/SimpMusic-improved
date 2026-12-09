package com.maxrave.simpmusic.google

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class PolePlaylistControllerTest {
    private fun playlist(id: String) = YouTubePlaylist(id, "Title $id", 1)
    private fun item(id: String) = YouTubePlaylistItem(id, "Item $id", null)

    @Test fun pagesAndBackRetainLoadedList() = runBlocking {
        val c = PolePlaylistController(
            { token -> if (token == null) YouTubePage(listOf(playlist("a")), "p2") else YouTubePage(listOf(playlist("b")), null) },
            { id, token -> assertEquals("a", id); if (token == null) YouTubePage(listOf(item("x")), "i2") else YouTubePage(listOf(item("y")), null) },
        )
        c.open(); c.loadMore()
        assertEquals(listOf("a", "b"), (c.view.value as PolePlaylistView.Playlists).items.map { it.id })
        c.select("a"); c.loadMore()
        assertEquals(listOf("x", "y"), (c.view.value as PolePlaylistView.Items).items.map { it.id })
        c.back()
        assertEquals(listOf("a", "b"), (c.view.value as PolePlaylistView.Playlists).items.map { it.id })
        c.clear(); assertNull(c.view.value)
    }
    @Test fun failureKeepsExistingPageAndCanRetry() = runBlocking {
        var fail = true
        val c = PolePlaylistController(
            { token -> if (token == null) YouTubePage(listOf(playlist("a")), "p") else if (fail) throw YouTubeReadException() else YouTubePage(listOf(playlist("b")), null) },
            { _, _ -> YouTubePage(emptyList(), null) },
        )
        c.open(); c.loadMore()
        val view = c.view.value as PolePlaylistView.Playlists
        assertEquals(1, view.items.size); assertTrue(view.loadMoreFailed); assertTrue(view.hasMore); assertFalse(view.loadingMore)
        fail = false; c.loadMore()
        assertEquals(2, (c.view.value as PolePlaylistView.Playlists).items.size)
    }
    @Test fun failedInitialPageCanBeRetried() = runBlocking {
        var fail = true
        val c = PolePlaylistController({ _ -> if (fail) throw YouTubeReadException() else YouTubePage(listOf(playlist("a")), null) }, { _, _ -> YouTubePage(emptyList(), null) })
        c.open(); assertSame(PolePlaylistView.Error, c.view.value)
        fail = false; c.retry(); assertEquals("a", (c.view.value as PolePlaylistView.Playlists).items.single().id)
    }
    @Test fun clearDiscardsInFlightPrivateMetadata() = runBlocking {
        val gate = CompletableDeferred<Unit>()
        val c = PolePlaylistController({ _ -> gate.await(); YouTubePage(listOf(playlist("private")), null) }, { _, _ -> YouTubePage(emptyList(), null) })
        val job = async(start = CoroutineStart.UNDISPATCHED) { c.open() }
        c.clear(); gate.complete(Unit); job.await(); assertNull(c.view.value)
    }
    @Test fun backDiscardsLateItemsAndDuplicateLoadIsSuppressed() = runBlocking {
        val gate = CompletableDeferred<Unit>(); var calls = 0
        val c = PolePlaylistController(
            { token -> if (token == null) YouTubePage(listOf(playlist("a")), "p") else { calls++; gate.await(); YouTubePage(emptyList(), null) } },
            { _, _ -> gate.await(); YouTubePage(listOf(item("x")), null) },
        )
        c.open(); val more = async(start = CoroutineStart.UNDISPATCHED) { c.loadMore() }
        c.loadMore(); assertEquals(1, calls)
        val selected = async(start = CoroutineStart.UNDISPATCHED) { c.select("a") }
        c.back(); gate.complete(Unit); more.await(); selected.await()
        assertTrue(c.view.value is PolePlaylistView.Playlists)
        assertEquals(1, (c.view.value as PolePlaylistView.Playlists).items.size)
    }
    @Test fun cancellationResetsLoadingAndDoesNotLeaveSpinner() = runBlocking {
        val gate = CompletableDeferred<Unit>()
        val c = PolePlaylistController({ _ -> gate.await(); YouTubePage(emptyList(), null) }, { _, _ -> YouTubePage(emptyList(), null) })
        val job = async(start = CoroutineStart.UNDISPATCHED) { c.open() }; job.cancelAndJoin()
        assertSame(PolePlaylistView.Error, c.view.value)
    }
    @Test fun repeatedPageTokenDoesNotCreateInfiniteMoreButton() = runBlocking {
        val c = PolePlaylistController({ token -> YouTubePage(listOf(playlist(if (token == null) "a" else "b")), "same") }, { _, _ -> YouTubePage(emptyList(), null) })
        c.open(); c.loadMore(); assertFalse((c.view.value as PolePlaylistView.Playlists).hasMore)
    }
    @Test fun longerPlaylistAndItemTokenCyclesStopWithAnError() = runBlocking {
        val c = PolePlaylistController(
            { token -> YouTubePage(listOf(playlist(token ?: "first")), when (token) { null -> "a"; "a" -> "b"; else -> "a" }) },
            { _, token -> YouTubePage(listOf(item(token ?: "first")), when (token) { null -> "x"; "x" -> "y"; else -> "x" }) },
        )
        c.open(); c.loadMore(); c.loadMore()
        val list = c.view.value as PolePlaylistView.Playlists
        assertFalse(list.hasMore); assertTrue(list.loadMoreFailed); assertEquals(3, list.items.size)
        c.select("first"); c.loadMore(); c.loadMore()
        val items = c.view.value as PolePlaylistView.Items
        assertFalse(items.hasMore); assertTrue(items.loadMoreFailed); assertEquals(3, items.items.size)
        c.back(); c.select("first"); c.loadMore()
        assertTrue((c.view.value as PolePlaylistView.Items).hasMore)
    }
    @Test fun failedPageCanRetrySameTokenWithoutBeingMisclassifiedAsCycle() = runBlocking {
        var fail = true
        val c = PolePlaylistController(
            { token -> if (token == null) YouTubePage(listOf(playlist("a")), "x") else if (fail) throw YouTubeReadException() else YouTubePage(listOf(playlist("b")), "y") },
            { _, _ -> YouTubePage(emptyList(), null) },
        )
        c.open(); c.loadMore(); fail = false; c.loadMore()
        val list = c.view.value as PolePlaylistView.Playlists
        assertTrue(list.hasMore); assertFalse(list.loadMoreFailed); assertEquals(2, list.items.size)
    }

    @Test fun uniquePageTokensAreBounded() = runBlocking {
        var calls = 0
        val c = PolePlaylistController(
            { _ -> calls++; YouTubePage(emptyList(), "page$calls") },
            { _, _ -> YouTubePage(emptyList(), null) },
        )
        c.open(); repeat(1000) { c.loadMore() }
        val list = c.view.value as PolePlaylistView.Playlists
        assertFalse(list.hasMore); assertTrue(list.loadMoreFailed); assertEquals(1001, calls)
        c.loadMore(); assertEquals(1001, calls)
    }

    @Test fun itemLoadFailureCanGoBackOrRetryWithoutLosingPlaylistList() = runBlocking {
        var fail = true
        val c = PolePlaylistController(
            { _ -> YouTubePage(listOf(playlist("a"), playlist("b")), null) },
            { _, _ -> if (fail) throw YouTubeReadException() else YouTubePage(listOf(item("x")), null) },
        )
        c.open(); c.select("a")
        assertEquals("Title a", (c.view.value as PolePlaylistView.ItemError).title)
        c.back()
        assertEquals(listOf("a", "b"), (c.view.value as PolePlaylistView.Playlists).items.map { it.id })
        c.select("a"); fail = false; c.retry()
        assertEquals("x", (c.view.value as PolePlaylistView.Items).items.single().id)
    }
    @Test fun cancelledItemLoadCanGoBack() = runBlocking {
        val gate = CompletableDeferred<Unit>()
        val c = PolePlaylistController(
            { _ -> YouTubePage(listOf(playlist("a")), null) },
            { _, _ -> gate.await(); YouTubePage(emptyList(), null) },
        )
        c.open()
        val job = async(start = CoroutineStart.UNDISPATCHED) { c.select("a") }
        job.cancelAndJoin()
        assertTrue(c.view.value is PolePlaylistView.ItemError)
        c.back(); assertEquals("a", (c.view.value as PolePlaylistView.Playlists).items.single().id)
    }

}
