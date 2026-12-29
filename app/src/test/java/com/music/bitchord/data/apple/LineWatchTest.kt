package com.music.bitchord.data.apple

import org.junit.Assert.assertEquals
import org.junit.Test

class LineWatchTest {
    private val needs = LineWatch.needs(average = 8_357_000, peak = 14_017_000)

    /** Looks every half second while [kbits] a second come, from [from] ms on; what was said, and when. */
    private fun LineWatch.stand(kbits: Long, needs: Long?, from: Long = 0, until: Long = 30_000): Pair<Long, Long>? {
        for (now in from..until step 500) {
            look(waits = true, now = now, bytes = kbits * (now - from) / 8, asked = 2, needs = needs)?.let { return now - from to it }
        }
        return null
    }

    private fun begun() = LineWatch().apply { look(waits = true, now = 0, bytes = 0, asked = 0, needs = null) }

    @Test
    fun `what a picture needs`() {
        assertEquals(10_028_400L, needs)
        assertEquals(9_811_900L, LineWatch.needs(average = -1, peak = 14_017_000))
        assertEquals(null, LineWatch.needs(-1, -1))
    }

    @Test
    fun `a line that carries the picture is waited for`() = assertEquals(null, begun().stand(12_000, needs))

    @Test
    fun `one that does not is told apart after three seconds, a very slow one after five, silence after eight`() {
        assertEquals(3_000L to 5_000_000L, begun().stand(5_000, needs))
        assertEquals(5_000L to 700_000L, begun().stand(700, needs))
        assertEquals(8_000L to 0L, begun().stand(0, needs))
    }

    @Test
    fun `the lists before the first piece do not count`() {
        val watch = LineWatch()
        for (now in 0L..20_000L step 500) assertEquals(null, watch.look(true, now, bytes = 0, asked = 0, needs = needs))
        assertEquals(null, watch.look(true, 20_500, bytes = 0, asked = 1, needs = needs))
        assertEquals(null, watch.look(true, 22_500, bytes = 1_000_000, asked = 1, needs = needs))
        assertEquals(3_200_000L, watch.look(true, 23_500, bytes = 1_200_000, asked = 1, needs = needs))
    }

    @Test
    fun `playing in between begins the count anew`() {
        val watch = begun()
        watch.look(true, 500, bytes = 100_000, asked = 1, needs = needs)
        watch.look(false, 2_500, bytes = 900_000, asked = 2, needs = needs)
        assertEquals(null, watch.look(true, 9_000, bytes = 900_000, asked = 2, needs = needs))
        assertEquals(null, watch.look(true, 9_500, bytes = 1_000_000, asked = 2, needs = needs))
        assertEquals(null, watch.look(true, 12_000, bytes = 1_700_000, asked = 2, needs = needs))
        assertEquals(true, watch.look(true, 12_500, bytes = 2_000_000, asked = 2, needs = needs) == 2_933_333L)
    }
}
