package com.maxrave.simpmusic.google

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class PoleAccountCoordinatorTest {
    private class FakeGateway : PoleAccountGateway {
        val nonce = "N".repeat(43)
        var logoutCount = 0
        var deleteCount = 0
        var denyBinding = false
        var deleteFailure = false
        var deleteWait: CompletableDeferred<Unit>? = null
        override suspend fun challenge() = nonce
        override suspend fun signIn(idToken: String, nonce: String): PoleSession {
            check(idToken == "id" && nonce == this.nonce)
            return PoleSession("account", "session")
        }
        override suspend fun startDeviceLink() = DeviceLinkStart("D".repeat(43), "ABCD-EFGH", "https://polemusic.example/verify", 300, 5)
        override suspend fun pollDeviceLink(deviceCode: String) = DeviceLinkPoll.Pending
        override suspend fun getAccount(session: PoleSession) = session
        override suspend fun youtubeAccessToken(session: PoleSession) = BoundYouTubeAccess.fromVerified(session.accountId, "yt-token")
        override suspend fun bindYouTubeAccess(session: PoleSession, googleAccessToken: String): BoundYouTubeAccess {
            if (denyBinding) throw PoleAccountException()
            return BoundYouTubeAccess.fromVerified(session.accountId, googleAccessToken)
        }
        override suspend fun logout(session: PoleSession) { logoutCount++ }
        override suspend fun deleteAccount(session: PoleSession) {
            deleteCount++
            deleteWait?.await()
            if (deleteFailure) throw PoleAccountException()
        }
    }
    private fun reader() = YouTubePlaylistReader { _, _, _ -> YouTubeReadResponse(200, """{"items":[]}""") }
    @Test fun signInLinkDisconnectAndSignOut() = runBlocking {
        val gateway = FakeGateway(); val c = PoleAccountCoordinator(gateway, reader())
        assertTrue(c.signIn { "id" })
        assertEquals(PoleAccountStatus.SignedIn("account", false), c.status.value)
        assertTrue(c.connectPlaylists { "token" })
        assertEquals(PoleAccountStatus.SignedIn("account", true), c.status.value)
        assertTrue(c.playlists().items.isEmpty())
        assertTrue(c.disconnectPlaylists { assertEquals("token", it) }); assertEquals(PoleAccountStatus.SignedIn("account", false), c.status.value)
        assertTrue(c.signOut()); assertEquals(PoleAccountStatus.SignedOut, c.status.value); assertEquals(1, gateway.logoutCount)
    }
    @Test fun deletingAccountClearsLocalState() = runBlocking {
        val gateway = FakeGateway(); val c = PoleAccountCoordinator(gateway, reader())
        assertTrue(c.signIn { "id" }); assertTrue(c.connectPlaylists { "token" })
        val result = c.deleteAccount { assertEquals("token", it) }
        assertTrue(result.accountDeleted); assertEquals(true, result.googleAccessRevoked)
        assertEquals(PoleAccountStatus.SignedOut, c.status.value); assertEquals(1, gateway.deleteCount)
    }
    @Test fun deleteReportsFailedGoogleRevocationSeparately() = runBlocking {
        val c = PoleAccountCoordinator(FakeGateway(), reader())
        assertTrue(c.signIn { "id" }); assertTrue(c.connectPlaylists { "token" })
        val result = c.deleteAccount { throw PoleAccountException() }
        assertTrue(result.accountDeleted); assertEquals(false, result.googleAccessRevoked)
        assertEquals(PoleAccountStatus.SignedOut, c.status.value)
    }
    @Test fun mismatchNeverConnectsOrFetchesPlaylists() = runBlocking {
        val gateway = FakeGateway(); gateway.denyBinding = true
        val c = PoleAccountCoordinator(gateway, reader()); assertTrue(c.signIn { "id" })
        assertFalse(c.connectPlaylists { "other-token" })
        assertEquals(PoleAccountStatus.SignedIn("account", false), c.status.value)
        try { c.playlists(); fail("must not read without a bound token") } catch (_: PoleAccountException) { }
    }
    @Test fun delayedSignInCannotRestoreSessionAfterSignOut() = runBlocking {
        val gateway = FakeGateway(); val c = PoleAccountCoordinator(gateway, reader()); val gate = CompletableDeferred<Unit>()
        val pending = async(start = CoroutineStart.UNDISPATCHED) { c.signIn { gate.await(); "id" } }
        assertEquals(PoleAccountStatus.SigningIn, c.status.value); assertTrue(c.signOut())
        gate.complete(Unit); assertFalse(pending.await()); assertEquals(PoleAccountStatus.SignedOut, c.status.value)
        assertEquals(1, gateway.logoutCount) // late issued session was revoked
    }
    @Test fun lateConsentCannotReconnectAfterSignOut() = runBlocking {
        val gateway = FakeGateway(); val c = PoleAccountCoordinator(gateway, reader()); assertTrue(c.signIn { "id" })
        val gate = CompletableDeferred<Unit>()
        val pending = async(start = CoroutineStart.UNDISPATCHED) { c.connectPlaylists { gate.await(); "token" } }
        assertTrue(c.signOut()); gate.complete(Unit); assertFalse(pending.await())
        assertEquals(PoleAccountStatus.SignedOut, c.status.value)
    }
    @Test fun cancellationClearsPendingSignIn() = runBlocking {
        val c = PoleAccountCoordinator(FakeGateway(), reader()); val gate = CompletableDeferred<Unit>()
        val pending = async(start = CoroutineStart.UNDISPATCHED) { c.signIn { gate.await(); "id" } }
        pending.cancelAndJoin(); assertEquals(PoleAccountStatus.SignedOut, c.status.value)
    }
    @Test fun stalePlaylistResponseIsDiscardedAfterSignOut() = runBlocking {
        val gateway = FakeGateway(); val gate = CompletableDeferred<Unit>()
        val reader = YouTubePlaylistReader { _, _, _ -> gate.await(); YouTubeReadResponse(200, """{"items":[]}""") }
        val c = PoleAccountCoordinator(gateway, reader); assertTrue(c.signIn { "id" }); assertTrue(c.connectPlaylists { "token" })
        val pending = async(start = CoroutineStart.UNDISPATCHED) { try { c.playlists(); false } catch (_: PoleAccountException) { true } }
        assertTrue(c.signOut()); gate.complete(Unit); assertTrue(pending.await())
    }
    @Test fun uncertainDeletionClearsLocalSessionWithoutClaimingSuccess() = runBlocking {
        val gateway = FakeGateway().apply { deleteFailure = true }
        val c = PoleAccountCoordinator(gateway, reader())
        assertTrue(c.signIn { "id" }); assertTrue(c.connectPlaylists { "token" })
        val result = c.deleteAccount { fail("revocation is not reported on unconfirmed deletion") }
        assertFalse(result.accountDeleted); assertNull(result.googleAccessRevoked)
        assertEquals(PoleAccountStatus.SignedOut, c.status.value)
        try { c.playlists(); fail("local access must be cleared") } catch (_: PoleAccountException) { }
        assertTrue(c.signIn { "id" })
    }
    @Test fun cancellationOfUncertainDeletionClearsLocalSession() = runBlocking {
        val gateway = FakeGateway().apply { deleteWait = CompletableDeferred() }
        val c = PoleAccountCoordinator(gateway, reader()); assertTrue(c.signIn { "id" })
        val pending = async(start = CoroutineStart.UNDISPATCHED) { c.deleteAccount { } }
        pending.cancelAndJoin()
        assertEquals(PoleAccountStatus.SignedOut, c.status.value)
        assertTrue(c.signIn { "id" })
    }
    @Test fun deletionPreventsConcurrentConsentAndFreshSignInUntilItFinishes() = runBlocking {
        val gate = CompletableDeferred<Unit>()
        val gateway = FakeGateway().apply { deleteWait = gate }
        val c = PoleAccountCoordinator(gateway, reader()); assertTrue(c.signIn { "id" })
        val pending = async(start = CoroutineStart.UNDISPATCHED) { c.deleteAccount { } }
        assertFalse(c.connectPlaylists { "token" })
        assertTrue(c.signOut())
        assertFalse(c.signIn { "id" })
        gate.complete(Unit); assertTrue(pending.await().accountDeleted)
        assertTrue(c.signIn { "id" })
    }

    @Test fun deletionWaitsForEarlierConsentAndRevokesItsBoundToken() = runBlocking {
        val gate = CompletableDeferred<Unit>()
        val gateway = FakeGateway(); val c = PoleAccountCoordinator(gateway, reader())
        assertTrue(c.signIn { "id" })
        val consent = async(start = CoroutineStart.UNDISPATCHED) { c.connectPlaylists { gate.await(); "token" } }
        var revoked: String? = null
        val deletion = async(start = CoroutineStart.UNDISPATCHED) { c.deleteAccount { revoked = it } }
        assertEquals(0, gateway.deleteCount)
        assertFalse(c.connectPlaylists { "other" })
        gate.complete(Unit); assertTrue(consent.await())
        val result = deletion.await()
        assertTrue(result.accountDeleted); assertEquals(true, result.googleAccessRevoked)
        assertEquals("token", revoked); assertEquals(PoleAccountStatus.SignedOut, c.status.value)
    }
    @Test fun cancellingDeletionWhileAwaitingConsentDoesNotPretendServerWasCalled() = runBlocking {
        val gate = CompletableDeferred<Unit>()
        val gateway = FakeGateway(); val c = PoleAccountCoordinator(gateway, reader())
        assertTrue(c.signIn { "id" })
        val consent = async(start = CoroutineStart.UNDISPATCHED) { c.connectPlaylists { gate.await(); "token" } }
        val deletion = async(start = CoroutineStart.UNDISPATCHED) { c.deleteAccount { } }
        deletion.cancelAndJoin(); assertEquals(0, gateway.deleteCount)
        gate.complete(Unit); assertTrue(consent.await())
        assertEquals(PoleAccountStatus.SignedIn("account", true), c.status.value)
    }

    @Test fun overlappingConsentIsRejectedAndOldConsentBlocksNewSignIn() = runBlocking {
        val gate = CompletableDeferred<Unit>(); val gateway = FakeGateway()
        val c = PoleAccountCoordinator(gateway, reader()); assertTrue(c.signIn { "id" })
        val first = async(start = CoroutineStart.UNDISPATCHED) { c.connectPlaylists { gate.await(); "token" } }
        assertFalse(c.connectPlaylists { "second" })
        assertTrue(c.signOut()); assertFalse(c.signIn { "id" })
        gate.complete(Unit); assertFalse(first.await())
        assertTrue(c.signIn { "id" })
    }

    @Test fun disconnectCannotRaceTheDeletionRevocation() = runBlocking {
        val gate = CompletableDeferred<Unit>(); val gateway = FakeGateway().apply { deleteWait = gate }
        val c = PoleAccountCoordinator(gateway, reader()); assertTrue(c.signIn { "id" })
        assertTrue(c.connectPlaylists { "token" })
        var deletionRevoked = false
        val pending = async(start = CoroutineStart.UNDISPATCHED) { c.deleteAccount { deletionRevoked = true } }
        assertFalse(c.disconnectPlaylists { fail("must not revoke concurrently") })
        gate.complete(Unit); assertTrue(pending.await().accountDeleted); assertTrue(deletionRevoked)
    }

    @Test fun rejectedAccessReturnsToDisconnectedStateWithoutRevokingGrant() = runBlocking {
        val c = PoleAccountCoordinator(FakeGateway(), YouTubePlaylistReader { _, _, _ -> YouTubeReadResponse(401, "private response") })
        assertTrue(c.signIn { "id" }); assertTrue(c.connectPlaylists { "old" })
        try { c.playlists(); fail("401 must request reauthorization") } catch (e: YouTubeAuthorizationException) {
            assertFalse(e.toString().contains("private response"))
        }
        assertEquals(PoleAccountStatus.SignedIn("account", false), c.status.value)
        assertTrue(c.connectPlaylists { "new" })
    }
    @Test fun late401CannotDisconnectNewerAuthorization() = runBlocking {
        val gate = CompletableDeferred<Unit>()
        val c = PoleAccountCoordinator(FakeGateway(), YouTubePlaylistReader { _, _, _ ->
            gate.await(); YouTubeReadResponse(401, "")
        })
        assertTrue(c.signIn { "id" }); assertTrue(c.connectPlaylists { "old" })
        val oldRead = async(start = CoroutineStart.UNDISPATCHED) {
            try { c.playlists(); false } catch (_: YouTubeAuthorizationException) { true }
        }
        assertTrue(c.connectPlaylists { "new" })
        gate.complete(Unit); assertTrue(oldRead.await())
        assertEquals(PoleAccountStatus.SignedIn("account", true), c.status.value)
    }

}
