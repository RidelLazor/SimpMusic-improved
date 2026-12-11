package com.maxrave.simpmusic.google

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import java.awt.Desktop
import java.net.URI

@Composable
internal actual fun rememberPoleGooglePlatform(revoker: GoogleTokenRevoker): PoleGooglePlatform? =
    remember(revoker) {
        object : PoleGooglePlatform {
            private val desktop = GoogleDesktopPlatform(GoogleDesktopLogin(), revoker)
            override suspend fun identityToken(nonce: String): String = desktop.identityToken(nonce)
            override suspend fun playlistAccessToken(nonce: String): String = desktop.playlistAccessToken(nonce)
            override suspend fun revokeAccess(token: String) = desktop.revokeAccess(token)
            override suspend fun clearSignInState() = desktop.clearSignInState()
            override suspend fun openLink(url: String): Boolean = runCatching {
                val uri = URI(url)
                require(uri.scheme == "https")
                if (Desktop.isDesktopSupported()) Desktop.getDesktop().browse(uri) else error("no desktop")
                true
            }.getOrDefault(false)
        }
    }
