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

/**
 * Albums and artists opened since the app started, ready to be drawn in the first frame. Not
 * playlists: their songs change by the listener's own hand.
 */
internal object ReadyPages {
    class Page(
        val configId: String,
        val songs: List<Song>,
        val sections: List<HomeShelf>,
        val meta: ApplePageMeta?,
        val songsRoomId: String?,
    )

    private const val MOST = 40
    private val pages = object : LinkedHashMap<String, Page>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Page>?) = size > MOST
    }

    @Synchronized
    fun of(listener: String, browseId: String): Page? = pages["$listener|$browseId"]

    @Synchronized
    fun keep(listener: String, browseId: String, page: Page) {
        pages["$listener|$browseId"] = page
    }
}
