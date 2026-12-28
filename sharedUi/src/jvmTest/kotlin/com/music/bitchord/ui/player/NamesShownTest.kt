package com.music.bitchord.ui.player

import com.music.bitchord.data.settings.LastPlayerScreen
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Title and artist between the head and the card: never drawn over the cover, always there at both ends. */
class NamesShownTest {
    private fun mix(a: Float, b: Float, t: Float) = a + (b - a) * t

    @Test
    fun `they are never on the cover`() {
        for (side in listOf(230f, 300f, 412f)) {
            var step = 0f
            while (step <= 1f) {
                val right = mix(side, 66f, step)
                val bottom = mix(80f + side, 66f, step)
                val start = mix(0f, 78f, step)
                val top = mix(80f + side + 20f, 0f, step) + 14f
                val shown = namesShown(right, bottom, start, top, 20f)
                if (right - start > 20f && bottom - top > 20f) assertEquals(0f, shown, "side $side at $step")
                if (right <= start || bottom <= top) assertEquals(1f, shown, "side $side at $step")
                step += 0.02f
            }
            assertTrue(namesShown(side, 80f + side, 0f, 80f + side + 34f, 20f) == 1f)
            assertTrue(namesShown(66f, 66f, 78f, 14f, 20f) == 1f)
        }
    }

    @Test
    fun `a player left on the queue comes back on it at once`() {
        assertEquals(1f, PlayerPanelState(LastPlayerScreen.QUEUE).queueSlide.floatValue)
        assertEquals(0f, PlayerPanelState(LastPlayerScreen.LYRICS).queueSlide.floatValue)
        assertEquals(0f, PlayerPanelState(LastPlayerScreen.MAIN).queueSlide.floatValue)
    }
}
