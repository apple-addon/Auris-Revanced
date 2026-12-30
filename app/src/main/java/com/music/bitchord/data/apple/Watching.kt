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
) {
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
    val first = if (now.isSeen()) next?.copy(positionMs = 0L) else now
    val rest = filterNot {
        it.id == now.id || it.id == next?.id || now.showId.isNotBlank() && it.showId == now.showId
    }
    return (listOfNotNull(first) + rest).take(MOST)
}

/** Continue Watching: what was begun on this phone and not seen to its end. */
object Watching {
    private const val FILE = "watching"
    private const val KEY = "titles"
    private val json = Json { ignoreUnknownKeys = true }
    private val list = ListSerializer(WatchedTitle.serializer())
    private val _titles = MutableStateFlow<List<WatchedTitle>>(emptyList())
    private var read = false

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

    fun note(context: Context, now: WatchedTitle, next: WatchedTitle?) = keep(context, titles(context).value.watched(now, next))

    fun forget(context: Context, id: String) = keep(context, titles(context).value.filterNot { it.id == id })

    private fun keep(context: Context, new: List<WatchedTitle>) {
        if (new == _titles.value) return
        _titles.value = new
        prefs(context).edit().putString(KEY, json.encodeToString(list, new)).apply()
    }

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)
}
