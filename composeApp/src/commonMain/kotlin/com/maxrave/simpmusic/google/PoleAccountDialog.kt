package com.maxrave.simpmusic.google

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AlertDialogDefaults
import androidx.compose.material3.BasicAlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.maxrave.simpmusic.ui.theme.typo
import com.maxrave.simpmusic.ui.icon.SimpIcons
import org.jetbrains.compose.resources.stringResource
import simpmusic.composeapp.generated.resources.*

internal enum class PoleAccountUiError { SIGN_IN, CONNECT, EXPIRED, DISCONNECT, SIGN_OUT, DELETE, DELETE_REVOKE, PROVIDER_CLEAR }

@OptIn(ExperimentalMaterial3Api::class)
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

    BasicAlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.wrapContentSize(),
    ) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            tonalElevation = AlertDialogDefaults.TonalElevation,
            shadowElevation = 1.dp,
        ) {
            Column(modifier = Modifier.padding(8.dp)) {
                Box(
                    modifier = Modifier.fillMaxWidth().height(48.dp),
                ) {
                    TextButton(onClick = onDismiss, modifier = Modifier.align(Alignment.CenterStart)) { Text("Close") }
                    Text(
                        stringResource(Res.string.pole_account_title),
                        style = typo().titleMedium,
                        modifier = Modifier.align(Alignment.Center).wrapContentHeight(align = Alignment.CenterVertically).wrapContentWidth(),
                    )
                }

                Column(
                    modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    when (status) {
                        PoleAccountStatus.SignedOut -> {
                            Text(stringResource(Res.string.pole_account_description), style = typo().bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            ActionRow(text = stringResource(Res.string.pole_account_sign_in), enabled = !busy, onClick = onSignIn)
                        }
                        PoleAccountStatus.SigningIn -> {
                            Text(stringResource(Res.string.pole_account_signing_in), style = typo().bodyMedium)
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) { CircularProgressIndicator(modifier = Modifier.size(28.dp)) }
                        }
                        is PoleAccountStatus.AwaitingApproval -> {
                            Text(stringResource(Res.string.pole_account_approval_title), style = typo().titleSmall)
                            Text(stringResource(Res.string.pole_account_approval_description), style = typo().bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(
                                status.prompt.userCode,
                                style = MaterialTheme.typography.headlineMedium,
                                fontFamily = FontFamily.Monospace,
                                modifier = Modifier.fillMaxWidth(),
                                textAlign = TextAlign.Center,
                            )
                            ActionRow(text = stringResource(Res.string.pole_account_open_link), enabled = true, onClick = { runCatching { uriHandler.openUri(status.prompt.verificationUrl) } })
                            Text(status.prompt.verificationUrl, style = typo().bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) { CircularProgressIndicator(modifier = Modifier.size(28.dp)) }
                        }
                        is PoleAccountStatus.SignedIn -> {
                            Text(stringResource(Res.string.pole_account_signed_in), style = typo().bodyMedium)
                            if (status.connecting) {
                                Text(stringResource(Res.string.pole_account_connecting), style = typo().bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) { CircularProgressIndicator(modifier = Modifier.size(28.dp)) }
                            } else if (status.playlistsConnected) {
                                Text(stringResource(Res.string.pole_account_connected), style = typo().bodySmall, color = MaterialTheme.colorScheme.primary)
                                ActionRow(text = stringResource(Res.string.pole_account_view_playlists), enabled = !busy, onClick = onViewPlaylists)
                                ActionRow(text = stringResource(Res.string.pole_account_disconnect), enabled = !busy, onClick = { confirmingDisconnect = true })
                            } else {
                                Text(stringResource(Res.string.pole_account_connect_description), style = typo().bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                ActionRow(text = stringResource(Res.string.pole_account_connect), enabled = !busy, onClick = onConnect)
                            }
                            ActionRow(text = stringResource(Res.string.pole_account_sign_out), enabled = !busy, onClick = { confirmingSignOut = true })
                            ActionRow(text = stringResource(Res.string.pole_account_delete), enabled = !busy, onClick = { confirmingDelete = true }, danger = true)
                        }
                    }

                    if (busy && status != PoleAccountStatus.SigningIn && (status !is PoleAccountStatus.SignedIn || !status.connecting)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) { CircularProgressIndicator(modifier = Modifier.size(24.dp)) }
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
                        Text(stringResource(message), color = MaterialTheme.colorScheme.error, style = typo().bodySmall)
                    }

                    Spacer(Modifier.height(4.dp))
                    Text(stringResource(Res.string.pole_account_session_memory_only), style = typo().bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(stringResource(Res.string.pole_account_permissions_note), style = typo().bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    TextButton(onClick = { runCatching { uriHandler.openUri("https://myaccount.google.com/permissions") } }) {
                        Text(stringResource(Res.string.pole_account_manage_google_access))
                    }
                }
            }
        }
    }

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
            confirmButton = { TextButton(onClick = { confirmingDisconnect = false; onDisconnectAndRevoke() }) { Text(stringResource(Res.string.pole_account_disconnect)) } },
            dismissButton = { TextButton(onClick = { confirmingDisconnect = false }) { Text(stringResource(Res.string.cancel)) } },
        )
    }
    if (confirmingDelete) {
        AlertDialog(
            onDismissRequest = { confirmingDelete = false },
            title = { Text(stringResource(Res.string.pole_account_delete)) },
            text = { Text(stringResource(Res.string.pole_account_delete_confirm)) },
            confirmButton = { TextButton(onClick = { confirmingDelete = false; onDeleteAccount() }) { Text(stringResource(Res.string.pole_account_delete)) } },
            dismissButton = { TextButton(onClick = { confirmingDelete = false }) { Text(stringResource(Res.string.cancel)) } },
        )
    }
}

@Composable
private fun ActionRow(text: String, enabled: Boolean, danger: Boolean = false, onClick: () -> Unit) {
    TextButton(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(
            text,
            modifier = Modifier.fillMaxWidth(),
            textAlign = TextAlign.Start,
            color = when {
                !enabled -> MaterialTheme.colorScheme.onSurfaceVariant
                danger -> MaterialTheme.colorScheme.error
                else -> MaterialTheme.colorScheme.primary
            },
        )
    }
}
