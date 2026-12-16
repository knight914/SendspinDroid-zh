package com.sendspindroid.lyrics

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.sendspindroid.UserSettings
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** What the sheet is showing overall: the queue, a reason it cannot, or nothing configured. */
enum class LyricsQueuePhase {
    /** First load in flight; nothing to show yet. */
    LOADING,

    /** A queue is being read; the panel has a track and lyrics or queue rows. */
    READY,

    /** Music Assistant answered, but no queue has audio to show. */
    UNAVAILABLE,

    /** The last attempt failed; [LyricsQueueUiState.statusMessage] says why. */
    ERROR
}

/** One other player the queue can be handed to. */
data class PlayerOption(val id: String, val name: String)

/** How the queue continues after the current track: in order, shuffled, or on repeat. */
enum class PlayMode { SEQUENCE, SHUFFLE, REPEAT_ONE }

/** State of the lyric block on its own, so a queue refresh does not blank the lyrics. */
enum class LyricsState { LOADING, READY, EMPTY, ERROR, NONE }

/** One row of the queue list. */
data class QueueRow(
    val index: Int,
    val title: String,
    val artist: String,
    val durationMs: Long,
    val uri: String,
    val isCurrent: Boolean,
    /** Artwork for the row, "" when the provider has none. */
    val coverUrl: String = ""
)

/**
 * Everything the sheet draws.
 *
 * One immutable snapshot rather than several flows: the track, its lyrics and
 * the queue rows all come from one poll, and a panel that showed the title of
 * one track with the lyrics of another would be worse than a slow one.
 */
data class LyricsQueueUiState(
    val phase: LyricsQueuePhase = LyricsQueuePhase.LOADING,
    val statusMessage: String? = null,
    val queueId: String = "",
    val queueName: String = "",
    val trackTitle: String = "",
    val trackArtist: String = "",
    /** Artwork URL for the current track, "" when the provider has none. */
    val coverUrl: String = "",
    /** Whether the current track is in the Music Assistant favourites. */
    val isFavorite: Boolean = false,
    /** What the queue does when this track ends; the button cycles through these. */
    val playMode: PlayMode = PlayMode.SEQUENCE,
    /**
     * The player this panel is now a remote control for, or null while the sound
     * comes out of this device.
     */
    val remotePlayerId: String? = null,
    /** Display name of [remotePlayerId], so the screen can say what it is driving. */
    val remotePlayerName: String = "",
    /** Players the queue can be handed to, filled when the picker opens. */
    val players: List<PlayerOption> = emptyList(),
    val playerPickerOpen: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val isPlaying: Boolean = false,
    val lyrics: Lyrics = Lyrics(),
    val lyricsState: LyricsState = LyricsState.NONE,
    val lyricsError: String? = null,
    val currentLine: Int = -1,
    val rows: List<QueueRow> = emptyList(),
    val rowsLoading: Boolean = false,
    val rowsError: String? = null,
    val playingIndex: Int = -1,
    val actionError: String? = null,
    /** True while a `play_index` is in flight, which disables the rows. */
    val operationInFlight: Boolean = false
)

/**
 * Polls Music Assistant for the queue that is playing, its lyrics and its
 * contents.
 *
 * Polling lives here, not in the composable: [start] and [stop] are called from
 * the sheet's lifecycle, so closing the panel cancels the coroutine and stops
 * every request. Nothing polls in the background.
 *
 * Lyrics are cached per track for the life of the process. Music Assistant
 * computes them (and may fetch them from LRCLIB) on request, so asking once
 * per track is the difference between a panel that opens instantly the second
 * time and one that waits on the network again.
 */
class LyricsQueueViewModel : ViewModel() {

    companion object {
        private const val TAG = "LyricsQueueVM"

        /**
         * How often the queue is polled.
         *
         * Three seconds rather than two: the line being sung changes at that
         * order of magnitude, and on this hardware every poll re-renders the
         * column, which is visible as stutter while scrolling.
         */
        private const val REFRESH_INTERVAL_MS = 3_000L

        /** After a failure, wait longer, so a sleeping server is not hammered. */
        private const val ERROR_INTERVAL_MS = 5_000L

        /** Paused playback changes nothing worth a fast poll. */
        private const val PAUSED_INTERVAL_MS = 8_000L

        /** While the screen is not visible the column is not on screen at all. */
        private const val BACKGROUND_INTERVAL_MS = 20_000L

        /** Rows before the current one, so the playing track is not at the very top. */
        private const val ROWS_ABOVE_CURRENT = 5

        /** Process-wide, so reopening the sheet does not refetch a track's lyrics. */
        private val lyricsCache = HashMap<String, Lyrics>()

        /**
         * Favourites this panel has just written, keyed by track uri.
         *
         * Music Assistant does not refresh the `favorite` flag on a queue entry
         * after `music/favorites/add_item`, so reading it back on the next poll
         * would flip the heart off two seconds after the user turned it on. The
         * write is what the user asked for; it wins until the app restarts.
         */
        private val favoriteOverrides = HashMap<String, Boolean>()
    }

