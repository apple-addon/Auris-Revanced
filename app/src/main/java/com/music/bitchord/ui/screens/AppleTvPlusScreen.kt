@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package com.music.bitchord.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.music.bitchord.data.apple.AppleTvPlusItem
import com.music.bitchord.data.apple.AppleTvPlusPage
import com.music.bitchord.data.apple.AppleTvPlusShelf
import com.music.bitchord.data.model.UiState
import com.music.bitchord.ui.components.AppleLargeTitle
import com.music.bitchord.ui.components.AppleSectionHeader
import com.music.bitchord.ui.components.MessageState
import com.music.bitchord.ui.components.PAGE_GUTTER

/**
 * Apple TV+'s catalogue: Apple's own home shelves and the same shelves for a
 * search term.
 *
 * The data is tv.apple.com's server-rendered catalogue, reduced by the addon
 * to the catalogue ids its show and playback routes already serve. Shows open
 * the existing episode dialog and movies open the existing movie sheet, so
 * this page is a browser and not a third playback path.
 */
@Composable
fun AppleTvPlusScreen(
    home: UiState<AppleTvPlusPage>,
    results: UiState<AppleTvPlusPage>,
    query: String,
    onQueryChange: (String) -> Unit,
    onRetry: () -> Unit,
    onItemClick: (AppleTvPlusItem) -> Unit,
    listState: LazyListState,
    contentPadding: PaddingValues,
    modifier: Modifier = Modifier,
    /** Holding a card: its menu (Add to Library). */
    onItemLongPress: ((AppleTvPlusItem) -> Unit)? = null,
) {
    val focusManager = LocalFocusManager.current
    val searching = query.isNotBlank()
    val state = if (searching) results else home

    LazyColumn(
        state = listState,
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentPadding = contentPadding,
    ) {
        item(key = "tvplus:title") {
            AppleLargeTitle(title = "Apple TV+")
        }
        item(key = "tvplus:search") {
            OutlinedTextField(
                value = query,
                onValueChange = onQueryChange,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = PAGE_GUTTER, vertical = 12.dp),
                placeholder = { Text("Search Apple TV+") },
                leadingIcon = {
                    Icon(Icons.Rounded.Search, contentDescription = null)
                },
                trailingIcon = if (query.isNotEmpty()) {
                    {
                        IconButton(onClick = { onQueryChange("") }) {
                            Icon(Icons.Rounded.Close, contentDescription = "Clear")
                        }
                    }
                } else {
                    null
                },
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(
                    onSearch = { focusManager.clearFocus() },
                ),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                    focusedBorderColor = MaterialTheme.colorScheme.primary,
                    unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
                ),
            )
        }
        when (state) {
            is UiState.Loading -> item(key = "tvplus:loading") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = PAGE_GUTTER, vertical = 24.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(12.dp))
                    Text(
                        text = if (searching) "Searching Apple TV+…" else "Loading Apple TV+…",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            is UiState.Error -> item(key = "tvplus:error") {
                MessageState(
                    message = state.message,
                    actionLabel = "Retry",
                    onAction = onRetry,
                )
            }

            is UiState.Success -> {
                val shelves = state.data.shelves
                if (shelves.isEmpty()) {
                    item(key = "tvplus:empty") {
                        MessageState(
                            if (searching) {
                                "No Apple TV+ titles found for \u201c$query\u201d."
                            } else {
                                "Apple TV+ published no titles for this storefront."
                            },
                        )
                    }
                } else {
                    itemsIndexed(
                        items = shelves,
                        key = { _, shelf -> "tvplus:shelf:${shelf.id}:${shelf.title}" },
                    ) { _, shelf ->
                        val title = shelf.title.replace('\u00A0', ' ').trim()
                        if (title.equals("Featured", ignoreCase = true)) {
                            TvPlusHeroShelf(shelf = shelf, onItemClick = onItemClick, onItemLongPress = onItemLongPress)
                        } else {
                            TvPlusShelfRow(shelf = shelf, onItemClick = onItemClick, onItemLongPress = onItemLongPress)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TvPlusHeroShelf(
    shelf: AppleTvPlusShelf,
    onItemClick: (AppleTvPlusItem) -> Unit,
    onItemLongPress: ((AppleTvPlusItem) -> Unit)? = null,
) {
    Column(Modifier.fillMaxWidth()) {
        AppleSectionHeader(title = shelf.title)
        LazyRow(
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = PAGE_GUTTER),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            items(
                items = shelf.items,
                key = { item -> "tvplus:hero:${item.kind}:${item.id}" },
            ) { item ->
                Column(
                    modifier = Modifier
                        .width(300.dp)
                        .combinedClickable(
                            onClick = { onItemClick(item) },
                            onLongClick = onItemLongPress?.let { { it(item) } },
                        ),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(16f / 9f)
                            .clip(RoundedCornerShape(16.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant),
                    ) {
                        val art = item.wideArtworkURL ?: item.artworkURL
                        if (art != null) {
                            AsyncImage(
                                model = art,
                                contentDescription = item.title,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                        Box(
                            Modifier
                                .fillMaxSize()
                                .background(
                                    Brush.verticalGradient(
                                        0.35f to Color.Transparent,
                                        1f to Color.Black.copy(alpha = 0.82f),
                                    ),
                                ),
                        )
                        Column(
                            Modifier
                                .align(Alignment.BottomStart)
                                .padding(14.dp),
                        ) {
                            Text(
                                text = item.title,
                                style = MaterialTheme.typography.titleMedium,
                                color = Color.White,
                                fontWeight = FontWeight.Bold,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            val meta = item.subtitle.ifBlank { item.type }
                            if (meta.isNotBlank()) {
                                Text(
                                    text = meta,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color.White.copy(alpha = 0.74f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(10.dp))
    }
}

@Composable
private fun TvPlusShelfRow(
    shelf: AppleTvPlusShelf,
    onItemClick: (AppleTvPlusItem) -> Unit,
    onItemLongPress: ((AppleTvPlusItem) -> Unit)? = null,
) {
    // Apple's page uses a non-breaking space in "Top 10", so normalizing the
    // title is what decides whether this shelf gets the ranked portrait card
    // or the standard wide one.
    val title = shelf.title.replace('\u00A0', ' ').trim()
    val ranked = title.startsWith("Top 10", ignoreCase = true)
    Column(Modifier.fillMaxWidth()) {
        AppleSectionHeader(title = title)
        LazyRow(
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = PAGE_GUTTER),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            itemsIndexed(
                items = shelf.items,
                key = { _, item -> "tvplus:item:${item.kind}:${item.id}" },
            ) { index, item ->
                if (ranked) {
                    RankedTvPlusCard(item = item, rank = index + 1, onClick = { onItemClick(item) }, onLongClick = onItemLongPress?.let { { it(item) } })
                } else {
                    PosterTvPlusCard(item = item, onClick = { onItemClick(item) }, onLongClick = onItemLongPress?.let { { it(item) } })
                }
            }
        }
        Spacer(Modifier.height(10.dp))
    }
}

@Composable
private fun RankedTvPlusCard(
    item: AppleTvPlusItem,
    rank: Int,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
) {
    Row(
        modifier = Modifier
            .height(174.dp)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick),
        verticalAlignment = Alignment.Bottom,
    ) {
        Text(
            text = rank.toString(),
            style = MaterialTheme.typography.displayMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.42f),
            fontWeight = FontWeight.Black,
            fontSize = 54.sp,
            modifier = Modifier.width(38.dp),
        )
        Box(
            modifier = Modifier
                .width(112.dp)
                .height(168.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center,
        ) {
            if (item.artworkURL != null) {
                AsyncImage(
                    model = item.artworkURL,
                    contentDescription = item.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Icon(
                    Icons.Rounded.Tv,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(30.dp),
                )
            }
        }
    }
}

@Composable
private fun PosterTvPlusCard(
    item: AppleTvPlusItem,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
) {
    Column(
        modifier = Modifier
            .width(150.dp)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(2f / 3f)
                .clip(RoundedCornerShape(10.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center,
        ) {
            if (item.artworkURL != null) {
                AsyncImage(
                    model = item.artworkURL,
                    contentDescription = item.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Icon(
                    Icons.Rounded.Tv,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(32.dp),
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = item.title,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onBackground,
            fontWeight = FontWeight.Medium,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        if (item.subtitle.isNotBlank()) {
            Text(
                text = item.subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}