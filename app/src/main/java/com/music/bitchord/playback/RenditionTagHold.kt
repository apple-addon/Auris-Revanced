package com.music.bitchord.playback

import java.util.concurrent.ConcurrentHashMap

/**
 * Which quality/rendition tag (atmos, lossless, hires, best, low) each track
 * was opened as, by cache key base.
 *
 * The setting can change between opens of the same track (Wi-Fi to cellular,
 * or the quality picker). The rest of a file must come from the rendition its
 * beginning came from, so the first open decides and [release] lets go once
 * the track is no longer open.
 */
internal class RenditionTagHold(
    /** A complete copy already on the phone that should be played instead of [currentTag]'s, if any. */
    private val keptTag: (base: String, wanted: String) -> String? = { _, _ -> null },
    private val currentTag: () -> String,
) {
    private val held = ConcurrentHashMap<String, String>()

    /** The tag [base] is being read as; the first call takes the setting's word. */
    fun tagFor(base: String): String = held.getOrPut(base) {
        val wanted = currentTag()
        keptTag(base, wanted) ?: wanted
    }

    /** The tag [base] was opened as, or null if it has not been. */
    fun of(base: String): String? = held[base]

    /** [of], only when the setting now asks for a different rendition. */
    fun differing(base: String): String? = held[base]?.takeIf { it != currentTag() }

    /** Lets go of every track outside [kept] held to a tag the setting no longer asks for. */
    fun release(kept: Set<String>): Set<String> {
        if (held.isEmpty()) return emptySet()
        val now = currentTag()
        val stale = held.filter { (base, tag) -> tag != now && base !in kept }.keys
        held.keys.removeAll(stale)
        return stale
    }
}

/**
 * Which complete copy on the phone to play instead of fetching [wanted].
 *
 * A finished lossless copy beats fetching a lossy one, so a song kept on Wi-Fi
 * costs no mobile data. With no connection, any finished copy beats silence.
 */
internal fun keptRenditionTag(
    wanted: String,
    offline: Boolean,
    isComplete: (tag: String) -> Boolean,
): String? {
    val usable = when {
        offline -> listOf("lossless", "hires", "best", "atmos", "low")
        wanted == "best" || wanted == "low" -> listOf("lossless")
        else -> return null
    }
    if (isComplete(wanted)) return null
    return usable.firstOrNull { it != wanted && isComplete(it) }
}