    private val _state = MutableStateFlow(LyricsQueueUiState())
    val state: StateFlow<LyricsQueueUiState> = _state.asStateFlow()

    private var pollJob: Job? = null

    /** False while the now-playing screen is not visible. */
    private var screenVisible = true

    /** The queue chosen on the first successful poll; resolved again only if it disappears. */
    private var queueId: String? = null

    /**
     * The track the screen is actually playing, as the speaker reports it.
     *
     * A household has several Music Assistant queues; picking "the one that is
     * playing" can land on somebody else's. The screen knows what it is playing,
     * so that name is what decides which queue this panel follows.
     */
    private var playingTitle: String? = null

    /** The screen reports when it is actually on screen, so the poll can idle. */
    fun setScreenVisible(visible: Boolean) {
        screenVisible = visible
    }

    /** Called by the now-playing screen whenever the track changes. */
    fun syncPlayingTitle(title: String) {
        val next = title.trim()
        if (next.isBlank() || next == playingTitle) return
        playingTitle = next
        // Re-resolve the queue: the previous pick may belong to another player.
        queueId = null
        lyricsKey = null
        rowsDirty = true
    }

    /** Set when the queue contents need refetching: on open, on a track change and after a jump. */
    private var rowsDirty = true

    /** The track whose lyrics the cache holds for the current state. */
    private var lyricsKey: String? = null

