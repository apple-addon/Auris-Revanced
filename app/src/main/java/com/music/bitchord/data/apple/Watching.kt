package com.music.bitchord.data.apple

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

/** A film or an episode that was begun, and how far it was seen. An episode at 0 is the one after the last seen. */
@Serializable
data class WatchedTitle(
    /** "movie" or "episode", as its playback is asked for. */
    val kind: String,
    val id: String,
    val title: String,
    val showId: String = "",
    val showTitle: String = "",
    val season: Int? = null,
    val episode: Int? = null,
    val artworkURL: String? = null,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    /** When it was last watched, on whichever phone: the newest stands in front, and the later one counts. */
    val at: Long = 0L,
) {
    /** What it stands under in the list and for the account: a series has one place. */
    val place: String get() = showId.ifBlank { id }

    val part: Float get() = if (durationMs <= 0L) 0f else (positionMs.toFloat() / durationMs).coerceIn(0f, 1f)
    val minutesLeft: Int get() = ((durationMs - positionMs).coerceAtLeast(0L) / 60_000L).toInt()
}

/** Shorter ones are trailers and clips. */
private const val SHORTEST_MS = 5 * 60_000L
/** Before this nobody has begun a film. */
private const val BEGUN_MS = 30_000L
private const val MOST = 20

/** Whether only the credits are left. */
internal fun WatchedTitle.isSeen(): Boolean = durationMs > 0L && durationMs - positionMs < maxOf(90_000L, durationMs / 25)

/** The list with [now] in front: gone from it once seen, and then [next] stands there. A series has one place. */
internal fun List<WatchedTitle>.watched(now: WatchedTitle, next: WatchedTitle?): List<WatchedTitle> {
    if (now.durationMs < SHORTEST_MS) return this
    if (now.positionMs < BEGUN_MS && none { it.id == now.id }) return this
    val first = if (now.isSeen()) next?.copy(positionMs = 0L, at = now.at) else now
    val rest = filterNot {
        it.id == now.id || it.id == next?.id || now.showId.isNotBlank() && it.showId == now.showId
    }
    return (listOfNotNull(first) + rest).take(MOST)
}

/** [changes] of other phones, by [WatchedTitle.place]: null is seen or taken away. The last watched stands in front. */
internal fun List<WatchedTitle>.joined(changes: Map<String, WatchedTitle?>): List<WatchedTitle> =
    (filterNot { it.place in changes } + changes.values.filterNotNull()).sortedByDescending { it.at }.take(MOST)

/** Continue Watching: what was begun and not seen to its end, on any phone of the account ([com.music.bitchord.data.account.SavedWatching]). */
object Watching {
    private const val FILE = "watching"
    private const val KEY = "titles"
    /** How often a film that plays on tells the account where it is. */
    private const val TELL_EVERY_MS = 120_000L
    private val json = Json { ignoreUnknownKeys = true }
    private val list = ListSerializer(WatchedTitle.serializer())
    private val _titles = MutableStateFlow<List<WatchedTitle>>(emptyList())
    private var read = false
    private var toldAt = 0L
    private var untold = false

    private val _worthTelling = MutableStateFlow(0)
    /** Goes up when the account should hear of it: another title, a pause, the end, and now and then in between. */
    val worthTelling: StateFlow<Int> = _worthTelling.asStateFlow()

    @Synchronized
    fun titles(context: Context): StateFlow<List<WatchedTitle>> {
        if (!read) {
            read = true
            val kept = prefs(context).getString(KEY, null)
            if (kept != null) _titles.value = runCatching { json.decodeFromString(list, kept) }.getOrDefault(emptyList())
        }
        return _titles.asStateFlow()
    }

    /** Where [id] goes on; 0 for one never begun. */
    fun positionOf(context: Context, id: String): Long =
        titles(context).value.firstOrNull { it.id == id }?.positionMs ?: 0L

    /** [stands]: it was paused or left just now. */
    @Synchronized
    fun note(context: Context, now: WatchedTitle, next: WatchedTitle?, stands: Boolean = false) {
        val before = titles(context).value
        val clock = System.currentTimeMillis()
        keep(context, before.watched(now.copy(at = clock), next))
        val after = _titles.value
        if (after == before) return
        if (stands || clock - toldAt > TELL_EVERY_MS || after.map { it.id } != before.map { it.id }) tell() else untold = true
    }

    /** The video is closed. */
    @Synchronized
    fun left() {
        if (untold) tell()
    }

    @Synchronized
    fun forget(context: Context, id: String) {
        keep(context, titles(context).value.filterNot { it.id == id })
        tell()
    }

    /** What other phones of the account watched since. */
    @Synchronized
    internal fun take(context: Context, changes: Map<String, WatchedTitle?>) = keep(context, titles(context).value.joined(changes))

    private fun tell() {
        untold = false
        toldAt = System.currentTimeMillis()
        _worthTelling.value++
    }

    private fun keep(context: Context, new: List<WatchedTitle>) {
        if (new == _titles.value) return
        _titles.value = new
        prefs(context).edit().putString(KEY, json.encodeToString(list, new)).apply()
    }

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)
}
