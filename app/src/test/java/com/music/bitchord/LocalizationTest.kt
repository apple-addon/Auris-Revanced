package com.music.bitchord

import com.music.bitchord.ui.components.SUPPORTED_LANGUAGES
import com.music.bitchord.ui.components.languageDisplayNameRes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

class LocalizationTest {

    @Test
    fun supportedLanguages_areEnglishHindiAndUrdu() {
        assertEquals(listOf("en", "hi", "ur"), SUPPORTED_LANGUAGES.map { it.tag })
        assertEquals(R.string.urdu, languageDisplayNameRes("ur"))
        assertEquals("a language the app dropped", R.string.english, languageDisplayNameRes("vi"))
    }

    /** The shared screens have their own texts, with the same languages. */
    @Test
    fun sharedTexts_areWholeInEveryLanguage() {
        val root = File(".").canonicalFile.let { if (File(it, "sharedUi").exists()) it else it.parentFile }
        val dir = File(root, "sharedUi/src/commonMain/composeResources")
        fun keys(folder: String) = Regex("""<(?:string|plurals|string-array) name="([^"]+)"""")
            .findAll(File(dir, "$folder/strings.xml").readText()).map { it.groupValues[1] }.toSet()
        for (tag in listOf("hi", "ur")) assertEquals(tag, emptySet<String>(), keys("values") - keys("values-$tag"))
    }

    @Test
    fun localesConfig_matchesSupportedLanguages() {
        val projectRoot = File(".").canonicalFile
        val resDir = if (File(projectRoot, "app/src/main/res").exists()) {
            File(projectRoot, "app/src/main/res")
        } else {
            File(projectRoot, "src/main/res")
        }
        val localesConfigFile = File(resDir, "xml/locales_config.xml")
        assertTrue("locales_config.xml must exist", localesConfigFile.exists())

        val factory = DocumentBuilderFactory.newInstance()
        val builder = factory.newDocumentBuilder()
        val doc = builder.parse(localesConfigFile)
        val localeNodes = doc.getElementsByTagName("locale")

        val configuredLocales = mutableListOf<String>()
        for (i in 0 until localeNodes.length) {
            val node = localeNodes.item(i)
            val name = node.attributes.getNamedItem("android:name")?.nodeValue
            if (name != null) configuredLocales.add(name)
        }

        assertEquals(SUPPORTED_LANGUAGES.size, configuredLocales.size)

        for (lang in SUPPORTED_LANGUAGES) {
            assertTrue(
                "locales_config.xml must include '${lang.tag}'",
                configuredLocales.contains(lang.tag),
            )
        }
    }
}
