package com.music.bitchord.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import coil3.compose.AsyncImage
import com.music.bitchord.data.model.ShelfItem
import com.music.bitchord.data.model.artworkAt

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
) {
    val mosaic = item.mosaicArtworkUrls
    if (mosaic.size >= 4) {
        val quarterPx = (artPx / 2).coerceAtLeast(60)
        Column(modifier) {
            for (rowIndex in 0 until 2) {
                Row(Modifier.weight(1f).fillMaxWidth()) {
                    for (column in 0 until 2) {
                        AsyncImage(
                            model = mosaic[rowIndex * 2 + column].artworkAt(quarterPx),
                            contentDescription = if (rowIndex == 0 && column == 0) contentDescription else null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.weight(1f).fillMaxSize(),
                        )
                    }
                }
            }
        }
        return
    }
    Box(modifier) {
        AsyncImage(
            model = (mosaic.firstOrNull() ?: item.thumbnailUrl)?.artworkAt(artPx),
            contentDescription = contentDescription,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
        )
    }
}
