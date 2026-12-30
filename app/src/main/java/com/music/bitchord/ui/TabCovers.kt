package com.music.bitchord.ui

import com.music.bitchord.data.model.ROW_ART_PX
import com.music.bitchord.data.model.SearchResult
import com.music.bitchord.data.model.artworkAt

/** As many rows as a phone shows of one tab. */
private const val ROWS_SEEN = 7

/**
 * The covers each result tab will show first, out of the "All" page it takes its first rows from.
 *
 * The rows of a tab stand there at the tap, but their covers came in one by one after it (S24 FE, 30 December 2026). They
 * are about thirty small pictures and are fetched while the "All" page is looked at.
 */
internal fun tabCovers(rows: List<SearchResult>): List<String> =
    rows.groupBy {
        when (it) {
            is SearchResult.Browse -> it.item.type to it.item.browseId.substringBeforeLast(':')
            else -> null
        }
    }.values.flatMap { kind ->
        kind.take(ROWS_SEEN).mapNotNull {
            when (it) {
                is SearchResult.Browse -> it.item.thumbnailUrl
                is SearchResult.Track -> it.song.thumbnailUrl
                is SearchResult.TopTrack -> it.song.thumbnailUrl
            }?.takeIf(String::isNotBlank).artworkAt(ROW_ART_PX)
        }
    }.distinct()
