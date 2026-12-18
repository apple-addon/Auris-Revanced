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
internal class RenditionTagHold(private val currentTag: () -> String) {
    private val held = ConcurrentHashMap<String, String>()

    /** The tag [base] is being read as; the first call takes the setting's word. */
    fun tagFor(base: String): String = held.getOrPut(base, currentTag)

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
