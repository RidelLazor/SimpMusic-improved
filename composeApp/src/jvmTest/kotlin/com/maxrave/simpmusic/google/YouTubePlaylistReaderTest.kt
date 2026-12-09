package com.maxrave.simpmusic.google

import kotlin.coroutines.Continuation
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.coroutines.startCoroutine
import org.junit.Assert.*
import org.junit.Test

class YouTubePlaylistReaderTest {
    private fun <T> run(block: suspend () -> T): T {
        var result: Result<T>? = null
        block.startCoroutine(object : Continuation<T> {
            override val context = EmptyCoroutineContext
            override fun resumeWith(value: Result<T>) { result = value }
        })
        return result!!.getOrThrow() // test transport completes synchronously
    }
    @Test fun ownedPlaylistsAndPaginationUseReadonlyEndpoint() {
        val reader = YouTubePlaylistReader { resource, p, bearer ->
            assertEquals(YouTubeResource.PLAYLISTS, resource)
            assertEquals("true", p["mine"]); assertEquals("50", p["maxResults"])
            assertEquals("previous-page", p["pageToken"]); assertEquals("access-token", bearer)
            YouTubeReadResponse(200, """{"nextPageToken":"next-page","items":[{"id":"PL1","snippet":{"title":"My songs"},"contentDetails":{"itemCount":2}},{"id":"bad"}]}""")
        }
        val page = run { reader.playlists(BoundYouTubeAccess.fromVerified("test-account", "access-token"), "previous-page") }
        assertEquals("next-page", page.nextPageToken); assertEquals(1, page.items.size)
        assertEquals("PL1", page.items[0].id); assertEquals("My songs", page.items[0].title); assertEquals(2, page.items[0].itemCount)
    }
    @Test fun playlistItemsPreserveUnavailableEntries() {
        val reader = YouTubePlaylistReader { resource, p, _ ->
            assertEquals(YouTubeResource.PLAYLIST_ITEMS, resource); assertEquals("PL1", p["playlistId"])
            YouTubeReadResponse(200, """{"items":[{"id":"I1","snippet":{"title":"Song"},"contentDetails":{"videoId":"vid"}},{"id":"I2","snippet":{"title":"Deleted video"}}]}""")
        }
        val page = run { reader.playlistItems(BoundYouTubeAccess.fromVerified("test-account", "access-token"), "PL1") }
        assertEquals(2, page.items.size); assertEquals("vid", page.items[0].videoId)
        assertNull(page.items[1].videoId); assertNull(page.nextPageToken)
        assertFalse(page.items[0].toString().contains("Song"))
    }
    @Test fun failureDoesNotExposeApiResponse() {
        for (response in listOf(YouTubeReadResponse(403,"private-content"), YouTubeReadResponse(200,"private-content"))) {
            try { run { YouTubePlaylistReader { _, _, _ -> response }.playlists(BoundYouTubeAccess.fromVerified("test-account", "token")) }; fail("expected failure") }
            catch (e: YouTubeReadException) { assertFalse(e.toString().contains("private-content")) }
        }
    }
    @Test fun invalidInputsNeverReachTransport() {
        val reader = YouTubePlaylistReader { _, _, _ -> fail("transport must not run"); YouTubeReadResponse(200,"{}") }
        try { run { reader.playlists(BoundYouTubeAccess.fromVerified("test-account", "bad token")) }; fail("expected rejection") } catch (_: IllegalArgumentException) { }
        try { run { reader.playlistItems(BoundYouTubeAccess.fromVerified("test-account", "token"), "") }; fail("expected rejection") } catch (_: IllegalArgumentException) { }
        try { run { reader.playlists(BoundYouTubeAccess.fromVerified("test-account", "token"), " ") }; fail("expected rejection") } catch (_: IllegalArgumentException) { }
    }
}
