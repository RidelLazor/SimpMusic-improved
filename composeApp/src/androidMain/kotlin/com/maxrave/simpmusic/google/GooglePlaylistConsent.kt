package com.maxrave.simpmusic.google

import android.accounts.Account
import android.app.Activity
import android.content.Intent
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.AuthorizationResult
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.auth.api.identity.RevokeAccessRequest
import com.google.android.gms.common.api.Scope
import com.google.android.gms.tasks.Task

/**
 * Isolated read-only playlist authorization primitive. Invoke only after an explicit user action.
 * This is deliberately separate from account sign-in. The caller must launch any returned
 * resolution with an ActivityResultLauncher and feed its result to [finishResolution].
 * AuthorizationResult does not reliably identify the Google account: before using the token,
 * the integration must ensure the authorized Google identity matches the PoleMusic account.
 * No token is logged or persisted here. Not connected to UI or a player.
 */
internal object GooglePlaylistConsent {
    const val SCOPE = "https://www.googleapis.com/auth/youtube.readonly"
    private const val IDENTITY_SCOPE = "openid"

    fun authorize(activity: Activity): Task<AuthorizationResult> {
        // openid lets the account service match Google's userinfo subject to this PoleMusic user.
        val request = AuthorizationRequest.builder().setRequestedScopes(listOf(Scope(SCOPE), Scope(IDENTITY_SCOPE))).build()
        return Identity.getAuthorizationClient(activity).authorize(request)
    }

    fun finishResolution(activity: Activity, data: Intent): AuthorizationResult =
        Identity.getAuthorizationClient(activity).getAuthorizationResultFromIntent(data)

    fun extract(result: AuthorizationResult): UnboundYouTubeAccess {
        require(!result.hasResolution()) { "User consent is required" }
        require(result.grantedScopes?.contains(SCOPE) == true && result.grantedScopes?.contains(IDENTITY_SCOPE) == true) {
            "Playlist access and account verification were not granted"
        }
        val token = result.accessToken
        require(!token.isNullOrBlank() && token.length <= 8192 && token.none { it.isWhitespace() }) { "Missing access token" }
        return UnboundYouTubeAccess(token)
    }

    /** Revocation requires the exact Google account used to grant access. */
    fun revoke(activity: Activity, account: Account): Task<Void> {
        val request = RevokeAccessRequest.builder().setAccount(account).setScopes(listOf(Scope(SCOPE))).build()
        return Identity.getAuthorizationClient(activity).revokeAccess(request)
    }
}

/** Must be identity-bound before use; default toString does not include the token. */
internal class UnboundYouTubeAccess(val token: String)
