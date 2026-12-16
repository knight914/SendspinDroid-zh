package com.sendspindroid.lyrics

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * One entry of a Music Assistant player queue, flattened to what the sheet
 * shows.
 *
 * @param index       Position in the queue, which is what `play_index` takes.
 * @param uri         The provider uri, used by the `play_media` fallback.
 * @param durationMs  Track length; 0 when Music Assistant did not send one.
 * @param mediaItem   The raw `media_item` object, which is what
 *   `metadata/get_track_lyrics` takes as its `track` argument. Null when the
 *   queue entry carries only a stub.
 */
data class MaQueueTrack(
    val index: Int,
    val queueItemId: String,
    val uri: String,
    val title: String,
    val artist: String,
    val album: String,
    val durationMs: Long,
    val mediaItem: JsonObject?,
    /** Artwork URL from the provider, "" when the track has none. */
    val coverUrl: String = "",
    /**
     * Music Assistant's own id for that artwork.
     *
     * Fetching `{base}/imageproxy/{id}` goes through the server, which is what
     * makes a provider-hosted image load on a device that cannot reach the
     * provider's CDN directly.
     */
    val coverProxyId: String = "",
    /**
     * The uri the provider itself uses, e.g. `qqmusic--abc://track/123`.
     *
     * A library track's `uri` is `library://track/<row>`, which the favourite
     * commands reject (HTTP 400): they want a provider uri. Built from the first
     * provider mapping, which is where the same track lives at its source.
     */
    val providerUri: String = "",
    /** Whether Music Assistant already has this track in its favourites. */
    val favorite: Boolean = false
) {
    /** Stable cache key for this track's lyrics: the uri, or title+artist when there is none. */
    fun lyricsKey(): String = uri.ifBlank { "$title\u0000$artist" }
}

/**
 * The state of one Music Assistant queue at a point in time.
 *
 * @param positionMs Where the queue is now, already advanced from
 *   `elapsed_time` by the time since `elapsed_time_last_updated`, so a caller
 *   does not have to know Music Assistant's update model.
 */
data class MaQueueSnapshot(
    val queueId: String,
    val displayName: String,
    val state: String,
    val currentIndex: Int,
    val positionMs: Long,
    val durationMs: Long,
    val currentItem: MaQueueTrack?,
    /** `off` / `all` / `one`, as Music Assistant reports it. */
    val repeatMode: String = "off",
    val shuffleEnabled: Boolean = false
) {
    val isPlaying: Boolean get() = state.equals("playing", ignoreCase = true)
}

// ========== JSON accessors ==========
//
// A missing field and an explicit `null` mean the same thing to the caller, so
// both read as absent. These are top-level extensions rather than a helper
// object: the parser and the command wrappers both use them.

internal fun JsonObject.string(key: String): String {
    val value = this[key] ?: return ""
    if (value is JsonNull) return ""
    return (value as? JsonPrimitive)?.content.orEmpty()
}

internal fun JsonObject.long(key: String): Long? {
    val value = this[key] ?: return null
    if (value is JsonNull) return null
    val raw = (value as? JsonPrimitive)?.content ?: return null
    return raw.toDoubleOrNull()?.toLong()
}

internal fun JsonObject.obj(key: String): JsonObject? {
    val value = this[key] ?: return null
    if (value is JsonNull) return null
    return value as? JsonObject
}

internal fun JsonObject.array(key: String): List<JsonObject> {
    val value = this[key] ?: return emptyList()
    if (value !is JsonArray) return emptyList()
    return value.mapNotNull { it as? JsonObject }
}

/** A `queue_item_id`, which Music Assistant sends as an int in some versions and a string in others. */
internal fun JsonObject.idString(key: String): String {
    val value = this[key] ?: return ""
    if (value is JsonNull) return ""
    return (value as? JsonPrimitive)?.content.orEmpty()
}

/**
 * Builds a track from a queue entry or from a bare `media_item`.
 *
 * Both shapes appear in the API: `player_queues/items` returns queue entries
 * (uri + queue_item_id + media_item), while `current_item` may be either.
 * Reading every field with a fallback covers both.
 */
