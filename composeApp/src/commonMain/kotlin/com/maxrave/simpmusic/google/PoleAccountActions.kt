package com.maxrave.simpmusic.google

/** Platform-specific Google UI and revocation operations. Implementations must not log tokens. */
internal interface PoleGooglePlatform {
    suspend fun identityToken(nonce: String): String
    suspend fun playlistAccessToken(nonce: String): String
    suspend fun revokeAccess(token: String)
    suspend fun clearSignInState()
    suspend fun openLink(url: String): Boolean = false
}

/** Connects the account coordinator to platform Google flows; no UI or persistence here. */
internal class PoleAccountActions(
    val coordinator: PoleAccountCoordinator,
    private val platform: PoleGooglePlatform,
) {
    suspend fun signIn(): Boolean = coordinator.signInWithDeviceLink(openLink = { prompt -> platform.openLink(prompt.verificationUrl) })
    suspend fun connectPlaylists(): Boolean {
        // Prefer the YouTube access already connected to the PoleMusic account (no extra Google popup).
        if (coordinator.connectPlaylistsFromAccount()) return true
        return coordinator.connectPlaylists(platform::playlistAccessToken)
    }
    suspend fun disconnectPlaylists(): Boolean = coordinator.disconnectPlaylists(platform::revokeAccess)
    /** Returns separate server/Google-provider outcomes; local state is cleared first. */
    suspend fun signOut(): PoleSignOutResult {
        val server = coordinator.signOut()
        val provider = try { platform.clearSignInState(); true }
        catch (e: kotlinx.coroutines.CancellationException) { throw e }
        catch (_: Exception) { false }
        return PoleSignOutResult(server, provider)
    }
    suspend fun deleteAccount(): PoleDeleteOutcome {
        val result = coordinator.deleteAccount(platform::revokeAccess)
        val cleared = if (!result.accountDeleted) false else try { platform.clearSignInState(); true }
        catch (e: kotlinx.coroutines.CancellationException) { throw e }
        catch (_: Exception) { false }
        return PoleDeleteOutcome(result, cleared)
    }
}
internal data class PoleSignOutResult(val serverRevoked: Boolean, val providerCleared: Boolean)
internal data class PoleDeleteOutcome(val account: PoleAccountDeleteResult, val providerCleared: Boolean)
