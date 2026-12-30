package com.music.bitchord

import com.music.bitchord.ui.components.foldingtabbar.navBarFolded
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.music.bitchord.ui.components.ends
import com.music.bitchord.ui.components.floatingtabbar.FloatingTabBarScrollConnection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The one rule the folding navbar must not get wrong: search is never folded.
 *
 * Reported as "tapping search on the folded bar does nothing". The scroll state
 * still said folded, the fold followed it, and the search field — drawn only at
 * fold 0 — never appeared. The rule is pure so it can be checked without a
 * device: a fold is allowed only when the page underneath is not search.
 */
class NavBarFoldTest {

    @Test
    fun `a scrolled page folds the bar`() {
        assertTrue(navBarFolded(isInline = true, inSearch = false, onSearchTab = false))
    }

    @Test
    fun `an unscrolled page keeps it open`() {
        assertFalse(navBarFolded(isInline = false, inSearch = false, onSearchTab = false))
    }

    @Test
    fun `tapping search on the folded bar unfolds it`() {
        assertFalse(navBarFolded(isInline = true, inSearch = true, onSearchTab = true))
        // The field alone is enough; the tab selection lands in the same frame
        // but the fold must not depend on which of the two is seen first.
        assertFalse(navBarFolded(isInline = true, inSearch = true, onSearchTab = false))
    }

    @Test
    fun `the search page stays open even with results under it`() {
        assertFalse(navBarFolded(isInline = true, inSearch = false, onSearchTab = true))
    }

    private val finger = NestedScrollSource.UserInput
    private fun bar() = FloatingTabBarScrollConnection(scrollThresholdPx = 50f)

    @Test
    fun `a pull at an end of the page leaves the open bar alone`() {
        val bar = bar()
        repeat(9) { bar.onPostScroll(Offset.Zero, Offset(0f, -40f), finger) }
        repeat(9) { bar.onPostScroll(Offset.Zero, Offset(0f, 40f), finger) }
        assertFalse(bar.isInline)
    }

    @Test
    fun `a folded bar opens when the page is pulled down at its top`() {
        val bar = bar()
        bar.onPostScroll(Offset(0f, -60f), Offset.Zero, finger)
        assertTrue(bar.isInline)
        // Pushed further at the end it stays; a fling that ran into the top is not a finger.
        bar.onPostScroll(Offset.Zero, Offset(0f, -40f), finger)
        bar.onPostScroll(Offset.Zero, Offset(0f, 40f), NestedScrollSource.SideEffect)
        assertTrue(bar.isInline)
        bar.onPostScroll(Offset.Zero, Offset(0f, 4f), finger)
        assertFalse(bar.isInline)
    }

    @Test
    fun `a page's end asks the bars each time and keeps its sides`() {
        var bars = 170.dp
        val page = object : PaddingValues {
            override fun calculateLeftPadding(layoutDirection: LayoutDirection) = 0.dp
            override fun calculateRightPadding(layoutDirection: LayoutDirection) = 0.dp
            override fun calculateTopPadding() = 90.dp
            override fun calculateBottomPadding() = bars
        }
        val ends = page.ends(start = 20.dp, end = 8.dp, top = 6.dp)
        assertEquals(170.dp, ends.calculateBottomPadding())
        bars = 78.dp
        assertEquals(78.dp, ends.calculateBottomPadding())
        assertEquals(20.dp, ends.calculateLeftPadding(LayoutDirection.Ltr))
        assertEquals(20.dp, ends.calculateRightPadding(LayoutDirection.Rtl))
        assertEquals(6.dp, ends.calculateTopPadding())
        assertEquals(page.ends(top = 6.dp), page.ends(top = 6.dp))
    }
}
