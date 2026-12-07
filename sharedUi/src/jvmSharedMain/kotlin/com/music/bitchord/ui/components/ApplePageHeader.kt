package com.music.bitchord.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.music.bitchord.ui.player.PlayerPlatform
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.music.bitchord.data.canvas.CanvasArtwork
import com.music.bitchord.ui.player.CanvasArtworkPlayer
import com.music.bitchord.ui.icons.BitChordIcons
import org.jetbrains.compose.resources.stringResource
import com.music.bitchord.sharedui.resources.Res
import com.music.bitchord.sharedui.resources.see_all

/**
 * Apple's top-level page header.
 *
 * The reference app draws this at 34sp bold, autosizing down to 32sp, with a
 * 40dp profile disc on Home. It is deliberately not the 22sp Material
 * headline the first Apple shell used: the size is what makes Home, New,
 * Radio and Library read as Apple pages rather than as lists with a title.
 */
@Composable
fun AppleLargeTitle(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    avatarUrl: String? = null,
    avatarInitials: String? = null,
    onAvatarClick: (() -> Unit)? = null,
    onMore: (() -> Unit)? = null,
    topPadding: Dp = 16.dp,
    bottomPadding: Dp = 7.dp,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(start = PAGE_GUTTER, end = PAGE_GUTTER, top = topPadding, bottom = bottomPadding),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.displayLarge.copy(
                    fontWeight = FontWeight.Bold,
                    fontSize = 34.sp,
                    letterSpacing = (-0.6).sp,
                    lineHeight = 38.sp,
                ),
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (onAvatarClick != null || avatarUrl != null || avatarInitials != null) {
            Spacer(Modifier.width(12.dp))
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .clickable(enabled = onAvatarClick != null) { onAvatarClick?.invoke() },
                contentAlignment = Alignment.Center,
            ) {
                if (avatarUrl != null) {
                    AsyncImage(
                        model = avatarUrl,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.matchParentSize(),
                    )
                } else if (!avatarInitials.isNullOrBlank()) {
                    Text(
                        text = avatarInitials.take(1).uppercase(),
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    Icon(
                        imageVector = Icons.Rounded.Person,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(22.dp),
                    )
                }
            }
        }
        if (onMore != null) {
            Spacer(Modifier.width(8.dp))
            // Apple's overflow control is a 40dp disc, the same size as the
            // profile disc beside it, not a bare 48dp icon button.
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .clickable(onClick = onMore),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Rounded.MoreVert,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.size(22.dp),
                )
            }
        }
    }
}

/**
 * Apple's section heading over a shelf.
 *
 * The reference puts a hairline above the heading and a pink "See All" at the
 * far end; it does not put a chevron in the title string. The old shell did
 * exactly that, which also left a dead chevron on Home because Home never
 * supplied a click target.
 */
@Composable
fun AppleSectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    onSeeAll: (() -> Unit)? = null,
    // Apple's shelves are separated by spacing, not hairlines. Kept as a
    // parameter for the few list surfaces that still want one.
    showDivider: Boolean = false,
    topPadding: Dp = AppleTokens.SectionTitleTop,
    bottomPadding: Dp = AppleTokens.SectionTitleBottom,
) {
    Column(modifier = modifier.fillMaxWidth()) {
        if (showDivider) {
            androidx.compose.material3.HorizontalDivider(
                modifier = Modifier.padding(horizontal = PAGE_GUTTER),
                thickness = 0.5.dp,
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .then(
                    if (onSeeAll != null) {
                        Modifier.clickable(onClick = onSeeAll)
                    } else {
                        Modifier
                    },
                )
                .padding(start = PAGE_GUTTER, end = PAGE_GUTTER, top = topPadding, bottom = bottomPadding),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge.copy(
                    fontSize = AppleTokens.SectionTitleSize,
                    fontWeight = FontWeight.Bold,
                ),
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (onSeeAll != null) {
                Spacer(Modifier.width(6.dp))
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(24.dp),
                )
            }
        }
    }
}

/**
 * Apple's Library category row: name at the left, an icon-sized disclosure at
 * the right, on a hairline.
 */
@Composable
fun AppleLibraryCategoryRow(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector?,
    onClick: () -> Unit,
    trailing: String? = null,
) {
    Column(Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(AppleTokens.LibraryRowHeight)
                .clickable(onClick = onClick)
                .padding(horizontal = PAGE_GUTTER),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(24.dp),
                )
                Spacer(Modifier.width(14.dp))
            }
            Text(
                text = label,
                // LargeListAText: Title2, 20sp.
                style = MaterialTheme.typography.titleLarge.copy(
                    fontSize = AppleTokens.SectionTitleSize,
                ),
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (trailing != null) {
                Text(
                    text = trailing,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        androidx.compose.material3.HorizontalDivider(
            modifier = Modifier.padding(
                start = if (icon != null) PAGE_GUTTER + 38.dp else PAGE_GUTTER,
                end = PAGE_GUTTER,
            ),
            thickness = 0.5.dp,
            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
        )
    }
}


/** Apple's looping motion artwork over a still card, when the row carries one. */
@Composable
fun AppleMotionArtwork(url: String?, modifier: Modifier = Modifier) {
    if (url.isNullOrBlank()) return
    val enabled by PlayerPlatform.host.settings.animatedCanvas.collectAsStateWithLifecycle()
    if (!enabled) return
    CanvasArtworkPlayer(
        canvas = CanvasArtwork(url = url),
        isPlaying = true,
        modifier = modifier,
    )
}


/** Apple's small red LIVE tag on a station or live showcase card. */
@Composable
fun AppleLiveBadge(modifier: Modifier = Modifier) {
    Text(
        text = "LIVE",
        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
        color = Color.White,
        modifier = modifier
            .clip(RoundedCornerShape(4.dp))
            .background(Color(0xFFFA233B))
            .padding(horizontal = 6.dp, vertical = 3.dp),
    )
}
