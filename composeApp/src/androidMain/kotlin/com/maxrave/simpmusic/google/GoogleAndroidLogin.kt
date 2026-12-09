package com.maxrave.simpmusic.google

import android.app.Activity
import android.app.PendingIntent
import android.content.Intent
import com.google.android.gms.tasks.Task
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Platform bridge intended for PoleAccountCoordinator callbacks. Consent resolution is supplied
 * by a lifecycle-aware ActivityResultLauncher; the caller must cancel that request when the
 * activity is destroyed. Do not log tokens, callback intents, exception details or account data.
 */
internal object GoogleAndroidLogin {
    suspend fun identityToken(activity: Activity, nonce: String): String =
        GoogleAndroidIdentity.request(activity, GoogleOAuthConfig.ANDROID_WEB_CLIENT_ID, nonce).idToken

    /** The token remains unbound until PoleAccountCoordinator verifies it via its account server. */
    suspend fun playlistAccessToken(activity: Activity, resolve: suspend (PendingIntent) -> Intent): String {
        val initial = GooglePlaylistConsent.authorize(activity).awaitWithoutSensitiveErrors()
        val final = if (initial.hasResolution()) {
            val pending = initial.pendingIntent ?: throw AndroidGoogleAuthorizationException()
            GooglePlaylistConsent.finishResolution(activity, resolve(pending))
        } else initial
        return GooglePlaylistConsent.extract(final).token
    }

    private suspend fun <T> Task<T>.awaitWithoutSensitiveErrors(): T = suspendCancellableCoroutine { cont ->
        addOnSuccessListener { result -> if (cont.isActive) cont.resume(result) }
        addOnFailureListener { if (cont.isActive) cont.resumeWithException(AndroidGoogleAuthorizationException()) }
        addOnCanceledListener { cont.cancel() }
    }
}
internal class AndroidGoogleAuthorizationException : Exception("Google authorization failed")
