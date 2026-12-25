package com.music.bitchord.data.spotify

import kotlinx.coroutines.flow.updateAndGet
import android.content.Context
import android.content.SharedPreferences
import com.music.bitchord.data.model.Song
import com.music.bitchord.download.CoalescingWriter
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject

data class LocalPlaylist(
    val id: String,
    val title: String,
    val songs: List<Song>,
    /**
     * Whether this is one of the listener's own folders rather than a playlist
     * that came from somewhere else. A folder is created from the Library's
     * "+" tile and filled from a track's own menu; nothing is ever uploaded
     * with it.
     */
    val isFolder: Boolean = false,
) {
    val browseId: String get() = "local:playlist:$id"
}

object LocalPlaylistStore {
    private const val PREF_NAME = "bitchord_local_playlists"
    private const val KEY_PLAYLISTS = "playlists_json"

    private lateinit var prefs: SharedPreferences

    private val _playlists = MutableStateFlow<List<LocalPlaylist>>(emptyList())
    val playlists = _playlists.asStateFlow()

    fun init(context: Context) {
        prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        load()
    }

    private fun load() {
        if (!this::prefs.isInitialized) return
        parse(prefs.getString(KEY_PLAYLISTS, null))?.let { _playlists.value = it }
    }

    /** One change to all of them, also when the listener changes something at the same moment. */
    fun change(with: (List<LocalPlaylist>) -> List<LocalPlaylist>) {
        val before = _playlists.value
        if (_playlists.updateAndGet(with) != before) persist()
    }

    /** Puts the playlists of a backup beside the ones here; one of the same id is replaced. */
    fun restore(raw: String?) {
        val incoming = parse(raw) ?: return
        val ids = incoming.mapTo(HashSet()) { it.id }
        _playlists.value = incoming + _playlists.value.filter { it.id !in ids }
        persist()
    }

    private fun parse(raw: String?): List<LocalPlaylist>? = raw?.let {
        runCatching {
            val rows = JSONArray(it)
            List(rows.length()) { index ->
                val row = rows.getJSONObject(index)
                val songs = row.getJSONArray("songs")
                LocalPlaylist(
                    id = row.getString("id"),
                    title = row.getString("title"),
                    songs = List(songs.length()) { place -> songOf(songs.getJSONObject(place)) },
                    isFolder = row.optBoolean("isFolder", false),
                )
            }
        }.getOrNull()
    }

    fun savePlaylist(title: String, songs: List<Song>): LocalPlaylist {
        val id = "sp_local_" + System.currentTimeMillis()
        val playlist = LocalPlaylist(id = id, title = title, songs = songs)
        val updated = listOf(playlist) + _playlists.value.filterNot { it.id == id }
        _playlists.value = updated
        persist()
        return playlist
    }

    /**
     * The listener's own folder, kept on this device and never uploaded.
     *
     * Created from the Library's "+" tile. It starts empty and is filled from
     * a track's own menu, which is what makes it a folder rather than another
     * playlist: nothing here belongs to a YouTube Music account, so it opens
     * and plays whether or not anyone is signed in.
     */
    fun createFolder(title: String): LocalPlaylist {
        val clean = title.trim().ifBlank { "Folder" }
        val id = "sp_folder_" + System.currentTimeMillis()
        val folder = LocalPlaylist(id = id, title = clean, songs = emptyList(), isFolder = true)
        val updated = listOf(folder) + _playlists.value.filterNot { it.id == id }
        _playlists.value = updated
        persist()
        return folder
    }

    /** The listener's own folders, newest first. */
    fun folders(): List<LocalPlaylist> = _playlists.value.filter { it.isFolder }

    /** Adds [song] to a folder, and says whether it was already in it. */
    fun addToFolder(folderId: String, song: Song): Boolean {
        val cleanId = folderId.removePrefix("local:playlist:")
        val current = _playlists.value
        val folder = current.firstOrNull { it.id == cleanId || it.browseId == folderId } ?: return false
        if (folder.songs.any { it.videoId == song.videoId }) return false
        val updated = current.map {
            if (it.id == folder.id) it.copy(songs = it.songs + song) else it
        }
        _playlists.value = updated
        persist()
        return true
    }

    /**
     * The fixed id of Favourite Songs kept on this device.
     *
     * The player's star writes here when there is no account to rate the song
     * on: a local file, or a song from a source with no ratings of its own.
     * It is an ordinary folder otherwise, so it opens, plays and edits like
     * every other playlist of the listener's own.
     */
    const val FAVOURITES_ID = "sp_folder_favourites"

    /** Whether [videoId] is in the device's Favourite Songs. */
    fun isFavourite(videoId: String): Boolean =
        _playlists.value.firstOrNull { it.id == FAVOURITES_ID }
            ?.songs?.any { it.videoId == videoId } == true

    /**
     * Stars or unstars [song] in the device's Favourite Songs, creating the
     * playlist on first use. Returns whether the song is now a favourite.
     * Newest favourites come first, the way Apple lists them.
     */
    fun toggleFavourite(song: Song, title: String): Boolean {
        val current = _playlists.value
        val existing = current.firstOrNull { it.id == FAVOURITES_ID }
        if (existing != null && existing.songs.any { it.videoId == song.videoId }) {
            _playlists.value = current.map {
                if (it.id == FAVOURITES_ID) it.copy(songs = it.songs.filterNot { s -> s.videoId == song.videoId }) else it
            }
            persist()
            return false
        }
        _playlists.value = if (existing == null) {
            listOf(LocalPlaylist(id = FAVOURITES_ID, title = title, songs = listOf(song), isFolder = true)) + current
        } else {
            current.map { if (it.id == FAVOURITES_ID) it.copy(songs = listOf(song) + it.songs) else it }
        }
        persist()
        return true
    }

