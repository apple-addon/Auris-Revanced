package com.music.bitchord.ui.screens

import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.Sort
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.music.bitchord.R
import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.data.settings.LibrarySort

/** The Home & library category. */
@Composable
internal fun HomeLibrarySettings(
    search: SettingsSearch,
    sheets: SettingsSheets,
    onImportSpotifyPlaylist: () -> Unit,
    onOpenReplay: () -> Unit,
) {
    val blockedArtists by AppSettings.blockedArtists.collectAsStateWithLifecycle()
    val librarySort by AppSettings.librarySort.collectAsStateWithLifecycle()
    SearchableSettingsGroup(search, SettingsCategory.HOME_LIBRARY, header = "Library") {
        val librarySortTitle = stringResource(R.string.custom_library_sort)
        row(librarySortTitle, "sort", "library", "order", "a-z") {
            SettingsRow(icon = Icons.Rounded.Sort, title = librarySortTitle)
            SegmentedControl(
                options = listOf(
                    stringResource(R.string.sort_default),
                    stringResource(R.string.sort_title_asc),
                    stringResource(R.string.sort_title_desc),
                ),
                selectedIndex = LibrarySort.entries.indexOf(librarySort),
                onSelect = { AppSettings.setLibrarySort(LibrarySort.entries[it]) },
                modifier = Modifier.padding(start = ROW_INSET, end = ROW_INSET, bottom = 14.dp),
            )
        }
        val importSpotifyTitle = stringResource(R.string.import_spotify)
        row(importSpotifyTitle, "spotify", "import", "playlist") {
            SettingsRow(
                icon = Icons.Rounded.Download,
                title = importSpotifyTitle,
                subtitle = stringResource(R.string.import_spotify_subtitle),
                onClick = onImportSpotifyPlaylist,
            )
        }
    }
    SearchableSettingsGroup(search, SettingsCategory.HOME_LIBRARY, header = "Replay") {
        val replayTitle = stringResource(R.string.replay)
        row(replayTitle, "stats", "history", "wrapped") {
            SettingsRow(
                icon = Icons.Rounded.BarChart,
                title = replayTitle,
                subtitle = stringResource(R.string.replay_subtitle),
                onClick = onOpenReplay,
            )
        }
    }
    SearchableSettingsGroup(search, SettingsCategory.HOME_LIBRARY, header = "Hide music") {
        val blockedArtistsTitle = stringResource(R.string.blocked_artists)
        row(blockedArtistsTitle, "block", "hide", "artist") {
            SettingsRow(
                icon = Icons.Rounded.VisibilityOff,
                title = blockedArtistsTitle,
                subtitle = if (blockedArtists.isEmpty()) {
                    stringResource(R.string.blocked_artists_subtitle)
                } else {
                    stringResource(R.string.blocked_artists_count, blockedArtists.size)
                },
                value = blockedArtists.size.takeIf { it > 0 }?.toString(),
                onClick = { sheets.showBlockedArtists = true },
            )
        }
    }
}
