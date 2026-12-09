package com.maxrave.simpmusic.google

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import org.jetbrains.compose.resources.stringResource
import simpmusic.composeapp.generated.resources.*

internal enum class PoleAccountUiError { SIGN_IN, CONNECT, EXPIRED, DISCONNECT, SIGN_OUT, DELETE, DELETE_REVOKE, PROVIDER_CLEAR }

/**
 * Presentational component only; caller owns lifecycle and invokes explicit platform sign-in,
 * authorization and revocation. Not yet mounted in Settings. No credentials enter the UI state.
 */
@Composable
internal fun PoleAccountDialog(
    status: PoleAccountStatus,
    error: PoleAccountUiError?,
    busy: Boolean = false,
    onSignIn: () -> Unit,
    onConnect: () -> Unit,
    onViewPlaylists: () -> Unit,
    onDisconnectAndRevoke: () -> Unit,
    onSignOut: () -> Unit,
    onDeleteAccount: () -> Unit,
    onDismiss: () -> Unit,
) {
    val uriHandler = LocalUriHandler.current
    var confirmingDelete by rememberSaveable { mutableStateOf(false) }
    var confirmingDisconnect by rememberSaveable { mutableStateOf(false) }
    var confirmingSignOut by rememberSaveable { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(Res.string.pole_account_title)) },
        text = {
            Column(modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
                when (status) {
                    PoleAccountStatus.SignedOut -> {
                        Text(stringResource(Res.string.pole_account_description))
                        TextButton(enabled = !busy, onClick = onSignIn) { Text(stringResource(Res.string.pole_account_sign_in)) }
                    }
                    PoleAccountStatus.SigningIn -> {
                        Text(stringResource(Res.string.pole_account_signing_in))
                        CircularProgressIndicator()
                    }
                    is PoleAccountStatus.SignedIn -> {
                        Text(stringResource(Res.string.pole_account_signed_in))
                        if (status.connecting) {
                            Text(stringResource(Res.string.pole_account_connecting))
                            CircularProgressIndicator()
                        } else if (status.playlistsConnected) {
                            Text(stringResource(Res.string.pole_account_connected))
                            TextButton(enabled = !busy, onClick = onViewPlaylists) { Text(stringResource(Res.string.pole_account_view_playlists)) }
                            TextButton(enabled = !busy, onClick = { confirmingDisconnect = true }) { Text(stringResource(Res.string.pole_account_disconnect)) }
                        } else {
                            Text(stringResource(Res.string.pole_account_connect_description))
                            TextButton(enabled = !busy, onClick = onConnect) { Text(stringResource(Res.string.pole_account_connect)) }
                        }
                        TextButton(enabled = !busy, onClick = { confirmingSignOut = true }) { Text(stringResource(Res.string.pole_account_sign_out)) }
                        TextButton(enabled = !busy, onClick = { confirmingDelete = true }) { Text(stringResource(Res.string.pole_account_delete)) }
                    }
                }
                // Available even after sign-out, a failed/canceled consent, or a restart, when
                // the app no longer holds a token that could revoke the Google-side grant.
                Text(stringResource(Res.string.pole_account_session_memory_only))
                Text(stringResource(Res.string.pole_account_permissions_note))
                TextButton(onClick = {
                    runCatching { uriHandler.openUri("https://myaccount.google.com/permissions") }
                }) { Text(stringResource(Res.string.pole_account_manage_google_access)) }
                if (busy && status != PoleAccountStatus.SigningIn && (status !is PoleAccountStatus.SignedIn || !status.connecting)) {
                    CircularProgressIndicator()
                }
                if (error != null) {
                    val message = when (error) {
                        PoleAccountUiError.SIGN_IN -> Res.string.pole_account_error_sign_in
                        PoleAccountUiError.CONNECT -> Res.string.pole_account_error_connect
                        PoleAccountUiError.EXPIRED -> Res.string.pole_account_error_expired
                        PoleAccountUiError.DISCONNECT -> Res.string.pole_account_error_disconnect
                        PoleAccountUiError.SIGN_OUT -> Res.string.pole_account_error_sign_out
                        PoleAccountUiError.DELETE -> Res.string.pole_account_error_delete
                        PoleAccountUiError.DELETE_REVOKE -> Res.string.pole_account_error_delete_revoke
                        PoleAccountUiError.PROVIDER_CLEAR -> Res.string.pole_account_error_provider_clear
                    }
                    Text(stringResource(message), color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(Res.string.ok)) } },
    )
    if (confirmingSignOut) {
        AlertDialog(
            onDismissRequest = { confirmingSignOut = false },
            title = { Text(stringResource(Res.string.pole_account_sign_out)) },
            text = { Text(stringResource(Res.string.pole_account_sign_out_confirm)) },
            confirmButton = { TextButton(onClick = { confirmingSignOut = false; onSignOut() }) { Text(stringResource(Res.string.pole_account_sign_out)) } },
            dismissButton = { TextButton(onClick = { confirmingSignOut = false }) { Text(stringResource(Res.string.cancel)) } },
        )
    }
    if (confirmingDisconnect) {
        AlertDialog(
            onDismissRequest = { confirmingDisconnect = false },
            title = { Text(stringResource(Res.string.pole_account_disconnect)) },
            text = { Text(stringResource(Res.string.pole_account_disconnect_confirm)) },
            confirmButton = {
                TextButton(onClick = { confirmingDisconnect = false; onDisconnectAndRevoke() }) {
                    Text(stringResource(Res.string.pole_account_disconnect))
                }
            },
            dismissButton = { TextButton(onClick = { confirmingDisconnect = false }) { Text(stringResource(Res.string.cancel)) } },
        )
    }
    if (confirmingDelete) {
        AlertDialog(
            onDismissRequest = { confirmingDelete = false },
            title = { Text(stringResource(Res.string.pole_account_delete)) },
            text = { Text(stringResource(Res.string.pole_account_delete_confirm)) },
            confirmButton = {
                TextButton(onClick = { confirmingDelete = false; onDeleteAccount() }) {
                    Text(stringResource(Res.string.pole_account_delete))
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmingDelete = false }) { Text(stringResource(Res.string.cancel)) }
            },
        )
    }
}
