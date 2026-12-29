package com.music.bitchord.ui.components

import com.music.bitchord.ui.uiText
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil3.compose.AsyncImage
import com.music.bitchord.data.apple.AppleCatalogue
import com.music.bitchord.data.apple.AppleSources
import com.music.bitchord.data.apple.AppleTvCollection
import com.music.bitchord.data.apple.AppleTvMovieDetail
import com.music.bitchord.data.apple.AppleTvPersonPage
import com.music.bitchord.data.apple.AppleTvPlusPage
import com.music.bitchord.data.apple.AppleTvPlusShelf
import com.music.bitchord.data.model.AppleEditorialDestination
import com.music.bitchord.data.model.ShelfItem
import com.music.bitchord.data.model.artworkAt
import com.music.bitchord.ui.components.PAGE_GUTTER

/** What a list page over a film, a series or a music video shows. */
sealed interface TvListTarget {
    /** An actor or director. */
    data class Person(val id: String, val name: String, val photo: String?) : TvListTarget
    /** "Explore the Collection on Apple TV". */
    data class Collection(val collection: AppleTvCollection) : TvListTarget
    /** More by a music video's artist, and more like it. */
    data class Video(val id: String, val title: String) : TvListTarget
}

private data class TvListContent(
    val title: String,
    val facts: String = "",
    val about: String = "",
    val photo: String? = null,
    val wideArt: String? = null,
    /** Null while they load. */
    val rows: List<Pair<String, List<ShelfItem>>>? = null,
    val failed: Boolean = false,
)

@Composable
fun TvListHost(target: TvListTarget?, onDismiss: () -> Unit, onOpen: (ShelfItem) -> Unit) {
    if (target == null) return
    val content by produceState(target.opening(), target) {
        value = target.opening()
        val handle = AppleSources.handle()
        if (handle == null) {
            value = value.copy(failed = true)
            return@produceState
        }
        val base = handle.baseUrl
        when (target) {
            is TvListTarget.Person -> {
                AppleCatalogue.keptTvPerson(base, target.id)?.let { value = it.toContent(target) }
                AppleCatalogue.tvPerson(base, target.id)
                    .onSuccess { value = it.toContent(target) }
                    .onFailure { if (value.rows == null) value = value.copy(failed = true) }
            }
            is TvListTarget.Collection -> {
                fun draw(page: AppleTvPlusPage) { value = value.copy(rows = page.shelves.toRows()) }
                AppleCatalogue.keptTvPlus(base, "room", target.collection.id)?.let(::draw)
                AppleCatalogue.tvPlusRoom(base, target.collection.id)
                    .onSuccess(::draw)
                    .onFailure { if (value.rows == null) value = value.copy(failed = true) }
            }
            is TvListTarget.Video ->
                AppleSources.editorialDestination(handle, AppleEditorialDestination(kind = "video", id = target.id))
                    .onSuccess { page -> value = value.copy(rows = page.elements.map { it.title to it.items }) }
                    .onFailure { value = value.copy(failed = true) }
        }
    }
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        BackHandler(onBack = onDismiss)
        TitleBackdrop(
            artworkUrl = content.wideArt ?: content.photo,
            key = content.title,
            onDismiss = onDismiss,
        ) {
            TvListPage(content, onDismiss, onOpen)
        }
    }
}

@Composable
private fun TvListPage(content: TvListContent, onDismiss: () -> Unit, onOpen: (ShelfItem) -> Unit) {
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 32.dp)) {
        item(key = "list:head") {
            if (content.wideArt != null) {
                TitleHero(artworkUrl = content.wideArt, title = content.title, onDismiss = onDismiss)
            } else {
                Box(Modifier.fillMaxWidth().padding(top = statusBarTop())) {
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .padding(10.dp)
                            .background(Color.Black.copy(alpha = 0.36f), CircleShape),
                    ) {
                        Icon(
                            Icons.Rounded.Close,
                            contentDescription = com.music.bitchord.words.stringResource(com.music.bitchord.R.string.close),
                            tint = Color.White,
                        )
                    }
                    if (content.photo != null) {
                        AsyncImage(
                            model = content.photo.artworkAt(600),
                            contentDescription = content.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .align(Alignment.TopCenter)
                                .padding(top = 24.dp)
                                .size(160.dp)
                                .clip(CircleShape)
                                .background(Color.White.copy(alpha = 0.12f)),
                        )
                    }
                }
            }
        }
        item(key = "list:title") { TitleHeading(title = content.title, info = content.facts) }
        item(key = "list:about") { ExpandableAbout(content.about) }
        val rows = content.rows
        when {
            !rows.isNullOrEmpty() -> itemsIndexed(rows, key = { at, row -> "list:$at:${row.first}" }) { _, row ->
                TvListRow(row.first, row.second, onOpen)
            }
            rows == null && !content.failed -> item(key = "list:wait") {
                Box(Modifier.fillMaxWidth().padding(48.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = Color.White)
                }
            }
            else -> item(key = "list:none") {
                Text(
                    text = uiText(if (content.failed) "Apple's list could not be read. Try again." else "Apple lists nothing here."),
                    color = Color.White.copy(alpha = 0.7f),
                    modifier = Modifier.padding(PAGE_GUTTER),
                )
            }
        }
    }
}

