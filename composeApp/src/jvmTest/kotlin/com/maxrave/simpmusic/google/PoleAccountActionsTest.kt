package com.maxrave.simpmusic.google

import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class PoleAccountActionsTest {
    private class Gateway : PoleAccountGateway {
        override suspend fun challenge() = "N".repeat(43)
        override suspend fun signIn(idToken: String, nonce: String): PoleSession {
            check(idToken == "id" && nonce == "N".repeat(43)); return PoleSession("account", "session")
        }
        override suspend fun startDeviceLink() = DeviceLinkStart("D".repeat(43), "ABCD-EFGH", "https://polemusic.example/verify", 300, 5)
        override suspend fun pollDeviceLink(deviceCode: String) = DeviceLinkPoll.Pending
        override suspend fun getAccount(session: PoleSession) = session
        override suspend fun youtubeAccessToken(session: PoleSession) = BoundYouTubeAccess.fromVerified(session.accountId, "yt-token")
        override suspend fun bindYouTubeAccess(session: PoleSession, googleAccessToken: String) = BoundYouTubeAccess.fromVerified(session.accountId, googleAccessToken)
        override suspend fun logout(session: PoleSession) = Unit
        override suspend fun deleteAccount(session: PoleSession) = Unit
    }
    private class Platform : PoleGooglePlatform {
        var revoked = false; var cleared = false; var failClear = false
        override suspend fun identityToken(nonce: String) = "id"
        override suspend fun playlistAccessToken(nonce: String) = "yt-token"
        override suspend fun revokeAccess(token: String) { check(token == "yt-token"); revoked = true }
        override suspend fun clearSignInState() { if (failClear) error("sensitive"); cleared = true }
    }
    private fun actions(platform: Platform): PoleAccountActions {
        val reader = YouTubePlaylistReader { _, _, _ -> YouTubeReadResponse(200, """{"items":[]}""") }
        return PoleAccountActions(PoleAccountCoordinator(Gateway(), reader), platform)
    }
    @Test fun operationsUsePlatformGoogleFlowAndRevokeOnDisconnect() = runBlocking {
        val p = Platform(); val a = actions(p)
        assertTrue(a.signIn()); assertTrue(a.connectPlaylists()); assertTrue(a.disconnectPlaylists()); assertTrue(p.revoked)
        assertEquals(PoleSignOutResult(true, true), a.signOut()); assertTrue(p.cleared)
    }
    @Test fun accountDeletionRevokesGoogleGrantAndClearsProvider() = runBlocking {
        val p = Platform(); val a = actions(p)
        assertTrue(a.signIn()); assertTrue(a.connectPlaylists())
        val result = a.deleteAccount()
        assertTrue(result.account.accountDeleted); assertEquals(true, result.account.googleAccessRevoked)
        assertTrue(result.providerCleared); assertTrue(p.revoked)
    }
    @Test fun providerCleanupFailureIsReportedWithoutLeakingDetails() = runBlocking {
        val p = Platform(); val a = actions(p); assertTrue(a.signIn()); p.failClear = true
        assertEquals(PoleSignOutResult(true, false), a.signOut())
    }
}
