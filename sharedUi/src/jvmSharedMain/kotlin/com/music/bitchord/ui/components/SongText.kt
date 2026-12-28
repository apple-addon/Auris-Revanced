package com.music.bitchord.ui.components

import com.music.bitchord.ui.motion.flightCover
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.luminance
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.music.bitchord.data.model.Song

/**
 * The hairline round a piece of artwork, light on a dark theme and dark on a
 * light one.
 *
 * A composable factory rather than `composed {}`. A composed modifier is a new
 * object on every pass, so every recomposition of a row or card re-ran its
 * factory and re-materialised the chain around it, for each of the artworks on
 * screen. Built directly, the border element compares equal from one pass to
 * the next and the node is left alone.
 */
@Composable
fun Modifier.thumbnailBorder(shape: Shape): Modifier {
    // Half a dp of light on a dark page and of shadow on a light one, over the cover itself, as Apple's
    // (measured 2026-12-26; it was left off dark pages before). Compose's own border rounds that up to two
    // whole pixels on a 3x screen, which reads as a frame around the cover: this is drawn as thin as it is.
    val color = if (MaterialTheme.colorScheme.background.luminance() < 0.5f) THUMBNAIL_BORDER_DARK else THUMBNAIL_BORDER_LIGHT
    // Every cover wears this line, so every cover can fly into the page it opens: see [CoverFlights].
    return flightCover(shape).drawWithCache {
        val stroke = 0.5.dp.toPx()
        val outline = shape.createOutline(
            Size((size.width - stroke).coerceAtLeast(0f), (size.height - stroke).coerceAtLeast(0f)), layoutDirection, this,
        )
        onDrawWithContent {
            drawContent()
            translate(stroke / 2f, stroke / 2f) { drawOutline(outline, color, style = Stroke(stroke)) }
        }
    }
}

private val THUMBNAIL_BORDER_LIGHT = Color.Black.copy(alpha = 0.1f)
private val THUMBNAIL_BORDER_DARK = Color.White.copy(alpha = 0.32f)

/**
 * A song title with the catalogue-standard outlined E for explicit audio.
 *
 * It used to draw an outlined LOSSLESS chip beside the title on the lists that
 * asked for one. The chip is gone: it read as a claim on every row of a queue
 * rather than as the property of the copy that was playing, and the player's
 * own quality badge already says what is really being served.
 */
@Composable
fun ExplicitSongTitle(
    song: Song,
    style: TextStyle,
    color: Color,
    modifier: Modifier = Modifier,
    /** For the title alone, and for the E alone: in the player's bar they are what flies. */
    titleModifier: Modifier = Modifier,
    markModifier: Modifier = Modifier,
) {
    val explicit = song.isExplicit == true
    val rtl = isRtlText(song.title)
    // The E follows the title, as Apple's does: after the last word, or, for
    // a title read from the right, to its left.
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = if (rtl) Arrangement.End else Arrangement.Start,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (explicit && rtl) {
            ExplicitMark(color, markModifier)
            Spacer(Modifier.width(5.dp))
        }
        Text(
            text = song.title,
            style = style,
            color = color,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = if (rtl) TextAlign.End else TextAlign.Start,
            modifier = Modifier.weight(1f, fill = false).then(titleModifier),
        )
        if (explicit && !rtl) {
            Spacer(Modifier.width(5.dp))
            ExplicitMark(color, markModifier)
        }
    }
}

/**
 * Apple's explicit mark: a small grey rounded square with the E cut out of it
 * in the page's own colour, beside a song, album, playlist, episode or video.
 */
@Composable
fun ExplicitMark(color: Color, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .size(12.dp)
            .background(color.copy(alpha = 0.55f), RoundedCornerShape(3.dp)),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = "E",
            color = MaterialTheme.colorScheme.background,
            fontSize = 8.5.sp,
            fontWeight = FontWeight.Bold,
            lineHeight = 9.sp,
            maxLines = 1,
        )
    }
}

/**
 * A card or row title with [ExplicitMark] after it when [explicit]: the same
 * parameters as the Text it replaces, so every list draws Apple's E the same
 * way. Not explicit, it is exactly that Text.
 */
@Composable
fun ExplicitTitleText(
    text: String,
    explicit: Boolean,
    style: TextStyle,
    color: Color,
    modifier: Modifier = Modifier,
    fontSize: TextUnit = TextUnit.Unspecified,
    fontWeight: FontWeight? = null,
    lineHeight: TextUnit = TextUnit.Unspecified,
    maxLines: Int = Int.MAX_VALUE,
    overflow: TextOverflow = TextOverflow.Clip,
) {
    if (!explicit) {
        Text(
            text = text,
            style = style,
            color = color,
            fontSize = fontSize,
            fontWeight = fontWeight,
            lineHeight = lineHeight,
            maxLines = maxLines,
            overflow = overflow,
            modifier = modifier,
        )
        return
    }
    // A cut-off title's box is wider than its letters, so the mark is placed
    // by where the last letter ends, not by the box.
    val laidOut = androidx.compose.runtime.remember { arrayOfNulls<androidx.compose.ui.text.TextLayoutResult>(1) }
    androidx.compose.ui.layout.Layout(
        modifier = modifier,
        content = {
            Text(
                text = text,
                style = style,
                color = color,
                fontSize = fontSize,
                fontWeight = fontWeight,
                lineHeight = lineHeight,
                maxLines = maxLines,
                overflow = overflow,
                onTextLayout = { laidOut[0] = it },
            )
            ExplicitMark(color.copy(alpha = 1f).takeIf { color.alpha > 0.7f } ?: color)
        },
    ) { measurables, constraints ->
        val mark = measurables[1].measure(androidx.compose.ui.unit.Constraints())
        val gap = 4.dp.roundToPx()
        val room = if (constraints.hasBoundedWidth) (constraints.maxWidth - mark.width - gap).coerceAtLeast(0) else constraints.maxWidth
        val title = measurables[0].measure(androidx.compose.ui.unit.Constraints(maxWidth = room))
        val ends = laidOut[0]?.takeIf { it.lineCount == 1 }
            ?.let { kotlin.math.ceil(it.getLineRight(0) - it.getLineLeft(0)).toInt().coerceIn(0, title.width) } ?: title.width
        val height = maxOf(title.height, mark.height)
        val width = (ends + gap + mark.width).coerceIn(constraints.minWidth, constraints.maxWidth)
        layout(width, height.coerceIn(constraints.minHeight, constraints.maxHeight)) {
            title.place(0, (height - title.height) / 2)
            mark.place(ends + gap, (height - mark.height) / 2)
        }
    }
}
