package org.simpmusic.listentogether

import com.maxrave.logger.Logger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.coroutines.CoroutineContext

private const val TAG = "ListenTogetherSession"

/** Where the socket is, independent of whether a room has been joined. */
sealed interface ConnectionState {
    data object Disconnected : ConnectionState

    data object Connecting : ConnectionState

    data class Connected(val serverVersion: String) : ConnectionState

    /** Retries are exhausted or the server refused us; the user has to act. */
    data class Failed(val reason: String) : ConnectionState
}

/** One person in the room, as the UI needs them. */
data class RoomMember(
    val userId: String,
    val username: String,
    val isHost: Boolean,
    val isConnected: Boolean,
    /** True while this member has not answered `buffer_ready` for the current track. */
    val isBuffering: Boolean = false,
)

data class PendingJoin(
    val userId: String,
    val username: String,
)

data class PendingSuggestion(
    val suggestionId: String,
    val fromUsername: String,
    val track: TrackInfo,
)

data class ListenTogetherState(
    val connection: ConnectionState = ConnectionState.Disconnected,
    /** Null until a room is created or joined. */
    val roomCode: String? = null,
    val selfUserId: String = "",
    val isHost: Boolean = false,
    /** Set only after a server has acknowledged the PoleMusic extension. */
    val sharedControl: Boolean = false,
    val waitForAll: Boolean = false,
    val roomEpoch: Long = 0L,
    val barrierActive: Boolean = false,
    /** Intended play state while the server is holding the timeline. */
    val barrierPlayIntent: Boolean = false,
    val barrierGeneration: Long = 0L,
    val barrierStartAt: Long = 0L,
    /** Strict-mode ordering fence shared by actions, barriers and snapshots. */
    val serverRevision: Long = 0L,
    val serverFeatures: List<String> = emptyList(),
    /** This room/request must satisfy the public-beta policy, including after reconnect. */
    internal val betaPolicyRequired: Boolean = false,
    val lastActionOriginUserId: String = "",
    val members: List<RoomMember> = emptyList(),
    val joinRequests: List<PendingJoin> = emptyList(),
    val suggestions: List<PendingSuggestion> = emptyList(),
    val chatMessages: List<PoleChatPayload> = emptyList(),
    val currentTrack: TrackInfo? = null,
    val isPlaying: Boolean = false,
    val position: Long = 0L,
    /**
     * The room's queue, in the host's order.
     *
     * Without this a guest only ever knows the *current* track, so the moment it ends they carry
     * on with whatever their own player had queued — which is everyone listening to something
     * different one track later.
     */
    val queue: List<TrackInfo> = emptyList(),
    /** Non-empty while the room is held at the buffer barrier. */
    val waitingFor: List<String> = emptyList(),
    /** Server time the last transport command was captured at; 0 when unknown. */
    val lastActionServerTime: Long = 0L,
    /**
     * The code we asked to join and have not heard back about.
     *
     * Joining is not immediate — the host has to approve it — and without this the UI has nothing
     * to show between sending `join_room` and `join_approved` arriving, so a wrong code and a host
     * who simply has not looked at their phone are indistinguishable: both look like nothing
     * happened.
     */
    val pendingJoinCode: String? = null,
    /** Set once and cleared by the UI, so a transient failure cannot wedge the screen. */
    val error: String? = null,
) {
    val inRoom: Boolean get() = roomCode != null
    val isConnected: Boolean get() = connection is ConnectionState.Connected

    /** Names, not ids — "Waiting for Long" is the only useful phrasing of the barrier. */
    val waitingForNames: List<String>
        get() = waitingFor.mapNotNull { id -> members.firstOrNull { it.userId == id }?.username }
}

/**
 * The room state machine.
 *
 * Consumes [ListenTogetherClient.events] and never touches a frame, which is what keeps it
 * testable without a socket and identical on Android and Desktop — the two platforms run entirely
 * separate player handlers, so anything that reached into playback from here would have to be
 * written twice.
 */
