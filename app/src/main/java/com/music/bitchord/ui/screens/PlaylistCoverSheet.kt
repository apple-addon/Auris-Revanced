package com.music.bitchord.ui.screens

import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PageSize
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import coil3.compose.AsyncImage
import com.music.bitchord.R
import com.music.bitchord.data.model.CARD_ART_PX
import com.music.bitchord.data.model.ShelfItem
import com.music.bitchord.ui.components.AppleCollectionArtwork
import com.music.bitchord.ui.components.PlaylistCovers
import com.music.bitchord.ui.components.thumbnailBorder
import com.music.bitchord.ui.theme.rememberArtworkPalette
import com.music.bitchord.ui.uiText
import java.io.ByteArrayOutputStream
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The playlist whose cover is being changed. */
internal data class CoverOf(val playlistId: String, val title: String, val url: String?, val mosaic: List<String>)

private const val SAVED_PX = 1200
private const val SHOWN_PX = 640
private val COVER = 232.dp
private val COVER_SHAPE = RoundedCornerShape(12.dp)

/**
 * A new cover for the listener's own playlist, as on Musicify's page for it: the present one first, Apple's
 * designs beside it to swipe through, and a photo from the phone or the camera. It shows in Appix alone.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PlaylistCoverSheet(
    of: CoverOf,
    onDismiss: () -> Unit,
    onSave: (ByteArray) -> Unit,
    onReset: () -> Unit,
    onUnreadable: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var photo by rememberSaveable(of.playlistId) { mutableStateOf<String?>(null) }
    var saving by remember { mutableStateOf(false) }
    val pager = rememberPagerState { 1 + PlaylistCovers.count }
    val palette = rememberArtworkPalette(of.mosaic.firstOrNull() ?: of.url?.takeIf { it.isNotBlank() }, artPx = CARD_ART_PX, animate = false)
    val shades = remember(palette, of) {
        val read = if (of.url.isNullOrBlank() && of.mosaic.isEmpty()) emptyList() else {
            listOf(palette.wash, palette.accent, palette.background, palette.elevated).map { it.toArgb() }
        }
        PlaylistCovers.shades(read)
    }
    fun taken(uri: Uri) {
        photo = uri.toString()
        scope.launch { pager.animateScrollToPage(0) }
    }
    val choose = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { it?.let(::taken) }
    val shot = remember { File(context.cacheDir, "shared/cover-photo.jpg") }
    val take = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        if (ok) taken(Uri.fromFile(shot).buildUpon().appendQueryParameter("at", System.currentTimeMillis().toString()).build())
    }

    fun save() {
        val page = pager.currentPage
        val picked = photo
        if (page == 0 && picked == null) return onDismiss()
        saving = true
        scope.launch {
            val bytes = withContext(Dispatchers.Default) {
                runCatching {
                    val picture = if (page == 0) squarePhoto(context, Uri.parse(picked)) else {
                        PlaylistCovers.draw(context, page - 1, shades, of.title, SAVED_PX)
                    }
                    ByteArrayOutputStream().also { picture.compress(Bitmap.CompressFormat.JPEG, 94, it) }.toByteArray()
                }.getOrNull()
            }
            shot.delete()
            if (bytes != null) onSave(bytes) else onUnreadable()
            onDismiss()
        }
    }

    ModalBottomSheet(
        onDismissRequest = { shot.delete(); onDismiss() },
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.background,
    ) {
        // On a phone on its side the cover is smaller, so that the rows under it show; the rest scrolls.
        val side = (LocalConfiguration.current.screenHeightDp.dp * 0.42f).coerceIn(120.dp, COVER)
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(bottom = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
                Text(
                    text = uiText("Change cover"),
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onBackground,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = ::save, enabled = !saving) {
                    Text(stringResource(R.string.done), fontWeight = FontWeight.SemiBold)
                }
            }
            BoxWithConstraints(Modifier.fillMaxWidth().padding(top = 10.dp)) {
                HorizontalPager(
                    state = pager,
                    pageSize = PageSize.Fixed(side),
                    pageSpacing = 14.dp,
                    contentPadding = PaddingValues(horizontal = (maxWidth - side) / 2),
                    modifier = Modifier.height(side),
                ) { page ->
                    val said = stringResource(R.string.cover_page, page + 1, pager.pageCount)
                    Box(
                        Modifier
                            .size(side)
                            .clip(COVER_SHAPE)
                            .background(MaterialTheme.colorScheme.surfaceVariant)
                            .thumbnailBorder(COVER_SHAPE)
                            .semantics { contentDescription = said },
                    ) {
                        if (page == 0) {
                            val own = photo
                            if (own != null) {
                                AsyncImage(own, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                            } else {
                                AppleCollectionArtwork(
                                    item = remember(of) {
                                        ShelfItem(of.title, "", of.url, videoId = null, browseId = null, mosaicArtworkUrls = of.mosaic)
                                    },
                                    artPx = SHOWN_PX,
                                    contentDescription = null,
                                    modifier = Modifier.fillMaxSize(),
                                )
                            }
                        } else {
                            val drawn by produceState<Bitmap?>(null, page, shades, of.title) {
                                value = withContext(Dispatchers.Default) { PlaylistCovers.draw(context, page - 1, shades, of.title, SHOWN_PX) }
                            }
                            drawn?.let { Image(it.asImageBitmap(), contentDescription = null, modifier = Modifier.fillMaxSize()) }
                        }
                    }
                }
            }
            Row(Modifier.padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                repeat(pager.pageCount) { dot ->
                    Box(
                        Modifier.size(6.dp).clip(CircleShape).background(
                            MaterialTheme.colorScheme.onBackground.copy(alpha = if (dot == pager.currentPage) 0.9f else 0.25f),
                        ),
                    )
                }
            }
            SettingsGroup(topSpacing = 16.dp) {
                SettingsRow(icon = Icons.Rounded.Image, title = stringResource(R.string.cover_choose_photo), onClick = { choose.launch("image/*") })
                RowDivider()
                SettingsRow(
                    icon = Icons.Rounded.PhotoCamera,
                    title = stringResource(R.string.cover_take_photo),
                    onClick = {
                        runCatching {
                            shot.parentFile?.mkdirs()
                            take.launch(FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", shot))
                        }
                    },
                )
                RowDivider()
                SettingsRow(icon = Icons.Rounded.RestartAlt, title = uiText("Reset cover"), onClick = { onReset(); onDismiss() })
            }
        }
    }
}

/** The middle of a photo the right way up, no larger than a cover needs to be. */
private fun squarePhoto(context: Context, uri: Uri): Bitmap {
    val whole = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        val source = if (uri.scheme == "file") ImageDecoder.createSource(File(requireNotNull(uri.path))) else ImageDecoder.createSource(context.contentResolver, uri)
        ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            val less = minOf(info.size.width, info.size.height) / SAVED_PX
            if (less > 1) decoder.setTargetSampleSize(less)
        }
    } else {
        val input = if (uri.scheme == "file") File(requireNotNull(uri.path)).inputStream() else context.contentResolver.openInputStream(uri)
        requireNotNull(input?.use { BitmapFactory.decodeStream(it) })
    }
    val side = minOf(whole.width, whole.height)
    val square = Bitmap.createBitmap(whole, (whole.width - side) / 2, (whole.height - side) / 2, side, side)
    return if (side > SAVED_PX) Bitmap.createScaledBitmap(square, SAVED_PX, SAVED_PX, true) else square
}
