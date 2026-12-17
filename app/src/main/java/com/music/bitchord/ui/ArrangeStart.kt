package com.music.bitchord.ui

import android.content.Context
import com.music.bitchord.R
import com.music.bitchord.data.model.BrowseType
import com.music.bitchord.data.model.ShelfItem
import com.music.bitchord.data.model.Song
import com.music.bitchord.data.model.UiState
import com.music.bitchord.data.model.UserPlaylist
import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.ui.components.ArrangeSession
import com.music.bitchord.ui.components.Arranging
import com.music.bitchord.ui.components.BrowseTarget
import com.music.bitchord.ui.screens.AppleLibraryShelfSort
import com.music.bitchord.ui.screens.AppleLibrarySortState

/** Library > Playlists, whose own rows can be arranged. */
internal const val PLAYLISTS_PAGE = "apple:library:playlists"

/**
 * Rearrange, from a playlist's menu. On Library > Playlists it is the
 * playlists that move: Apple keeps no order for them, so theirs is kept on
 * this phone. Anywhere else it is the playlist's songs, on its own page
 * (opened first when the menu came from a card).
 */
internal fun startArranging(
    context: Context,
    viewModel: MainViewModel,
    target: BrowseTarget,
    /** The account's own playlist on YouTube; null for one on Apple Music. */
    playlist: UserPlaylist?,
    pageId: String,
    notice: (String) -> Unit,
) {
    val open = viewModel.detailStack.value.lastOrNull()
    if (open?.browseId == PLAYLISTS_PAGE && target.fromCard) {
        val session = ArrangeSession(PLAYLISTS_PAGE) { order, done ->
            AppSettings.setApplePlaylistOrder(order.mapNotNull { (it as ShelfItem).browseId })
            AppleLibrarySortState.byRequest[open.requestId] = AppleLibraryShelfSort.MINE
            done(true)
        }
        val items = open.sections.firstOrNull()?.items.orEmpty()
            .filter { !it.isFavoritesPlaylist && it.browseId != null }
            .distinctBy { it.browseId }
        session.fill(
            items.inOrder(AppSettings.applePlaylistOrder.value)
                .map { ArrangeSession.Row(it.browseId.orEmpty(), it) },
        )
        return Arranging.begin(session)
    }

    var original = emptyList<Song>()
    val session = ArrangeSession(pageId) { order, done ->
        val songs = order.map { it as Song }
        val written: (Boolean) -> Unit = { saved ->
            notice(context.getString(if (saved) R.string.playlist_reordered else R.string.reorder_failed))
            done(saved)
        }
        if (playlist != null) {
            viewModel.reorderPlaylist(playlist, original, songs, written)
        } else {
            viewModel.reorderApplePlaylist(pageId, songs, written)
        }
    }
    if (open?.browseId != pageId) {
        viewModel.openDetail(pageId, target.title, target.subtitle, target.thumbnailUrl, BrowseType.PLAYLIST)
    }
    Arranging.begin(session)
    // The service's own list, not the page's: that one may still be short.
    val loaded: (Result<List<Song>>) -> Unit = { result ->
        result.fold(
            onSuccess = { songs ->
                original = songs
                session.fill(
                    songs.mapIndexed { index, song ->
                        ArrangeSession.Row(song.setVideoId ?: "$index:${song.videoId}", song)
                    },
                )
            },
            onFailure = {
                if (Arranging.session === session) notice(context.getString(R.string.failed))
                Arranging.end(session)
            },
        )
    }
    if (playlist != null) viewModel.loadPlaylistEntries(playlist, loaded)
    else viewModel.loadApplePlaylistEntries(pageId, loaded)
}

/** The listener's own order; a playlist it does not know yet, a new one, comes first. */
internal fun List<ShelfItem>.inOrder(ids: List<String>): List<ShelfItem> {
    if (ids.isEmpty()) return this
    val place = ids.withIndex().associate { (index, id) -> id to index }
    return sortedBy { place[it.browseId] ?: -1 }
}
