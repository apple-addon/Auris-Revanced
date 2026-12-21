package com.music.bitchord.data.apple

import kotlin.math.abs

/**
 * Apple often lists a song, album or video twice, clean and explicit, and may
 * put the clean one first. Where the explicit one is known, it takes the clean
 * one's place (user, 2026-12-20). What exists only as clean stays.
 */
internal object ExplicitFirst {
    private const val KEPT = 800
    private const val SAME_LENGTH_MS = 5_000L

    /** Explicit items seen so far: a short list may hold only the clean one. */
    private val known = object : LinkedHashMap<String, List<AppleItem>>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, List<AppleItem>>) = size > KEPT
    }

    fun learn(items: List<AppleItem>) = synchronized(known) {
        items.forEach { item ->
            if (!item.rated("explicit") || item.id.isBlank()) return@forEach
            val key = item.key() ?: return@forEach
            val twins = known[key].orEmpty()
            if (twins.none { it.id == item.id }) known[key] = (twins + item).takeLast(6)
        }
    }

    /** [items] in their order, each clean one replaced by its explicit twin, and no twin listed twice. */
    fun of(items: List<AppleItem>): List<AppleItem> {
        learn(items)
        if (items.none { it.rated("clean") }) return items
        return items.map { if (it.rated("clean")) twin(it) ?: it else it }.distinctBy { it.kind() to it.id }
    }

    private fun twin(clean: AppleItem): AppleItem? {
        val key = clean.key() ?: return null
        val twins = synchronized(known) { known[key].orEmpty() }
            .filter { clean.kind() != "song" || sameLength(clean, it) }
        return twins.firstOrNull { plain(it.album) == plain(clean.album) } ?: twins.firstOrNull()
    }

    private fun sameLength(one: AppleItem, other: AppleItem): Boolean {
        val a = one.lengthMs()
        val b = other.lengthMs()
        return a <= 0 || b <= 0 || abs(a - b) <= SAME_LENGTH_MS
    }

    private fun AppleItem.lengthMs(): Long =
        durationMs.takeIf { it > 0 } ?: ((durationSeconds ?: 0.0) * 1000).toLong()

    private fun AppleItem.rated(rating: String) = contentRating.equals(rating, ignoreCase = true)

    private fun AppleItem.kind() = type.lowercase().removeSuffix("s").ifEmpty { "song" }

    private fun AppleItem.key(): String? {
        val kind = kind()
        if (kind != "song" && kind != "album" && kind != "music-video") return null
        val name = plain(title)
        val by = plain(artist)
        return if (name.isEmpty() || by.isEmpty()) null else "$kind|$name|$by"
    }

    private val MARKS = Regex("""[\s.,&'’"“”!?:;-]+""")

    /** "Kendrick Lamar, SZA" and "Kendrick Lamar & SZA" are the same people. */
    private fun plain(text: String) = text.lowercase().replace(MARKS, " ").trim()
}

internal fun List<AppleItem>.explicitFirst(): List<AppleItem> = ExplicitFirst.of(this)

/** Every section learns from the others first: the explicit song may only be further down. */
internal fun AppleSearchResponse.explicitFirst(): AppleSearchResponse {
    listOf(tracks, albums, musicVideos, topResults).forEach(ExplicitFirst::learn)
    return copy(
        tracks = tracks.explicitFirst(),
        albums = albums.explicitFirst(),
        musicVideos = musicVideos.explicitFirst(),
        topResults = topResults.explicitFirst(),
    )
}

internal fun AppleChartsResponse.explicitFirst(): AppleChartsResponse = copy(
    songs = songs.explicitFirst(),
    albums = albums.explicitFirst(),
    musicVideos = musicVideos.explicitFirst(),
)