class ListenTogetherSession(
    private val client: ListenTogetherClient,
    dispatcher: CoroutineContext = Dispatchers.Default,
) : CoroutineScope {
    override val coroutineContext: CoroutineContext = SupervisorJob() + dispatcher

    private val _state = MutableStateFlow(ListenTogetherState())
    val state: StateFlow<ListenTogetherState> = _state.asStateFlow()

    private var pump: Job? = null

    private data class OutgoingPlayback(val roomCode: String, val userId: String, val payload: PlaybackActionPayload)
    private val outgoingPlayback = Channel<OutgoingPlayback>(capacity = 128)

    private val hostTrackActions = setOf(
        PlaybackActions.SEEK, PlaybackActions.SKIP_NEXT, PlaybackActions.SKIP_PREV, PlaybackActions.CHANGE_TRACK,
    )


    init {
        // Preserve local capture order, especially change-track followed by play. Discard commands
        // captured for a room or member that has since changed, rather than replaying after leave.
        launch {
            for (item in outgoingPlayback) {
                val s = _state.value
                if (s.roomCode != item.roomCode || s.selfUserId != item.userId ||
                    !s.isConnected || !(s.isHost || s.sharedControl)) continue
                if (!s.isHost && item.payload.action in hostTrackActions) continue
                if (!client.send(MessageTypes.PLAYBACK_ACTION, item.payload)) {
                    _state.update { it.copy(error = "Playback update could not be sent") }
                }
            }
        }
    }

    private fun enqueuePlayback(payload: PlaybackActionPayload) {
        val s = _state.value
        val room = s.roomCode ?: return
        if (!s.isConnected || !(s.isHost || s.sharedControl)) return
        if (!s.isHost && payload.action in hostTrackActions) return
        if (outgoingPlayback.trySend(OutgoingPlayback(room, s.selfUserId, payload)).isFailure) {
            _state.update { it.copy(error = "Too many playback updates; try again") }
        }
    }

    /** Host-side conveniences from settings; both default off, matching the design's toggles. */
    var autoApproveJoins: Boolean = false
    var autoApproveSuggestions: Boolean = false

    /** Opens the socket. Joining a room is a separate, later step. */
    fun connect() {
        if (pump == null) {
            pump = launch { client.events.collect(::onEvent) }
        }
        _state.update { it.copy(connection = ConnectionState.Connecting, error = null) }
        client.connect()
    }

    fun disconnect() {
        client.disconnect()
        _state.value = ListenTogetherState()
    }

    fun createRoom(username: String, sharedControl: Boolean = false, requireBetaFeatures: Boolean = false) =
        launch {
            if (requireBetaFeatures && (!sharedControl || !BetaRoomPolicy.supports(_state.value.serverFeatures))) {
                _state.update { it.copy(error = "This server cannot create a beta room with shared play and queue, wait-for-everyone, and chat.") }
                return@launch
            }
            if (sharedControl && !listOf("pole_shared_control_v1", "origin_tag").all { it in _state.value.serverFeatures }) {
                _state.update { it.copy(error = "This server does not support shared control") }
                return@launch
            }
            // Negotiate the loading barrier only where the server supports it.
            // The current public server uses the compatible legacy room protocol.
            val strictLoading = "pole_wait_for_all_v3" in _state.value.serverFeatures
            pendingUsername = username.trim()
            _state.update { it.copy(betaPolicyRequired = requireBetaFeatures, error = null) }
            if (!client.send(MessageTypes.CREATE_ROOM, CreateRoomPayload(username = pendingUsername, poleSharedControl = sharedControl, poleWaitForAll = strictLoading))) {
                _state.update { it.copy(betaPolicyRequired = false, error = "Not connected") }
            }
        }

    fun joinRoom(
        roomCode: String,
        username: String,
        requireBetaFeatures: Boolean = false,
    ) = launch {
        if (requireBetaFeatures && !BetaRoomPolicy.supports(_state.value.serverFeatures)) {
            _state.update { it.copy(error = "This server cannot join a beta room with shared play and queue, wait-for-everyone, and chat.") }
            return@launch
        }
        pendingUsername = username.trim()
        val code = roomCode.trim().uppercase()
        _state.update { it.copy(pendingJoinCode = code, betaPolicyRequired = requireBetaFeatures, error = null) }
        val sent = client.send(MessageTypes.JOIN_ROOM, JoinRoomPayload(roomCode = code, username = pendingUsername))
        if (!sent) {
            _state.update { it.copy(pendingJoinCode = null, betaPolicyRequired = false, error = "Not connected") }
        }
    }

    /** Close a beta join attempt so a late approval cannot silently join after cancellation. */
    fun cancelJoin() {
        if (_state.value.betaPolicyRequired && _state.value.pendingJoinCode != null) {
            client.disconnect()
            _state.value = ListenTogetherState()
        } else _state.update { it.copy(pendingJoinCode = null) }
    }

    fun leaveRoom() =
        launch {
            client.send(MessageTypes.LEAVE_ROOM, LeaveRoomPayload())
            // The server sends nothing back for leave_room, so the local state is cleared here —
            // waiting for a confirmation that never arrives would leave the room UI on screen.
            _state.update {
                it.copy(
                    roomCode = null,
                    isHost = false,
                    sharedControl = false,
                    betaPolicyRequired = false,
                    waitForAll = false, barrierActive = false, barrierGeneration = 0L, barrierStartAt = 0L, serverRevision = 0L,
                    lastActionOriginUserId = "",
                    members = emptyList(),
                    joinRequests = emptyList(),
                    suggestions = emptyList(),
                    chatMessages = emptyList(),
                    currentTrack = null,
                    queue = emptyList(),
                    isPlaying = false,
                    position = 0L,
                    lastActionServerTime = 0L,
                    waitingFor = emptyList(),
                )
            }
        }

    fun sendChat(text: String) = launch {
        val current = _state.value
        val message = text.trim().take(250)
        if (!current.inRoom || !current.isConnected || message.isBlank()) return@launch
        if ("pole_chat_v1" !in current.serverFeatures) {
            _state.update { it.copy(error = "This server does not support room chat") }
            return@launch
        }
        if (!client.send(MessageTypes.POLE_CHAT, PoleChatPayload(text = message))) {
            _state.update { it.copy(error = "Message could not be sent") }
        }
    }

    fun approveJoin(userId: String) =
        launch {
            client.send(MessageTypes.APPROVE_JOIN, ApproveJoinPayload(userId = userId))
            _state.update { s -> s.copy(joinRequests = s.joinRequests.filterNot { it.userId == userId }) }
        }

    fun rejectJoin(userId: String) =
        launch {
            client.send(MessageTypes.REJECT_JOIN, RejectJoinPayload(userId = userId))
            _state.update { s -> s.copy(joinRequests = s.joinRequests.filterNot { it.userId == userId }) }
        }

    fun approveSuggestion(suggestionId: String) =
        launch {
            client.send(MessageTypes.APPROVE_SUGGESTION, ApproveSuggestionPayload(suggestionId = suggestionId))
            dropSuggestion(suggestionId)
        }

    fun rejectSuggestion(suggestionId: String) =
        launch {
            client.send(MessageTypes.REJECT_SUGGESTION, RejectSuggestionPayload(suggestionId = suggestionId))
            dropSuggestion(suggestionId)
        }

    fun kickUser(userId: String) =
        launch { client.send(MessageTypes.KICK_USER, KickUserPayload(userId = userId)) }

    fun transferHost(userId: String) =
        launch { client.send(MessageTypes.TRANSFER_HOST, TransferHostPayload(newHostId = userId)) }

    fun suggestTrack(track: TrackInfo) =
        launch { client.send(MessageTypes.SUGGEST_TRACK, SuggestTrackPayload(trackInfo = track)) }

    /**
     * Publishes one transport command to the room. Host only — the server ignores it from a guest.
     *
     * `capturedAtServerTime` is what lets a late-arriving PLAY still land on the right position:
     * the receiver advances [position] by however long the frame spent in flight, measured on the
     * SERVER's clock rather than its own. Sending 0 (an uncalibrated clock) is safe — the receiver
     * treats it as "unknown" and uses the raw position.
     */
    fun sendPlaybackAction(
        action: String,
        trackId: String,
        position: Long,
        trackInfo: TrackInfo?,
        queue: List<TrackInfo> = emptyList(),
        queueTitle: String = "",
        trackPlayIntent: Boolean? = null,
    ) {
        enqueuePlayback(
            PlaybackActionPayload(
                action = action,
                trackId = trackId,
                position = position,
                trackInfo = trackInfo,
                // Carried on the SAME message as the track deliberately. Sent separately they are
                // two independent sends with no ordering guarantee, and a queue arriving after the
                // track means the guest has already committed to a one-track queue — it then plays
                // its own next song and the room splits one track later.
                queue = queue,
                queueTitle = queueTitle,
                poleTrackIntent = when (trackPlayIntent) { null -> 0; false -> 1; true -> 2 },
                capturedAtServerTime = client.serverNow() ?: 0L,
            ),
        )
    }

    /** Publishes the whole queue. Host only; guests take the host's order verbatim. */
    fun sendQueue(
        tracks: List<TrackInfo>,
        queueTitle: String,
    ) {
        enqueuePlayback(
            PlaybackActionPayload(
                action = PlaybackActions.SYNC_QUEUE,
                queue = tracks,
                queueTitle = queueTitle,
                capturedAtServerTime = client.serverNow() ?: 0L,
            ),
        )
    }

    fun serverNow(): Long? = client.serverNow()

    suspend fun reportPoleReady(trackId: String, generation: Long): Boolean =
        client.send(MessageTypes.POLE_READY, PoleReadyPayload(trackId, generation))

    /** See `ServerClock.positionAt` — corrects a room position for time spent in flight. */
    fun positionAt(
        position: Long,
        isPlaying: Boolean,
    ): Long = client.positionAt(position, _state.value.lastActionServerTime, isPlaying)

    /**
     * Asks the server for the room's current state.
     *
     * This is how a guest rejoins the room's timeline after driving its own transport: the server
     * answers `sync_state` with the live position, so pressing play lands where everyone else
     * actually is rather than where this device happened to stop.
     */
    fun requestSync() =
        launch {
            client.send(MessageTypes.REQUEST_SYNC, null)
        }

    /** Answers the buffer barrier for [trackId]; until every member does, nobody hears anything. */
    fun reportBufferReady(trackId: String) =
        launch { client.send(MessageTypes.BUFFER_READY, BufferReadyPayload(trackId = trackId)) }

    fun clearError() = _state.update { it.copy(error = null) }

    fun release() {
        outgoingPlayback.close()
        client.release()
        pump = null
    }

    private fun dropSuggestion(id: String) =
        _state.update { s -> s.copy(suggestions = s.suggestions.filterNot { it.suggestionId == id }) }

    private fun onEvent(event: ListenTogetherEvent) {
        when (event) {
            is ListenTogetherEvent.Connected -> {
                if (_state.value.betaPolicyRequired && !BetaRoomPolicy.supports(event.features)) {
                    rejectIncompatibleBetaRoom()
                } else _state.update { it.copy(connection = ConnectionState.Connected(event.serverVersion), serverFeatures = event.features) }
            }

            is ListenTogetherEvent.ClockReady -> Unit

            is ListenTogetherEvent.Disconnected ->
                _state.update {
                    if (event.willRetry) {
                        it.copy(
                            connection = ConnectionState.Connecting,
                            barrierActive = it.waitForAll,
                            barrierGeneration = if (it.waitForAll) 0L else it.barrierGeneration,
                            barrierStartAt = if (it.waitForAll) 0L else it.barrierStartAt,
                            waitingFor = if (it.waitForAll) emptyList() else it.waitingFor,
                        )
                    } else {
                        // Losing the socket loses the room with it; leaving the room UI up would
                        // offer controls that silently do nothing.
                        ListenTogetherState(connection = ConnectionState.Failed(event.reason ?: "Disconnected"))
                    }
                }

            is ListenTogetherEvent.Message -> onMessage(event.type, event.payload)
        }
    }

    private fun rejectIncompatibleBetaRoom() {
        client.disconnect() // also forgets the reconnect token
        val message = "This room does not support the required beta controls, waiting, and chat."
        _state.value = ListenTogetherState(connection = ConnectionState.Failed(message), error = message)
    }

    private fun onMessage(
        type: String,
        payload: Any?,
    ) {
        // Discard already-buffered room frames after a policy rejection/explicit disconnect.
        if (_state.value.connection is ConnectionState.Failed || _state.value.connection is ConnectionState.Disconnected) return
        when (type) {
            MessageTypes.POLE_CHAT -> {
                val p = payload as? PoleChatPayload ?: return
                _state.update { current ->
                    if (!current.inRoom || p.userId.isBlank() || p.text.isBlank()) current
                    else current.copy(chatMessages = (current.chatMessages + p).takeLast(100))
                }
            }

            MessageTypes.ROOM_CREATED -> {
                val p = payload as? RoomCreatedPayload ?: return
                val current = _state.value
                if (current.betaPolicyRequired && !BetaRoomPolicy.accepts(current.serverFeatures, p.poleSharedControl, p.poleWaitForAll)) {
                    rejectIncompatibleBetaRoom(); return
                }
                _state.update {
                    it.copy(
                        roomCode = p.roomCode,
                        chatMessages = emptyList(),
                        selfUserId = p.userId,
                        isHost = true,
                        sharedControl = p.poleSharedControl,
                        waitForAll = p.poleWaitForAll,
                        roomEpoch = it.roomEpoch + 1L,
                        serverRevision = 0L,
                        barrierActive = false,
                        barrierGeneration = 0L,
                        barrierStartAt = 0L,
                        waitingFor = emptyList(),
                        currentTrack = null,
                        queue = emptyList(),
                        isPlaying = false,
                        position = 0L,
                        lastActionServerTime = 0L,
                        lastActionOriginUserId = "",
                        // The server sends no member list for a brand-new room: the host is alone
                        // in it, and USER_JOINED carries everyone who arrives afterwards.
                        members = listOf(RoomMember(p.userId, pendingUsername, isHost = true, isConnected = true)),
                    )
                }
            }

            MessageTypes.JOIN_APPROVED -> {
                val p = payload as? JoinApprovedPayload ?: return
                val current = _state.value
                if (current.betaPolicyRequired && (current.pendingJoinCode != p.roomCode ||
                    !BetaRoomPolicy.accepts(current.serverFeatures, p.state?.poleSharedControl == true, p.state?.poleWaitForAll == true))) {
                    rejectIncompatibleBetaRoom(); return
                }
                // Ask for the current state explicitly: JoinApproved carries whatever the server
                // last heard, which is nothing at all if the host has not issued a command yet.
                launch { client.send(MessageTypes.REQUEST_SYNC, null) }
                _state.update {
                    it.copy(
                        roomCode = p.roomCode,
                        chatMessages = emptyList(),
                        selfUserId = p.userId,
                        isHost = false,
                        sharedControl = p.state?.poleSharedControl ?: false,
                        waitForAll = p.state?.poleWaitForAll ?: false,
                        roomEpoch = it.roomEpoch + 1L,
                        serverRevision = p.state?.revision ?: 0L,
                        barrierActive = p.state?.poleWaitForAll == true && p.state.currentTrack != null,
                        barrierGeneration = 0L,
                        barrierStartAt = 0L,
                        waitingFor = emptyList(),
                        pendingJoinCode = null,
                        members = p.state?.users.orEmpty().map { u -> u.toMember() },
                        queue = p.state?.queue.orEmpty(),
                        currentTrack = p.state?.currentTrack,
                        isPlaying = p.state?.isPlaying ?: false,
                        position = p.state?.position ?: 0L,
                        lastActionServerTime = p.state?.lastUpdate ?: 0L,
                        lastActionOriginUserId = "",
                    )
                }
            }

            MessageTypes.RECONNECTED -> {
                val p = payload as? ReconnectedPayload ?: return
                val restored = p.state
                val current = _state.value
                if (current.betaPolicyRequired && (current.roomCode != p.roomCode ||
                    !BetaRoomPolicy.accepts(current.serverFeatures, restored?.poleSharedControl == true, restored?.poleWaitForAll == true))) {
                    rejectIncompatibleBetaRoom(); return
                }
                if (restored == null) return
                _state.update {
                    it.copy(
                        roomCode = p.roomCode,
                        selfUserId = p.userId,
                        isHost = p.isHost,
                        sharedControl = restored.poleSharedControl,
                        waitForAll = restored.poleWaitForAll,
                        roomEpoch = it.roomEpoch + 1L,
                        // The reconnect snapshot precedes the new barrier frame.
                        // Keep strict playback paused in the gap.
                        barrierActive = restored.poleWaitForAll && restored.currentTrack != null,
                        barrierGeneration = 0L,
                        barrierStartAt = 0L,
                        serverRevision = restored.revision,
                        waitingFor = emptyList(),
                        pendingJoinCode = null,
                        members = restored.users.map { user -> user.toMember() },
                        queue = restored.queue,
                        currentTrack = restored.currentTrack,
                        isPlaying = restored.isPlaying,
                        position = restored.position,
                        lastActionServerTime = restored.lastUpdate,
                        lastActionOriginUserId = "",
                    )
                }
                launch { client.send(MessageTypes.REQUEST_SYNC, null) }
            }

            MessageTypes.JOIN_REJECTED ->
                _state.update {
                    it.copy(
                        pendingJoinCode = null,
                        error = (payload as? JoinRejectedPayload)?.reason?.ifBlank { null } ?: "The host declined",
                    )
                }

            MessageTypes.JOIN_REQUEST -> {
                val p = payload as? JoinRequestPayload ?: return
                if (autoApproveJoins) {
                    approveJoin(p.userId)
                    return
                }
                _state.update { s ->
                    if (s.joinRequests.any { it.userId == p.userId }) {
                        s
                    } else {
                        s.copy(joinRequests = s.joinRequests + PendingJoin(p.userId, p.username))
                    }
                }
            }

            MessageTypes.USER_JOINED -> {
                val p = payload as? UserJoinedPayload ?: return
                _state.update { s ->
                    if (s.members.any { it.userId == p.userId }) {
                        s
                    } else {
                        s.copy(members = s.members + RoomMember(p.userId, p.username, isHost = false, isConnected = true))
                    }
                }
            }

            MessageTypes.USER_LEFT -> {
                val p = payload as? UserLeftPayload ?: return
                _state.update { s -> s.copy(members = s.members.filterNot { it.userId == p.userId }) }
            }

            MessageTypes.USER_DISCONNECTED -> {
                val p = payload as? UserDisconnectedPayload ?: return
                _state.update { s -> s.copy(members = s.members.map { if (it.userId == p.userId) it.copy(isConnected = false) else it }) }
            }

            MessageTypes.USER_RECONNECTED -> {
                val p = payload as? UserReconnectedPayload ?: return
                _state.update { s -> s.copy(members = s.members.map { if (it.userId == p.userId) it.copy(isConnected = true) else it }) }
            }

            MessageTypes.HOST_CHANGED -> {
                val p = payload as? HostChangedPayload ?: return
                _state.update { s ->
                    s.copy(
                        isHost = p.newHostId == s.selfUserId,
                        members = s.members.map { it.copy(isHost = it.userId == p.newHostId) },
                    )
                }
            }

            MessageTypes.KICKED ->
                _state.value =
                    ListenTogetherState(
                        connection = _state.value.connection,
                        error = (payload as? KickedPayload)?.reason ?: "Removed from the room",
                    )

            MessageTypes.POLE_BARRIER -> {
                val p = payload as? PoleBarrierPayload ?: return
                _state.update { it.applyPoleBarrier(p) }
            }

            MessageTypes.BUFFER_WAIT -> {
                val p = payload as? BufferWaitPayload ?: return
                _state.update { s ->
                    if (s.waitForAll) return@update s
                    s.copy(
                        waitingFor = p.waitingFor,
                        members = s.members.map { it.copy(isBuffering = it.userId in p.waitingFor) },
                    )
                }
            }

            MessageTypes.BUFFER_COMPLETE ->
                _state.update { s -> if (s.waitForAll) s else s.copy(waitingFor = emptyList(), members = s.members.map { it.copy(isBuffering = false) }) }

            MessageTypes.SYNC_STATE -> {
                val p = payload as? SyncStatePayload ?: return
                _state.update { it.applySyncSnapshot(p) }
            }

            MessageTypes.SYNC_PLAYBACK, MessageTypes.PLAYBACK_ACTION -> {
                val p = payload as? PlaybackActionPayload ?: return
                _state.update { it.applyPlaybackUpdate(p) }
            }

            MessageTypes.SUGGESTION_RECEIVED -> {
                val p = payload as? SuggestionReceivedPayload ?: return
                val track = p.trackInfo ?: return
                if (autoApproveSuggestions) {
                    approveSuggestion(p.suggestionId)
                    return
                }
                _state.update { s ->
                    if (s.suggestions.any { it.suggestionId == p.suggestionId }) {
                        s
                    } else {
                        s.copy(suggestions = s.suggestions + PendingSuggestion(p.suggestionId, p.fromUsername, track))
                    }
                }
            }

            MessageTypes.ERROR -> {
                val p = payload as? ErrorPayload ?: return
                // `rate_limited` is about one message, not the session, and showing it would put an
                // alarming banner up for something the user cannot act on.
                if (p.code != "rate_limited") {
                    Logger.w(TAG, "Server error ${p.code}: ${p.message}")
                    // An error while waiting to be let in ends that wait — most often a bad code.
                    _state.update {
                        it.copy(pendingJoinCode = null, error = p.message.ifBlank { p.code })
                    }
                }
            }
        }
    }

    /**
     * The name the user typed, kept so ROOM_CREATED can name the host.
     *
     * The server echoes the room code and user id back but not the username it was given, and the
     * host has to appear in their own member list like everyone else.
     */
    private var pendingUsername: String = ""
}

private fun UserInfo.toMember() =
    RoomMember(
        userId = userId,
        username = username,
        isHost = isHost,
        isConnected = isConnected,
    )
