package com.maxrave.simpmusic.google

import android.app.Activity
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential

/**
 * Isolated Android Sign-in with Google primitive; NOT connected to the app UI yet.
 * A nonce must come from the account server. The resulting ID token is unverified until the
 * server checks its signature, issuer, audience, expiry and one-use challenge. Never log it.
 * Call with a live Activity context, after the user taps an explicit Google sign-in button.
 */
internal object GoogleAndroidIdentity {
    suspend fun request(activity: Activity, webClientId: String, nonce: String): UnverifiedAndroidGoogleIdentity {
        require(webClientId.matches(Regex("[A-Za-z0-9_-]+\\.apps\\.googleusercontent\\.com")))
        require(nonce.matches(Regex("[A-Za-z0-9_-]{43}")))
        val option = GetSignInWithGoogleOption.Builder(webClientId).setNonce(nonce).build()
        val request = GetCredentialRequest.Builder().addCredentialOption(option).build()
        val credential = CredentialManager.create(activity).getCredential(activity, request).credential
        require(credential is CustomCredential && credential.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
            "Unexpected credential type"
        }
        val token = GoogleIdTokenCredential.createFrom(credential.data).idToken
        require(token.isNotBlank() && token.length <= 16384) { "Invalid identity token" }
        return UnverifiedAndroidGoogleIdentity(token, nonce)
    }

    /** Call after revoking the PoleMusic session to allow account choice on the next sign-in. */
    suspend fun clearCredentialState(activity: Activity) {
        CredentialManager.create(activity).clearCredentialState(ClearCredentialStateRequest())
    }
}

/** Deliberately not a data class: default toString must never print the ID token. */
internal class UnverifiedAndroidGoogleIdentity(val idToken: String, val nonce: String)
