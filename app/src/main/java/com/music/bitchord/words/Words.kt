package com.music.bitchord.words

import android.content.Context
import android.icu.text.PluralRules
import android.icu.util.ULocale
import android.os.Build
import android.os.LocaleList
import androidx.annotation.PluralsRes
import androidx.annotation.StringRes
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.core.app.LocaleManagerCompat
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/**
 * The app's texts in the language chosen for it.
 *
 * English lives in `res/values/strings.xml`, every other language in `src/main/words/<tag>.xml` with the same names. Android's
 * own table of texts lies unpacked in the APK: sixteen languages there would add more than two megabytes. The build
 * (`PackWords` in `app/build.gradle.kts`) writes one packed file per language instead, about 25 KB each, and only the one in
 * use is ever read. A text a language lacks is shown in English.
 *
 * So nothing here asks Android for a text of the app: pages use this package's [stringResource] and [pluralStringResource],
 * everything else [word] and [words]. `WordsTest` fails on the others, which would only know English. The few texts that XML
 * itself needs (the widgets' names) are also put into Android's table by the build.
 */
object Words {
    /** One language, read once and kept as bytes; a text is made when it is first asked for. */
    private class Pack(val bytes: ByteArray) {
        private val count = WordIds.STRINGS.size + WordIds.PLURALS.size + WordIds.SHARED.size
        private val starts = IntArray(count + 1)
        private val made = arrayOfNulls<String>(count)

        /** False when the file does not belong to this build: English then, never another text's words. */
        val fits: Boolean

        init {
            var at = 1
            for (i in bytes.indices) if (bytes[i] == END) {
                if (at <= count) starts[at] = i + 1
                at++
            }
            fits = at == count + 1
        }

        operator fun get(index: Int): String? {
            if (index < 0) return null
            val start = starts[index]
            val length = starts[index + 1] - 1 - start
            if (length <= 0) return null
            return made[index] ?: String(bytes, start, length, Charsets.UTF_8).also { made[index] = it }
        }
    }

    /** What a list of languages comes to: the app's tag for it, the locale numbers are written in, its texts (for English only those of the shared screens). */
    private class Choice(val asked: LocaleList, val tag: String, val locale: Locale, val pack: Pack?) {
        val rules: PluralRules by lazy { PluralRules.forLocale(locale) }
    }

    private const val END: Byte = 0
    private const val ENGLISH = "en"

    @Volatile private var last: Choice? = null
    private val packs = ConcurrentHashMap<String, Pack>()
    private val strings by lazy { Places(WordIds.STRINGS, 0) }
    private val shared by lazy { WordIds.SHARED.withIndex().associate { (i, name) -> name to WordIds.STRINGS.size + WordIds.PLURALS.size + i } }
    private val plurals by lazy { Places(WordIds.PLURALS, WordIds.STRINGS.size) }

    /** Where a text lies in the pack, by its resource id: Android numbers them without gaps. The first lies at [from]. */
    private class Places(ids: IntArray, from: Int) {
        private val first = ids.min()
        private val at = IntArray(ids.max() - first + 1) { -1 }.also { for (i in ids.indices) it[ids[i] - first] = from + i }
        operator fun get(id: Int) = at.getOrElse(id - first) { -1 }
    }

    /** The language the app speaks now, as in [LANGUAGES]. */
    fun tag(context: Context): String = choice(context).tag

    /** Reads the language ahead, off the main thread, so that the first page finds it ready. */
    fun warm(context: Context) {
        choice(context).pack?.get(strings[WordIds.STRINGS[0]])
        shared.size
    }

    internal fun text(context: Context, id: Int): String? = choice(context).pack?.get(strings[id])

    internal fun text(context: Context, id: Int, values: Array<out Any>): String? {
        val choice = choice(context)
        return choice.pack?.get(strings[id])?.let { String.format(choice.locale, it, *values) }
    }

    /** A text of the shared screens by its name; those are here in English too, so that they never come a frame late. */
    internal fun shared(context: Context, name: String): String? = choice(context).pack?.get(shared[name] ?: return null)

    /** The form for [count]: "o" one, "t" two, "f" few, "m" many, "z" zero, "x" every other number. */
    internal fun plural(context: Context, id: Int, count: Int, values: Array<out Any>): String? {
        val choice = choice(context)
        val forms = choice.pack?.get(plurals[id])?.split('\u0001') ?: return null
        val key = when (choice.rules.select(count.toDouble())) {
            "one" -> 'o'
            "two" -> 't'
            "few" -> 'f'
            "many" -> 'm'
            "zero" -> 'z'
            else -> 'x'
        }
        val form = forms.firstOrNull { it[0] == key } ?: forms.first { it[0] == 'x' }
        return String.format(choice.locale, form.substring(1), *values)
    }

    private fun choice(context: Context): Choice {
        val asked = asked(context)
        last?.let { if (it.asked === asked || it.asked == asked) return it }
        val locale = (0 until asked.size()).map(asked::get).firstOrNull { tagOf(it) != null } ?: Locale.ENGLISH
        val tag = tagOf(locale) ?: ENGLISH
        return Choice(asked, tag, locale, pack(context, tag)).also { last = it }
    }

    private fun pack(context: Context, tag: String): Pack? {
        packs[tag]?.let { return it }
        val read = runCatching { Pack(context.assets.open("words/$tag").use { it.readBytes() }) }.getOrNull()?.takeIf { it.fits } ?: return null
        // The one before stays: up to Android 12 the app and its pages may be asked in turn while the language changes.
        if (packs.size > 1) packs.clear()
        packs[tag] = read
        return read
    }

