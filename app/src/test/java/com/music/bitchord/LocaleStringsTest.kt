package com.music.bitchord

import com.music.bitchord.words.LANGUAGES
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.Parameterized
import org.w3c.dom.Element

/**
 * Every language the app offers has every text of values/strings.xml, with the same values in it. A missing one doesn't
 * crash, it silently shows English in the middle of a page, so this catches it at test time.
 */
@RunWith(Parameterized::class)
class LocaleStringsTest(private val tag: String) {

    companion object {
        @JvmStatic
        @Parameterized.Parameters(name = "{0}")
        fun locales(): List<String> = LANGUAGES.map { it.tag }.filter { it != "en" }

        private val main = listOf(File("src/main"), File("app/src/main")).first { it.isDirectory }

        /** The texts by name; a plural's forms as "name/one", "name/other". */
        private fun texts(path: String): Map<String, String> {
            val root = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(File(main, path)).documentElement
            return (0 until root.childNodes.length).map { root.childNodes.item(it) }.filterIsInstance<Element>()
                .filter { it.getAttribute("translatable") != "false" }
                .flatMap { element ->
                    val items = element.getElementsByTagName("item")
                    if (element.tagName != "plurals") listOf(element.getAttribute("name") to element.textContent)
                    else (0 until items.length).map { items.item(it) as Element }.map { "${element.getAttribute("name")}/${it.getAttribute("quantity")}" to it.textContent }
                }.toMap()
        }

        /** Written alike in some languages, and so left out of their files. */
        private val sameAsEnglish = setOf("home", "radio", "play")
        private val english by lazy { texts("res/values/strings.xml") }
        private val VALUE = Regex("""%(?:\d+\$)?[-0-9.,]*[a-zA-Z%]|\{\w+\}""")
        private fun values(text: String) = VALUE.findAll(text).map { it.value }.toSet()
    }

    @Test
    fun everyTextIsThere() {
        fun names(texts: Map<String, String>) = texts.keys.filter { '/' !in it || it.endsWith("/other") }.toSet()
        val own = names(texts("words/$tag.xml"))
        if (LANGUAGES.first { it.tag == tag }.whole) return assertEquals(tag, names(english), own)
        assertEquals(tag, emptySet<String>(), own - names(english))
        // The words of the tabs and of the commonest buttons are always Apple's.
        assertEquals(tag, emptySet<String>(), setOf("home", "apple_new_tab", "radio", "library", "search", "settings", "cancel", "play") - own - sameAsEnglish)
    }

    @Test
    fun everyTextKeepsItsValues() {
        texts("words/$tag.xml").forEach { (name, text) ->
            if (name.contains('/') && !name.endsWith("/other")) {
                // "One hour" needs no number.
                assertEquals("$tag $name", emptySet<String>(), values(text) - values(english.getValue(name.substringBefore('/') + "/other")))
            } else {
                assertEquals("$tag $name", values(english.getValue(name)), values(text))
            }
        }
    }
}
