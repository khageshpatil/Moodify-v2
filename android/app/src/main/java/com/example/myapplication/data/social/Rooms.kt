package com.moodify.app.data.social

import android.util.Log
import com.moodify.app.data.Track
import com.moodify.app.player.PlaybackManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.abs

data class RoomMember(val code: String, val displayName: String, val role: String)
data class RoomChatLine(val from: String, val displayName: String, val text: String)

/** What the room is doing, as this phone understands it. */
data class RoomUiState(
    val roomId: String,
    val you: String = "",
    val role: String = "listener",
    val hostCode: String? = null,
    val members: List<RoomMember> = emptyList(),
    val track: Track? = null,
    val playing: Boolean = false,
    val anchorPositionMs: Long = 0,
    val anchorServerTime: Long = 0,
    val queue: List<Track> = emptyList(),
    val chat: List<RoomChatLine> = emptyList(),
    val suggestions: List<Pair<String, Track>> = emptyList(),
    val connected: Boolean = false,
    val error: String? = null,
    /** Following a friend: a one-way "room" fed by their listening now, no server room (rooms.md §7). */
    val followingCode: String? = null,
    val followingName: String? = null,
    /** Who picked the song playing: a member's name, "Autoplay", or null (older rooms). */
    val trackPickedBy: String? = null,
    /** Who picked each queued song, in queue order. */
    val queuePickedBy: List<String?> = emptyList(),
    /** The last few songs played, oldest first, for people who just joined (rooms.md §6). */
    val history: List<Track> = emptyList(),
    /** Pass the aux: everyone adds songs, one pick per person in turn. */
    val passAux: Boolean = false,
    /** Thumbs-up counts on suggestions, by song id. */
    val votes: Map<String, Int> = emptyMap(),
) {
    val isFollowing: Boolean get() = followingCode != null
    val canControl: Boolean get() = !isFollowing && (role == "host" || role == "dj")
    val isHost: Boolean get() = !isFollowing && role == "host"
    /** Adding to the queue (rather than suggesting): hosts, DJs, and everyone while Pass the aux is on. */
    val canAdd: Boolean get() = canControl || (!isFollowing && passAux)
}

/** A room or Listen along that just ended, for the session card. */
data class ListeningSession(
    val minutes: Int,
    val people: List<String>,
    val songs: List<Track>,
    val wasRoom: Boolean,
)

/**
 * Listen together (docs/social-protocol/rooms.md). Every device plays the song
 * itself; the room shares a clock. The host's (and DJs') own player is the
 * source of truth; everyone else follows it and corrects drift by playing
 * ±3% faster for a moment, or seeking when far off.
 */
