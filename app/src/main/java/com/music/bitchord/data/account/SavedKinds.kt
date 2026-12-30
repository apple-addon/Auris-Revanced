package com.music.bitchord.data.account

import com.music.bitchord.data.apple.Watching
import com.music.bitchord.data.apple.WatchedTitle
import kotlinx.serialization.json.longOrNull
import com.music.bitchord.data.stats.HiddenHistory
import com.music.bitchord.data.stats.StoredBucket
import android.content.Context
import com.music.bitchord.data.flow.FlowStore
import com.music.bitchord.data.model.ShelfItem
import com.music.bitchord.data.model.Song
import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.data.settings.PerformanceTier
import com.music.bitchord.data.spotify.LocalPlaylist
import com.music.bitchord.data.spotify.LocalPlaylistStore
import com.music.bitchord.data.stats.Backup
import com.music.bitchord.data.stats.ListeningStats
import com.music.bitchord.ui.reference.PawsEqStore
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put

/** One sort of thing that follows the listener's account. Keys are "kind/id". */
internal interface SavedKind {
    val kinds: Set<String>

    fun looksAt(key: String): Boolean = key.substringBefore('/') in kinds

    /** What is on this phone. [places] are the agreed places of entries in their lists. */
    suspend fun here(context: Context, places: Map<String, Double>): Map<String, JsonElement>

    /** Takes over what other phones changed; null deletes. */
    suspend fun take(context: Context, changes: Map<String, JsonElement?>, places: Map<String, Double>)

    /** Whether what is [here] is newer than what comes, by a time of its own: then it stays and goes up. */
    fun newer(here: JsonElement, comes: JsonElement): Boolean = false
}

private val json = Json { ignoreUnknownKeys = true; encodeDefaults = false; explicitNulls = false }

private fun JsonElement.portable(): JsonElement = json.parseToJsonElement(PortableIds.outgoing(toString()))
private fun JsonElement.ours(): JsonElement = json.parseToJsonElement(PortableIds.incoming(toString()))

/** The playlists made in the app, and the favourites kept here. One entry a playlist, one a song in it. */
internal object SavedPlaylists : SavedKind {
    override val kinds = setOf("playlist", "song")

    override suspend fun here(context: Context, places: Map<String, Double>): Map<String, JsonElement> {
        val own = PortableIds.own()
        val out = LinkedHashMap<String, JsonElement>()
        for (list in LocalPlaylistStore.playlists.value) {
            out["playlist/${list.id}"] = buildJsonObject {
                put("t", list.title)
                if (list.isFolder) put("f", true)
            }
            val songs = list.songs.filterNot { it.onlyHere() }.associateBy { songKey(list.id, it, own) }
            val at = placesFor(songs.keys.toList(), places)
            songs.forEach { (key, song) ->
                out[key] = buildJsonObject {
                    put("s", json.parseToJsonElement(PortableIds.outgoing(LocalPlaylistStore.jsonOf(song.copy(localUri = null, localPath = null)).toString(), own)))
                    put(SavedState.PLACE, at.getValue(key))
                }
            }
        }
        return out
    }

    override suspend fun take(context: Context, changes: Map<String, JsonElement?>, places: Map<String, Double>) {
        val own = PortableIds.own()
        LocalPlaylistStore.change { now -> joined(now, changes, places, own) }
    }

