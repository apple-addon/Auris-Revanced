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

    private fun strings(file: String): Map<String, String> {
        val nodes = DocumentBuilderFactory.newInstance().newDocumentBuilder()
            .parse(File(main, file)).getElementsByTagName("string")
        return (0 until nodes.length).map { nodes.item(it) as Element }
            .associate { it.getAttribute("name") to plain(it.textContent) }
    }

    @Test
    fun everyTextIsTheSameInTheCodeAndTheEnglishFile() {
        assertEquals(AUDIO_TEXTS.keys, listed.keys)
        val english = strings("res/values/strings.xml")
        listed.forEach { (text, name) -> assertEquals(name, text, english[name]) }
    }

    @Test
    fun translationsKeepTheirValues() {
        val value = Regex("%\\d\\\$s")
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
        assertTrue("Add to AudioTexts.kt values/strings.xml and every file of src/main/words: $missing", missing.isEmpty())
    }

    @Test
    fun searchFindsTheShownWords() {
        val found = AudioSettingsSearchIndex.search("बफ़र") { if (it == "Buffer Size") "बफ़र का आकार" else it }
        assertEquals(listOf("Buffer Size"), found.map { it.title })
        assertTrue(AudioSettingsSearchIndex.search("buffer") { "x" }.any { it.title == "Buffer Size" })
    }

    /** A text put into Urdu letters but left in English in the Hindi file, or the reverse, was forgotten. */
    @Test
    fun noTextIsTranslatedInOneLanguageOnly() {
        fun texts(file: File): Map<String, String> {
            val nodes = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file).getElementsByTagName("string")
            return (0 until nodes.length).map { nodes.item(it) as Element }.associate { it.getAttribute("name") to it.textContent }
        }
        // The languages with letters of their own: a text without any of them, where the others have theirs, was left in English.
        val letters = mapOf(
            "hi" to "\u0900-\u097f", "ur" to "\u0600-\u06ff", "ru" to "\u0400-\u04ff", "he" to "\u0590-\u05ff",
            "th" to "\u0e00-\u0e7f", "ja" to "\u3040-\u30ff\u4e00-\u9fff", "zh" to "\u4e00-\u9fff",
        ).mapValues { Regex("[${it.value}]") }
        // Names and marks left as they are.
        val names = setOf("liquid_glass", "pipeline_bit_exact", "bit_depth", "hi_res_lossless", "lossless", "cast", "cast_dialog_title", "sound_bluetooth")
        listOf<(String) -> File>({ File(main, "words/$it.xml") }, { File(main, "words/shared/$it.xml") }).forEach { file ->
            val all = letters.keys.associateWith { texts(file(it)) }
            val english = all.getValue("hi").keys.filter { name ->
                val without = letters.filter { (tag, own) -> !own.containsMatchIn(all.getValue(tag)[name].orEmpty()) }.keys
                without.size in 1..3 && without.any { Regex("[a-z]{3}").containsMatchIn(all.getValue(it)[name].orEmpty()) }
            }.toSet() - names
            assertEquals(file("hi").parent, emptySet<String>(), english)
        }
    }
}