class RoomController(
    private val client: SocialClient,
    private val playback: PlaybackManager,
    private val token: suspend () -> String?,
    private val sendInvite: suspend (SocialUser, String, Track?) -> Unit,
    private val presenceOf: (String) -> kotlinx.coroutines.flow.Flow<FriendPresence?> = { kotlinx.coroutines.flow.flowOf(null) },
    private val serverClock: () -> Long? = { null },
    private val syncClock: () -> Unit = {},
    /** Who you listen along to now (null: nobody); only that friend is told (friends.md §4.3). */
    private val onAlongChanged: (String?) -> Unit = {},
    /** A song to play after the given one (its radio), for a host whose room queue ran out. */
    private val radioAfter: suspend (Track) -> Track? = { null },
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val _room = MutableStateFlow<RoomUiState?>(null)
    val room: StateFlow<RoomUiState?> = _room.asStateFlow()

    private var socket: WebSocket? = null
    private var reconnectJob: Job? = null
    private var backoffMs = 2_000L
    private var reconnectAttempts = 0
    private var lastFollowLog = 0L
    private var jobs = mutableListOf<Job>()
    private var clockOffsetMs = 0L
    private var bestRttMs = Long.MAX_VALUE
    private var nudging = false
    private var autoplayBefore: Boolean? = null
    /** After this phone changed the room itself, don't follow until the room echoes it. */
    private var localActionUntil = 0L
    /** Following: the song this phone last loaded to match the friend, and when. */
    private var followLoaded: String? = null
    private var followLoadedAt = 0L
    /** The song a host already asked autoplay to follow, so it asks once. */
    private var autoplayedAfter: String? = null

    // The session card (IMPROVEMENT_PLAN 3.5 R3): who you listened with and what played.
    private var sessionStartedAt = 0L
    private val sessionSongs = LinkedHashMap<String, Track>()
    private val sessionPeople = LinkedHashSet<String>()
    private val _lastSession = MutableStateFlow<ListeningSession?>(null)
    /** Set when a room, or a Listen along of 10 minutes or more, ends; cleared by [dismissSession]. */
    val lastSession: StateFlow<ListeningSession?> = _lastSession.asStateFlow()
    fun dismissSession() { _lastSession.value = null }

    private val _stoppedAlong = kotlinx.coroutines.flow.MutableSharedFlow<Pair<String, String>>(extraBufferCapacity = 1)
    /** You pressed play or pause while listening along: (code, name), for "Stopped listening along · Undo". */
    val stoppedAlong: kotlinx.coroutines.flow.SharedFlow<Pair<String, String>> = _stoppedAlong

    private fun startSession() {
        sessionStartedAt = System.currentTimeMillis()
        sessionSongs.clear()
        sessionPeople.clear()
    }

    private fun noteSong(track: Track?) {
        if (track != null && track.id.isNotBlank()) sessionSongs.putIfAbsent(track.id, track)
    }

    private fun serverNow() = System.currentTimeMillis() + clockOffsetMs

    /** Where the room's song should be right now, by the room clock. */
    private fun expectedPositionMs(s: RoomUiState) =
        if (s.playing) s.anchorPositionMs + (serverNow() - s.anchorServerTime) else s.anchorPositionMs

    suspend fun create(): String {
        val t = token() ?: throw SocialException("offline", "Couldn't reach Moodify.")
        val roomId = client.createRoom(t)
        join(roomId)
        return roomId
    }

    fun join(roomId: String) {
        leave()
        Log.i(TAG, "joining room $roomId")
        _room.value = RoomUiState(roomId = roomId.uppercase())
        startSession()
        autoplayBefore = playback.autoplayEnabled
        playback.autoplayEnabled = false // the room decides what plays next
        jobs += scope.launch { connect() }
        jobs += scope.launch { syncClockForever() }
        jobs += scope.launch { followLoop() }
        jobs += scope.launch { mirrorLocalPlayback() }
        jobs += scope.launch { mirrorPlayIntents() }
    }

    /**
     * Follow a friend: this player mirrors theirs (same song, same moment) using
     * their "listening now", until you leave or play something yourself.
     */
    fun followFriend(code: String, name: String) {
        leave()
        Log.i(TAG, "following $code")
        _room.value = RoomUiState(roomId = "", hostCode = code, followingCode = code, followingName = name, connected = true)
        startSession()
        sessionPeople += name
        onAlongChanged(code)
        autoplayBefore = playback.autoplayEnabled
        playback.autoplayEnabled = false // their next song decides
        followLoaded = playback.state.value.currentTrack?.id
        followLoadedAt = System.currentTimeMillis()
        syncClock()
        jobs += scope.launch {
            presenceOf(code).collect { p ->
                val listening = p != null && p.online && p.track != null
                _room.update { s ->
                    if (s?.followingCode != code) return@update s
                    if (listening) s.copy(
                        track = p!!.track,
                        playing = p.playing,
                        anchorPositionMs = p.positionMs,
                        anchorServerTime = if (p.atServerMs > 0) p.atServerMs else p.receivedAtMs + (serverClock() ?: 0L),
                        error = null,
                    ) else s.copy(
                        playing = false,
                        anchorPositionMs = playback.currentPositionMs(),
                        anchorServerTime = serverNow(),
                        error = "$name isn't listening right now",
                    )
                }
                val s = _room.value ?: return@collect
                noteSong(s.track)
                s.track?.let { follow(s, it) }
            }
        }
        jobs += scope.launch { followLoop() }
        // Pressing play or pause yourself means you're done following.
        jobs += scope.launch {
            playback.playIntents.collect {
                val s = _room.value ?: return@collect
                if (!s.isFollowing) return@collect
                _stoppedAlong.tryEmit(code to name)
                leave()
            }
        }
    }

    private suspend fun connect() {
        val roomId = _room.value?.roomId ?: return
        val t = token() ?: return reconnectLater("Couldn't sign in to Moodify. Check your connection, or create your Moodify code first.")
        val request = Request.Builder().url(client.roomUrl(roomId, t)).build()
        socket = client.webSocketClient.newWebSocket(request, listener)
    }

    /** Lost the room: try again with backoff while the person is still in it. */
    private fun reconnectLater(error: String) {
        socket = null
        // Forever "Reconnecting…" helps no one: after a while, say it and stop trying.
        reconnectAttempts++
        if (reconnectAttempts > MAX_RECONNECTS) {
            _room.update { it?.copy(connected = false, error = "Couldn't reconnect. Leave the room and try again.") }
            return
        }
        _room.update { it?.copy(connected = false, error = error) }
        if (_room.value == null) return
        reconnectJob?.cancel()
        reconnectJob = scope.launch {
            delay(backoffMs)
            backoffMs = (backoffMs * 2).coerceAtMost(30_000)
            if (_room.value != null && socket == null) {
                bestRttMs = Long.MAX_VALUE
                connect()
            }
        }
    }

    fun leave() {
        val ending = _room.value
        if (ending != null) Log.i(TAG, "leaving room ${ending.roomId}")
        if (ending?.isFollowing == true) onAlongChanged(null)
        endSession(ending)
        reconnectJob?.cancel()
        backoffMs = 2_000
        reconnectAttempts = 0
        socket?.close(1000, "left")
        socket = null
        jobs.forEach { it.cancel() }
        jobs.clear()
        playback.nudgeRate(1f)
        autoplayBefore?.let { playback.autoplayEnabled = it }
        autoplayBefore = null
        bestRttMs = Long.MAX_VALUE
        _room.value = null
    }

    private fun endSession(ending: RoomUiState?) {
        if (ending == null || sessionStartedAt == 0L) return
        val minutes = ((System.currentTimeMillis() - sessionStartedAt) / 60_000).toInt()
        val wasRoom = !ending.isFollowing
        // A room is worth remembering once a song played; following a friend, after 10 minutes.
        val worth = if (wasRoom) sessionSongs.isNotEmpty() && minutes >= 2 else minutes >= 10
        if (worth) _lastSession.value = ListeningSession(minutes, sessionPeople.toList(), sessionSongs.values.toList(), wasRoom)
        sessionStartedAt = 0L
    }

    fun chat(text: String) = sendFromUser("room.chat", JSONObject().put("text", text))
    /** Hosts: turn Pass the aux on or off. */
    fun setPassAux(on: Boolean) = sendFromUser("room.settings", JSONObject().put("passAux", on))
    /** A thumbs-up on a listener's suggestion. */
    fun vote(trackId: String) = sendFromUser("suggestion.vote", JSONObject().put("trackId", trackId))
    fun makeDj(code: String) = sendFromUser("room.role", JSONObject().put("code", code).put("role", "dj"))
    fun makeHost(code: String) = sendFromUser("room.role", JSONObject().put("code", code).put("role", "host"))
    fun queue(track: Track) = control("queueAdd", JSONObject().put("track", trackJson(track)))
    fun next() = control("next", JSONObject())

    suspend fun invite(friend: SocialUser) {
        val s = _room.value ?: return
        sendInvite(friend, s.roomId, s.track)
    }

    // ── Hosts and DJs: their own player drives the room ─────────────────────

    /** Pushes this phone's own song changes and play/pause to the room. */
    private suspend fun mirrorLocalPlayback() {
        playback.state
            .map { Triple(it.currentTrack, it.isPlaying, it.isLoading || it.isResolving) }
            .distinctUntilChanged()
            .collect { (track, playing, busy) ->
                val s = _room.value ?: return@collect
                if (!s.canControl || track == null) return@collect
                if (track.id != s.track?.id) pushLocalTrack(track, busy)
            }
    }

    /** Pushes play/pause the host or a DJ pressed (not ones made by following the room). */
    private suspend fun mirrorPlayIntents() {
        playback.playIntents.collect { play ->
            val s = _room.value ?: return@collect
            if (!s.canControl || s.track == null || playback.state.value.currentTrack?.id != s.track.id) return@collect
            if (play == s.playing) return@collect
            localAction()
            control(if (play) "play" else "pause", JSONObject().put("positionMs", playback.currentPositionMs()))
        }
    }

    /**
     * Makes the room play [track] from where this phone is. Still loading: the
     * room schedules the start instead. Paused here: the room starts paused too.
     */
    private fun pushLocalTrack(track: Track, busy: Boolean) {
        if (socket == null || _room.value?.connected != true) return // sent again once connected
        val body = JSONObject().put("track", trackJson(track))
        if (!busy) body.put("positionMs", playback.currentPositionMs())
        localAction()
        control("setTrack", body)
        if (!busy && !playback.state.value.isPlaying) {
            control("pause", JSONObject().put("positionMs", playback.currentPositionMs()))
        }
    }

    private fun localAction() {
        localActionUntil = System.currentTimeMillis() + LOCAL_ACTION_MS
    }

    // ── Everyone: follow the room clock ─────────────────────────────────────

    private suspend fun followLoop() {
        var lastPos = -1L
        var lastAt = 0L
        var lastTrackId: String? = null
        while (scope.isActive) {
            delay(1000)
            val s = _room.value ?: continue
            if (s.isFollowing) {
                clockOffsetMs = serverClock() ?: 0L
                // You picked another song yourself: stop following.
                val local = playback.state.value
                val mine = local.currentTrack?.id
                val busy = local.isLoading || local.isResolving
                if (!busy && mine != null && mine != followLoaded && System.currentTimeMillis() - followLoadedAt > 5_000) {
                    Log.i(TAG, "stopped following: playing something else")
                    leave()
                    continue
                }
            }
            val track = s.track ?: continue
            val local = playback.state.value
            if (s.canControl && local.currentTrack?.id == track.id && !local.isLoading && !local.isResolving) {
                // A host or DJ who dragged the seek bar: move the room with them.
                val pos = playback.currentPositionMs()
                val now = System.currentTimeMillis()
                val expectedStep = if (local.isPlaying) now - lastAt else 0
                if (lastTrackId == track.id && lastPos >= 0 && abs((pos - lastPos) - expectedStep) > SEEK_DETECT_MS) {
                    localAction()
                    control("seek", JSONObject().put("positionMs", pos))
                }
                lastPos = pos
                lastAt = now
                lastTrackId = track.id
            } else {
                lastPos = -1
            }
            if (follow(s, track)) lastPos = -1
        }
    }

    /** Brings this phone's player to where the room is. True when it seeked or switched songs. */
    private fun follow(s: RoomUiState, track: Track): Boolean {
        if (System.currentTimeMillis() < localActionUntil) return false
        val local = playback.state.value
        if (local.currentTrack?.id != track.id) {
            val source = if (s.isFollowing) "Following ${s.followingName}" else "Listening room ${s.roomId}"
            followLoaded = track.id
            followLoadedAt = System.currentTimeMillis()
            playback.playTrack(track, listOf(track), source = source)
            return true
        }
        val expected = expectedPositionMs(s)
        val busy = local.isLoading || local.isResolving
        if (expected < 0) { // a scheduled start a moment from now
            if (!busy) setPlaying(false)
            return false
        }
        if (busy) return false
        setPlaying(s.playing)
        if (!s.playing) return false
        val drift = playback.currentPositionMs() - expected
        if (System.currentTimeMillis() - lastFollowLog > 5_000) {
            lastFollowLog = System.currentTimeMillis()
            Log.d(TAG, "follow ${track.id}: local=${playback.currentPositionMs()} room=$expected drift=$drift offset=$clockOffsetMs")
        }
        return when {
            abs(drift) > SEEK_THRESHOLD_MS -> {
                playback.nudgeRate(1f); nudging = false
                playback.seekTo(expected.coerceAtMost(track.durationSeconds * 1000L))
                true
            }
            abs(drift) > NUDGE_START_MS -> { playback.nudgeRate(if (drift > 0) 0.97f else 1.03f); nudging = true; false }
            nudging && abs(drift) <= NUDGE_STOP_MS -> { playback.nudgeRate(1f); nudging = false; false }
            else -> false
        }
    }

    private fun setPlaying(play: Boolean) = playback.setPlaying(play)

    // ── Wire ────────────────────────────────────────────────────────────────

    private suspend fun syncClockForever() {
        while (scope.isActive) {
            delay(60_000)
            bestRttMs = Long.MAX_VALUE // re-measure from scratch each minute
            repeat(5) {
                send("ping", JSONObject().put("t0", System.currentTimeMillis()))
                delay(200)
            }
        }
    }

    private val listener = object : WebSocketListener() {
        override fun onOpen(webSocket: WebSocket, response: Response) {
            scope.launch {
                backoffMs = 2_000
                reconnectAttempts = 0
                _room.update { it?.copy(connected = true, error = null) }
                repeat(5) { send("ping", JSONObject().put("t0", System.currentTimeMillis())); delay(200) }
            }
        }

        override fun onMessage(webSocket: WebSocket, text: String) {
            scope.launch { handle(text) }
        }

        override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
            scope.launch {
                if (socket !== webSocket) return@launch
                Log.w(TAG, "room closed: $code $reason")
                if (reason == "room_full") {
                    socket = null
                    _room.update { it?.copy(connected = false, error = "This room is full.") }
                } else reconnectLater("Reconnecting…")
            }
        }

        override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
            scope.launch {
                if (socket !== webSocket) return@launch
                Log.w(TAG, "room connection lost: ${t.javaClass.simpleName} ${t.message} (HTTP ${response?.code})")
                if (response?.code == 404) {
                    // The room ended (or never existed): nothing to reconnect to.
                    socket = null
                    _room.update { it?.copy(connected = false, error = "This room has ended.") }
                    return@launch
                }
                reconnectLater(if (response?.code == 401) "Signing in again…" else "Reconnecting…")
            }
        }
    }

    private fun handle(text: String) {
        val message = runCatching { JSONObject(text) }.getOrNull() ?: return
        val body = message.optJSONObject("body") ?: JSONObject()
        when (message.optString("type")) {
            "pong" -> {
                val t0 = body.optLong("t0")
                val rtt = System.currentTimeMillis() - t0
                if (t0 > 0 && rtt in 0 until bestRttMs) {
                    bestRttMs = rtt
                    clockOffsetMs = body.optLong("serverTime") - (t0 + rtt / 2)
                }
            }
            "room.welcome" -> _room.update { it?.copy(you = body.optString("you"), role = body.optString("role")) }
            "room.state" -> _room.update { current ->
                val members = body.optJSONArray("members").toList { m ->
                    RoomMember(m.optString("code"), m.optString("displayName"), m.optString("role"))
                }
                val you = current?.you.orEmpty()
                val queueJson = body.optJSONArray("queue")
                current?.copy(
                    trackPickedBy = body.optJSONObject("track")?.let(::pickedBy),
                    queuePickedBy = queueJson.toList(::pickedBy),
                    history = body.optJSONArray("history").toList(::parseTrack),
                    passAux = body.optBoolean("passAux"),
                    hostCode = body.optString("hostCode").takeIf(String::isNotBlank),
                    members = members,
                    role = members.firstOrNull { it.code == you }?.role ?: current.role,
                    track = body.optJSONObject("track")?.let(::parseTrack),
                    playing = body.optBoolean("playing"),
                    anchorPositionMs = body.optLong("anchorPositionMs"),
                    anchorServerTime = body.optLong("anchorServerTime"),
                    queue = body.optJSONArray("queue").toList(::parseTrack),
                )
            }.also {
                val s = _room.value ?: return@also
                noteSong(s.track)
                s.members.filter { it.code != s.you }.forEach { sessionPeople += it.displayName }
                autoplayWhenQueueEnds(s)
                val local = playback.state.value
                if (s.track == null && s.canControl) {
                    // A new room (or one that ran dry): start it with what this phone is playing.
                    local.currentTrack?.let { pushLocalTrack(it, local.isLoading || local.isResolving) }
                } else s.track?.let { follow(s, it) }
            }
            "room.chat" -> _room.update {
                it?.copy(chat = (it.chat + RoomChatLine(body.optString("from"), body.optString("displayName"), body.optString("text"))).takeLast(100))
            }
            "room.suggestion" -> _room.update { s ->
                body.optJSONObject("track")?.let(::parseTrack)?.let { track ->
                    s?.copy(suggestions = (s.suggestions + (body.optString("displayName") to track)).takeLast(20))
                } ?: s
            }
            "room.suggestion.vote" -> _room.update { s ->
                val id = body.optString("trackId").takeIf(String::isNotBlank) ?: return@update s
                s?.copy(votes = s.votes + (id to (s.votes[id] ?: 0) + 1))
            }
            "error" -> {
                val code = body.optString("code")
                Log.w("MoodifyRoom", "room error: $code")
                val message = when {
                    "full" in code -> "This room is full."
                    "forbidden" in code || "not_allowed" in code || "role" in code || "permission" in code ->
                        "Only the host or a DJ can do that."
                    else -> null
                }
                if (message != null) flash(message)
            }
        }
    }

    /**
     * Rooms keep playing (IMPROVEMENT_PLAN 3.5 R3): when the queue runs out, the host's phone
     * picks a song like the last one and starts it, marked as Autoplay. Once per song.
     */
    private fun autoplayWhenQueueEnds(s: RoomUiState) {
        val track = s.track ?: return
        val ended = !s.playing && track.durationSeconds > 0 && s.anchorPositionMs >= track.durationSeconds * 1000L - 1_500
        if (!s.isHost || s.queue.isNotEmpty() || !ended || autoplayedAfter == track.id) return
        autoplayedAfter = track.id
        scope.launch {
            val next = runCatching { radioAfter(track) }.getOrNull() ?: return@launch
            if (_room.value?.track?.id != track.id) return@launch
            localAction()
            control("setTrack", JSONObject().put("track", trackJson(next)).put("autoplay", true))
        }
    }

    private fun pickedBy(json: JSONObject): String? = when (val by = json.optString("by")) {
        "" -> null
        "autoplay" -> "Autoplay"
        else -> json.optString("byName").ifBlank { by }
    }

    private fun send(type: String, body: JSONObject) {
        socket?.send(JSONObject().put("v", 1).put("type", type).put("body", body).toString())
    }

    /** Something the person did: if the room isn't connected, say so rather than doing nothing. */
    private fun sendFromUser(type: String, body: JSONObject) {
        if (socket == null || _room.value?.connected != true) {
            if (_room.value?.error == null) flash("Not connected yet. Try again in a moment.")
            return
        }
        send(type, body)
    }

    /** A short message about something that just didn't work; it clears itself. */
    private fun flash(message: String) {
        _room.update { it?.copy(error = message) }
        scope.launch {
            delay(4_000)
            _room.update { if (it?.error == message) it.copy(error = null) else it }
        }
    }

    private fun control(action: String, body: JSONObject) = sendFromUser("room.control", body.put("action", action))

    private fun trackJson(track: Track) = JSONObject()
        .put("trackId", track.id).put("title", track.title).put("artist", track.artist)
        .put("artworkUrl", track.albumArtUrl).put("durationMs", track.durationSeconds * 1000L)

    private fun parseTrack(json: JSONObject) = Track(
        id = json.optString("trackId"),
        title = json.optString("title"),
        artist = json.optString("artist"),
        albumArtUrl = json.optString("artworkUrl"),
        durationSeconds = (json.optLong("durationMs") / 1000).toInt(),
    )

    private fun <T> JSONArray?.toList(map: (JSONObject) -> T): List<T> =
        if (this == null) emptyList() else (0 until length()).mapNotNull { optJSONObject(it)?.let(map) }

    private companion object {
        const val TAG = "MoodifyRoom"
        const val MAX_RECONNECTS = 12
        const val SEEK_THRESHOLD_MS = 1000L
        const val NUDGE_START_MS = 40L
        const val NUDGE_STOP_MS = 20L
        const val SEEK_DETECT_MS = 2500L
        const val LOCAL_ACTION_MS = 3000L
    }
}
