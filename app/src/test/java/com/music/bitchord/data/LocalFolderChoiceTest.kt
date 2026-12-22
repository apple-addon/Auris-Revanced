package com.music.bitchord.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LocalFolderChoiceTest {
    private val music = "/storage/emulated/0/Music"
    private val chat = "/storage/emulated/0/Android/media/chat"
    private val known = setOf(music, "$music/Old", chat)

    @Test
    fun aChosenFolderOwnsItsSongsAndALeftOutOneDoesNot() {
        assertEquals(music, folderOwning(music, setOf(music), known))
        assertNull(folderOwning(chat, setOf(music), known))
    }

    @Test
    fun aLeftOutFolderInsideAChosenOneStaysOut() {
        assertNull(folderOwning("$music/Old", setOf(music), known))
        assertNull(folderOwning("$music/Old/New album", setOf(music), known))
    }

    @Test
    fun aFolderAddedLaterBelongsToTheNearestChosenOne() {
        assertEquals(music, folderOwning("$music/New album/Disc 1", setOf(music), known))
        assertEquals("$music/Old", folderOwning("$music/Old/New album", setOf(music, "$music/Old"), known))
        assertNull(folderOwning("/storage/emulated/0/Download", setOf(music), known))
    }

    @Test
    fun beforeAChoiceEverythingIsShown() {
        val songs = emptyList<com.music.bitchord.data.model.Song>()
        assertEquals(songs, kotlinx.coroutines.runBlocking { LocalFolderPlaylists.shown(songs) { false } })
    }
}
