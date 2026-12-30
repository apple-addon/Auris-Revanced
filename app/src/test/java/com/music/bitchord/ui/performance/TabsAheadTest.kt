package com.music.bitchord.ui.performance

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TabsAheadTest {
    private val ahead = TabsAhead()

    @Test
    fun `every tab nobody opened is built, a little at a time, each step in a pause of its own`() = runBlocking {
        val kept = mutableListOf(0, 3)
        val told = ArrayList<String>()
        ahead.prepare(
            tabs = listOf(4, 3, 5),
            kept = kept,
            pause = { told += "pause" },
            loaded = { told += "loaded $it" },
            picture = { ahead.measuring?.let { step -> if (told.last() != "$step") told += "$step" } },
        )
        fun steps(tab: Int) = listOf("loaded $tab", "pause") + TabsAhead.SHARES.flatMap { listOf("pause", "${TabsAhead.Step(tab, it)}") }
        assertEquals(steps(4) + steps(5), told)
        assertEquals(listOf(0, 3, 4, 5), kept)
        assertEquals(2, ahead.added)
        assertNull(ahead.measuring)
        assertEquals(1f, TabsAhead.SHARES.last())
    }

    @Test
    fun `one opened by a finger meanwhile is left to it`() = runBlocking {
        val kept = mutableListOf(0)
        ahead.prepare(tabs = listOf(4), kept = kept, pause = { if (4 !in kept) kept += 4 }, picture = {})
        assertEquals(listOf(0, 4), kept)
        assertEquals(0, ahead.added)
    }

    @Test
    fun `quiet is only what has lasted`() {
        Quiet.finger(true)
        assertEquals(700L, Quiet.leftMs(700L))
        Quiet.finger(false)
        val now = android.os.SystemClock.uptimeMillis()
        assertEquals(0L, Quiet.leftMs(700L, now + 701L))
    }
}
