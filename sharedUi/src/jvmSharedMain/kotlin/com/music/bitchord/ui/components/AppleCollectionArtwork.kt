package com.music.bitchord.ui.components

import coil3.request.ImageRequest
import coil3.compose.LocalPlatformContext
import androidx.compose.runtime.remember
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import coil3.compose.AsyncImage
import com.music.bitchord.data.model.ShelfItem
import com.music.bitchord.data.model.artworkAt
import com.music.bitchord.ui.icons.BitChordIcons

/**
 * A collection's cover, filling [modifier]'s box.
 *
 * A playlist the listener made without artwork carries [ShelfItem.mosaicArtworkUrls],
 * covers from its first tracks: four are drawn as a 2x2 grid, each quarter at a
 * quarter of the size; one to three, the first alone. Everything else is its
 * own artwork.
 */
@Composable
fun AppleCollectionArtwork(
    item: ShelfItem,
    artPx: Int,
    modifier: Modifier = Modifier,
    contentDescription: String? = item.title,
    /** The picture is there: for four of them, the first. */
    onDrawn: (() -> Unit)? = null,
) {
    val mosaic = item.mosaicArtworkUrls
    if (mosaic.size >= 4) {
        val quarterPx = (artPx / 2).coerceAtLeast(60)
        Column(modifier) {
            for (rowIndex in 0 until 2) {
                Row(Modifier.weight(1f).fillMaxWidth()) {
                    for (column in 0 until 2) {
                        AsyncImage(
                            model = coverRequest(mosaic[rowIndex * 2 + column].artworkAt(quarterPx)),
                            contentDescription = if (rowIndex == 0 && column == 0) contentDescription else null,
                            contentScale = ContentScale.Crop,
            onSuccess = onDrawn?.let { drawn -> { drawn() } },
                            modifier = Modifier.weight(1f).fillMaxSize(),
                        )
                    }
                }
            }
        }
        return
    }
    val single = mosaic.firstOrNull() ?: item.thumbnailUrl?.takeIf { it.isNotBlank() }
    if (single == null) {
        // No picture anywhere ("Purchased Music"): a note on the tile, as in
        // Apple's app, instead of an empty square that looks unloaded.
        BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
            Icon(
                BitChordIcons.MusicNote,
                contentDescription = contentDescription,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(maxWidth * 0.42f),
            )
        }
        return
    }
    Box(modifier) {
        AsyncImage(
            model = coverRequest(single.artworkAt(artPx)),
            contentDescription = contentDescription,
            contentScale = ContentScale.Crop,
            onSuccess = onDrawn?.let { drawn -> { drawn() } },
            modifier = Modifier.fillMaxSize(),
        )
    }
}

/** In memory in another size, a cover stands until the one asked for is there: a grid with other columns was grey for a moment. */
@Composable
internal fun coverRequest(url: String?): ImageRequest {
    val context = LocalPlatformContext.current
    return remember(context, url) {
        ImageRequest.Builder(context).data(url).apply { if (url != null) placeholderMemoryCacheKey(url) }.build()
    }
}
