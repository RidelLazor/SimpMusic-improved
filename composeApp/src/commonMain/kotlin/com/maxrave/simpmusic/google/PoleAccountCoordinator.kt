package com.maxrave.simpmusic.google

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

internal data class DeviceLinkPrompt(
    val userCode: String,
    val verificationUrl: String,
)

/** UI-safe status contains no ID tokens, access tokens, sessions or account profile details. */
internal sealed interface PoleAccountStatus {
    data object SignedOut : PoleAccountStatus
    data object SigningIn : PoleAccountStatus
    data class AwaitingApproval(val prompt: DeviceLinkPrompt) : PoleAccountStatus
    data class SignedIn(val accountId: String, val playlistsConnected: Boolean, val connecting: Boolean = false, val name: String? = null, val picture: String? = null, val youtubeConnected: Boolean = false) : PoleAccountStatus
}

/**
 * In-memory orchestration only. No UI, persistent token storage, server deployment or Google
 * permission revocation is provided here. Platform callbacks must run the official account
 * picker/consent flow and return secrets only in memory. An operation generation fences off
 * callbacks that return after a sign-out, account switch or newer operation.
 */
// null means no access token was available; grant revocation could not be attempted.
internal data class PoleAccountDeleteResult(val accountDeleted: Boolean, val googleAccessRevoked: Boolean?)