internal fun JsonObject.toQueueTrack(index: Int): MaQueueTrack {
    val media = obj("media_item")
    val title = media?.string("name").orEmpty().ifBlank { string("name") }
    val artists = media?.array("artists").orEmpty()
        .mapNotNull { it.string("name").takeIf(String::isNotBlank) }
        .joinToString(", ")
        .ifBlank { media?.string("artist").orEmpty() }
    val album = media?.obj("album")?.string("name").orEmpty()
        .ifBlank { media?.string("album").orEmpty() }
    val durationSeconds = media?.long("duration") ?: long("duration") ?: 0L
    // The queue entry carries the same artwork as the media item; either one is
    // enough, and `metadata.images` is where a provider puts it when `image` is
    // null. A local-only image (`remotely_accessible` false) has no useful path
    // for this app, but it is still the best string available.
    val image = obj("image")
        ?: media?.obj("image")
        ?: media?.obj("metadata")?.array("images")?.firstOrNull()
    val cover = image?.string("path").orEmpty()
    val coverProxyId = image?.string("proxy_id").orEmpty()
    val favorite = (media?.get("favorite") as? JsonPrimitive)?.content?.toBooleanStrictOrNull() ?: false
    val providerUri = media?.array("provider_mappings")?.firstOrNull()?.let { mapping ->
        val instance = mapping.string("provider_instance")
        val itemId = mapping.string("item_id")
        val type = media.string("media_type").ifBlank { "track" }
        if (instance.isNotBlank() && itemId.isNotBlank()) "$instance://$type/$itemId" else ""
    }.orEmpty()
    return MaQueueTrack(
        index = index,
        queueItemId = idString("queue_item_id"),
        uri = string("uri").ifBlank { media?.string("uri").orEmpty() },
        title = title,
        artist = artists,
        album = album,
        durationMs = (durationSeconds * 1000L).coerceAtLeast(0L),
        mediaItem = media ?: this,
        coverUrl = cover,
        coverProxyId = coverProxyId,
        providerUri = providerUri,
        favorite = favorite
    )
}

/**
 * Flattens a `PlayerQueue` as returned by `player_queues/get_active_queue`
 * or as one row of `player_queues/all`.
 *
 * Position: the queue carries `elapsed_time` (seconds) and
 * `elapsed_time_last_updated` (unix seconds); the two are only a snapshot.
 * While the queue plays, the time since that snapshot is added, so a 2 s
 * refresh does not make the highlight lag a whole poll behind.
 */
internal fun JsonObject.toQueueSnapshot(nowMs: Long): MaQueueSnapshot {
    val state = string("state")
    val index = long("current_index")?.toInt() ?: -1
    val elapsed = long("elapsed_time") ?: 0L
    val elapsedAt = long("elapsed_time_last_updated")
    var positionMs = elapsed * 1000L
    if (state.equals("playing", ignoreCase = true) && elapsedAt != null && elapsedAt > 0L) {
        val driftMs = nowMs - elapsedAt * 1000L
        // A clock that disagrees with the server can make this negative or
        // absurd; outside a plausible window the snapshot is taken as it is.
        if (driftMs in 0..600_000L) positionMs += driftMs
    }
    val currentItem = obj("current_item")?.toQueueTrack(index)
    return MaQueueSnapshot(
        queueId = string("queue_id"),
        displayName = string("display_name"),
        state = state,
        currentIndex = index,
        positionMs = positionMs.coerceAtLeast(0L),
        durationMs = currentItem?.durationMs ?: 0L,
        currentItem = currentItem,
        repeatMode = string("repeat_mode").ifBlank { "off" },
        shuffleEnabled = (get("shuffle_enabled") as? JsonPrimitive)
            ?.content?.toBooleanStrictOrNull() ?: false
    )
}

