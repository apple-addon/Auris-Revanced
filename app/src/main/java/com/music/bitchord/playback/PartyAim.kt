package com.music.bitchord.playback

import kotlin.math.abs

/**
 * How late this phone's sound comes after it was told to play or to jump, learned from the last
 * times, so that the next one begins that much earlier and lands on the party.
 *
 * Without it every phone stayed 0.4 to 0.7 s behind after a start: closer than the difference a
 * party corrects, and an echo to anybody with two phones in one room. Main thread only.
 */
internal class PartyAim(private val landed: ((Kind, Long, Long) -> Unit)? = null) {
    enum class Kind { START, JUMP }

    /** To begin with what the phones measured so far need; each learns its own from its first jump. */
    private val lead = longArrayOf(120L, 80L)
    private val known = BooleanArray(Kind.entries.size)
    private var kind: Kind? = null
    private var readings = 0
    private var before = 0L
    private var corrections = 0
    private var learns = true

    /** How far ahead of the party a start or a jump has to aim. */
    fun leadMs(kind: Kind): Long = lead[kind.ordinal]

    /**
     * The player was just started or moved; [correction] when it was this class that asked for it.
     * [learns] is false for a player that still had to load: how long that takes says nothing
     * about the next time.
     */
    fun jumped(kind: Kind, correction: Boolean = false, learns: Boolean = true) {
        this.kind = kind
        this.learns = learns
        readings = 0
        if (correction) corrections++ else corrections = 0
    }

    /**
     * One look at a playing, settled player, [driftMs] ahead of the party (behind when negative).
     * True when a jump is due to put it right: twice after a control at most, so that a phone that
     * cannot hold its place never seeks on and on.
     */
    fun reading(driftMs: Long): Boolean {
        val kind = kind ?: return false
        readings++
        val settled = readings > 1 && abs(driftMs - before) <= STEADY_MS
        val between = (driftMs + before) / 2
        before = driftMs
        if (!settled) {
            if (readings >= READINGS_MAX) this.kind = null
            return false
        }
        this.kind = null
        val i = kind.ordinal
        val needed = lead[i] - between
        // The same jump takes a phone 0.15 s more or less from one time to the next: after the first
        // one it moves half way, or it would swing around the right value for ever.
        if (learns) {
            lead[i] = (if (known[i]) (lead[i] + needed) / 2 else needed).coerceIn(0L, LEAD_MAX_MS)
            known[i] = true
        }
        landed?.invoke(kind, between, lead[i])
        return abs(between) > GOOD_ENOUGH_MS && corrections < CORRECTIONS_MAX
    }

    internal companion object {
        /** Two readings this close are the player's real place, not one still finding it. */
        const val STEADY_MS = 60L
        const val READINGS_MAX = 6

        /** As close as a jump can be relied on to land; below it another one gains nothing. */
        const val GOOD_ENOUGH_MS = 100L
        const val CORRECTIONS_MAX = 2

        /** More than this was a song still loading, not the way this phone always is. */
        const val LEAD_MAX_MS = 600L
    }
}