    /** Starts polling. Idempotent: a second call while running does nothing. */
    fun start() {
        if (pollJob?.isActive == true) return
        rowsDirty = true
        pollJob = viewModelScope.launch {
            while (isActive) {
                val wait = try {
                    refresh()
                    when {
                        !screenVisible -> BACKGROUND_INTERVAL_MS
                        _state.value.isPlaying -> REFRESH_INTERVAL_MS
                        else -> PAUSED_INTERVAL_MS
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (t: Throwable) {
                    Log.w(TAG, "Refresh failed", t)
                    _state.update {
                        it.copy(
                            phase = LyricsQueuePhase.ERROR,
                            statusMessage = t.message ?: "Music Assistant request failed"
                        )
                    }
                    ERROR_INTERVAL_MS
                }
                delay(wait)
            }
        }
    }

    /** Stops polling and drops the connection work in flight. Called when the sheet closes. */
    fun stop() {
        pollJob?.cancel()
        pollJob = null
    }

    override fun onCleared() {
        stop()
        super.onCleared()
    }

    /**
     * Retry from the UI.
     *
     * Clears the cached lyrics for the current track so a track whose lyrics
     * failed to load is asked for again; everything else simply polls once more.
     */
    fun retry() {
        val key = lyricsKey
        if (key != null) {
            synchronized(lyricsCache) { lyricsCache.remove(key) }
            lyricsKey = null
        }
        rowsDirty = true
        _state.update {
            it.copy(
                phase = LyricsQueuePhase.LOADING,
                statusMessage = null,
                rowsError = null,
                lyricsError = null,
                actionError = null
            )
        }
        start()
    }

    /** Play or pause the queue this panel is showing. */
    fun togglePlayPause() {
        val remote = _state.value.remotePlayerId
        val queue = queueId ?: return
        runControl { service ->
            if (remote != null) service.remotePlayPause(remote) else service.playPause(queue)
        }
    }

    /** Skips to the next entry, honouring the queue's shuffle and repeat. */
    fun skipNext() {
        val remote = _state.value.remotePlayerId
        val queue = queueId ?: return
        if (remote != null) {
            runControl { service -> service.remoteNext(remote) }
            return
        }
        runControl { service ->
            // `next` is the honest command - it is what the queue's shuffle and
            // repeat apply to - but a provider that cannot start the following
            // track answers 500 and leaves the queue where it was. Stepping the
            // index is the fallback that still moves.
            try {
                service.skipNext(queue)
            } catch (e: MaRpcException) {
                Log.w(TAG, "next failed, stepping the index instead", e)
                service.playIndex(queue, nextIndex(+1), null)
            }
        }
    }

    /** Goes back one entry. */
    fun skipPrevious() {
        val remote = _state.value.remotePlayerId
        val queue = queueId ?: return
        if (remote != null) {
            runControl { service -> service.remotePrevious(remote) }
            return
        }
        runControl { service ->
            try {
                service.skipPrevious(queue)
            } catch (e: MaRpcException) {
                Log.w(TAG, "previous failed, stepping the index instead", e)
                service.playIndex(queue, nextIndex(-1), null)
            }
        }
    }

    /** The playing row's index moved by [delta], or -1 when there is nothing to move to. */
    private fun nextIndex(delta: Int): Int {
        val current = _state.value.rows.firstOrNull { it.isCurrent }?.index ?: return -1
        return current + delta
    }

    /** Jumps to [positionMs] in the track, addressed to whoever is playing it. */
    fun seekTo(positionMs: Long) {
        val remote = _state.value.remotePlayerId
        val queue = queueId ?: return
        runControl { service ->
            if (remote != null) service.remoteSeek(remote, positionMs)
            else service.seekQueue(queue, positionMs)
        }
    }

    /**
     * Steps the queue's continuation mode: in order, then shuffled, then one
     * track on repeat.
     *
     * A queue in Music Assistant's dynamic mode refuses repeat outright; the
     * refusal is shown as it comes back rather than being swallowed.
     */
    fun cyclePlayMode() {
        val queue = queueId ?: return
        val next = when (_state.value.playMode) {
            PlayMode.SEQUENCE -> PlayMode.SHUFFLE
            PlayMode.SHUFFLE -> PlayMode.REPEAT_ONE
            PlayMode.REPEAT_ONE -> PlayMode.SEQUENCE
        }
        runControl { service ->
            // Each mode needs a different command, and a queue can accept one and
            // refuse the other (Music Assistant's dynamic queues refuse repeat
            // outright). Ask for what the mode actually requires; a refusal that
            // does not affect the mode is not worth failing the tap over.
            var refusal: MaRpcException? = null
            when (next) {
                PlayMode.SHUFFLE -> {
                    refusal = attempt { service.setShuffle(queue, true) }
                }
                PlayMode.SEQUENCE -> {
                    refusal = attempt { service.setShuffle(queue, false) }
                    attempt { service.setRepeat(queue, "off") }
                }
                PlayMode.REPEAT_ONE -> {
                    attempt { service.setShuffle(queue, false) }
                    refusal = attempt { service.setRepeat(queue, "one") }
                }
            }
            if (refusal != null) {
                throw MaRpcException(
                    "Music Assistant 拒绝了这个队列的播放模式切换（动态队列不支持循环/随机）"
                )
            }
            _state.update { it.copy(playMode = next) }
        }
    }

    /** Opens the list of players the queue can be handed to. */
    fun openPlayerPicker() {
        val current = queueId
        viewModelScope.launch {
            val list = withContext(Dispatchers.IO) {
                runCatching {
                    MaQueueService(MaRpcClient(currentSettings())).availablePlayers()
                }.getOrDefault(emptyList())
            }
            _state.update {
                it.copy(
                    players = list
                        .filter { player -> player.first != current }
                        .map { player -> PlayerOption(player.first, player.second) },
                    playerPickerOpen = true
                )
            }
        }
    }

    fun dismissPlayerPicker() {
        _state.update { it.copy(playerPickerOpen = false) }
    }

    /** Hands the queue to [targetId] and closes the picker. */
    fun transferTo(targetId: String) {
        val queue = queueId ?: return
        _state.update { it.copy(playerPickerOpen = false) }
        runControl { service ->
            service.transferQueue(queue, targetId)
            // The queue belongs to the other player now: this panel becomes its
            // remote, so the buttons address that player and the poll follows
            // its queue (a queue id is the player id in Music Assistant).
            val name = _state.value.players.firstOrNull { it.id == targetId }?.name.orEmpty()
            _state.update { it.copy(remotePlayerId = targetId, remotePlayerName = name) }
            queueId = targetId
            lyricsKey = null
            rowsDirty = true
        }
    }

    /**
     * Hands the queue back to this device and leaves remote mode.
     *
     * The player is found by the name this app registers with Music Assistant,
     * which is what the queue was named after in the first place.
     */
    fun reclaimToThisDevice() {
        runControl { service ->
            val self = service.availablePlayers().firstOrNull {
                it.second.contains(UserSettings.getPlayerName(), ignoreCase = true)
            }
            val target = _state.value.remotePlayerId
            if (self != null && target != null && self.first != target) {
                service.transferQueue(target, self.first)
            }
            _state.update {
                it.copy(remotePlayerId = null, remotePlayerName = "")
            }
            queueId = null
            lyricsKey = null
            rowsDirty = true
        }
    }

    /** Plays [targetId] in step with the player this panel is showing. */
    fun groupWith(targetId: String) {
        val current = queueId ?: return
        _state.update { it.copy(playerPickerOpen = false) }
        runControl { service -> service.groupPlayer(targetId, current) }
    }

    /** Takes the player this panel is showing out of its group. */
    fun ungroupCurrent() {
        val current = queueId ?: return
        _state.update { it.copy(playerPickerOpen = false) }
        runControl { service -> service.ungroupPlayer(current) }
    }

    /**
     * Hands the queue to the next player Music Assistant can reach.
     *
     * The App's own "switch group" command talks to the Sendspin server, which
     * has no notion of the other players in the house; Music Assistant does, and
     * `player_queues/transfer` is how a queue moves between them.
     */
    fun transferToNextPlayer() {
        val queue = queueId ?: return
        runControl { service ->
            val others = service.availablePlayers().filter { it.first != queue }
            if (others.isEmpty()) throw MaRpcException("Music Assistant 上没有其它可用的播放器")
            val next = others.first()
            service.transferQueue(queue, next.first)
            // The queue now belongs to the other player; let the next poll find it.
            queueId = null
            lyricsKey = null
            rowsDirty = true
            Log.i(TAG, "Queue transferred to ${next.second}")
        }
    }

    /** Runs [block], returning the refusal instead of throwing it. */
    private fun attempt(block: () -> Unit): MaRpcException? = try {
        block()
        null
    } catch (e: MaRpcException) {
        Log.w(TAG, "Play mode command refused", e)
        e
    }

    /** Adds the current track to the favourites, or takes it out. */
    fun toggleFavorite() {
        val queue = queueId ?: return
        if (_state.value.trackTitle.isBlank()) return
        val favorite = !_state.value.isFavorite
        runControl { service ->
            val current = currentTrack(service, queue)
                ?: throw MaRpcException("Music Assistant has no current track")
            service.setFavorite(current, favorite)
            synchronized(favoriteOverrides) { favoriteOverrides[current.uri] = favorite }
            _state.update { it.copy(isFavorite = favorite) }
        }
    }

    /**
     * Runs [block] off the main thread and refreshes afterwards.
     *
     * The transport buttons are the same failure surface as the queue rows: a
     * refusal is shown inline rather than thrown away, and the next poll puts
     * the panel back in step with the server either way.
     */
    private fun runControl(block: suspend (MaQueueService) -> Unit) {
        if (_state.value.operationInFlight) return
        val settings = currentSettings()
        val service = MaQueueService(MaRpcClient(settings))
        _state.update { it.copy(operationInFlight = true, actionError = null) }
        viewModelScope.launch {
            val failure = withContext(Dispatchers.IO) {
                try {
                    block(service)
                    null
                } catch (e: CancellationException) {
                    throw e
                } catch (t: Throwable) {
                    Log.w(TAG, "Transport command failed", t)
                    t.message ?: "Music Assistant refused the command"
                }
            }
            _state.update { it.copy(operationInFlight = false, actionError = failure) }
            if (failure == null) {
                rowsDirty = true
                lyricsKey = null
                runCatching { refresh() }
            }
        }
    }

    /** The queue's current entry, media item included, for the favourite commands. */
    private fun currentTrack(service: MaQueueService, queue: String): MaQueueTrack? {
        val snapshot = service.activeQueue(queue)
        return snapshot.currentItem
            ?: snapshot.currentIndex.takeIf { it >= 0 }?.let { index ->
                service.items(queue, offset = index, limit = 1).firstOrNull()
            }
    }

    /**
     * Jumps to [index].
     *
     * `play_index` changes what the queue is playing, so the next poll would
     * otherwise still show the old track's lyrics for up to two seconds; the
     * rows are marked dirty so the highlight follows immediately.
     */
    fun playIndex(index: Int) {
        val queue = queueId ?: return
        if (index < 0 || _state.value.operationInFlight) return
        val uri = _state.value.rows.firstOrNull { it.index == index }?.uri
        _state.update { it.copy(operationInFlight = true, playingIndex = index, actionError = null) }
        viewModelScope.launch {
            val failure = withContext(Dispatchers.IO) {
                try {
                    MaQueueService(MaRpcClient(currentSettings())).playIndex(queue, index, uri)
                    null
                } catch (e: CancellationException) {
                    throw e
                } catch (t: Throwable) {
                    Log.w(TAG, "play_index($index) failed", t)
                    t.message ?: "Music Assistant refused to play that track"
                }
            }
            rowsDirty = true
            // A jump moves the focus to a different track: its lyrics are not in
            // the cache under the old key, and the poll will fetch them.
            lyricsKey = null
            _state.update {
                it.copy(
                    operationInFlight = false,
                    playingIndex = -1,
                    actionError = failure
                )
            }
            if (failure == null) {
                // Show the move at once instead of at the next 2 s tick.
                runCatching { refresh() }
            }
        }
    }

    private fun currentSettings(): MaSettings =
        MaSettings(baseUrl = UserSettings.maBaseUrl, token = UserSettings.maToken)

    /**
     * One poll: queue state, then (once per track) lyrics, then (when dirty)
     * the queue window.
     *
     * Runs entirely on [Dispatchers.IO]; the state flow is the only thing that
     * crosses back to the main thread.
     */
    private suspend fun refresh() {
        val settings = currentSettings()
        if (!settings.isConfigured) {
            _state.update {
                it.copy(
                    phase = LyricsQueuePhase.UNAVAILABLE,
                    statusMessage = "No Music Assistant address is set. Add one in Settings.",
                    rowsLoading = false
                )
            }
            return
        }

        withContext(Dispatchers.IO) {
            val service = MaQueueService(MaRpcClient(settings))

            if (queueId == null) {
                queueId = service.findQueueId(UserSettings.getPlayerName(), playingTitle)
            }
            val queue = queueId
            if (queue == null) {
                _state.update {
                    it.copy(
                        phase = LyricsQueuePhase.UNAVAILABLE,
                        statusMessage = "Music Assistant has no queue to show.",
                        rowsLoading = false
                    )
                }
                return@withContext
            }

            val snapshot = service.activeQueue(queue)
            val track = snapshot.currentItem
                ?: run {
                    // The queue object sometimes carries only an index; the
                    // entry itself then comes from the queue window.
                    val index = snapshot.currentIndex
                    if (index >= 0) {
                        service.items(queue, offset = index, limit = 1).firstOrNull()
                    } else {
                        null
                    }
                }

            val previousTrack = lyricsKey
            val key = track?.lyricsKey()
            _state.update {
                it.copy(
                    phase = LyricsQueuePhase.READY,
                    statusMessage = null,
                    queueId = queue,
                    queueName = snapshot.displayName,
                    trackTitle = track?.title.orEmpty(),
                    trackArtist = track?.artist.orEmpty(),
                    coverUrl = track?.let { coverUrlFor(settings, it) }.orEmpty(),
                    isFavorite = track?.let { isFavorite(it) } ?: false,
                    playMode = when {
                        snapshot.repeatMode.equals("one", ignoreCase = true) -> PlayMode.REPEAT_ONE
                        snapshot.shuffleEnabled -> PlayMode.SHUFFLE
                        else -> PlayMode.SEQUENCE
                    },
                    positionMs = snapshot.positionMs,
                    durationMs = snapshot.durationMs,
                    isPlaying = snapshot.isPlaying,
                    currentLine = LrcParser.indexAt(it.lyrics.lines, snapshot.positionMs)
                )
            }

            if (track == null) {
                lyricsKey = null
                _state.update {
                    it.copy(lyrics = Lyrics(), lyricsState = LyricsState.NONE, currentLine = -1)
                }
            } else if (key != null && key != previousTrack) {
                // A new track: its lyrics are worth asking for, and the queue
                // highlight has moved, so the window is refetched.
                lyricsKey = key
                rowsDirty = true
                loadLyrics(service, track, key)
            }

            if (rowsDirty) {
                rowsDirty = false
                loadRows(service, queue, snapshot.currentIndex, track?.index ?: snapshot.currentIndex)
            }
        }
    }

    /** This track's favourite state: what the panel last wrote, else what the queue says. */
    private fun isFavorite(track: MaQueueTrack): Boolean =
        synchronized(favoriteOverrides) { favoriteOverrides[track.uri] } ?: track.favorite

    /**
     * Where the artwork can be loaded from.
     *
     * Music Assistant keeps its own copy behind `/imageproxy/{proxy_id}`; that
     * is preferred over the provider URL because the server is reachable from
     * this device (it is answering these calls) while a provider CDN may not be.
     */
    private fun coverUrlFor(settings: MaSettings, track: MaQueueTrack): String {
        if (track.coverProxyId.isNotBlank()) {
            val base = settings.endpoint().removeSuffix("/api")
            return "$base/imageproxy/${track.coverProxyId}"
        }
        return track.coverUrl
    }

    /**
     * Lyrics for [track], from the cache when it has them.
     *
     * A failure is remembered for the session too ([LyricsState.ERROR]): a
     * track whose lyrics Music Assistant cannot produce would otherwise be
     * asked for on every poll, which is a request every two seconds for as
     * long as the panel stays open. [retry] drops the entry.
     */
    private suspend fun loadLyrics(service: MaQueueService, track: MaQueueTrack, key: String) {
        val cached = synchronized(lyricsCache) { lyricsCache[key] }
        if (cached != null) {
            _state.update {
                it.copy(
                    lyrics = cached,
                    lyricsState = lyricsStateFor(cached),
                    lyricsError = null,
                    currentLine = LrcParser.indexAt(cached.lines, it.positionMs)
                )
            }
            return
        }

        _state.update { it.copy(lyricsState = LyricsState.LOADING, lyricsError = null, lyrics = Lyrics()) }

        val media = track.mediaItem
        if (media == null) {
            val none = Lyrics()
            synchronized(lyricsCache) { lyricsCache[key] = none }
            _state.update { it.copy(lyrics = none, lyricsState = LyricsState.EMPTY, currentLine = -1) }
            return
        }

        val lyrics = try {
            service.lyrics(media)
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            Log.w(TAG, "Lyrics for ${track.title} failed", t)
            // Not cached: the next open should try again.
            _state.update {
                it.copy(
                    lyricsState = LyricsState.ERROR,
                    lyricsError = t.message ?: "Music Assistant could not return lyrics",
                    currentLine = -1
                )
            }
            return
        }

        synchronized(lyricsCache) { lyricsCache[key] = lyrics }
        _state.update {
            it.copy(
                lyrics = lyrics,
                lyricsState = lyricsStateFor(lyrics),
                lyricsError = null,
                currentLine = LrcParser.indexAt(lyrics.lines, it.positionMs)
            )
        }
    }

    private fun lyricsStateFor(lyrics: Lyrics): LyricsState =
        if (lyrics.isEmpty) LyricsState.EMPTY else LyricsState.READY

    /**
     * The 50 rows around the current track.
     *
     * The window starts a few rows above the playing track so it is visible
     * with the tracks that come next, rather than the sheet opening on the top
     * of a queue the user is halfway through.
     */
    private suspend fun loadRows(
        service: MaQueueService,
        queue: String,
        currentIndex: Int,
        playingIndex: Int
    ) {
        _state.update { it.copy(rowsLoading = true, rowsError = null) }
        val offset = (currentIndex - ROWS_ABOVE_CURRENT).coerceAtLeast(0)
        val tracks = try {
            service.items(queue, offset = offset, limit = MaQueueService.QUEUE_LIMIT)
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            Log.w(TAG, "Queue window failed", t)
            _state.update {
                it.copy(
                    rowsLoading = false,
                    rowsError = t.message ?: "Music Assistant could not return the queue"
                )
            }
            return
        }
        val settings = currentSettings()
        _state.update {
            it.copy(
                rowsLoading = false,
                rowsError = null,
                rows = tracks.map { track ->
                    QueueRow(
                        index = track.index,
                        title = track.title.ifBlank { track.uri },
                        artist = track.artist,
                        durationMs = track.durationMs,
                        uri = track.uri,
                        isCurrent = track.index == playingIndex,
                        coverUrl = coverUrlFor(settings, track)
                    )
                }
            )
        }
    }
}