/**
 * The Music Assistant commands this feature uses, in one place.
 *
 * ## Command names (Music Assistant 2.11)
 *
 *  - `player_queues/all` - every queue; used only to find out which queue the
 *    user is listening to.
 *  - `player_queues/get_active_queue {player_id}` - the queue of one player.
 *    In Music Assistant a player queue's `queue_id` is the player id, so the
 *    queue found above is refreshed with its own id.
 *  - `player_queues/items {queue_id, limit, offset}` - the queue contents.
 *  - `metadata/get_track_lyrics {track}` - `[plain, lrc]` for a `media_item`.
 *  - `player_queues/play_index {queue_id, index}` - jump to a queue position.
 *    Present in 2.11; if an instance predates it, `player_queues/play_media
 *    {queue_id, media: uri}` plays that uri, which is the fallback used below.
 */
class MaQueueService(private val client: MaRpcClient) {

    companion object {
        const val QUEUE_LIMIT = 50
    }

    /**
     * Picks the queue to show and returns its id.
     *
     * The app has no Music Assistant player of its own - it is a Sendspin
     * player, and Music Assistant's Sendspin provider is the server - so there
     * is no player id to ask about.
     *
     * [preferredName] is this device's player name (see
     * `UserSettings.getPlayerName()`). Music Assistant exposes a queue per
     * player, and a household has several: picking "whatever is playing" lights
     * up somebody else's queue (a phone casting, a whole-home sync group) and
     * shows lyrics for a song this device is not playing. A queue whose name is
     * the player name, or contains it, is therefore preferred; among those, and
     * for the fallback, the playing one wins over a paused one over one that has
     * items at all.
     */
    fun findQueueId(preferredName: String? = null, playingTitle: String? = null): String? {
        val queues = client.callArray("player_queues/all")
        if (queues.isEmpty()) return null

        val name = preferredName?.trim().orEmpty()
        fun playing(q: JsonObject) = q.string("state").equals("playing", ignoreCase = true)
        fun paused(q: JsonObject) = q.string("state").equals("paused", ignoreCase = true)
        fun hasItems(q: JsonObject) = ((q["items"] as? kotlinx.serialization.json.JsonPrimitive)
            ?.content?.toIntOrNull() ?: 0) > 0 || (q["items"] as? JsonArray)?.isNotEmpty() == true

        val mine = if (name.isBlank()) emptyList() else queues.filter {
            val display = it.string("display_name")
            display.equals(name, ignoreCase = true) || display.contains(name, ignoreCase = true)
        }

        // What the speaker is actually playing beats any heuristic about who is
        // listening: a household has several queues, and the one that is playing
        // this track is the only one whose lyrics belong on screen.
        val title = playingTitle?.trim().orEmpty()
        val playingThis = if (title.isBlank()) emptyList() else queues.filter { queue ->
            val current = queue.obj("current_item")?.string("name").orEmpty()
            current.isNotBlank() && (current.contains(title, ignoreCase = true) ||
                title.contains(current.substringBefore(" - ").trim(), ignoreCase = true))
        }

        val chosen = playingThis.firstOrNull(::playing)
            ?: playingThis.firstOrNull(::hasItems)
            ?: playingThis.firstOrNull()
            ?: mine.firstOrNull(::playing)
            ?: mine.firstOrNull(::paused)
            ?: mine.firstOrNull(::hasItems)
            ?: mine.firstOrNull()
            ?: queues.firstOrNull(::playing)
            ?: queues.firstOrNull(::paused)
            ?: queues.firstOrNull(::hasItems)
            ?: queues.first()
        return chosen.string("queue_id").ifBlank { null }
    }

    /** The current state of [queueId], refreshed through `get_active_queue`. */
    fun activeQueue(queueId: String): MaQueueSnapshot {
        val result = client.call(
            "player_queues/get_active_queue",
            buildJsonObject { put("player_id", queueId) }
        ) as? JsonObject ?: throw MaRpcException("Music Assistant did not return a queue")
        return result.toQueueSnapshot(System.currentTimeMillis())
    }

