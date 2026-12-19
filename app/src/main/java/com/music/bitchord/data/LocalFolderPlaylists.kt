package com.music.bitchord.data

import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import com.music.bitchord.data.model.Song
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * A folder on this phone that the listener added to Library › Local.
 *
 * It is shown as a playlist, but it is never a copy of what was in the folder
 * when it was added: every time it is opened it lists whatever audio is in
 * [path] now, so a song copied into the folder later simply turns up.
 */
data class FolderPlaylist(
    /** Absolute folder path, without a trailing slash. */
    val path: String,
    /** What the Library calls it; the folder's own name until renamed. */
    val name: String,
    /** When it was added, for the Recently Added sort. */
    val addedAt: Long,
    /** Whether songs in folders below [path] belong to it too. */
    val includeSubfolders: Boolean = true,
) {
    val browseId: String get() = PREFIX + Uri.encode(path)

    /** Whether [song] lives in this folder (or below it, when asked). */
    fun holds(song: Song): Boolean {
        val file = song.localPath ?: return false
        val parent = File(file).parent ?: return false
        return parent == path || (includeSubfolders && parent.startsWith("$path/"))
    }

    companion object {
        const val PREFIX = "local:folder:"

        /** The folder path a `local:folder:` page id names, or null. */
        fun pathOf(browseId: String?): String? =
            browseId?.takeIf { it.startsWith(PREFIX) }?.removePrefix(PREFIX)?.let(Uri::decode)
    }
}

/** The folders added to Library › Local, kept on this phone. */
object LocalFolderPlaylists {
    private const val PREF_NAME = "local_folder_playlists"
    private const val KEY = "folders"

    private lateinit var prefs: SharedPreferences
    private val _folders = MutableStateFlow<List<FolderPlaylist>>(emptyList())
    val folders: StateFlow<List<FolderPlaylist>> = _folders.asStateFlow()

    fun init(context: Context) {
        if (this::prefs.isInitialized) return
        prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        _folders.value = runCatching {
            val array = JSONArray(prefs.getString(KEY, null) ?: return@runCatching emptyList())
            (0 until array.length()).map { i ->
                val o = array.getJSONObject(i)
                FolderPlaylist(
                    path = o.getString("path"),
                    name = o.optString("name").ifBlank { File(o.getString("path")).name },
                    addedAt = o.optLong("addedAt", 0L),
                    includeSubfolders = o.optBoolean("includeSubfolders", true),
                )
            }
        }.getOrDefault(emptyList())
    }

    fun find(path: String): FolderPlaylist? = _folders.value.firstOrNull { it.path == path }

    /** Adds every path not already here, and says how many were new. */
    fun add(paths: List<String>, includeSubfolders: Boolean): Int {
        val now = System.currentTimeMillis()
        val known = _folders.value.mapTo(HashSet()) { it.path }
        val fresh = paths.distinct().filter { it !in known }.mapIndexed { i, path ->
            FolderPlaylist(
                path = path,
                name = File(path).name.ifBlank { path },
                // Distinct stamps keep the picked order under Recently Added.
                addedAt = now + i,
                includeSubfolders = includeSubfolders,
            )
        }
        if (fresh.isEmpty()) return 0
        save(_folders.value + fresh)
        return fresh.size
    }

    fun remove(path: String) = save(_folders.value.filterNot { it.path == path })

    fun rename(path: String, name: String) {
        val clean = name.trim().ifBlank { return }
        save(_folders.value.map { if (it.path == path) it.copy(name = clean) else it })
    }

    private fun save(list: List<FolderPlaylist>) {
        _folders.value = list
        if (!this::prefs.isInitialized) return
        val array = JSONArray()
        list.forEach {
            array.put(
                JSONObject()
                    .put("path", it.path)
                    .put("name", it.name)
                    .put("addedAt", it.addedAt)
                    .put("includeSubfolders", it.includeSubfolders),
            )
        }
        prefs.edit().putString(KEY, array.toString()).apply()
    }
}