    /** Takes [song] out of a folder. */
    fun removeFromFolder(folderId: String, song: Song) {
        val cleanId = folderId.removePrefix("local:playlist:")
        val updated = _playlists.value.map {
            if (it.id == cleanId || it.browseId == folderId) {
                it.copy(songs = it.songs.filterNot { s -> s.videoId == song.videoId })
            } else {
                it
            }
        }
        _playlists.value = updated
        persist()
    }

    fun deletePlaylist(id: String) {
        val updated = _playlists.value.filterNot { it.id == id || it.browseId == id || it.id == id.removePrefix("local:playlist:") }
        _playlists.value = updated
        persist()
    }

    fun renamePlaylist(id: String, newTitle: String) {
        val cleanId = id.removePrefix("local:playlist:").removePrefix("VL")
        val updated = _playlists.value.map {
            if (it.id == cleanId || it.id == id || it.browseId == id) {
                it.copy(title = newTitle)
            } else it
        }
        _playlists.value = updated
        persist()
    }

    fun getPlaylist(id: String): LocalPlaylist? {
        val cleanId = id.removePrefix("local:playlist:").removePrefix("VL")
        return _playlists.value.firstOrNull { it.id == cleanId || it.id == id || it.browseId == id }
    }

    /**
     * Encodes and writes off the caller's thread, coalesced to the latest list.
     *
     * Every edit — a track added from a menu, a folder renamed, a Spotify
     * import — re-serialises every playlist and every song in it, and those
     * edits come from click handlers and ViewModel launches on Main. With a few
     * imported playlists that is thousands of JSON objects per tap. The edit
     * itself is already in [_playlists] when this is called, so readers never
     * wait on it; the sink always encodes the newest list, so a burst of edits
     * costs one write.
     */
    private val writer = CoalescingWriter { _ -> writeNow(_playlists.value) }

    private fun persist() {
        if (!this::prefs.isInitialized) return
        writer.submit(emptyMap())
    }

    private fun writeNow(list: List<LocalPlaylist>) {
        runCatching {
            val jsonArray = JSONArray()
            for (playlist in list) {
                val pObj = JSONObject()
                pObj.put("id", playlist.id)
                pObj.put("title", playlist.title)
                pObj.put("isFolder", playlist.isFolder)
                val songsArray = JSONArray()
                for (song in playlist.songs) {
                    val sObj = jsonOf(song)
                    songsArray.put(sObj)
                }
                pObj.put("songs", songsArray)
                jsonArray.put(pObj)
            }
            prefs.edit().putString(KEY_PLAYLISTS, jsonArray.toString()).apply()
        }
    }

    /** A song as it is written to disk, and read back; [KeptPlaylistSongs] writes the same. */
    internal fun jsonOf(song: Song): JSONObject {
        val sObj = JSONObject()
        sObj.put("videoId", song.videoId)
        sObj.put("title", song.title)
        sObj.put("artist", song.artist)
        sObj.put("thumbnailUrl", song.thumbnailUrl)
        sObj.put("durationText", song.durationText)
        sObj.put("artistId", song.artistId)
        sObj.put("albumId", song.albumId)
        sObj.put("albumName", song.albumName)
        sObj.put("isVideo", song.isVideo)
        song.localUri?.let { sObj.put("localUri", it) }
        song.localPath?.let { sObj.put("localPath", it) }
        song.radioKind?.let { sObj.put("radioKind", it) }
        song.radioName?.let { sObj.put("radioName", it) }
        song.isrc?.let { sObj.put("isrc", it) }
        song.isExplicit?.let { sObj.put("explicit", it) }
        return sObj
    }

    internal fun songOf(sObj: JSONObject): Song {
        val song = Song(
            videoId = sObj.optString("videoId", ""),
            title = sObj.optString("title", ""),
            artist = sObj.optString("artist", ""),
            thumbnailUrl = sObj.optString("thumbnailUrl", null).takeIf { !it.isNullOrBlank() && it != "null" },
            durationText = sObj.optString("durationText", null).takeIf { !it.isNullOrBlank() && it != "null" },
            artistId = sObj.optString("artistId", null).takeIf { !it.isNullOrBlank() && it != "null" },
            albumId = sObj.optString("albumId", null).takeIf { !it.isNullOrBlank() && it != "null" },
            albumName = sObj.optString("albumName", null).takeIf { !it.isNullOrBlank() && it != "null" },
            isVideo = sObj.optBoolean("isVideo", false),
            // A file on this device plays from these; without
            // them a local track saved here came back unplayable
            // after the app restarted.
            localUri = sObj.optString("localUri", null).takeIf { !it.isNullOrBlank() && it != "null" },
            localPath = sObj.optString("localPath", null).takeIf { !it.isNullOrBlank() && it != "null" },
            // A station or episode kept here is opened through its
            // Apple id; its stream address is worked out from it.
            radioKind = sObj.optString("radioKind", "").takeIf { it.isNotBlank() },
            radioName = sObj.optString("radioName", "").takeIf { it.isNotBlank() },
            isrc = sObj.optString("isrc", "").takeIf { it.isNotBlank() },
            isExplicit = if (sObj.has("explicit")) sObj.optBoolean("explicit") else null,
        )
        return song
    }
}
