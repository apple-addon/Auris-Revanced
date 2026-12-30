package com.music.bitchord.ui.components

import androidx.compose.ui.geometry.Rect
import org.junit.Assert.assertEquals
import org.junit.Test

class FaceFlightTest {
    private val button = Rect(900f, 60f, 960f, 120f)
    private val head = Rect(400f, 200f, 520f, 320f)

    @Test
    fun `the picture begins on the button and ends at the head of the page`() {
        assertEquals(button, faceAt(button, head, 1f))
        assertEquals(head, faceAt(button, head, 0f))
    }

    @Test
    fun `it is ahead of the page both ways`() {
        val middle = (button.center.y + head.center.y) / 2f
        assert(faceAt(button, head, 0.5f).center.y > middle)
        assert(faceAt(button, head, 0.5f, returning = true).center.y < middle)
        assertEquals(head, faceAt(button, head, 0f, returning = true))
        assertEquals(button, faceAt(button, head, 1f, returning = true))
    }

    @Test
    fun `it stays round and moves straight on`() {
        var last = faceAt(button, head, 1f)
        for (step in 1..20) {
            val now = faceAt(button, head, 1f - step / 20f)
            assertEquals(now.width, now.height, 0.001f)
            assert(now.center.x < last.center.x && now.center.y > last.center.y && now.width > last.width)
            last = now
        }
    }
}
