package com.maxrave.simpmusic.google

import java.awt.Desktop
import java.net.URI
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible

/**
 * System-browser OAuth for desktop. Account sign-in and playlist consent are separate calls.
 * All returned tokens are unverified; caller must send the ID token or playlist token to the
 * PoleMusic account service for verification/binding before treating the user as authenticated.
 * Run only on explicit user action. No embedded browser or passwords; the installed-app
 * client identifier is public and PKCE protects the loopback exchange.
 */
internal class GoogleDesktopLogin(
    private val clientId: String = GoogleOAuthConfig.DESKTOP_CLIENT_ID,
    private val openBrowser: (URI) -> Unit = ::systemBrowser,
    private val exchange: ((AuthorizationCode) -> UnverifiedGoogleTokens)? = null,
    private val timeoutSeconds: Long = 180,
) {
    suspend fun identityToken(nonce: String): String = authenticate(nonce, GoogleDesktopPurpose.SIGN_IN).idToken
    suspend fun playlistAccessToken(nonce: String): String {
        val tokens = authenticate(nonce, GoogleDesktopPurpose.CONNECT_PLAYLISTS)
        check("openid" in tokens.grantedScopes && "https://www.googleapis.com/auth/youtube.readonly" in tokens.grantedScopes) {
            "Required playlist permission was not granted"
        }
        return tokens.accessToken
    }

    private suspend fun authenticate(nonce: String, purpose: GoogleDesktopPurpose): UnverifiedGoogleTokens =
        runInterruptible(Dispatchers.IO) {
            // Load only an explicitly configured LOCAL file; never send it anywhere except the
            // token exchange with Google. Test-injected exchanges need no credential file.
            val exchangeCode = exchange ?: GoogleDesktopTokenExchange(
                clientId,
                GoogleDesktopCredentials.readFromEnvironment(clientId)
                    ?: GoogleDesktopClientSecret.VALUE.takeIf { it.isNotBlank() },
            )::exchange
            val receiver = GoogleDesktopLoopback.open(clientId, nonce, purpose)
            try {
                openBrowser(receiver.authorizationUri)
                exchangeCode(receiver.await(timeoutSeconds))
            } finally {
                receiver.close()
            }
        }

    companion object {
        private fun systemBrowser(uri: URI) {
            check(Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.BROWSE)) {
                "System browser is not available"
            }
            Desktop.getDesktop().browse(uri)
        }
    }
}
