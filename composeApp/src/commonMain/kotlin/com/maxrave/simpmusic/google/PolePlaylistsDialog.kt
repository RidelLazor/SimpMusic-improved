package com.maxrave.simpmusic.google

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import org.jetbrains.compose.resources.stringResource
import simpmusic.composeapp.generated.resources.*

/** Metadata only: no playback integration or credential values are exposed in UI state. */
internal sealed interface PolePlaylistView {
    data object Loading : PolePlaylistView
    data object Error : PolePlaylistView
    data class ItemError(val title: String) : PolePlaylistView
    class Playlists(val items: List<YouTubePlaylist>, val hasMore: Boolean, val loadingMore: Boolean, val loadMoreFailed: Boolean = false) : PolePlaylistView
    class Items(val title: String, val items: List<YouTubePlaylistItem>, val hasMore: Boolean, val loadingMore: Boolean, val loadMoreFailed: Boolean = false) : PolePlaylistView
}

/** Presentational component only; paging and callbacks are owned by the application layer. */
@Composable
internal fun PolePlaylistsDialog(
    view: PolePlaylistView,
    onPlaylist: (String) -> Unit,
    onLoadMore: () -> Unit,
    onRetry: () -> Unit,
    onBack: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(when (view) {
            is PolePlaylistView.Items -> view.title
            is PolePlaylistView.ItemError -> view.title
            else -> stringResource(Res.string.pole_playlists_title)
        }) },
        text = {
            when (view) {
                PolePlaylistView.Loading -> Column { Text(stringResource(Res.string.pole_playlists_loading)); CircularProgressIndicator() }
                PolePlaylistView.Error, is PolePlaylistView.ItemError -> Column {
                    Text(stringResource(Res.string.pole_playlists_error), color = MaterialTheme.colorScheme.error)
                    TextButton(onClick = onRetry) { Text(stringResource(Res.string.pole_playlists_retry)) }
                }
                is PolePlaylistView.Playlists -> LazyColumn(modifier = Modifier.fillMaxWidth()) {
                    if (view.items.isEmpty()) item { Text(stringResource(Res.string.pole_playlists_empty)) }
                    items(view.items) { playlist ->
                        Column(Modifier.fillMaxWidth().clickable { onPlaylist(playlist.id) }.padding(vertical = 10.dp)) {
                            Text(playlist.title, style = MaterialTheme.typography.bodyLarge)
                            playlist.itemCount?.let { Text(stringResource(Res.string.pole_playlists_count, it), style = MaterialTheme.typography.bodySmall) }
                        }
                    }
                    if (view.loadMoreFailed) item { Text(stringResource(Res.string.pole_playlists_error), color = MaterialTheme.colorScheme.error) }
                    if (view.hasMore) item { TextButton(enabled = !view.loadingMore, onClick = onLoadMore) { Text(stringResource(Res.string.pole_playlists_load_more)) } }
                }
                is PolePlaylistView.Items -> LazyColumn(modifier = Modifier.fillMaxWidth()) {
                    if (view.items.isEmpty()) item { Text(stringResource(Res.string.pole_playlists_empty)) }
                    items(view.items) { entry ->
                        Column(Modifier.fillMaxWidth().padding(vertical = 10.dp)) {
                            Text(entry.title, style = MaterialTheme.typography.bodyLarge)
                            if (entry.videoId == null) Text(stringResource(Res.string.pole_playlists_unavailable), style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    if (view.loadMoreFailed) item { Text(stringResource(Res.string.pole_playlists_error), color = MaterialTheme.colorScheme.error) }
                    if (view.hasMore) item { TextButton(enabled = !view.loadingMore, onClick = onLoadMore) { Text(stringResource(Res.string.pole_playlists_load_more)) } }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(Res.string.ok)) } },
        dismissButton = if (view is PolePlaylistView.Items || view is PolePlaylistView.ItemError) {
            { TextButton(onClick = onBack) { Text(stringResource(Res.string.pole_playlists_back)) } }
        } else null,
    )
}
