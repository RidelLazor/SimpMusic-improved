package com.maxrave.simpmusic.google

/** Desktop Google bridge; the caller owns and closes [revoker]. */
internal class GoogleDesktopPlatform(
    private val login: GoogleDesktopLogin,
    private val revoker: GoogleTokenRevoker,
) : PoleGooglePlatform {
    override suspend fun identityToken(nonce: String): String = login.identityToken(nonce)
    override suspend fun playlistAccessToken(nonce: String): String = login.playlistAccessToken(nonce)
    override suspend fun revokeAccess(token: String) = revoker.revoke(token)
    override suspend fun clearSignInState() = Unit
}
