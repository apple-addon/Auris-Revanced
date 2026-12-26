package com.music.bitchord

import com.music.bitchord.playback.PartyAim
import com.music.bitchord.playback.PartyAim.Kind
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** A phone whose sound comes late, and what the party hears of it. */
class PartyAimTest {
    private val aim = PartyAim()

    /** Plays one control through; returns where the phone ends up and how often it jumped again. */
    private fun control(kind: Kind, start: Long, jump: Long): Pair<Long, Int> {
        var drift = aim.leadMs(kind) - if (kind == Kind.START) start else jump
        aim.jumped(kind)
        var again = 0
        repeat(12) {
            if (aim.reading(drift)) {
                again++
                drift = aim.leadMs(Kind.JUMP) - jump
                aim.jumped(Kind.JUMP, correction = true)
            }
        }
        return drift to again
    }

    @Test
    fun `the first start is put right and the next ones land by themselves`() {
        val (first, corrected) = control(Kind.START, start = 600, jump = 220)
        assertTrue("$first", abs(first) <= PartyAim.GOOD_ENOUGH_MS)
        assertTrue("$corrected", corrected in 1..2)
        repeat(3) {
            val (next, again) = control(Kind.START, start = 600, jump = 220)
            assertTrue("$next", abs(next) <= PartyAim.GOOD_ENOUGH_MS)
            assertEquals(0, again)
        }
    }

    @Test
    fun `a phone that is on the spot is left alone`() {
        val (drift, again) = control(Kind.START, start = 100, jump = 50)
        assertEquals(20L, drift)
        assertEquals(0, again)
    }

    @Test
    fun `never more than two jumps after one control, whatever the phone does`() {
        var jumps = 0
        aim.jumped(Kind.START)
        for (i in 0 until 60) {
            // Always half a second off, now ahead and now behind.
            if (aim.reading(if (jumps % 2 == 0) -500 else 500)) {
                jumps++
                aim.jumped(Kind.JUMP, correction = true)
            }
        }
        assertEquals(PartyAim.CORRECTIONS_MAX, jumps)
    }

    @Test
    fun `readings that are still moving teach nothing`() {
        val before = aim.leadMs(Kind.START)
        aim.jumped(Kind.START)
        listOf(-900L, -700, -500, -300, -100, 100, 300).forEach { assertFalse(aim.reading(it)) }
        assertEquals(before, aim.leadMs(Kind.START))
    }

    @Test
    fun `a player that still had to load is put right but teaches nothing`() {
        val before = aim.leadMs(Kind.START)
        aim.jumped(Kind.START, learns = false)
        aim.reading(-530)
        assertTrue(aim.reading(-530))
        assertEquals(before, aim.leadMs(Kind.START))
    }

    @Test
    fun `one slow load does not teach a lead beyond reason`() {
        aim.jumped(Kind.START)
        aim.reading(-1_190)
        aim.reading(-1_190)
        assertEquals(PartyAim.LEAD_MAX_MS, aim.leadMs(Kind.START))
    }

    @Test
    fun `without a jump of the party's nothing is touched`() {
        repeat(5) { assertFalse(aim.reading(-400)) }
    }
}
