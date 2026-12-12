package com.maxrave.simpmusic.google

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import coil3.compose.LocalPlatformContext
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import coil3.request.crossfade
import com.maxrave.simpmusic.ui.component.ActionButton
import com.maxrave.simpmusic.ui.icon.LibraryMusic
import com.maxrave.simpmusic.ui.icon.Close
import com.maxrave.simpmusic.ui.icon.Delete
import com.maxrave.simpmusic.ui.icon.OpenInNew
import com.maxrave.simpmusic.ui.icon.Logout
import com.maxrave.simpmusic.ui.icon.PeopleAlt
import com.maxrave.simpmusic.ui.icon.PlaylistAdd
import com.maxrave.simpmusic.ui.icon.SimpIcons
import com.maxrave.simpmusic.ui.theme.typo
import org.jetbrains.compose.resources.stringResource
import simpmusic.composeapp.generated.resources.Res
import simpmusic.composeapp.generated.resources.cancel
import simpmusic.composeapp.generated.resources.pole_account_approval_description
import simpmusic.composeapp.generated.resources.pole_account_approval_title
import simpmusic.composeapp.generated.resources.pole_account_connect
import simpmusic.composeapp.generated.resources.pole_account_connect_description
import simpmusic.composeapp.generated.resources.pole_account_connected
import simpmusic.composeapp.generated.resources.pole_account_connecting
import simpmusic.composeapp.generated.resources.pole_account_delete
import simpmusic.composeapp.generated.resources.pole_account_delete_confirm
import simpmusic.composeapp.generated.resources.pole_account_description
import simpmusic.composeapp.generated.resources.pole_account_disconnect
import simpmusic.composeapp.generated.resources.pole_account_disconnect_confirm
import simpmusic.composeapp.generated.resources.pole_account_error_connect
import simpmusic.composeapp.generated.resources.pole_account_error_delete
import simpmusic.composeapp.generated.resources.pole_account_error_delete_revoke
import simpmusic.composeapp.generated.resources.pole_account_error_disconnect
import simpmusic.composeapp.generated.resources.pole_account_error_expired
import simpmusic.composeapp.generated.resources.pole_account_error_provider_clear
import simpmusic.composeapp.generated.resources.pole_account_error_sign_in
import simpmusic.composeapp.generated.resources.pole_account_error_sign_out
import simpmusic.composeapp.generated.resources.pole_account_manage_google_access
import simpmusic.composeapp.generated.resources.pole_account_open_link
import simpmusic.composeapp.generated.resources.pole_account_permissions_note
import simpmusic.composeapp.generated.resources.pole_account_session_memory_only
import simpmusic.composeapp.generated.resources.pole_account_sign_in
import simpmusic.composeapp.generated.resources.pole_account_sign_out
import simpmusic.composeapp.generated.resources.pole_account_sign_out_confirm
import simpmusic.composeapp.generated.resources.pole_account_signed_in
import simpmusic.composeapp.generated.resources.pole_account_signing_in
import simpmusic.composeapp.generated.resources.pole_account_title
import simpmusic.composeapp.generated.resources.pole_account_view_playlists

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

    val showGoogleAccessLink =
        status is PoleAccountStatus.SignedIn ||
            error == PoleAccountUiError.CONNECT ||
            error == PoleAccountUiError.DELETE_REVOKE ||
            error == PoleAccountUiError.DISCONNECT ||
            error == PoleAccountUiError.DELETE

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
            LazyColumn(modifier = Modifier.padding(8.dp)) {
                item {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp),
                    ) {
                        IconButton(
                            onClick = onDismiss,
                            colors = IconButtonDefaults.iconButtonColors().copy(
                                contentColor = MaterialTheme.colorScheme.onSurface,
                            ),
                            modifier = Modifier
                                .align(Alignment.CenterStart)
                                .fillMaxHeight(),
                        ) {
                            Icon(SimpIcons.Close, null, tint = MaterialTheme.colorScheme.onSurface)
                        }
                        Text(
                            stringResource(Res.string.pole_account_title),
                            style = typo().titleMedium,
                            modifier = Modifier
                                .align(Alignment.Center)
                                .wrapContentHeight(align = Alignment.CenterVertically)
                                .wrapContentWidth(),
                        )
                    }
                }

                when (status) {
                    PoleAccountStatus.SignedOut -> {
                        item {
                            Text(
                                text = stringResource(Res.string.pole_account_description),
                                style = typo().bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                                modifier = Modifier
                                    .padding(horizontal = 20.dp, vertical = 12.dp)
                                    .fillMaxWidth(),
                            )
                        }
                    }

                    PoleAccountStatus.SigningIn -> {
                        item {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 20.dp, vertical = 16.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Text(
                                    text = stringResource(Res.string.pole_account_signing_in),
                                    style = typo().bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center,
                                )
                                CircularProgressIndicator(modifier = Modifier.size(28.dp))
                            }
                        }
                    }

                    is PoleAccountStatus.AwaitingApproval -> {
                        item {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 20.dp, vertical = 12.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                Text(
                                    text = stringResource(Res.string.pole_account_approval_title),
                                    style = typo().titleSmall,
                                    textAlign = TextAlign.Center,
                                )
                                Text(
                                    text = stringResource(Res.string.pole_account_approval_description),
                                    style = typo().bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center,
                                )
                                Surface(
                                    shape = MaterialTheme.shapes.medium,
                                    color = MaterialTheme.colorScheme.surfaceContainer,
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Text(
                                        text = status.prompt.userCode,
                                        style = MaterialTheme.typography.headlineMedium,
                                        fontFamily = FontFamily.Monospace,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 16.dp, vertical = 14.dp),
                                        textAlign = TextAlign.Center,
                                    )
                                }
                                Text(
                                    text = status.prompt.verificationUrl,
                                    style = typo().bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center,
                                )
                                CircularProgressIndicator(modifier = Modifier.size(24.dp))
                            }
                        }
                    }

                    is PoleAccountStatus.SignedIn -> {
                        item {
                            Row(
                                modifier = Modifier
                                    .padding(vertical = 8.dp)
                                    .fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Spacer(Modifier.width(24.dp))
                                val pic = status.picture?.takeIf { it.isNotBlank() }
                                if (pic != null) {
                                    AsyncImage(
                                        model = ImageRequest.Builder(LocalPlatformContext.current)
                                            .data(pic).diskCachePolicy(CachePolicy.ENABLED).diskCacheKey(pic).crossfade(true).build(),
                                        contentDescription = null,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.size(48.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)),
                                    )
                                } else {
                                    Box(
                                        modifier = Modifier
                                            .size(48.dp)
                                            .clip(CircleShape)
                                            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Icon(
                                            imageVector = SimpIcons.PeopleAlt,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                        )
                                    }
                                }
                                Spacer(Modifier.width(12.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        text = status.name?.takeIf { it.isNotBlank() } ?: stringResource(Res.string.pole_account_title),
                                        style = typo().labelMedium,
                                        color = MaterialTheme.colorScheme.onBackground,
                                    )
                                    Text(
                                        text = if (status.playlistsConnected) {
                                            stringResource(Res.string.pole_account_connected)
                                        } else if (status.youtubeConnected) {
                                            "YouTube playlists connected"
                                        } else {
                                            stringResource(Res.string.pole_account_signed_in)
                                        },
                                        style = typo().bodySmall,
                                        color = if (status.playlistsConnected || status.youtubeConnected) {
                                            MaterialTheme.colorScheme.primary
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        },
                                    )
                                }
                                Spacer(Modifier.width(12.dp))
                                AnimatedVisibility(true) {
                                    Text(
                                        stringResource(Res.string.pole_account_signed_in),
                                        style = typo().bodySmall,
                                        maxLines = 2,
                                        textAlign = TextAlign.Center,
                                        modifier = Modifier.widthIn(0.dp, 72.dp),
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                }
                                Spacer(Modifier.width(24.dp))
                            }
                        }
                    }
                }

                if (status is PoleAccountStatus.SignedIn && status.connecting) {
                    item {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 8.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(20.dp))
                            Spacer(Modifier.width(10.dp))
                            Text(
                                text = stringResource(Res.string.pole_account_connecting),
                                style = typo().bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }

                if (busy &&
                    status != PoleAccountStatus.SigningIn &&
                    (status !is PoleAccountStatus.AwaitingApproval) &&
                    !(status is PoleAccountStatus.SignedIn && status.connecting)
                ) {
                    item {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 8.dp),
                            horizontalArrangement = Arrangement.Center,
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(24.dp))
                        }
                    }
                }

                if (error != null) {
                    item {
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
                        Text(
                            text = stringResource(message),
                            color = MaterialTheme.colorScheme.error,
                            style = typo().bodySmall,
                            modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
                        )
                    }
                }

                item {
                    Column {
                        when (status) {
                            PoleAccountStatus.SignedOut -> {
                                ActionButton(
                                    icon = SimpIcons.PeopleAlt,
                                    text = Res.string.pole_account_sign_in,
                                    enable = !busy,
                                ) {
                                    onSignIn()
                                }
                            }

                            PoleAccountStatus.SigningIn -> {
                                // no actions while signing in
                            }

                            is PoleAccountStatus.AwaitingApproval -> {
                                ActionButton(
                                    icon = SimpIcons.OpenInNew,
                                    text = Res.string.pole_account_open_link,
                                ) {
                                    runCatching { uriHandler.openUri(status.prompt.verificationUrl) }
                                }
                            }

                            is PoleAccountStatus.SignedIn -> {
                                if (!status.playlistsConnected && !status.connecting) {
                                    ActionButton(
                                        icon = SimpIcons.PlaylistAdd,
                                        text = Res.string.pole_account_connect,
                                        enable = !busy,
                                    ) {
                                        onConnect()
                                    }
                                }
                                if (status.playlistsConnected) {
                                    ActionButton(
                                        icon = SimpIcons.LibraryMusic,
                                        text = Res.string.pole_account_view_playlists,
                                        enable = !busy,
                                    ) {
                                        onViewPlaylists()
                                    }
                                    ActionButton(
                                        icon = SimpIcons.Close,
                                        text = Res.string.pole_account_disconnect,
                                        enable = !busy,
                                    ) {
                                        confirmingDisconnect = true
                                    }
                                }
                                ActionButton(
                                    icon = SimpIcons.Logout,
                                    text = Res.string.pole_account_sign_out,
                                    enable = !busy,
                                ) {
                                    confirmingSignOut = true
                                }
                                ActionButton(
                                    icon = SimpIcons.Delete,
                                    text = Res.string.pole_account_delete,
                                    textColor = MaterialTheme.colorScheme.error,
                                    iconColor = MaterialTheme.colorScheme.error,
                                    enable = !busy,
                                ) {
                                    confirmingDelete = true
                                }
                            }
                        }
                    }
                }

                item {
                    Column(modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) {
                        Text(
                            text = stringResource(Res.string.pole_account_session_memory_only),
                            style = typo().bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (showGoogleAccessLink) {
                            Spacer(Modifier.height(8.dp))
                            Text(
                                text = stringResource(Res.string.pole_account_permissions_note),
                                style = typo().bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            TextButton(
                                onClick = { runCatching { uriHandler.openUri("https://myaccount.google.com/permissions") } },
                                modifier = Modifier.padding(top = 2.dp),
                            ) {
                                Text(stringResource(Res.string.pole_account_manage_google_access))
                            }
                        }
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
            confirmButton = {
                TextButton(onClick = { confirmingSignOut = false; onSignOut() }) {
                    Text(stringResource(Res.string.pole_account_sign_out))
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmingSignOut = false }) {
                    Text(stringResource(Res.string.cancel))
                }
            },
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
            dismissButton = {
                TextButton(onClick = { confirmingDisconnect = false }) {
                    Text(stringResource(Res.string.cancel))
                }
            },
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
                TextButton(onClick = { confirmingDelete = false }) {
                    Text(stringResource(Res.string.cancel))
                }
            },
        )
    }
}