    /** [now] with [changes] in it. */
    internal fun joined(
        now: List<LocalPlaylist>,
        changes: Map<String, JsonElement?>,
        places: Map<String, Double>,
        own: List<String>,
    ): List<LocalPlaylist> {
        val lists = LinkedHashMap(now.associateBy { it.id })
        val fresh = ArrayList<LocalPlaylist>()
        changes.filterKeys { it.startsWith("playlist/") }.forEach { (key, value) ->
            val id = key.removePrefix("playlist/")
            val row = value as? JsonObject
            if (row == null) {
                lists.remove(id)
                return@forEach
            }
            val title = (row["t"] as? JsonPrimitive)?.contentOrNull.orEmpty()
            val folder = (row["f"] as? JsonPrimitive)?.booleanOrNull == true
            lists[id]?.let { lists[id] = it.copy(title = title, isFolder = folder) }
                ?: fresh.add(LocalPlaylist(id = id, title = title, songs = emptyList(), isFolder = folder))
        }
        val all = fresh.sortedByDescending { it.id.substringAfterLast('_').toLongOrNull() ?: 0L } + lists.values
        val songs = changes.filterKeys { it.startsWith("song/") }
        return all.map { list ->
            val prefix = "song/${list.id}:"
            val mine = songs.filterKeys { it.startsWith(prefix) }
            if (mine.isEmpty()) return@map list
            // Files of this phone stay where they are in the list, though nobody else sees them.
            val keys = list.songs.map { songKey(list.id, it, own) }
            val at = placesFor(keys.distinct(), places)
            val rows = keys.zip(list.songs).filter { (key, _) -> key !in mine }.mapTo(ArrayList()) { (key, song) -> at.getValue(key) to song }
            mine.forEach { (_, value) ->
                val row = value as? JsonObject ?: return@forEach
                val song = row["s"]?.let { runCatching { LocalPlaylistStore.songOf(org.json.JSONObject(PortableIds.incoming(it.toString(), own))) }.getOrNull() }
                if (song != null && song.videoId.isNotBlank()) rows += (SavedState.placeOf(row) ?: Double.MAX_VALUE) to song
            }
            list.copy(songs = rows.sortedBy { it.first }.map { it.second })
        }
    }

    private fun Song.onlyHere() = videoId.startsWith("file:") || videoId.startsWith("content:") || videoId.isBlank()

    private fun songKey(list: String, song: Song, own: List<String>) = "song/$list:${PortableIds.outgoing(song.videoId, own)}".take(224)
}

/** A row of cards the listener put together: pins, saved videos, starred stations. */
internal class SavedCards(
    private val kind: String,
    private val read: () -> List<ShelfItem>,
    private val write: (List<ShelfItem>) -> Unit,
) : SavedKind {
    override val kinds = setOf(kind)

    override suspend fun here(context: Context, places: Map<String, Double>): Map<String, JsonElement> {
        val rows = read().mapNotNull { card -> keyOf(card)?.let { it to card } }.toMap()
        val at = placesFor(rows.keys.toList(), places)
        return rows.mapValues { (key, card) ->
            buildJsonObject {
                put("i", json.encodeToJsonElement(ShelfItem.serializer(), card).portable())
                put(SavedState.PLACE, at.getValue(key))
            }
        }
    }

    override suspend fun take(context: Context, changes: Map<String, JsonElement?>, places: Map<String, Double>) {
        val now = read().mapNotNull { card -> keyOf(card)?.let { it to card } }.toMap()
        val at = placesFor(now.keys.toList(), places)
        val rows = now.filterKeys { it !in changes }.mapTo(ArrayList()) { (key, card) -> at.getValue(key) to card }
        changes.forEach { (_, value) ->
            val row = value as? JsonObject ?: return@forEach
            val card = row["i"]?.let { runCatching { json.decodeFromJsonElement(ShelfItem.serializer(), it.ours()) }.getOrNull() } ?: return@forEach
            rows += (SavedState.placeOf(row) ?: Double.MAX_VALUE) to card
        }
        write(rows.sortedBy { it.first }.map { it.second })
    }

    private fun keyOf(card: ShelfItem): String? =
        (card.browseId?.takeIf { it.isNotBlank() } ?: card.videoId?.takeIf { it.isNotBlank() } ?: card.stationId?.takeIf { it.isNotBlank() })
            ?.let { "$kind/${PortableIds.outgoing(it)}".take(224) }
}

