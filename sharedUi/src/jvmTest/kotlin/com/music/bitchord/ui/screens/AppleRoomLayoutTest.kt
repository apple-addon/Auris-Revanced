package com.music.bitchord.ui.screens

import com.music.bitchord.data.model.AppleEditorialElement
import com.music.bitchord.data.model.ShelfItem
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class AppleRoomLayoutTest {
    private fun item(id: String, type: String = "playlists") = ShelfItem(
        title = "Title $id",
        subtitle = "Apple Music",
        thumbnailUrl = null,
        videoId = null,
        browseId = "apple:cpage:$id",
        editorialType = type,
    )

    private fun element(
        kind: String = "345",
        displayStyle: String = "",
        items: List<ShelfItem>,
        links: Int = 0,
    ) = AppleEditorialElement(
        id = "e",
        kind = kind,
        displayStyle = displayStyle,
        title = "Shelf",
        items = items,
        links = List(links) {
            com.music.bitchord.data.model.AppleEditorialLink(label = "Link $it", url = "https://example.com")
        },
    )

    @Test
    fun `one-lockup room shelf uses the full-width feature card`() {
        assertTrue(element(items = listOf(item("one"))).usesRoomFeatureCard())
        assertTrue(element(kind = "326", items = listOf(item("one"))).usesRoomFeatureCard())
    }

    @Test
    fun `multi-card room shelf keeps the card carousel`() {
        assertFalse(element(items = listOf(item("one"), item("two"))).usesRoomFeatureCard())
    }

    @Test
    fun `special room elements keep their own layouts`() {
        assertFalse(element(kind = "327", items = listOf(item("one"))).usesRoomFeatureCard())
        assertFalse(element(kind = "391", items = listOf(item("one"))).usesRoomFeatureCard())
        assertFalse(element(displayStyle = "expanded", items = listOf(item("one"))).usesRoomFeatureCard())
        assertFalse(element(items = listOf(item("one")), links = 1).usesRoomFeatureCard())
    }

    @Test
    fun `song and episode lockups never become a feature card`() {
        val song = item("song").copy(browseId = null, videoId = "yt:1", editorialType = "song")
        val episode = item("episode").copy(isEpisode = true, editorialType = "radio-event")
        assertFalse(element(items = listOf(song)).usesRoomFeatureCard())
        assertFalse(element(items = listOf(episode)).usesRoomFeatureCard())
    }
}
