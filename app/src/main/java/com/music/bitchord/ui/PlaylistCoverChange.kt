package com.music.bitchord.ui

import com.music.bitchord.data.model.HomeShelf
import com.music.bitchord.data.model.ShelfItem

/** The rows of the playlist [browseId] with its new cover; everything else as it was. */
internal fun List<ShelfItem>.withPlaylistCover(browseId: String, url: String?, mosaic: List<String>): List<ShelfItem> =
    if (none { it.browseId == browseId }) this
    else map { if (it.browseId == browseId) it.copy(thumbnailUrl = url, mosaicArtworkUrls = mosaic) else it }

@JvmName("shelvesWithPlaylistCover")
internal fun List<HomeShelf>.withPlaylistCover(browseId: String, url: String?, mosaic: List<String>): List<HomeShelf> =
    map { shelf ->
        val items = shelf.items.withPlaylistCover(browseId, url, mosaic)
        if (items === shelf.items) shelf else shelf.copy(items = items)
    }