/** Films and series that were begun, and how far they were seen: they go on on any phone. One entry a film, one a series. */
internal object SavedWatching : SavedKind {
    const val KIND = "watching"
    override val kinds = setOf(KIND)

    override suspend fun here(context: Context, places: Map<String, Double>): Map<String, JsonElement> =
        Watching.titles(context).value.associate { title ->
            "$KIND/${title.place}".take(224) to json.encodeToJsonElement(WatchedTitle.serializer(), title).portable()
        }

    override suspend fun take(context: Context, changes: Map<String, JsonElement?>, places: Map<String, Double>) {
        val titles = HashMap<String, WatchedTitle?>()
        changes.forEach { (key, value) ->
            // One that cannot be read (a later version's) is left alone, not taken for a deletion.
            val title = value?.let {
                runCatching { json.decodeFromJsonElement(WatchedTitle.serializer(), it.ours()) }.getOrNull() ?: return@forEach
            }
            titles[key.removePrefix("$KIND/")] = title
        }
        Watching.take(context, titles)
    }

    override fun newer(here: JsonElement, comes: JsonElement): Boolean = at(here) > at(comes)

    private fun at(title: JsonElement): Long = ((title as? JsonObject)?.get("at") as? JsonPrimitive)?.longOrNull ?: 0L
}

/** Names alone: the artists the listener does not want to hear. */
internal object SavedBlocked : SavedKind {
    override val kinds = setOf("blocked")

    override suspend fun here(context: Context, places: Map<String, Double>) =
        AppSettings.blockedArtists.value.associate { "blocked/$it".take(224) to JsonPrimitive(true) }

    override suspend fun take(context: Context, changes: Map<String, JsonElement?>, places: Map<String, Double>) {
        val (gone, come) = changes.entries.partition { it.value == null }
        AppSettings.setBlockedArtists(
            AppSettings.blockedArtists.value - gone.map { it.key.removePrefix("blocked/") }.toSet() + come.map { it.key.removePrefix("blocked/") },
        )
    }
}

/** Songs taken out of the listening history, by the fingerprint of their name. */
internal object SavedHidden : SavedKind {
    override val kinds = setOf("unheard")

    override suspend fun here(context: Context, places: Map<String, Double>) =
        HiddenHistory.all().entries.associate { "unheard/${it.key}" to JsonPrimitive(it.value) }

    override suspend fun take(context: Context, changes: Map<String, JsonElement?>, places: Map<String, Double>) =
        changes.forEach { (key, value) -> HiddenHistory.put(key.removePrefix("unheard/"), (value as? JsonPrimitive)?.longOrNull) }
}

/** Equalizer and reverb presets, each under its name. */
internal object SavedPresets : SavedKind {
    override val kinds = setOf("preset", "reverb")

    override suspend fun here(context: Context, places: Map<String, Double>) =
        PawsEqStore.raw(context).mapValues { JsonPrimitive(it.value) }

    override suspend fun take(context: Context, changes: Map<String, JsonElement?>, places: Map<String, Double>) =
        PawsEqStore.takeRaw(context, changes.mapValues { (it.value as? JsonPrimitive)?.contentOrNull })
}

/** The settings that are about the listener and not about one phone's screen, sound or speed. */
internal object SavedSettings : SavedKind {
    override val kinds = setOf("setting", "flow", "order")

    /**
     * A setting that no longer travels is passed over, never told as deleted: moving covers and the lyrics' blur did until
     * 2026-12-30, and a strong phone's choice made every scroll of a weak one stutter ([PerformanceTier] picks them there).
     */
    override fun looksAt(key: String): Boolean =
        key.substringBefore('/') in kinds && (!key.startsWith("setting/") || key.substringAfter('/') in SETTINGS)