internal class PoleAccountCoordinator(
    private val gateway: PoleAccountGateway,
    private val playlistReader: YouTubePlaylistReader,
) {
    private val mutex = Mutex()
    private var generation = 0L
    private var session: PoleSession? = null
    /** Prevent fresh sign-in/consent while an account deletion and provider revocation are pending. */
    private var deletingSession: PoleSession? = null
    private val pendingConsents = mutableSetOf<CompletableDeferred<Unit>>()
    private var playlistAccess: BoundYouTubeAccess? = null
    private val mutableStatus = MutableStateFlow<PoleAccountStatus>(PoleAccountStatus.SignedOut)
    val status: StateFlow<PoleAccountStatus> = mutableStatus.asStateFlow()

    private fun signedIn(s: PoleSession, playlistsConnected: Boolean = playlistAccess != null, connecting: Boolean = false) =
        PoleAccountStatus.SignedIn(s.accountId, playlistsConnected, connecting, s.name, s.picture, s.youtubeConnected)

    suspend fun signIn(getIdToken: suspend (nonce: String) -> String): Boolean {
        val operation = mutex.withLock {
            check(session == null) { "Sign out before changing accounts" }
            if (deletingSession != null || pendingConsents.isNotEmpty()) return false
            generation += 1
            mutableStatus.value = PoleAccountStatus.SigningIn
            generation
        }
        var issued: PoleSession? = null
        var accepted = false
        try {
            val nonce = gateway.challenge()
            val identityToken = getIdToken(nonce)
            val newSession = gateway.signIn(identityToken, nonce)
            issued = newSession
            accepted = mutex.withLock {
                if (generation != operation || session != null) false else {
                    session = newSession
                    playlistAccess = null
                    mutableStatus.value = signedIn(newSession, false)
                    true
                }
            }
            return accepted
        } catch (e: CancellationException) {
            withContext(NonCancellable) { mutex.withLock { if (generation == operation && session == null) mutableStatus.value = PoleAccountStatus.SignedOut } }
            throw e
        } catch (_: Exception) {
            mutex.withLock { if (generation == operation && session == null) mutableStatus.value = PoleAccountStatus.SignedOut }
            return false
        } finally {
            // A delayed successful callback after sign-out must not leave a live session behind.
            if (!accepted) issued?.let { stale -> withContext(NonCancellable) { runCatching { gateway.logout(stale) } } }
        }
    }

    /**
     * Device-link sign-in: the app gets a code/link, the user approves it on accounts.polemusic.cc.cd,
     * and we poll until approved. No Google token passes through the app.
     */
    suspend fun signInWithDeviceLink(
        openLink: suspend (DeviceLinkPrompt) -> Unit,
        sleep: suspend (Long) -> Unit = { kotlinx.coroutines.delay(it) },
    ): Boolean {
        val operation = mutex.withLock {
            check(session == null) { "Sign out before changing accounts" }
            if (deletingSession != null || pendingConsents.isNotEmpty()) return false
            generation += 1
            mutableStatus.value = PoleAccountStatus.SigningIn
            generation
        }
        var issued: PoleSession? = null
        var accepted = false
        try {
            val start = gateway.startDeviceLink()
            val prompt = DeviceLinkPrompt(start.userCode, start.verificationUrl)
            mutex.withLock {
                if (generation != operation || session != null) return false
                mutableStatus.value = PoleAccountStatus.AwaitingApproval(prompt)
            }
            runCatching { openLink(prompt) }
            var intervalMs = (start.intervalSeconds.coerceAtLeast(1) * 1000L)
            val maxPolls = ((start.expiresInSeconds.coerceAtLeast(30) * 1000L) / intervalMs).toInt() + 2
            var polls = 0
            while (polls < maxPolls) {
                sleep(intervalMs)
                polls++
                if (mutex.withLock { generation != operation || session != null }) return false
                when (val poll = gateway.pollDeviceLink(start.deviceCode)) {
                    DeviceLinkPoll.Pending -> Unit
                    DeviceLinkPoll.SlowDown -> intervalMs = (intervalMs + 2000L).coerceAtMost(15_000L)
                    DeviceLinkPoll.Expired -> {
                        mutex.withLock { if (generation == operation && session == null) mutableStatus.value = PoleAccountStatus.SignedOut }
                        return false
                    }
                    is DeviceLinkPoll.Approved -> {
                        issued = poll.session
                        accepted = mutex.withLock {
                            if (generation != operation || session != null) false else {
                                session = poll.session
                                playlistAccess = null
                                mutableStatus.value = signedIn(poll.session, false)
                                true
                            }
                        }
                        if (accepted) { runCatching { connectPlaylistsFromAccount() } }
                        return accepted
                    }
                }
            }
            mutex.withLock { if (generation == operation && session == null) mutableStatus.value = PoleAccountStatus.SignedOut }
            return false
        } catch (e: CancellationException) {
            withContext(NonCancellable) { mutex.withLock { if (generation == operation && session == null) mutableStatus.value = PoleAccountStatus.SignedOut } }
            throw e
        } catch (_: Exception) {
            mutex.withLock { if (generation == operation && session == null) mutableStatus.value = PoleAccountStatus.SignedOut }
            return false
        } finally {
            if (!accepted) issued?.let { stale -> withContext(NonCancellable) { runCatching { gateway.logout(stale) } } }
        }
    }

    /** Separate user action. Windows may use the nonce for its second browser authorization;
     * Android may ignore it when using AuthorizationClient. Google identity is verified by
     * the account service before the token can be handed to the playlist reader. */
    suspend fun connectPlaylists(getAccessToken: suspend (nonce: String) -> String): Boolean {
        val start = mutex.withLock {
            val current = session ?: return false
            if (deletingSession != null || pendingConsents.isNotEmpty()) return false
            generation += 1
            val operation = generation
            mutableStatus.value = signedIn(current, playlistAccess != null, true)
            val completion = CompletableDeferred<Unit>()
            pendingConsents.add(completion)
            Triple(operation, current, completion)
        }
        try {
            // Prefer the YouTube token linked on the account server (no extra native consent).
            val access = try {
                gateway.youtubeAccessToken(start.second)
            } catch (_: Exception) {
                val nonce = gateway.challenge()
                val token = getAccessToken(nonce)
                gateway.bindYouTubeAccess(start.second, token)
            }
            return mutex.withLock {
                if (generation != start.first || session !== start.second) false else {
                    require(access.accountId == start.second.accountId)
                    playlistAccess = access
                    mutableStatus.value = signedIn(start.second, true)
                    true
                }
            }
        } catch (e: CancellationException) {
            withContext(NonCancellable) { mutex.withLock { restoreStatus(start.first, start.second) } }
            throw e
        } catch (_: Exception) {
            mutex.withLock { restoreStatus(start.first, start.second) }
            return false
        } finally {
            withContext(NonCancellable) {
                mutex.withLock { pendingConsents.remove(start.third); start.third.complete(Unit) }
            }
        }
    }

    /** Removes local access immediately, then attempts Google's separate revocation flow. */
    suspend fun disconnectPlaylists(revoke: suspend (googleAccessToken: String) -> Unit): Boolean {
        val old = mutex.withLock {
            if (deletingSession != null) return false
            generation += 1
            val access = playlistAccess
            playlistAccess = null
            session?.let { mutableStatus.value = signedIn(it, false) }
            access
        } ?: return true
        return try { revoke(old.token); true } catch (e: CancellationException) { throw e } catch (_: Exception) { false }
    }

    /** Removes local credentials immediately. False means server revocation failed or was canceled. */
    suspend fun signOut(): Boolean {
        val old = mutex.withLock {
            generation += 1
            val existing = session
            session = null
            playlistAccess = null
            mutableStatus.value = PoleAccountStatus.SignedOut
            existing
        } ?: return true
        return try { gateway.logout(old); true } catch (e: CancellationException) { throw e } catch (_: Exception) { false }
    }

    /** Delete the account and separately attempt Google grant revocation. Report each outcome.
     * If the response is lost, deletion may already have happened: clear this local session and
     * report unconfirmed rather than continuing to display it as valid. The user can sign in
     * again to retry, and must manage the Google grant separately if revocation was not confirmed. */
    suspend fun deleteAccount(revoke: suspend (googleAccessToken: String) -> Unit): PoleAccountDeleteResult {
        // Reserve deletion before waiting, so no *new* consent can start. An already-open
        // provider consent must finish first so its token can be included in revocation.
        val reservation = mutex.withLock {
            val selected = session ?: return PoleAccountDeleteResult(false, null)
            if (deletingSession != null) return PoleAccountDeleteResult(false, null)
            deletingSession = selected
            selected to pendingConsents.toList()
        }
        try {
            reservation.second.forEach { it.await() }
            val snapshot = mutex.withLock {
                if (session !== reservation.first) return PoleAccountDeleteResult(false, null)
                generation += 1
                reservation.first to playlistAccess
            }
            try { gateway.deleteAccount(snapshot.first) }
            catch (e: CancellationException) {
                withContext(NonCancellable) { clearDeletedOrUncertainSession(snapshot.first) }
                throw e
            }
            catch (_: Exception) {
                withContext(NonCancellable) { clearDeletedOrUncertainSession(snapshot.first) }
                return PoleAccountDeleteResult(false, null)
            }
            // Server success may be followed immediately by cancellation; local state must still
            // be cleared even when acquiring the mutex would otherwise be cancelled.
            withContext(NonCancellable) { clearDeletedOrUncertainSession(snapshot.first) }
            val revoked = snapshot.second?.let { access ->
                try { revoke(access.token); true } catch (e: CancellationException) { throw e } catch (_: Exception) { false }
            }
            return PoleAccountDeleteResult(true, revoked)
        } finally {
            withContext(NonCancellable) {
                mutex.withLock { if (deletingSession === reservation.first) deletingSession = null }
            }
        }
    }

    private suspend fun clearDeletedOrUncertainSession(deleted: PoleSession) = mutex.withLock {
        if (session === deleted) {
            generation += 1
            session = null
            playlistAccess = null
            mutableStatus.value = PoleAccountStatus.SignedOut
        }
    }

    /** Best-effort: connect YouTube playlists using the token stored on the account server. */
    suspend fun connectPlaylistsFromAccount(): Boolean {
        val start = mutex.withLock {
            val current = session ?: return false
            if (deletingSession != null) return false
            generation += 1
            val operation = generation
            mutableStatus.value = signedIn(current, playlistAccess != null, true)
            val completion = CompletableDeferred<Unit>()
            pendingConsents.add(completion)
            Triple(operation, current, completion)
        }
        try {
            val access = gateway.youtubeAccessToken(start.second)
            return mutex.withLock {
                if (generation != start.first || session !== start.second) false else {
                    require(access.accountId == start.second.accountId)
                    playlistAccess = access
                    mutableStatus.value = signedIn(start.second, true)
                    true
                }
            }
        } catch (e: CancellationException) {
            withContext(NonCancellable) { mutex.withLock { restoreStatus(start.first, start.second) } }
            throw e
        } catch (_: Exception) {
            mutex.withLock { restoreStatus(start.first, start.second) }
            return false
        } finally {
            withContext(NonCancellable) {
                mutex.withLock { pendingConsents.remove(start.third); start.third.complete(Unit) }
            }
        }
    }

    suspend fun playlists(pageToken: String? = null): YouTubePage<YouTubePlaylist> {
        val snapshot = mutex.withLock {
            val access = playlistAccess ?: throw PoleAccountException()
            Triple(generation, session, access)
        }
        val page = try { playlistReader.playlists(snapshot.third, pageToken) }
        catch (e: YouTubeAuthorizationException) {
            invalidateRejectedAccess(snapshot.first, snapshot.second, snapshot.third)
            throw e
        }
        val current = mutex.withLock { generation == snapshot.first && session === snapshot.second && playlistAccess === snapshot.third }
        if (!current) throw PoleAccountException()
        return page
    }

    suspend fun playlistItems(playlistId: String, pageToken: String? = null): YouTubePage<YouTubePlaylistItem> {
        val snapshot = mutex.withLock {
            val access = playlistAccess ?: throw PoleAccountException()
            Triple(generation, session, access)
        }
        val page = try { playlistReader.playlistItems(snapshot.third, playlistId, pageToken) }
        catch (e: YouTubeAuthorizationException) {
            invalidateRejectedAccess(snapshot.first, snapshot.second, snapshot.third)
            throw e
        }
        val current = mutex.withLock { generation == snapshot.first && session === snapshot.second && playlistAccess === snapshot.third }
        if (!current) throw PoleAccountException()
        return page
    }

    private suspend fun invalidateRejectedAccess(operation: Long, current: PoleSession?, access: BoundYouTubeAccess) = mutex.withLock {
        // A slow 401 from an older token must never disconnect a newly authorized account/token.
        if (generation == operation && session === current && playlistAccess === access) {
            generation += 1
            playlistAccess = null
            current?.let { mutableStatus.value = signedIn(it, false) }
        }
    }

    private fun restoreStatus(operation: Long, current: PoleSession) {
        if (generation == operation && session === current) {
            mutableStatus.value = signedIn(current, playlistAccess != null)
        }
    }
}
