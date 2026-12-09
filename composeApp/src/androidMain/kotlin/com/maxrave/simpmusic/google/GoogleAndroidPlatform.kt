package com.maxrave.simpmusic.google

import android.app.Activity
import android.app.PendingIntent
import android.content.Intent

/** Activity-scoped; discard when the Activity is destroyed, and cancel pending consent callbacks. */
internal class GoogleAndroidPlatform(
    private val activity: Activity,
    private val resolve: suspend (PendingIntent) -> Intent,
    private val revoker: GoogleTokenRevoker,
) : PoleGooglePlatform {
    override suspend fun identityToken(nonce: String): String = GoogleAndroidLogin.identityToken(activity, nonce)
    override suspend fun playlistAccessToken(nonce: String): String = GoogleAndroidLogin.playlistAccessToken(activity, resolve)
    override suspend fun revokeAccess(token: String) = revoker.revoke(token)
    override suspend fun clearSignInState() = GoogleAndroidIdentity.clearCredentialState(activity)
}
