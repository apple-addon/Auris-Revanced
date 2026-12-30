package com.music.bitchord.words

import android.app.Application
import android.content.Context
import android.content.res.Configuration
import android.os.LocaleList
import androidx.test.core.app.ApplicationProvider
import com.music.bitchord.R
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The packed texts, read as the app reads them. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class WordsTest {
    private val app = ApplicationProvider.getApplicationContext<Context>()

    private fun speaking(vararg tags: String): Context = app.createConfigurationContext(
        Configuration(app.resources.configuration).apply { setLocales(LocaleList.forLanguageTags(tags.joinToString(","))) },
    )

    @Test
    fun everyLanguageIsReadFromItsPack() {
        val shown = LANGUAGES.associate { it.tag to speaking(it.tag).word(R.string.cancel) }
        assertEquals("Cancel", shown["en"])
        assertEquals("Abbrechen", shown["de"])
        assertEquals("キャンセル", shown["ja"])
        assertEquals("ביטול", shown["he"])
        assertEquals("취소", shown["ko"])
        assertEquals("إلغاء", shown["ar"])
        assertEquals("取消", shown["zh-Hant"])
        assertEquals("nobody but English shows English", listOf("en"), shown.filterValues { it == "Cancel" }.keys.toList())
        LANGUAGES.forEach { assertEquals(it.tag, Words.tag(speaking(it.tag))) }
    }

    @Test
    fun aPhoneWithoutOneOfTheLanguagesGetsItsNextOne() {
        assertEquals("fr", Words.tag(speaking("sw-KE", "fr-CA", "de-DE")))
        assertEquals("en", Words.tag(speaking("sw-KE")))
        assertEquals("Cancel", speaking("sw-KE").word(R.string.cancel))
        assertEquals("en", Words.tag(speaking("en-IN", "hi-IN")))
    }

    /** Of the languages that only have Apple's own words. */
    @Test
    fun whatAppleDoesNotSayIsInEnglish() {
        val korean = speaking("ko")
        assertEquals("보관함", korean.word(R.string.library))
        assertEquals(speaking("en").word(R.string.app_language_description), korean.word(R.string.app_language_description))
        assertEquals("Drag to reorder", Words.shared(korean, "drag_to_reorder") ?: "Drag to reorder")
        assertEquals("3곡", korean.words(R.plurals.song_count_plural, 3, 3))
    }

    @Test
    fun oldCodesAndTheTwoChineseScripts() {
        assertEquals("he", tagOf(Locale("iw")))
        assertEquals("id", tagOf(Locale("in", "ID")))
        assertEquals("zh", tagOf(Locale.forLanguageTag("zh-CN")))
        assertEquals("zh", tagOf(Locale.forLanguageTag("zh")))
        assertEquals("zh-Hant", tagOf(Locale.forLanguageTag("zh-TW")))
        assertEquals("zh-Hant", tagOf(Locale.forLanguageTag("zh-Hant-HK")))
        assertEquals("nb", tagOf(Locale.forLanguageTag("no-NO")))
        assertNull(tagOf(Locale.forLanguageTag("sw")))
    }

    @Test
    fun numbersTakeTheirForm() {
        fun songs(tag: String, count: Int) = speaking(tag).words(R.plurals.song_count_plural, count, count)
        assertEquals(listOf("1 song", "2 songs"), listOf(1, 2).map { songs("en", it) })
        assertEquals(listOf("1 песня", "2 песни", "5 песен", "21 песня"), listOf(1, 2, 5, 21).map { songs("ru", it) })
        assertEquals(listOf("1 utwór", "3 utwory", "12 utworów"), listOf(1, 3, 12).map { songs("pl", it) })
        assertEquals(listOf("שיר אחד", "2 שירים"), listOf(1, 2).map { songs("he", it) })
        assertEquals("שעתיים", speaking("he").words(R.plurals.hour_count, 2, 2))
        assertEquals("7曲", songs("ja", 7))
    }

    @Test
    fun theSharedScreensAreInTheSamePack() {
        LANGUAGES.forEach { language ->
            val context = speaking(language.tag)
            WordIds.SHARED.forEach { name -> assertEquals("${language.tag} $name", false, Words.shared(context, name).isNullOrBlank()) }
            assertEquals("${language.tag}: lines", 12, Words.shared(context, "lyrics_intro_lines")!!.split('\u0001').size)
        }
        assertEquals("Lyrics", Words.shared(speaking("en"), "open_lyrics"))
        assertEquals("歌詞", Words.shared(speaking("ja"), "open_lyrics"))
    }

    @Test
    fun marksAndValuesComeOutAsWritten() {
        assertEquals("In Radio suchen", speaking("de").word(R.string.apple_library_search_in, "Radio"))
        LANGUAGES.forEach { language ->
            val context = speaking(language.tag)
            listOf(R.string.app_language_description, R.string.plans_move_free).forEach { id ->
                val text = context.word(id)
                assertEquals("${language.tag}: $text", -1, text.indexOfFirst { it == '\\' || it == '\u0000' || it == '\u0001' })
            }
        }
    }
}