    /**
     * A window of the queue.
     *
     * [offset] is passed so the current track is inside the window rather than
     * the sheet only ever showing the first 50 entries of a long queue; each
     * row keeps its absolute index for `play_index`.
     */
    fun items(queueId: String, offset: Int, limit: Int = QUEUE_LIMIT): List<MaQueueTrack> {
        val safeOffset = offset.coerceAtLeast(0)
        val result = client.call(
            "player_queues/items",
            buildJsonObject {
                put("queue_id", queueId)
                put("limit", limit)
                put("offset", safeOffset)
            }
        )
        // Music Assistant answers with the list itself; an object wrapping it in
        // `items` is accepted too, so a server that changes shape keeps working.
        val entries = (result as? JsonArray) ?: (result as? JsonObject)?.array("items")
            ?: return emptyList()
        return entries.mapNotNull { it as? JsonObject }.mapIndexed { position, entry ->
            entry.toQueueTrack(safeOffset + position)
        }
    }

    /** `player_queues/play_pause`: one button for both directions of the transport. */
    fun playPause(queueId: String) {
        client.call("player_queues/play_pause", buildJsonObject { put("queue_id", queueId) })
    }

    /** `player_queues/repeat`: off, all or one. */
    fun setRepeat(queueId: String, mode: String) {
        client.call(
            "player_queues/repeat",
            buildJsonObject {
                put("queue_id", queueId)
                put("repeat_mode", mode)
            }
        )
    }

    /** `player_queues/transfer`: hand this queue to another player. */
    fun transferQueue(sourceQueueId: String, targetQueueId: String) {
        client.call(
            "player_queues/transfer",
            buildJsonObject {
                put("source_queue_id", sourceQueueId)
                put("target_queue_id", targetQueueId)
                put("auto_play", true)
            }
        )
    }

    // Commands addressed to a player rather than to this device's queue: after
    // the queue has been handed over, these are what a remote control sends.
    fun remotePlayPause(playerId: String) {
        client.call("players/cmd/play_pause", buildJsonObject { put("player_id", playerId) })
    }

    fun remoteNext(playerId: String) {
        client.call("players/cmd/next", buildJsonObject { put("player_id", playerId) })
    }

    fun remotePrevious(playerId: String) {
        client.call("players/cmd/previous", buildJsonObject { put("player_id", playerId) })
    }

    fun remoteSeek(playerId: String, positionMs: Long) {
        client.call(
            "players/cmd/seek",
            buildJsonObject { put("player_id", playerId); put("position", positionMs / 1000L) }
        )
    }

    /** `player_queues/seek`, for the queue this device owns. */
    fun seekQueue(queueId: String, positionMs: Long) {
        client.call(
            "player_queues/seek",
            buildJsonObject { put("queue_id", queueId); put("position", positionMs / 1000L) }
        )
    }

    /** `players/cmd/group`: plays [playerId] in step with [targetPlayer]. */
    fun groupPlayer(playerId: String, targetPlayer: String) {
        client.call(
            "players/cmd/group",
            buildJsonObject {
                put("player_id", playerId)
                put("target_player", targetPlayer)
            }
        )
    }

    /** `players/cmd/ungroup`: takes [playerId] out of whatever group it is in. */
    fun ungroupPlayer(playerId: String) {
        client.call("players/cmd/ungroup", buildJsonObject { put("player_id", playerId) })
    }

    /** Every player Music Assistant can currently reach, id and display name. */
    fun availablePlayers(): List<Pair<String, String>> =
        client.callArray("players/all")
            .filter { (it["available"] as? JsonPrimitive)?.content?.toBooleanStrictOrNull() == true }
            .map { it.string("player_id") to it.string("name") }
            // Home Assistant'的 media_player.* 控制实体 is a remote control for a
            // device, not a player with an output: offering it here would move
            // the music nowhere.
            .filter { it.first.isNotBlank() && !it.first.startsWith("media_player.") }

    /** `player_queues/shuffle`. */
    fun setShuffle(queueId: String, enabled: Boolean) {
        client.call(
            "player_queues/shuffle",
            buildJsonObject {
                put("queue_id", queueId)
                put("shuffle_enabled", enabled)
            }
        )
    }

    /** `player_queues/next`, which respects the queue's shuffle and repeat. */
    fun skipNext(queueId: String) {
        client.call("player_queues/next", buildJsonObject { put("queue_id", queueId) })
    }

