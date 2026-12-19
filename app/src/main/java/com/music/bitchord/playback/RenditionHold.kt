package com.music.bitchord.playback

import java.util.concurrent.ConcurrentHashMap

/**
 * Which version, Atmos or stereo, each track was opened as, by cache key base.
 *
 * A song opens its stream many times over one play, and the quality setting
 * can change in between: the rest of a file must come from the copy its
 * beginning came from. So the first open decides, and [release] lets go.
 */
internal class RenditionHold(private val wantsAtmos: () -> Boolean) {
    private val held = ConcurrentHashMap<String, Boolean>()

    /** Whether [base] is being read as Atmos; the first call takes the setting's word. */
    fun isAtmos(base: String): Boolean = held.getOrPut(base, wantsAtmos)

    /** The version [base] was opened as, or null if it has not been. */
    fun of(base: String): Boolean? = held[base]

    /** [of], only when the setting now asks for the other version. */
    fun differing(base: String): Boolean? = held[base]?.takeIf { it != wantsAtmos() }

    /** Lets go of every track outside [kept] held to the version the setting no longer asks for, and names them. */
    fun release(kept: Set<String>): Set<String> {
        if (held.isEmpty()) return emptySet()
        val now = wantsAtmos()
        val stale = held.filter { (base, atmos) -> atmos != now && base !in kept }.keys
        held.keys.removeAll(stale)
        return stale
    }
}
