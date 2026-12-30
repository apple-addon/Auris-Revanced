package com.music.bitchord.data.apple

import com.music.bitchord.data.settings.AppSettings
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Whose Apple Music catalogue the pages show.
 *
 * Until the listener chooses one, it is the country they are in, as the addon reads it from their internet address (the
 * user, 2026-12-30). Songs always play from the Apple account's own country; the addon translates their numbers.
 *
 * Home and the recommendations are made for the listener by their own account, and Apple refuses them for any other
 * country, so they are always the listener's own. Another country's Home could only be its New page a second time (the
 * user, 2026-12-30).
 */
object CatalogueCountry {

    /** The country to ask for, "" for the account's own: the addon then answers from the pages it already has. */
    internal fun shown(chosen: String, here: String, account: String): String =
        chosen.ifBlank { here }.takeIf { it != account }.orEmpty()

    /**
     * The language Apple's pages are read in, as in Apple's own app: the phone's, or the one chosen for this app. Every
     * language Apple has, not only those the app itself is translated into (the user, 2026-12-30); a country that has not
     * this one answers in its own. "" is English, which every country has.
     */
    private val language = MutableStateFlow("")

    fun speaks(tag: String) {
        // Android still says three languages by their old names.
        val said = when (val code = tag.substringBefore('-').lowercase()) {
            "iw" -> "he"
            "in" -> "id"
            "no", "nn" -> "nb"
            // Traditional Chinese is another language to Apple than the simplified one.
            "zh" -> if (TRADITIONAL.any { it in tag }) "zht" else code
            else -> code
        }
        language.value = said.takeIf { it != "en" }.orEmpty()
    }

    /**
     * Country and language in one word, as the addon and the kept pages know it: "fr", "fr-de" for a German phone that looks
     * at France, "in-hi" for a Hindi one at home, "" where the account's own country is read in English.
     */
    internal fun named(country: String, language: String, account: String): String =
        if (language.isBlank()) country else country.ifBlank { account }.let { if (it.isBlank()) "" else "$it-$language" }

    val now: String
        get() = named(
            shown(
                AppSettings.appleCatalogueStorefront.value,
                AppSettings.appleCatalogueHere.value,
                AppSettings.appleAccountStorefront.value,
            ),
            language.value,
            AppSettings.appleAccountStorefront.value,
        )

    /** Home and the recommendations: always the account's own country, in the phone's language. */
    val home: String
        get() = named("", language.value, AppSettings.appleAccountStorefront.value)

    /** The country a request names; "" where it changes nothing. */
    internal fun of(segments: List<String>): String = when (segments.firstOrNull()) {
        "browse", "catalog", "charts", "radio", "search", "suggest" -> now
        "home", "recommendations" -> home
        // TV catalogue pages follow the chosen storefront. TV+ playback and
        // its sessions stay on the account's own region (licences are tied to
        // it), while a numeric music film is clear HLS and follows its catalogue.
        "tv" -> {
            val second = segments.getOrNull(1)
            val play = segments.lastOrNull() == "play"
            when {
                second == "music-video" -> now
                second == "session" -> ""
                play && second == "movie" && segments.getOrNull(2)?.all(Char::isDigit) == true -> now
                play -> ""
                else -> now
            }
        }
        // Library > Apple TV+ > Movies / Documentaries / Concerts are Apple
        // Music's catalogue of films, not saved library rows.
        "library" -> if (segments.getOrNull(1) in setOf("movies", "documentaries", "concerts", "tv-shows")) now else ""
        else -> ""
    }

    /** The country a kept page belongs to, by the name it is kept under. */
    internal fun ofKept(name: String): String = when {
        name.startsWith("library-movies-") || name.startsWith("library-documentaries-") ||
            name.startsWith("library-concerts-") || name.startsWith("library-tv-shows-") -> now
        name.startsWith("tv-") || name.startsWith("tvplus-") -> now
        name.startsWith("library-") || name.startsWith("libtracks-") -> ""
        else -> now
    }

    /** Which catalogue the pages show; a new value means they have to be read again. */
    val changes: Flow<String> = combine(
        AppSettings.appleCatalogueStorefront,
        AppSettings.appleCatalogueHere,
        AppSettings.appleAccountStorefront,
        language,
    ) { chosen, here, account, language -> named(shown(chosen, here, account), language, account) }.distinctUntilChanged()

    private val TRADITIONAL = listOf("Hant", "TW", "HK", "MO")

    private val asking = Mutex()
    private val asked = java.util.Collections.synchronizedSet(mutableSetOf<String>())

    /**
     * Where the listener is, and whose account this link plays from. The first page read over a new link waits for it, two
     * seconds at most, so nobody sees one country's pages and then another's. [again]: at each start and pull, behind them.
     */
    suspend fun learn(baseUrl: String, again: Boolean = false) {
        fun known() = AppSettings.appleCatalogueLink.value == baseUrl.hashCode() || baseUrl in asked
        if (!again && known()) return
        asking.withLock {
            if (!again && known()) return
            val said = withTimeoutOrNull(if (again) 20_000L else 2_000L) { AppleCatalogue.storefronts(baseUrl).getOrNull() }
            asked += baseUrl
            if (said != null && said.playback.isNotBlank()) {
                AppSettings.setAppleCatalogueHere(baseUrl.hashCode(), said.here, said.playback)
            }
        }
    }
}
