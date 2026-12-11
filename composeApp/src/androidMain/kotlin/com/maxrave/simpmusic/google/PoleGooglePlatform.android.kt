package com.maxrave.simpmusic.google

import android.app.Activity
import android.app.PendingIntent
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.CancellableContinuation
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

private class ConsentWaiter {
    var waiting: CancellableContinuation<Intent>? = null
    var launched = false
    var disposed = false
}

private fun Context.findActivity(): Activity? {
    var current: Context = this
    while (current is ContextWrapper) {
        if (current is Activity) return current
        val next = current.baseContext
        if (next === current) break
        current = next
    }
    return current as? Activity
}

@Composable
internal actual fun rememberPoleGooglePlatform(revoker: GoogleTokenRevoker): PoleGooglePlatform? {
    val activity = LocalContext.current.findActivity()
    val waiter = remember(activity) { ConsentWaiter() }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
        val pending = synchronized(waiter) {
            waiter.launched = false
            waiter.waiting.also { waiter.waiting = null }
        }
        if (pending != null) {
            val data = result.data
            if (result.resultCode == Activity.RESULT_OK && data != null) pending.resume(data)
            else pending.resumeWithException(AndroidGoogleAuthorizationException())
        }
    }
    DisposableEffect(waiter) {
        onDispose {
            val pending = synchronized(waiter) {
                waiter.disposed = true
                waiter.waiting.also { waiter.waiting = null }
            }
            pending?.cancel()
        }
    }
    return remember(activity, waiter, launcher, revoker) {
        activity?.let { host ->
            val resolve: suspend (PendingIntent) -> Intent = { intent ->
                suspendCancellableCoroutine { cont ->
                    val allowed = synchronized(waiter) {
                        if (waiter.disposed || waiter.launched) false else {
                            waiter.launched = true
                            waiter.waiting = cont
                            true
                        }
                    }
                    if (!allowed) cont.resumeWithException(AndroidGoogleAuthorizationException())
                    else {
                        // Keep launched=true until the old result returns; otherwise it could be
                        // mistaken for a newer request after cancellation.
                        cont.invokeOnCancellation { synchronized(waiter) { if (waiter.waiting === cont) waiter.waiting = null } }
                        try { launcher.launch(IntentSenderRequest.Builder(intent.intentSender).build()) }
                        catch (_: Exception) {
                            synchronized(waiter) { waiter.launched = false; if (waiter.waiting === cont) waiter.waiting = null }
                            cont.resumeWithException(AndroidGoogleAuthorizationException())
                        }
                    }
                }
            }
            object : PoleGooglePlatform {
                private val inner = GoogleAndroidPlatform(host, resolve, revoker)
                override suspend fun identityToken(nonce: String): String = inner.identityToken(nonce)
                override suspend fun playlistAccessToken(nonce: String): String = inner.playlistAccessToken(nonce)
                override suspend fun revokeAccess(token: String) = inner.revokeAccess(token)
                override suspend fun clearSignInState() = inner.clearSignInState()
                override suspend fun openLink(url: String): Boolean = runCatching {
                    host.startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    true
                }.getOrDefault(false)
            }
        }
    }
}
