package com.music.bitchord.data

import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * The songs known to have a Dolby Atmos version, wherever that was learnt.
 *
 * A song reaches the player from many places (a search card, Recently
 * Searched, the restored queue) and some of them do not say. Judged by the
 * song alone, the player lost the way back to Dolby once it had switched to
 * Lossless (Barbaad, 2026-12-17).
 */
object KnownAtmos {
    private const val MAX = 5_000
    private val ids = LinkedHashSet<String>()
    private val _revision = MutableStateFlow(0)
    private var file: File? = null
    private var savePending = false
    private val writer = Executors.newSingleThreadScheduledExecutor { work ->
        Thread(work, "known-atmos").apply { isDaemon = true }
    }

    /** Moves on with every song learnt. */
    val revision: StateFlow<Int> = _revision.asStateFlow()

    /** Keeps the list in [store], and reads what it holds. */
    fun init(store: File) {
        writer.execute {
            val saved = runCatching { store.readLines() }.getOrDefault(emptyList())
            synchronized(ids) {
                file = store
                ids.addAll(saved.filter(String::isNotBlank))
            }
            _revision.value++
        }
    }

    fun isKnown(trackId: String): Boolean = synchronized(ids) { key(trackId) in ids }

    fun learn(trackId: String) {
        val key = key(trackId)
        if (key.isBlank()) return
        val save: Boolean
        synchronized(ids) {
            if (!ids.add(key)) return
            if (ids.size > MAX) ids.remove(ids.first())
            save = !savePending
            savePending = true
        }
        _revision.value++
        if (save) writer.schedule(::save, 3, TimeUnit.SECONDS)
    }

    private fun save() {
        val (target, text) = synchronized(ids) {
            savePending = false
            file to ids.joinToString("\n")
        }
        if (target == null) return
        runCatching {
            val fresh = File(target.path + ".new")
            fresh.writeText(text)
            fresh.renameTo(target)
        }
    }

    /** Apple's own id, whichever connection of the addon named the song. */
    private fun key(trackId: String): String = trackId.substringAfterLast("::")
}