    override suspend fun here(context: Context, places: Map<String, Double>): Map<String, JsonElement> {
        val out = LinkedHashMap<String, JsonElement>()
        AppSettings.exportPrefs().filterKeys { it in SETTINGS }.toSortedMap().forEach { (key, value) -> typed(value)?.let { out["setting/$key"] = it } }
        FlowStore.export(context).toSortedMap().forEach { (key, value) -> typed(value)?.let { out["flow/$key"] = it } }
        AppSettings.applePlaylistOrder.value.takeIf { it.isNotEmpty() }?.let { out["order/playlists"] = JsonPrimitive(it.joinToString("\n")) }
        return out
    }

    override suspend fun take(context: Context, changes: Map<String, JsonElement?>, places: Map<String, Double>) {
        fun of(kind: String) = changes.filterKeys { it.startsWith("$kind/") }.map { (key, value) -> key.removePrefix("$kind/") to value?.let(::untyped) }.toMap()
        of("setting").filterKeys { it in SETTINGS }.takeIf { it.isNotEmpty() }?.let(AppSettings::takePrefs)
        of("flow").filterValues { it != null }.takeIf { it.isNotEmpty() }?.let { FlowStore.restore(context, it) }
        if ("order/playlists" in changes) {
            AppSettings.setApplePlaylistOrder((changes["order/playlists"] as? JsonPrimitive)?.contentOrNull?.split('\n').orEmpty())
        }
    }

    private fun typed(value: Any?): JsonElement? = Backup.PrefValue.of((value as? Set<*>)?.sortedBy { it.toString() }?.toSet() ?: value)
        ?.let { json.encodeToJsonElement(Backup.PrefValue.serializer(), it) }

    private fun untyped(value: JsonElement): Any? =
        runCatching { json.decodeFromJsonElement(Backup.PrefValue.serializer(), value).decoded() }.getOrNull()

    /** Left out on purpose: glass, motion, refresh rate, bars, volume, sound per output, folders, storage. */
    val SETTINGS = setOf(
        "theme_mode", "accent_choice", "translation_language",
        "audio_quality_wifi", "audio_quality_cellular", "audio_quality_download",
        "crossfade_mode", "smart_fade_enabled", "skip_silence", "seek_step_seconds", "autoplay", "swipe_to_play_next",
        "dont_repeat_suggestions", "prefer_music_only", "smart_version_alignment", "stop_on_task_removed", "show_upgrade_badge",
        "synced_lyrics", "show_now_playing_lyrics", "lyrics_sources", "lyrics_sources_seen", "lyrics_source_order",
        "prioritize_syllable_sync", "apple_player_theme", "square_cover_clip_colours",
        "apple_page_palette", "full_bleed_artwork", "hide_volume_bar", "hide_song_status",
        "library_sort", "library_playlists_view_type", "home_recents_view_type", "detail_song_sorts",
    )
}

/**
 * What was heard. Each phone writes its own months and only adds up the others':
 * nothing is counted twice, and no phone overwrites another one's listening.
 */
internal class SavedHistory(private val install: String) : SavedKind {
    companion object {
        fun read(value: JsonElement?): StoredBucket? =
            value?.let { runCatching { json.decodeFromJsonElement(StoredBucket.serializer(), it.ours()) }.getOrNull() }
    }

    override val kinds = setOf("history")

    override suspend fun here(context: Context, places: Map<String, Double>): Map<String, JsonElement> =
        ListeningStats.exportAll().associate { "history/${it.month}:$install" to json.encodeToJsonElement(StoredBucket.serializer(), it).portable() }

    // Another phone's month going away (its account's things were deleted) goes here too.
    override suspend fun take(context: Context, changes: Map<String, JsonElement?>, places: Map<String, Double>) {
        changes.forEach { (key, value) ->
            val (month, phone) = key.removePrefix("history/").split(':', limit = 2).takeIf { it.size == 2 } ?: return@forEach
            if (phone != install) {
                ListeningStats.keepOther(phone, month, read(value))
            }
        }
    }

    // Only the own months are looked at: the others' are not this phone's to delete.
    override fun looksAt(key: String): Boolean = key.startsWith("history/") && key.endsWith(":$install")
}

