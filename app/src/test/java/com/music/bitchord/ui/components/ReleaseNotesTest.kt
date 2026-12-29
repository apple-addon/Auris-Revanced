package com.music.bitchord.ui.components

import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import org.junit.Assert.assertEquals
import org.junit.Test

class ReleaseNotesTest {
    @Test
    fun headingsListsAndParagraphs() {
        val lines = noteLines("## What's new ##\r\nFaster start,\r\nsmoother pages.\r\n\r\n- One\r\n  goes on\r\n  - Inside\r\n* Two\r\n1. First\r\n2) Second\r\n\r\n---\r\nEnd")
        assertEquals(
            listOf(
                NoteLine("What's new", heading = 2),
                NoteLine("Faster start, smoother pages."),
                NoteLine("One goes on", mark = "•"),
                NoteLine("Inside", mark = "•", depth = 1),
                NoteLine("Two", mark = "•"),
                NoteLine("First", mark = "1."),
                NoteLine("Second", mark = "2."),
                NoteLine("End"),
            ),
            lines,
        )
        assertEquals(emptyList<NoteLine>(), noteLines("\n \n"))
        assertEquals(listOf(NoteLine("#1 fix"), NoteLine("-5 dB")), noteLines("#1 fix\n\n-5 dB"))
    }

    @Test
    fun marksInsideAParagraph() {
        val text = noteText("**Bold _and_ more**, *slanted*, `co_de`, [here](https://alac.in/a_b) and https://alac.in; snake_case_name, 2 * 3 * 4, \\*star\\*, ~~gone~~")
        assertEquals("Bold and more, slanted, co_de, here and https://alac.in; snake_case_name, 2 * 3 * 4, *star*, gone", text.text)
        val bold = text.spanStyles.first { it.item.fontWeight == FontWeight.W700 }
        assertEquals("Bold and more", text.text.substring(bold.start, bold.end))
        assertEquals(listOf("and", "slanted"), text.spanStyles.filter { it.item.fontStyle == FontStyle.Italic }.map { text.text.substring(it.start, it.end) }.sorted())
        val links = text.getLinkAnnotations(0, text.length)
        assertEquals(listOf("here", "https://alac.in"), links.map { text.text.substring(it.start, it.end) })
        assertEquals("https://alac.in/a_b", (links.first().item as LinkAnnotation.Url).url)
    }
}