    /** `player_queues/previous`. */
    fun skipPrevious(queueId: String) {
        client.call("player_queues/previous", buildJsonObject { put("queue_id", queueId) })
    }

    /**
     * Adds [track] to the Music Assistant favourites, or removes it.
     *
     * The two directions take different arguments on the server side:
     * `add_item` accepts the provider uri, while `remove_item` wants a
     * `library_item_id` and a `media_type`. A track that only exists in a
     * provider (never added to the library) cannot be removed this way, and the
     * server's error is shown as it is.
     */
    fun setFavorite(track: MaQueueTrack, favorite: Boolean) {
        if (favorite) {
            // The provider uri first: a `library://` uri is refused outright.
            var failure: MaRpcException? = null
            for (uri in listOf(track.providerUri, track.uri).filter { it.isNotBlank() }.distinct()) {
                try {
                    client.call("music/favorites/add_item", buildJsonObject { put("item", uri) })
                    return
                } catch (e: MaRpcException) {
                    failure = e
                }
            }
            throw failure ?: MaRpcException("Music Assistant refused the favourite")
        }
        // Removing addresses the library row, not the provider copy.
        val libraryId = track.uri.takeIf { it.startsWith("library://") }
            ?.substringAfterLast('/')
            ?: track.mediaItem?.get("item_id")?.let { element ->
                (element as? JsonPrimitive)?.contentOrNullSafe()
            }.orEmpty()
        if (libraryId.isBlank()) throw MaRpcException("Music Assistant has no library id for this track")
        client.call(
            "music/favorites/remove_item",
            buildJsonObject {
                put("media_type", "track")
                put("library_item_id", libraryId)
            }
        )
    }

    /**
     * `metadata/get_track_lyrics` for [mediaItem].
     *
     * The result is `[plain, lrc]`; either element may be `null`, which means a
     * track without lyrics rather than an error. A plain-text lyric is kept as
     * is, because a track that has only one still reads better than an empty
     * sheet.
     */
    fun lyrics(mediaItem: JsonObject): Lyrics {
        val result = client.call(
            "metadata/get_track_lyrics",
            buildJsonObject { put("track", mediaItem) }
        )
        val plain: String
        val lrc: String
        if (result is JsonArray) {
            plain = nullableText(result.getOrNull(0))
            lrc = nullableText(result.getOrNull(1))
        } else {
            // Defensive: an object keyed by name instead of a positional pair.
            val obj = result as? JsonObject ?: return Lyrics()
            plain = obj.string("plain").ifBlank { obj.string("plain_text") }
            lrc = obj.string("lrc")
        }
        val lines = LrcParser.parse(lrc)
        return Lyrics(
            lines = lines,
            plain = if (lines.isEmpty()) plain.trim() else ""
        )
    }

    private fun nullableText(value: kotlinx.serialization.json.JsonElement?): String {
        if (value == null || value is JsonNull) return ""
        return (value as? JsonPrimitive)?.content.orEmpty()
    }

    /**
     * Plays the queue entry at [index].
     *
     * `play_index` first, as it acts on the queue the sheet is showing. If the
     * instance does not know that command, `play_media` with the entry's uri
     * plays the same track; both are reported the same way to the caller.
     */
    fun playIndex(queueId: String, index: Int, uri: String?) {
        try {
            client.call(
                "player_queues/play_index",
                buildJsonObject {
                    put("queue_id", queueId)
                    put("index", index)
                }
            )
            // `play_index` moves the queue's position; on an idle or paused
            // queue it does not start playback, so the row would appear to do
            // nothing (music assistant reports state "idle" and the old track
            // stays silent). A following `play` is a no-op when already playing.
            runCatching {
                client.call(
                    "player_queues/play",
                    buildJsonObject { put("queue_id", queueId) }
                )
            }
        } catch (e: MaRpcException) {
            if (uri.isNullOrBlank()) throw e
            client.call(
                "player_queues/play_media",
                buildJsonObject {
                    put("queue_id", queueId)
                    put("media", uri)
                }
            )
        }
    }
}
