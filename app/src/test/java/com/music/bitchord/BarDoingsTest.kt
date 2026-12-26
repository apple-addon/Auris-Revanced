package com.music.bitchord

import androidx.compose.ui.focus.FocusRequester
import com.music.bitchord.ui.components.NavSearchState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertSame
import org.junit.Test

class BarDoingsTest {
    private val focus = FocusRequester()
    private fun state(query: String, said: MutableList<String>) =
        NavSearchState(query = query, onSubmit = { said += "submit $query" }, focusRequester = focus)

    @Test
    fun `new doings leave the bar as it is, and are the ones that happen`() {
        val said = mutableListOf<String>()
        val bar = BarDoings()
        val before = bar.steady(state("", said))
        val tab = bar.onTab
        bar.tab = { said += "tab $it" }
        bar.search = state("", said)
        assertEquals(before, bar.steady(state("", said)))
        assertSame(tab, bar.onTab)
        tab(3)
        before.onSubmit()
        assertEquals(listOf("tab 3", "submit "), said)
    }

    @Test
    fun `another text is something to be seen`() {
        val bar = BarDoings()
        assertNotEquals(bar.steady(state("a", mutableListOf())), bar.steady(state("ab", mutableListOf())))
    }
}
