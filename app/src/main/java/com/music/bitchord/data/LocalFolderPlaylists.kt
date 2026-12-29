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
        val known = LocalFolderPlaylists.known
        if (known.isNotEmpty()) {
            return folderOwning(parent, LocalFolderPlaylists.folders.value.mapTo(HashSet()) { it.path }, known) == path
        }
        return parent == path || (includeSubfolders && parent.startsWith("$path/"))
    }

    companion object {
        const val PREFIX = "local:folder:"

        /** The folder path a `local:folder:` page id names, or null. */
        fun pathOf(browseId: String?): String? =
            browseId?.takeIf { it.startsWith(PREFIX) }?.removePrefix(PREFIX)?.let(Uri::decode)
    }
}

/**
 * Which of the [chosen] folders a file directly in [parent] shows under.
 *
 * Its own, when that is chosen; none, when it was offered and left out. A
 * folder that did not exist at the time belongs to the nearest chosen one above
 * it, so an album copied into a chosen folder later still turns up.
 */
internal fun folderOwning(parent: String, chosen: Set<String>, known: Set<String>): String? = when (parent) {
    in chosen -> parent
    in known -> null
    else -> generateSequence(File(parent).parent) { File(it).parent }.firstOrNull { it in chosen || it in known }
        ?.takeIf { it in chosen }
}

/** Where a folder of the system's own picker lies on this phone, or null when it names none. */
internal fun pathOfTree(treeUri: String): String? = runCatching {
    val id = android.provider.DocumentsContract.getTreeDocumentId(Uri.parse(treeUri))
    if (id.startsWith("raw:")) return@runCatching id.removePrefix("raw:").trimEnd('/')
    val volume = id.substringBefore(':')
    val inside = id.substringAfter(':', "").trim('/')
    // A whole store was no limit: nothing to take over.
    if (inside.isBlank()) null else (if (volume.equals("primary", ignoreCase = true)) "/storage/emulated/0/" else "/storage/$volume/") + inside
}.getOrNull()?.takeIf { it.isNotBlank() }

/**
 * The folders of this phone shown in Library › Local, kept on this phone.
 *
 * Until the listener has chosen, everything is shown and this only lists the
 * folders with a card of their own. From then on it is the whole of what the
 * app shows of the phone's music (the app's own downloads always are).
 */
object LocalFolderPlaylists {
    private const val PREF_NAME = "local_folder_playlists"
    private const val KEY = "folders"
    private const val KEY_KNOWN = "known_folders"
    private const val KEY_OFFERED = "choice_offered"
    private const val KEY_ASKED = "choice_asked"

    private lateinit var prefs: SharedPreferences
    private val _folders = MutableStateFlow<List<FolderPlaylist>>(emptyList())
    val folders: StateFlow<List<FolderPlaylist>> = _folders.asStateFlow()

    /** Every folder that was on offer when the listener chose; empty while they have not. */
    @Volatile
    var known: Set<String> = emptySet()
        private set

    /**
     * Whether the question which folders are music came up by itself already. Once is
     * enough: put away, it stood in the way of the playlists at every visit, and "Add
     * folders" is on the page.
     */
    var asked: Boolean
        get() = this::prefs.isInitialized && prefs.getBoolean(KEY_ASKED, false)
        set(value) = prefs.edit().putBoolean(KEY_ASKED, value).apply()

    /** Whether the choice has been put to the listener once, taken or not. */
    val offered: Boolean get() = this::prefs.isInitialized && prefs.getBoolean(KEY_OFFERED, false)

    fun markOffered() {
        if (this::prefs.isInitialized) prefs.edit().putBoolean(KEY_OFFERED, true).apply()
    }

    /** Shows [paths], out of the folders [onOffer], and nothing else. A folder kept from before keeps its name. */
    fun choose(paths: Set<String>, onOffer: Set<String>) {
        val now = System.currentTimeMillis()
        val before = _folders.value.associateBy { it.path }
        known = onOffer + paths
        if (this::prefs.isInitialized) {
            prefs.edit().putStringSet(KEY_KNOWN, known).putBoolean(KEY_OFFERED, true).apply()
        }
        save(
            paths.sortedBy { File(it).name.lowercase() }.mapIndexed { i, path ->
                before[path] ?: FolderPlaylist(path, File(path).name.ifBlank { path }, addedAt = now + i)
            },
        )
    }

    /** What the app shows of [songs]; [isDownload] marks the ones it saved itself. */
    suspend fun shown(songs: List<Song>, isDownload: (String) -> Boolean): List<Song> =
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { shownNow(songs, isDownload) }

    private fun shownNow(songs: List<Song>, isDownload: (String) -> Boolean): List<Song> {
        val known = known
        val chosen = _folders.value.mapTo(HashSet()) { it.path }
        if (known.isEmpty() || chosen.isEmpty()) return songs
        val owned = HashMap<String, Boolean>()
        return songs.filter { song ->
            val parent = song.localPath?.let { File(it).parent } ?: return@filter true
            owned.getOrPut(parent) { isDownload(parent) || folderOwning(parent, chosen, known) != null }
        }
    }

    fun init(context: Context) {
        if (this::prefs.isInitialized) return
        prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        known = prefs.getStringSet(KEY_KNOWN, null)?.toSet().orEmpty()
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

    /** The one folder an older version was told to stay in ([treeUri], the system picker's), if nothing has been chosen here. */
    internal fun takeOver(treeUri: String) {
        val path = pathOfTree(treeUri) ?: return
        if (known.isEmpty()) choose(setOf(path), setOf(path))
    }

    fun find(path: String): FolderPlaylist? = _folders.value.firstOrNull { it.path == path }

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
