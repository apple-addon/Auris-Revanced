package com.music.bitchord

import com.music.bitchord.data.model.AppleEditorialDestination
import com.music.bitchord.data.model.AppleEditorialElement
import com.music.bitchord.data.model.BrowseType
import com.music.bitchord.data.model.DetailPage
import com.music.bitchord.data.model.UiState
import com.music.bitchord.ui.screens.isAppleEditorialRoom
import com.music.bitchord.ui.screens.isAppleRoomGrid
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppleRoomPageTest {
    private fun page(
        kind: String = "room",
        presentation: String = "new",
        hero: String? = null,
        description: String? = null,
        elements: List<AppleEditorialElement>? = null,
        songs: UiState<List<com.music.bitchord.data.model.Song>> = UiState.Loading,
    ) = DetailPage(
        browseId = "apple:multiroom:1671703549",
        title = "Shaadi Mubarak",
        subtitle = "",
        thumbnailUrl = null,
        songs = songs,
        type = BrowseType.OTHER,
        description = description,
        heroArtworkUrl = hero,
        editorialDestination = AppleEditorialDestination(kind = kind, id = "1671703549", presentation = presentation),
        editorialElements = elements,
    )

    @Test
    fun `room with a seeded hero opens its editorial layout before rows arrive`() {
        val room = page(hero = "https://img/hero.jpg")

        assertFalse(isAppleRoomGrid(room))
        assertTrue(isAppleEditorialRoom(room))
    }

    @Test
    fun `rows presentations and multi-row rooms keep the destination layout`() {
        val searchRoom = page(presentation = "rows")
        val loaded = page(
            songs = UiState.Success(emptyList()),
            elements = listOf(
                AppleEditorialElement(id = "1", kind = "345", displayStyle = "", title = "Wedding Party"),
                AppleEditorialElement(id = "2", kind = "345", displayStyle = "", title = "Shaadi Ceremonies"),
            ),
        )

        assertFalse(isAppleRoomGrid(searchRoom))
        assertFalse(isAppleRoomGrid(loaded))
        assertTrue(isAppleEditorialRoom(loaded))
    }

    @Test
    fun `unseeded single-list room still opens as the grid`() {
        val room = page()

        assertTrue(isAppleRoomGrid(room))
        assertTrue(isAppleEditorialRoom(room))
    }
}
