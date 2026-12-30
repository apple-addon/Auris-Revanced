package com.music.bitchord

import com.music.bitchord.words.LANGUAGES
import com.music.bitchord.words.tagOf
import java.io.File
import java.util.Locale
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The languages the app offers, its texts and Android's own list are one and the same. */
class LocalizationTest {
    private val root = File(".").canonicalFile.let { if (File(it, "sharedUi").exists()) it else it.parentFile }
    private val tags = LANGUAGES.map { it.tag }

    @Test
    fun everyLanguageOfferedHasItsTexts() {
        assertEquals(tags.toSet() - "en", File(root, "app/src/main/words").list().orEmpty().filter { it.endsWith(".xml") }.map { it.removeSuffix(".xml") }.toSet())
        assertEquals("a language twice", tags.size, tags.toSet().size)
    }

    /** The shared screens have their own texts, with the same languages. */
    @Test
    fun sharedTexts_areWholeInEveryLanguage() {
        fun texts(file: File) = Regex("""<(string|string-array) name="([^"]+)"[^>]*>(.*?)</\1>""", RegexOption.DOT_MATCHES_ALL).findAll(file.readText())
            .associate { it.groupValues[2] to it.groupValues[3] }
        fun values(text: String) = Regex("""%\d\$[sd]""").findAll(text).map { it.value }.toSet()
        val english = texts(File(root, "sharedUi/src/commonMain/composeResources/values/strings.xml"))
        assertEquals(listOf("values"), File(root, "sharedUi/src/commonMain/composeResources").list().orEmpty().filter { it.startsWith("values") })
        for (tag in tags - "en") {
            val own = texts(File(root, "app/src/main/words/shared/$tag.xml"))
            if (LANGUAGES.first { it.tag == tag }.whole) assertEquals(tag, english.keys, own.keys)
            else assertEquals(tag, emptySet<String>(), own.keys - english.keys)
            own.forEach { (name, text) ->
                assertEquals("$tag $name", values(english.getValue(name)), values(text))
                assertEquals("$tag $name", english.getValue(name).split("<item>").size, text.split("<item>").size)
            }
        }
    }

    @Test
    fun localesConfig_matchesTheLanguages() {
        val nodes = DocumentBuilderFactory.newInstance().newDocumentBuilder()
            .parse(File(root, "app/src/main/res/xml/locales_config.xml")).getElementsByTagName("locale")
        assertEquals(tags, (0 until nodes.length).map { nodes.item(it).attributes.getNamedItem("android:name").nodeValue })
    }

    /**
     * Android's own function would show the English text to everybody: every text of the app is read through `words/Words.kt`.
     */
    @Test
    fun noTextIsAskedOfAndroid() {
        val android = Regex(
            """androidx\.compose\.ui\.res\.(?:string|pluralString)Resource|getQuantityString\(|\bget(?:String|Text)\(\s*(?:com\.music\.bitchord\.)?R\.string|""" +
                """makeText\([^,()]*,\s*(?:com\.music\.bitchord\.)?R\.string""",
        )
        val found = File(root, "app/src/main/java").walkTopDown().filter { it.extension == "kt" && it.name != "Words.kt" }
            .filter { android.containsMatchIn(it.readText()) }.map { it.name }.toList()
        assertTrue("Use stringResource, word or words of com.music.bitchord.words: $found", found.isEmpty())
    }
}
