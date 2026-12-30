package com.music.bitchord.ui

import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element

/** The texts behind [uiText]: the same in the code and the English file, and in every language. */
class UiTextsTest {
    private val main = listOf(File("src/main"), File("app/src/main")).first { it.isDirectory }

    private fun plain(text: String) =
        text.replace("\\\"", "\"").replace("\\'", "'").replace("\\$", "$").replace("\\n", "\n")

    private val listed: Map<String, String> =
        Regex("(?m)^ {4}\"((?:[^\"\\\\]|\\\\.)*)\" to R\\.string\\.(\\w+),")
            .findAll(File(main, "java/com/music/bitchord/ui/UiTexts.kt").readText())
            .associate { plain(it.groupValues[1]) to it.groupValues[2] }

    private fun strings(file: String): Map<String, String> {
        val nodes = DocumentBuilderFactory.newInstance().newDocumentBuilder()
            .parse(File(main, file)).getElementsByTagName("string")
        return (0 until nodes.length).map { nodes.item(it) as Element }
            .associate { it.getAttribute("name") to plain(it.textContent) }
    }

    @Test
    fun everyTextIsTheSameInTheCodeAndTheEnglishFile() {
        assertEquals(UI_TEXTS.keys, listed.keys)
        val english = strings("res/values/strings.xml")
        listed.forEach { (text, name) -> assertEquals(name, text, english[name]) }
    }

    @Test
    fun translationsKeepTheirValues() {
        val value = Regex("%\\d\\\$[sd]")
        File(main, "words").list().orEmpty().filter { it.endsWith(".xml") }.forEach { file ->
            val shown = strings("words/$file")
            // The languages with Apple's own words only have no more than those.
            val whole = com.music.bitchord.words.LANGUAGES.first { "${it.tag}.xml" == file }.whole
            listed.forEach { (text, name) ->
                val there = if (whole) shown.getValue(name) else shown[name] ?: return@forEach
                assertEquals(name, value.findAll(text).map { it.value }.toSet(), value.findAll(there).map { it.value }.toSet())
            }
        }
    }

    /** A changed word in a call would quietly turn that text back into English for everybody else. */
    @Test
    fun everyTextAskedForIsListed() {
        val call = Regex("uiText\\((?:\\w+(?:\\(\\))?, )?\"((?:[^\"\\\\]|\\\\.)*)\"")
        val missing = File(main, "java").walkTopDown().filter { it.extension == "kt" }.flatMap { file ->
            call.findAll(file.readText()).map { plain(it.groupValues[1]) }.filter { it !in listed }.map { "${file.name}: $it" }
        }.toList()
        assertTrue("Add to UiTexts.kt values/strings.xml and every file of src/main/words: $missing", missing.isEmpty())
    }
}