    /** Up to Android 12 only the app's pages know the language chosen in it, not the app itself or its services. */
    private fun asked(context: Context): LocaleList {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            val chosen = AppCompatDelegate.getApplicationLocales().takeUnless { it.isEmpty } ?: kept(context)
            (chosen.unwrap() as? LocaleList)?.takeUnless { it.isEmpty }?.let { return it }
        }
        return context.resources.configuration.locales
    }

    /** What was chosen in an earlier run: a service started without a page has nobody else to tell it. Read once. */
    private fun kept(context: Context) = keptLocales ?: LocaleManagerCompat.getApplicationLocales(context.applicationContext ?: context).also { keptLocales = it }

    @Volatile private var keptLocales: androidx.core.os.LocaleListCompat? = null
}

/**
 * A language of the app: its tag, as in `src/main/words`, and its name in itself. One that is not [whole] has only the texts that
 * Apple's own apps have word for word (`/root/appix-tools/apple-words.py` writes them); the others are shown in English.
 */
data class AppLanguage(val tag: String, val name: String, val whole: Boolean = true)

/** Every language Apple Music has. English first, then the names as a list of languages has them everywhere: Latin letters by the alphabet, the others after. */
val LANGUAGES = listOf(
    AppLanguage("en", "English"),
    AppLanguage("id", "Bahasa Indonesia"),
    AppLanguage("ms", "Bahasa Melayu", whole = false),
    AppLanguage("ca", "Català", whole = false),
    AppLanguage("cs", "Čeština", whole = false),
    AppLanguage("da", "Dansk", whole = false),
    AppLanguage("de", "Deutsch"),
    AppLanguage("es", "Español"),
    AppLanguage("fr", "Français"),
    AppLanguage("hr", "Hrvatski", whole = false),
    AppLanguage("it", "Italiano"),
    AppLanguage("hu", "Magyar", whole = false),
    AppLanguage("nl", "Nederlands", whole = false),
    AppLanguage("nb", "Norsk bokmål", whole = false),
    AppLanguage("pl", "Polski"),
    AppLanguage("pt", "Português (Brasil)"),
    AppLanguage("ro", "Română", whole = false),
    AppLanguage("sk", "Slovenčina", whole = false),
    AppLanguage("sl", "Slovenščina", whole = false),
    AppLanguage("fi", "Suomi", whole = false),
    AppLanguage("sv", "Svenska", whole = false),
    AppLanguage("vi", "Tiếng Việt"),
    AppLanguage("tr", "Türkçe"),
    AppLanguage("el", "Ελληνικά", whole = false),
    AppLanguage("ru", "Русский"),
    AppLanguage("uk", "Українська", whole = false),
    AppLanguage("he", "עברית"),
    AppLanguage("ar", "العربية", whole = false),
    AppLanguage("ur", "اردو"),
    AppLanguage("hi", "हिन्दी"),
    AppLanguage("mr", "मराठी", whole = false),
    AppLanguage("bn", "বাংলা", whole = false),
    AppLanguage("pa", "ਪੰਜਾਬੀ", whole = false),
    AppLanguage("gu", "ગુજરાતી", whole = false),
    AppLanguage("or", "ଓଡ଼ିଆ", whole = false),
    AppLanguage("ta", "தமிழ்", whole = false),
    AppLanguage("te", "తెలుగు", whole = false),
    AppLanguage("kn", "ಕನ್ನಡ", whole = false),
    AppLanguage("ml", "മലയാളം", whole = false),
    AppLanguage("th", "ไทย"),
    AppLanguage("zh", "简体中文"),
    AppLanguage("zh-Hant", "繁體中文", whole = false),
    AppLanguage("ja", "日本語"),
    AppLanguage("ko", "한국어", whole = false),
)

private val TAGS = LANGUAGES.mapTo(HashSet()) { it.tag }

/** The app's language for [locale], or null when it has none. Up to Android 14 Hebrew and Indonesian go by their old codes. */
fun tagOf(locale: Locale): String? {
    val tag = when (val language = locale.language) {
        "iw" -> "he"
        "in" -> "id"
        "no", "nn" -> "nb"
        "zh" -> if (ULocale.addLikelySubtags(ULocale.forLocale(locale)).script == "Hant") "zh-Hant" else language
        else -> language
    }
    return tag.takeIf { it in TAGS }
}

/** A text of the app in its language. */
fun Context.word(@StringRes id: Int): String = Words.text(this, id) ?: getString(id)

fun Context.word(@StringRes id: Int, vararg values: Any): String = Words.text(this, id, values) ?: getString(id, *values)

/** A text that changes with a number. */
fun Context.words(@PluralsRes id: Int, count: Int, vararg values: Any): String =
    Words.plural(this, id, count, values) ?: resources.getQuantityString(id, count, *values)

/** [word] on a page. */
@Composable
@ReadOnlyComposable
fun stringResource(@StringRes id: Int): String {
    LocalConfiguration.current
    return LocalContext.current.word(id)
}

@Composable
@ReadOnlyComposable
fun stringResource(@StringRes id: Int, vararg values: Any): String {
    LocalConfiguration.current
    return LocalContext.current.word(id, *values)
}

/** [words] on a page. */
@Composable
@ReadOnlyComposable
fun pluralStringResource(@PluralsRes id: Int, count: Int, vararg values: Any): String {
    LocalConfiguration.current
    return LocalContext.current.words(id, count, *values)
}
