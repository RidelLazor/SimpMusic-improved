package com.maxrave.simpmusic.google

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal class PoleAccountEntry(val enabled: Boolean, val status: PoleAccountStatus, val open: () -> Unit)

/** Invoke at screen level, not inside a lazy row, so scrolling cannot destroy an active consent flow. */
@Composable
internal fun rememberPoleAccountSettings(): PoleAccountEntry {
    val runtime = PoleAccountRuntime.configured
    if (runtime == null) return remember { PoleAccountEntry(false, PoleAccountStatus.SignedOut) {} }
    val platform = rememberPoleGooglePlatform(runtime.revoker)
    val actions = remember(runtime, platform) { platform?.let { PoleAccountActions(runtime.coordinator, it) } }
    val controller = remember(runtime) { PolePlaylistController(runtime.coordinator) }
    val status by runtime.coordinator.status.collectAsState()
    val playlistView by controller.view.collectAsState()
    val scope = rememberCoroutineScope()
    var accountOpen by remember { mutableStateOf(false) }
    var playlistOpen by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<PoleAccountUiError?>(null) }

    // No playlist metadata should survive a change of account or lost connection. The coordinator
    // independently rejects late responses. Explicit UI dismissal also clears the controller.
    val accountId = (status as? PoleAccountStatus.SignedIn)?.accountId
    val connected = (status as? PoleAccountStatus.SignedIn)?.playlistsConnected == true
    LaunchedEffect(accountId, connected) {
        if (playlistOpen && accountId != null && !connected) {
            // A rejected/expired token requires fresh consent, not automatic grant revocation.
            accountOpen = true
            error = PoleAccountUiError.EXPIRED
        }
        controller.clear()
        playlistOpen = false
    }
    LaunchedEffect(controller) {
        try { awaitCancellation() }
        finally { withContext(NonCancellable) { controller.clear() } }
    }

    fun perform(fallback: PoleAccountUiError, work: suspend () -> PoleAccountUiError?) {
        if (busy) return
        busy = true
        error = null
        scope.launch {
            try { error = work() }
            catch (e: CancellationException) { throw e }
            catch (_: Exception) { error = fallback }
            finally { busy = false }
        }
    }
    if (accountOpen && actions != null) {
        PoleAccountDialog(
            status = status, error = error, busy = busy,
            onSignIn = { perform(PoleAccountUiError.SIGN_IN) { if (actions.signIn()) null else PoleAccountUiError.SIGN_IN } },
            onConnect = { perform(PoleAccountUiError.CONNECT) { if (actions.connectPlaylists()) null else PoleAccountUiError.CONNECT } },
            onViewPlaylists = {
                accountOpen = false; playlistOpen = true
                scope.launch { controller.open() }
            },
            onDisconnectAndRevoke = {
                perform(PoleAccountUiError.DISCONNECT) {
                    controller.clear()
                    if (actions.disconnectPlaylists()) null else PoleAccountUiError.DISCONNECT
                }
            },
            onSignOut = {
                perform(PoleAccountUiError.SIGN_OUT) {
                    controller.clear()
                    val result = actions.signOut()
                    when { !result.serverRevoked -> PoleAccountUiError.SIGN_OUT; !result.providerCleared -> PoleAccountUiError.PROVIDER_CLEAR; else -> null }
                }
            },
            onDeleteAccount = {
                perform(PoleAccountUiError.DELETE) {
                    controller.clear()
                    val result = actions.deleteAccount()
                    when {
                        !result.account.accountDeleted -> PoleAccountUiError.DELETE
                        result.account.googleAccessRevoked != true -> PoleAccountUiError.DELETE_REVOKE
                        !result.providerCleared -> PoleAccountUiError.PROVIDER_CLEAR
                        else -> null
                    }
                }
            },
            onDismiss = { accountOpen = false },
        )
    }
    if (playlistOpen && playlistView != null) {
        PolePlaylistsDialog(
            view = playlistView!!,
            onPlaylist = { id -> scope.launch { controller.select(id) } },
            onLoadMore = { scope.launch { controller.loadMore() } },
            onRetry = { scope.launch { controller.retry() } },
            onBack = { scope.launch { controller.back() } },
            onDismiss = {
                playlistOpen = false; accountOpen = true
                scope.launch { controller.clear() }
            },
        )
    }
    return PoleAccountEntry(actions != null, status) { if (actions != null) accountOpen = true }
}
