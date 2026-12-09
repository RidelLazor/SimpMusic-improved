package com.maxrave.simpmusic.google

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * In-memory, read-only playlist navigation. Instantiate for the authenticated UI lifecycle;
 * call clear on dismissal, account change, disconnect, sign-out or destruction. The coordinator
 * also fences responses against access/session changes. This class never retains credentials.
 */
internal class PolePlaylistController(
    private val fetchPlaylists: suspend (String?) -> YouTubePage<YouTubePlaylist>,
    private val fetchItems: suspend (String, String?) -> YouTubePage<YouTubePlaylistItem>,
) {
    constructor(coordinator: PoleAccountCoordinator) : this(coordinator::playlists, coordinator::playlistItems)

    private val mutex = Mutex()
    private var generation = 0L
    private var list: List<YouTubePlaylist> = emptyList()
    private var listNext: String? = null
    private val listSeen = mutableSetOf<String>()
    private var items: List<YouTubePlaylistItem> = emptyList()
    private var itemNext: String? = null
    private val itemSeen = mutableSetOf<String>()
    private var current: YouTubePlaylist? = null
    private val mutableView = MutableStateFlow<PolePlaylistView?>(null)
    val view: StateFlow<PolePlaylistView?> = mutableView.asStateFlow()

    suspend fun clear() = mutex.withLock {
        generation++
        list = emptyList(); listNext = null; listSeen.clear(); items = emptyList(); itemNext = null; itemSeen.clear(); current = null
        mutableView.value = null
    }

    suspend fun open() {
        val op = mutex.withLock {
            generation++
            list = emptyList(); listNext = null; listSeen.clear(); items = emptyList(); itemNext = null; itemSeen.clear(); current = null
            mutableView.value = PolePlaylistView.Loading
            generation
        }
        try {
            val page = fetchPlaylists(null)
            mutex.withLock {
                if (generation == op) {
                    list = page.items.toList(); listNext = page.nextPageToken
                    showList()
                }
            }
        } catch (e: CancellationException) { resetLoading(op); throw e }
        catch (_: Exception) { failInitial(op) }
    }

    suspend fun select(id: String) {
        val pair = mutex.withLock {
            val chosen = list.firstOrNull { it.id == id } ?: return
            generation++
            current = chosen; items = emptyList(); itemNext = null; itemSeen.clear()
            mutableView.value = PolePlaylistView.Loading
            generation to chosen
        }
        try {
            val page = fetchItems(pair.second.id, null)
            mutex.withLock {
                if (generation == pair.first) {
                    items = page.items.toList(); itemNext = page.nextPageToken
                    showItems(pair.second)
                }
            }
        } catch (e: CancellationException) { resetLoading(pair.first); throw e }
        catch (_: Exception) { failInitial(pair.first) }
    }

    /** Retry the failed initial request for the current screen. */
    suspend fun retry() {
        val selected = mutex.withLock {
            if (mutableView.value != PolePlaylistView.Error && mutableView.value !is PolePlaylistView.ItemError) return
            current
        }
        if (selected == null) open() else select(selected.id)
    }

    suspend fun back() = mutex.withLock {
        generation++
        current = null; items = emptyList(); itemNext = null; itemSeen.clear()
        showList()
    }

    suspend fun loadMore() {
        val request = mutex.withLock {
            val currentView = mutableView.value
            when (currentView) {
                is PolePlaylistView.Playlists -> {
                    val token = listNext ?: return
                    if (currentView.loadingMore) return
                    mutableView.value = PolePlaylistView.Playlists(list, true, true)
                    More(generation, token, null)
                }
                is PolePlaylistView.Items -> {
                    val token = itemNext ?: return
                    if (currentView.loadingMore) return
                    val selected = current ?: return
                    mutableView.value = PolePlaylistView.Items(selected.title, items, true, true)
                    More(generation, token, selected)
                }
                else -> return
            }
        }
        try {
            if (request.selected == null) {
                val page = fetchPlaylists(request.token)
                mutex.withLock { if (generation == request.generation) {
                    list = list + page.items
                    listSeen.add(request.token)
                    val blocked = page.nextPageToken != null &&
                        (page.nextPageToken in listSeen || listSeen.size >= MAX_MORE_PAGES)
                    listNext = page.nextPageToken.takeUnless { blocked }
                    showList(failed = blocked)
                } }
            } else {
                val page = fetchItems(request.selected.id, request.token)
                mutex.withLock { if (generation == request.generation) {
                    items = items + page.items
                    itemSeen.add(request.token)
                    val blocked = page.nextPageToken != null &&
                        (page.nextPageToken in itemSeen || itemSeen.size >= MAX_MORE_PAGES)
                    itemNext = page.nextPageToken.takeUnless { blocked }
                    showItems(request.selected, failed = blocked)
                } }
            }
        } catch (e: CancellationException) {
            withContext(NonCancellable) { finishMoreFailure(request) }
            throw e
        } catch (_: Exception) { finishMoreFailure(request) }
    }

    private suspend fun resetLoading(op: Long) = withContext(NonCancellable) {
        mutex.withLock { if (generation == op) mutableView.value = current?.let { PolePlaylistView.ItemError(it.title) } ?: PolePlaylistView.Error }
    }
    private suspend fun failInitial(op: Long) = mutex.withLock {
        if (generation == op) mutableView.value = current?.let { PolePlaylistView.ItemError(it.title) } ?: PolePlaylistView.Error
    }
    private suspend fun finishMoreFailure(request: More) = mutex.withLock {
        if (generation == request.generation) {
            if (request.selected == null) showList(failed = true) else showItems(request.selected, failed = true)
        }
    }
    private fun showList(failed: Boolean = false) {
        mutableView.value = PolePlaylistView.Playlists(list, listNext != null, false, failed)
    }
    private fun showItems(selected: YouTubePlaylist, failed: Boolean = false) {
        mutableView.value = PolePlaylistView.Items(selected.title, items, itemNext != null, false, failed)
    }
    private companion object { const val MAX_MORE_PAGES = 1000 }
    private class More(val generation: Long, val token: String, val selected: YouTubePlaylist?)
}
