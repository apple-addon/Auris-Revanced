package com.music.bitchord.data.apple

/** Where the pages after the first of a long library playlist begin. */
internal object LibraryPages {
    /** Null when the first page doesn't say, or came back short. */
    fun offsets(first: AppleLibraryPage, pageSize: Int): List<Int>? {
        if (first.tracks.size != pageSize || first.total <= pageSize) return null
        return (pageSize until first.total step pageSize).toList()
    }

    /** Whether [pages] are all there, full up to the last, which ends the list. */
    fun lineUp(pages: List<AppleLibraryPage?>, pageSize: Int): Boolean =
        pages.isNotEmpty() && pages.last()?.hasMore == false && pages.withIndex().all { (index, page) ->
            page != null && (index == pages.lastIndex || page.tracks.size == pageSize)
        }
}
