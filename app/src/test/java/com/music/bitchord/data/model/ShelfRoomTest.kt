package com.music.bitchord.data.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Where a shelf's heading opens the whole list from. */
class ShelfRoomTest {
    private fun element(id: String, kind: String, destination: AppleEditorialDestination? = null) =
        AppleEditorialElement(
            id = id, kind = kind, displayStyle = "", title = "", items = emptyList(), destination = destination,
        )

    @Test
    fun `a shelf of New or Radio is the start of the room with its id`() {
        val shelf = element("6845706430", "326")
        assertEquals(AppleEditorialDestination(kind = "room", id = "6845706430"), roomOf(shelf.roomId))
    }

    @Test
    fun `a chart is opened from its chart page, never as a room`() {
        val chart = element("1", "327", AppleEditorialDestination(kind = "charts", id = "34", popId = "1"))
        assertEquals(AppleEditorialDestination(kind = "chart", id = "34:1"), roomOf(chart.roomId))
    }

    @Test
    fun `an artist's row and recently played name their own lists`() {
        assertEquals(AppleEditorialDestination(kind = "artist", id = "159260351:singles"), roomOf("artist:159260351:singles"))
        assertEquals(AppleEditorialDestination(kind = "recent", id = ""), roomOf("recent:"))
    }

    @Test
    fun `heroes, links and older shelves have nothing more to open`() {
        assertEquals("", element("6845706430", "316").roomId)
        assertEquals("", element("legacy-0-Albums", "326").roomId)
        assertNull(roomOf(""))
    }
}
