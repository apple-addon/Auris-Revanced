package com.music.bitchord.ui.screens

import com.music.bitchord.ui.utils.growsWithPull
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import com.music.bitchord.words.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.music.bitchord.R
import com.music.bitchord.ui.components.AppleTokens
import com.music.bitchord.ui.components.PAGE_GUTTER

/**
 * Apple Music's multi-room page header, measured against the 1080×3030
 * reference screenshot (384dp wide, 2.8125 px/dp):
 *
 * - `header_b_artwork`: the hero photograph edge to edge from the top of the
 *   page, 16:9 (1080×600), under the floating back button; no large title
 *   text over or below it — the editorial artwork carries the room name.
 * - `paragraph_b_layout_multiroom`: the 15sp editorial description straight
 *   under the artwork, collapsed to six lines with a blue MORE. The hairline
 *   after it is the first shelf's own.
 */
internal const val ROOM_HERO_ASPECT = 16f / 9f

private const val ROOM_DESCRIPTION_MAX_LINES = 6
private val ROOM_DESCRIPTION_TOP = 14.dp
private val ROOM_DESCRIPTION_BOTTOM = 4.dp

/** Apple draws a room's own banner this much larger, resting on its bottom edge. */
private const val ROOM_BANNER_ZOOM = 1.13f

@Composable
internal fun AppleRoomHero(
    imageUrl: String,
    contentDescription: String,
    /** Whether this is the room's own banner, not the art of the card that opened it. */
    ownBanner: Boolean,
    modifier: Modifier = Modifier,
    pull: androidx.compose.foundation.OverscrollEffect? = null,
) {
    Box(
        modifier
            .fillMaxWidth()
            .growsWithPull(pull) { width -> (width / ROOM_HERO_ASPECT).toInt() }
            .clipToBounds()
            .background(MaterialTheme.colorScheme.surfaceVariant),
    ) {
        AsyncImage(
            model = imageUrl,
            contentDescription = contentDescription,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val zoom = if (ownBanner) ROOM_BANNER_ZOOM else 1f
                    scaleX = zoom
                    scaleY = zoom
                    transformOrigin = TransformOrigin(0.5f, 1f)
                },
        )
        // shadow_black_gradient over header_b_artwork: 25 % black at the very
        // top, fading out before the middle so the image itself stays bright.
        Box(
            Modifier
                .matchParentSize()
                .background(
                    Brush.verticalGradient(
                        0f to Color.Black.copy(alpha = 0.25f),
                        0.45f to Color.Transparent,
                    ),
                ),
        )
    }
}

@Composable
internal fun AppleRoomDescription(
    description: String,
    modifier: Modifier = Modifier,
) {
    var expanded by rememberSaveable(description) { mutableStateOf(false) }
    Column(modifier.fillMaxWidth()) {
        BoxWithConstraints(
            Modifier
                .fillMaxWidth()
                .padding(start = PAGE_GUTTER, end = PAGE_GUTTER, top = ROOM_DESCRIPTION_TOP, bottom = ROOM_DESCRIPTION_BOTTOM),
        ) {
            val style = MaterialTheme.typography.bodyMedium.copy(
                fontSize = AppleTokens.SubheadSize,
                textDirection = TextDirection.Content,
            )
            val moreLabel = stringResource(R.string.notes_more)
            val moreColor = MaterialTheme.colorScheme.primary
            val measurer = rememberTextMeasurer()
            val density = LocalDensity.current
            val widthPx = with(density) { maxWidth.roundToPx() }
            val collapsed = remember(description, widthPx, style, measurer, moreLabel, moreColor) {
                collapseRoomDescription(
                    measurer = measurer,
                    description = description,
                    maxWidthPx = widthPx,
                    style = style,
                    moreLabel = moreLabel,
                    moreColor = moreColor,
                )
            }
            val shown = if (expanded || !collapsed.truncated) {
                AnnotatedString(description)
            } else {
                collapsed.text
            }
            Text(
                text = shown,
                style = style,
                color = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier
                    .fillMaxWidth()
                    .then(
                        if (collapsed.truncated) {
                            Modifier.clickable { expanded = !expanded }
                        } else {
                            Modifier
                        },
                    ),
            )
        }
    }
}

private data class CollapsedRoomDescription(
    val text: AnnotatedString,
    val truncated: Boolean,
)

/**
 * Apple's ExpandCollapseTextView puts "..." and the localized bold blue MORE
 * on the sixth line itself, truncating the paragraph to make room for both.
 */
private fun collapseRoomDescription(
    measurer: TextMeasurer,
    description: String,
    maxWidthPx: Int,
    style: TextStyle,
    moreLabel: String,
    moreColor: Color,
): CollapsedRoomDescription {
    if (maxWidthPx <= 0 || description.isBlank()) {
        return CollapsedRoomDescription(AnnotatedString(description), false)
    }
    val constraints = Constraints(maxWidth = maxWidthPx)
    val full = measurer.measure(
        text = description,
        style = style,
        overflow = TextOverflow.Clip,
        maxLines = ROOM_DESCRIPTION_MAX_LINES,
        constraints = constraints,
    )
    if (!full.hasVisualOverflow) {
        return CollapsedRoomDescription(AnnotatedString(description), false)
    }
    val moreStyle = SpanStyle(color = moreColor, fontWeight = FontWeight.Bold)
    fun candidate(prefixLength: Int): AnnotatedString = buildAnnotatedString {
        append(description.substring(0, prefixLength).trimEnd())
        append("... ")
        withStyle(moreStyle) { append(moreLabel) }
    }
    fun fits(text: AnnotatedString): Boolean {
        val layout = measurer.measure(
            text = text,
            style = style,
            overflow = TextOverflow.Clip,
            maxLines = ROOM_DESCRIPTION_MAX_LINES,
            constraints = constraints,
        )
        return !layout.hasVisualOverflow && layout.lineCount <= ROOM_DESCRIPTION_MAX_LINES
    }
    val lineEnd = full.getLineEnd(ROOM_DESCRIPTION_MAX_LINES - 1, visibleEnd = true)
        .coerceIn(0, description.length)
    // Fit the longest prefix that leaves room for "... MORE" on the sixth
    // line. The predicate is monotonic: a shorter prefix never needs more
    // lines than a longer one with the same suffix.
    var low = 0
    var high = lineEnd
    var best: AnnotatedString? = null
    while (low <= high) {
        val mid = (low + high) ushr 1
        val text = candidate(mid)
        if (fits(text)) {
            best = text
            low = mid + 1
        } else {
            high = mid - 1
        }
    }
    if (best != null) return CollapsedRoomDescription(best, true)
    val fallback = buildAnnotatedString {
        withStyle(moreStyle) { append(moreLabel) }
    }
    return CollapsedRoomDescription(fallback, true)
}
