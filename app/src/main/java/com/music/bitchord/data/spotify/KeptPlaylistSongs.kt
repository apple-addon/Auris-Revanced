package com.music.bitchord.data.spotify

import android.content.Context
import android.content.SharedPreferences
import com.music.bitchord.data.model.Song
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject

/**
 * Songs filed into an Apple Music, Spotify or YouTube Music playlist that the
 * service itself has no match for. They are kept on this phone, shown at the
 * end of that playlist in the app and play from their own source; the
 * service's copy of the playlist never has them (user, 2026-12-17).
 */
object KeptPlaylistSongs {
    private const val KEY = "kept_json"
    private var prefs: SharedPreferences? = null
    private val _songs = MutableStateFlow<Map<String, List<Song>>>(emptyMap())
    val songs = _songs.asStateFlow()

    fun init(context: Context) {
        val store = context.getSharedPreferences("bitchord_kept_playlist_songs", Context.MODE_PRIVATE)
        prefs = store
        runCatching {
            val root = JSONObject(store.getString(KEY, null) ?: return)
            _songs.value = root.keys().asSequence().associateWith { id ->
                val rows = root.getJSONArray(id)
                List(rows.length()) { LocalPlaylistStore.songOf(rows.getJSONObject(it)) }
            }
        }
    }

    /** The playlist's own id, however the page or the picker names it. */
    private fun idOf(playlist: String) = playlist.substringAfterLast(':').removePrefix("VL")

    fun of(playlist: String, all: Map<String, List<Song>> = _songs.value): List<Song> =
        all[idOf(playlist)].orEmpty()

    fun has(playlist: String, song: Song): Boolean = of(playlist).any { it.videoId == song.videoId }

    @Synchronized
    fun add(playlist: String, added: List<Song>) {
        if (added.isEmpty()) return
        val rows = (of(playlist) + added).distinctBy { it.videoId }
        save(_songs.value + (idOf(playlist) to rows))
    }

    @Synchronized
    fun remove(playlist: String, song: Song) {
        val rows = of(playlist).filter { it.videoId != song.videoId }
        save(if (rows.isEmpty()) _songs.value - idOf(playlist) else _songs.value + (idOf(playlist) to rows))
    }

    private fun save(all: Map<String, List<Song>>) {
        _songs.value = all
        val root = JSONObject()
        all.forEach { (id, rows) ->
            root.put(id, JSONArray().apply { rows.forEach { put(LocalPlaylistStore.jsonOf(it)) } })
        }
        prefs?.edit()?.putString(KEY, root.toString())?.apply()
    }
}
