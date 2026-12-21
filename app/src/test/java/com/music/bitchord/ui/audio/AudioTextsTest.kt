package com.music.bitchord.ui.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.w3c.dom.Element

/**
 * The sound settings look their texts up by the English ones in the code, so a
 * changed word would quietly turn one row back into English for everybody else.
 */
class AudioTextsTest {
    private val main = listOf(File("src/main"), File("app/src/main")).first { it.isDirectory }
    private val ui = File(main, "java/com/music/bitchord/ui")
    private val quoted = Regex("\"((?:[^\"\\\\]|\\\\.)*)\"")

    private fun plain(text: String) =
        text.replace("\\\"", "\"").replace("\\'", "'").replace("\\$", "$").replace("\\n", "\n")

    private val listed: Map<String, String> =
        Regex("(?m)^ {4}\"((?:[^\"\\\\]|\\\\.)*)\" to R\\.string\\.(\\w+),")
            .findAll(File(ui, "audio/AudioTexts.kt").readText())
            .associate { plain(it.groupValues[1]) to it.groupValues[2] }

    private fun strings(folder: String): Map<String, String> {
        val nodes = DocumentBuilderFactory.newInstance().newDocumentBuilder()
            .parse(File(main, "res/$folder/strings.xml")).getElementsByTagName("string")
        return (0 until nodes.length).map { nodes.item(it) as Element }
            .associate { it.getAttribute("name") to plain(it.textContent) }
    }

    @Test
    fun everyTextIsTheSameInTheCodeAndTheEnglishFile() {
        assertEquals(AUDIO_TEXTS.keys, listed.keys)
        val english = strings("values")
        listed.forEach { (text, name) -> assertEquals(name, text, english[name]) }
    }

    @Test
    fun translationsKeepTheirValues() {
        val value = Regex("%\\d\\\$s")
        listOf("values-hi", "values-ur").map(::strings).forEach { shown ->
            listed.forEach { (text, name) ->
                val there = shown.getValue(name)
                assertEquals(name, value.findAll(text).map { it.value }.toSet(), value.findAll(there).map { it.value }.toSet())
            }
        }
    }

    @Test
    fun everyTitleAndDescriptionOfThesePagesIsListed() {
        // Names that are the same in every language.
        val names = setOf(
            "Bit Perfect", "Perfect Bit Perfect", "Chromecast", "MusicFX", "USB DAC",
            "Direct Volume Control", "Direct Volume Control (DVC)",
        )
        val given = Regex("\\b(?:title|subtitle|label|header|text|description) = (\"(?:[^\"\\\\]|\\\\.)*\"(?:\\s*\\+\\s*\"(?:[^\"\\\\]|\\\\.)*\")*)\\s*[,)\\n]")
        val missing = File(ui, "audiophile").listFiles().orEmpty().filter { it.extension == "kt" }.flatMap { file ->
            given.findAll(file.readText()).map { match ->
                quoted.findAll(match.groupValues[1]).joinToString("") { plain(it.groupValues[1]) }
            // "audiophilePage" is an animation's own name, never shown.
            }.filter { '$' !in it && it.any(Char::isLetter) && !it.matches(Regex("[a-z]+[A-Za-z]*")) && it !in listed && it !in names }
                .map { "${file.name}: $it" }.toList()
        }
        assertTrue("Add to AudioTexts.kt and the three strings.xml files: $missing", missing.isEmpty())
    }

    @Test
    fun searchFindsTheShownWords() {
        val found = AudioSettingsSearchIndex.search("बफ़र") { if (it == "Buffer Size") "बफ़र का आकार" else it }
        assertEquals(listOf("Buffer Size"), found.map { it.title })
        assertTrue(AudioSettingsSearchIndex.search("buffer") { "x" }.any { it.title == "Buffer Size" })
    }
}
