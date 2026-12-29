package com.music.bitchord.data.apple

import com.music.bitchord.data.settings.AppSettings
import kotlinx.coroutines.flow.Flow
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
 * Home, the suggestions and recommendations are made for the listener by their own account, and Apple gives them for no
 * other country: they stay as they are until a country is chosen by hand.
 */
object CatalogueCountry {

    /** The country to ask for, "" for the account's own: the addon then answers from the pages it already has. */
    internal fun shown(chosen: String, here: String, account: String): String =
        chosen.ifBlank { here }.takeIf { it != account }.orEmpty()

    /** The same for the pages that are made for the listener. */
    internal fun personal(chosen: String, account: String): String = chosen.takeIf { it != account }.orEmpty()

    val now: String
        get() = shown(
            AppSettings.appleCatalogueStorefront.value,
            AppSettings.appleCatalogueHere.value,
            AppSettings.appleAccountStorefront.value,
        )

    val home: String
        get() = personal(AppSettings.appleCatalogueStorefront.value, AppSettings.appleAccountStorefront.value)

    /** The country a request names; "" where it changes nothing. */
    internal fun of(segments: List<String>): String = when (segments.firstOrNull()) {
        "home", "recommendations", "suggest" -> home
        "browse", "catalog", "charts", "radio", "search" -> now
        "tv" -> if (segments.getOrNull(1) == "music-video") now else ""
        else -> ""
    }

    /** The country a kept page belongs to, by the name it is kept under. */
    internal fun ofKept(name: String): String = when {
        name.startsWith("library-") || name.startsWith("libtracks-") || name.startsWith("tv-") -> ""
        name == KEPT_HOME -> home
        else -> now
    }

    /** Which catalogue the pages and Home show; a new value means they have to be read again. */
    val changes: Flow<Pair<String, String>> = combine(
        AppSettings.appleCatalogueStorefront,
        AppSettings.appleCatalogueHere,
        AppSettings.appleAccountStorefront,
    ) { chosen, here, account -> shown(chosen, here, account) to personal(chosen, account) }.distinctUntilChanged()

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

    internal const val KEPT_HOME = "home-country"
}