/** Four lines, and all of it on a tap. */
@Composable
private fun ExpandableAbout(text: String) {
    if (text.isBlank()) return
    var open by remember(text) { mutableStateOf(false) }
    Text(
        text = text,
        style = MaterialTheme.typography.bodyMedium.copy(fontSize = 15.sp, lineHeight = 20.sp),
        color = Color.White.copy(alpha = 0.82f),
        maxLines = if (open) Int.MAX_VALUE else 4,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier
            .clickable { open = !open }
            .padding(start = PAGE_GUTTER, end = PAGE_GUTTER, top = 18.dp),
    )
}

@Composable
private fun TvListRow(title: String, items: List<ShelfItem>, onOpen: (ShelfItem) -> Unit) {
    Column {
        TitleSectionTitle(title)
        LazyRow(
            contentPadding = PaddingValues(horizontal = PAGE_GUTTER),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            itemsIndexed(items, key = { at, item -> "$at:${item.browseId}" }) { _, item ->
                Column(Modifier.width(240.dp).clickable { onOpen(item) }) {
                    AsyncImage(
                        model = item.thumbnailUrl?.artworkAt(720),
                        contentDescription = item.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(16f / 9f)
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color.White.copy(alpha = 0.10f)),
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        item.title,
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color.White,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (item.subtitle.isNotBlank()) {
                        Text(
                            item.subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.White.copy(alpha = 0.6f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

/** "Explore the Collection on Apple TV", under a title's related ones. */
@Composable
internal fun TitleCollections(detail: AppleTvMovieDetail?, onOpenList: (TvListTarget) -> Unit) {
    detail?.collections.orEmpty().forEach { collection ->
        Column {
            TitleSectionTitle(collection.label.ifBlank { uiText("Explore the Collection") })
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = PAGE_GUTTER)
                    .clickable { onOpenList(TvListTarget.Collection(collection)) },
            ) {
                AsyncImage(
                    model = collection.artworkURL?.artworkAt(1280),
                    contentDescription = collection.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(16f / 9f)
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color.White.copy(alpha = 0.10f)),
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    collection.title,
                    style = MaterialTheme.typography.titleMedium,
                    color = Color.White,
                    fontWeight = FontWeight.SemiBold,
                )
                if (collection.description.isNotBlank()) {
                    Text(
                        collection.description,
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color.White.copy(alpha = 0.6f),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

private fun TvListTarget.opening(): TvListContent = when (this) {
    is TvListTarget.Person -> TvListContent(title = name, photo = photo)
    is TvListTarget.Collection -> TvListContent(
        title = collection.title,
        facts = collection.tagline.takeIf { it != collection.title }.orEmpty(),
        about = collection.description,
        wideArt = collection.artworkURL,
    )
    is TvListTarget.Video -> TvListContent(title = title)
}

private fun AppleTvPersonPage.toContent(target: TvListTarget.Person) = TvListContent(
    title = title.ifBlank { target.name },
    facts = listOfNotNull(
        longDate(born)?.let { "Born $it" },
        birthplace.takeIf { it.isNotBlank() },
        longDate(died)?.let { "Died $it" },
    ).joinToString(" · "),
    about = description,
    photo = artworkURL ?: target.photo,
    rows = shelves.toRows(),
)

private fun longDate(day: String): String? = runCatching {
    java.time.LocalDate.parse(day)
        .format(java.time.format.DateTimeFormatter.ofLocalizedDate(java.time.format.FormatStyle.LONG))
}.getOrNull()

private fun List<AppleTvPlusShelf>.toRows(): List<Pair<String, List<ShelfItem>>> = mapNotNull { shelf ->
    val cards = shelf.items.mapNotNull { title ->
        val prefix = when (title.kind) {
            "show" -> AppleSources.TV_SHOW_PREFIX
            "movie" -> AppleSources.TV_MOVIE_PREFIX
            else -> return@mapNotNull null
        }
        ShelfItem(
            title = title.title,
            subtitle = title.subtitle,
            thumbnailUrl = title.wideArtworkURL ?: title.artworkURL,
            videoId = null,
            browseId = prefix + title.id,
            description = title.description,
        )
    }
    (shelf.title to cards).takeIf { cards.isNotEmpty() }
}
