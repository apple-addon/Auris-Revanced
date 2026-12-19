package com.music.bitchord.ui.components

import kotlin.test.Test
import kotlin.test.assertEquals

class KindLineTest {
    @Test
    fun namesTheKindOnceBeforeTheArtist() {
        assertEquals("Song • The Weeknd", kindLine("Song", "The Weeknd"))
        assertEquals("Album • The Weeknd", kindLine("Album", "Album • The Weeknd"))
        assertEquals("Single · 2020", kindLine("Single", "Single · 2020"))
        assertEquals("Artist", kindLine("Artist", ""))
        assertEquals("Artist", kindLine("Artist", "artist"))
        assertEquals("The Weeknd", kindLine(null, "The Weeknd"))
        assertEquals("Album • Album Leaf", kindLine("Album", "Album Leaf"))
    }
}
