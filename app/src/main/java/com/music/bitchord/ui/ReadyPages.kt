package com.music.bitchord.ui

import com.music.bitchord.data.apple.ApplePageMeta
import com.music.bitchord.data.model.HomeShelf
import com.music.bitchord.data.model.Song

/** An opened page has come to rest this long after the tap: fresh data for a full page waits for it. */
internal const val PAGE_AT_REST_MS = 520L

/** For a page that is still empty: its movement is as good as over, and the wait is not noticed. */
internal const val PAGE_NEARLY_AT_REST_MS = 280L

/** A kept copy read within this time still belongs to the page's first frames. */
internal const val KEPT_COPY_LATE_MS = 110L

/** How many of the page's albums and artists have their kept copies read ahead. */
internal const val KEPT_PAGES_AHEAD = 24

/** A card is looked at once it has been on screen this long: only then its page is read, see [MainViewModel.readPageAhead]. */
internal const val PAGE_AHEAD_AFTER_MS = 600L
internal const val PAGE_AHEAD_PAUSE_MS = 150L
internal const val PAGE_AHEAD_REST_MS = 120_000L

/**
 * Albums, artists and Apple's own playlists opened since the app started or read ahead, ready to be drawn in the first
 * frame. A page of the listener's own library says by [Page.stands]
 * whether its copy is still the last one: its songs change by their own hand.
 */
internal object ReadyPages {
    class Page(
        val configId: String,
        val songs: List<Song>,
        val sections: List<HomeShelf>,
        val meta: ApplePageMeta?,
        val songsRoomId: String?,
        val stands: () -> Boolean = { true },
    )

    private const val MOST = 60
    private val pages = object : LinkedHashMap<String, Page>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Page>?) = size > MOST
    }

    @Synchronized
    fun of(listener: String, browseId: String): Page? = pages["$listener|$browseId"]?.let { page ->
        if (page.stands()) page else null.also { pages.remove("$listener|$browseId") }
    }

    @Synchronized
    fun keep(listener: String, browseId: String, page: Page) {
        pages["$listener|$browseId"] = page
    }
}
