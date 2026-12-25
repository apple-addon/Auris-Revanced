package com.music.bitchord.playback

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.snapshotFlow
import com.music.bitchord.data.apple.AppleSources
import com.music.bitchord.data.model.Song
import com.music.bitchord.data.sources.AddonSource
import com.music.bitchord.data.sources.SourceRegistry
import com.music.bitchord.data.sources.SourceResolver
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest

/**
 * The addresses of the songs on screen, asked for before one of them is tapped.
 *
 * A song's start was two ways to the server: where is it (85 to 180 ms on a phone), then
 * its sound. Our server readies the songs of an opened page anyway and knows their
 * addresses then, so one small question a page saves the first way for each of them.
 */
internal object SongAddresses {
    /** The server readies a page's songs once it is opened; asked any sooner it knows few. */
    private const val SETTLE_MS = 900L
    private const val AGAIN_MS = 2_500L

    suspend fun ahead(songs: List<Song>) {
        val handle = AppleSources.handle() ?: return
        val source = SourceRegistry.active().firstOrNull { it.configId == handle.configId } as? AddonSource ?: return
        val ids = songs.filter { it.localUri == null && it.queueable }
            .mapNotNull { SourceRegistry.parseTrackKey(it.videoId)?.takeIf { key -> key.first == handle.configId }?.second }
        if (ids.isEmpty()) return
        delay(SETTLE_MS)
        val missing = source.addressesAhead(ids, SourceResolver.requestForNow())
        if (missing.isEmpty()) return
        delay(AGAIN_MS)
        source.addressesAhead(missing, SourceResolver.requestForNow())
    }

    /** Which songs of a page are worth asking for: a screen before what is shown, and a few after. */
    fun around(first: Int, count: Int): IntRange {
        if (count <= 0) return IntRange.EMPTY
        val from = (first - BEFORE).coerceIn(0, (count - 1).coerceAtLeast(0))
        return from..(from + SPAN - 1).coerceAtMost(count - 1)
    }

    private const val BEFORE = 4
    private const val SPAN = 30
}

/** Keeps [SongAddresses] a step ahead of [listState]; costs nothing while the list moves. */
@Composable
internal fun SongAddressesAhead(songs: List<Song>, listState: LazyListState) {
    val current by rememberUpdatedState(songs)
    LaunchedEffect(listState, songs.size, songs.firstOrNull()?.videoId) {
        if (current.isEmpty()) return@LaunchedEffect
        snapshotFlow { if (listState.isScrollInProgress) null else listState.firstVisibleItemIndex }
            .collectLatest { first ->
                if (first != null) SongAddresses.ahead(current.slice(SongAddresses.around(first, current.size)))
            }
    }
}
