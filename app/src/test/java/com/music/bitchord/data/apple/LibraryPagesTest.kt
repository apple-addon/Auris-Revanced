package com.music.bitchord.data.apple

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LibraryPagesTest {
    private fun page(rows: Int, total: Int) =
        AppleLibraryPage(tracks = List(rows) { AppleItem(id = "i.$it") }, total = total, hasMore = rows < total)

    @Test
    fun `every page after the first is named once`() {
        val offsets = LibraryPages.offsets(page(100, 2722), 100)!!
        assertEquals(27, offsets.size)
        assertEquals(100, offsets.first())
        assertEquals(2700, offsets.last())
        assertEquals(listOf(100), LibraryPages.offsets(page(100, 200), 100))
    }

    @Test
    fun `a short page or an unknown total is walked instead`() {
        assertNull(LibraryPages.offsets(page(60, 300), 100))
        assertNull(LibraryPages.offsets(page(100, 0), 100))
    }

    @Test
    fun `pages are joined only when none is missing or short`() {
        val full = page(100, 400)
        val last = page(40, 40)
        assertTrue(LibraryPages.lineUp(listOf(full, full, last), 100))
        assertFalse(LibraryPages.lineUp(listOf(full, null, last), 100))
        assertFalse(LibraryPages.lineUp(listOf(page(99, 400), last), 100))
        assertFalse(LibraryPages.lineUp(listOf(full, full), 100))
    }
}
