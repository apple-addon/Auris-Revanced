package com.music.bitchord.ui.screens

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import com.music.bitchord.words.stringResource
import com.music.bitchord.R
import com.music.bitchord.data.model.ShelfItem
import com.music.bitchord.download.Downloads
import com.music.bitchord.download.SavedCollection

// The phone's halves of the Library page.

/**
 * The phone's "On device" shelf: the playlists and albums downloaded whole —
 * the same promise the folders above it make, here, now, without a network.
 * Nothing is truncated: the shelf is a row that scrolls, so "all of them"
 * costs nothing.
 */
@Composable
fun libraryDeviceItems(downloadedReleases: List<SavedCollection>): List<ShelfItem> {
    val downloadedPlaylist = stringResource(R.string.downloaded_playlist)
    // Remembered, so the page is handed the same list until something on it changes.
    return remember(downloadedReleases, downloadedPlaylist) {
        downloadedReleases.map { release ->
            ShelfItem(
                title = release.title,
                // The credit the release was downloaded with, because this is also
                // what the page it opens bills itself by — see `headerLines`, which
                // reads the kind and the owner back out of it. Saying "Downloaded
                // playlist" here instead would make that header read "Downloaded
                // playlist" over "PLAYLIST • 12 SONGS", and the shelf this card is on
                // already says where it lives.
                subtitle = release.subtitle.ifBlank { if (release.playlist) downloadedPlaylist else "" },
                thumbnailUrl = release.thumbnailUrl,
                videoId = null,
                browseId = Downloads.pageIdFor(release.id),
            )
        }
    }
}

/** The Cached songs folder's page id — one of the `local:` device folders. */
const val CACHE_FOLDER_BROWSE_ID = "local:cache"

