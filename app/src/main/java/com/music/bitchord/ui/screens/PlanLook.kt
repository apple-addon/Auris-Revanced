package com.music.bitchord.ui.screens

import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.Brush
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.IntrinsicSize
import java.util.Date
import java.text.DateFormat
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.music.bitchord.data.apple.FREE_TIER
import com.music.bitchord.data.apple.FULL_TIER

/**
 * A plan's colours, the website's own: pink for the one that brings everything, lavender for one's own Apple Music.
 * They are the plan's in the light and in the dark, so whoever comes from one finds the same in the other.
 */
@Immutable
internal class PlanLook(
    val plate: Color,
    val ink: Color,
    /** Words that stand back. */
    val soft: Color,
    val tile: Color,
    /** The tile that is chosen, and the words on [ink]. */
    val light: Color,
) {
    /** The plate with the light on its upper corner. */
    val sheen: Brush = Brush.linearGradient(listOf(lerp(plate, Color.White, 0.22f), plate, lerp(plate, soft, 0.16f)))
}

private val PINK = PlanLook(Color(0xFFFF9DC2), Color(0xFF3B0519), Color(0xFF5E1631), Color(0xFFFFB6D1), Color(0xFFFFE3EE))
private val LAVENDER = PlanLook(Color(0xFFC8B6FF), Color(0xFF1A0E45), Color(0xFF3A2C6E), Color(0xFFD9CCFF), Color(0xFFEDE6FF))
private val MINT = PlanLook(Color(0xFFA9E8CB), Color(0xFF07301F), Color(0xFF1E4F3A), Color(0xFFBFF0DA), Color(0xFFE4FAF0))

internal fun planLook(tier: String): PlanLook = when (tier) {
    FULL_TIER -> PINK
    FREE_TIER -> MINT
    else -> LAVENDER
}

/** The plan's colour for the quiet buttons of its pages. */
private val LocalPlanTint = staticCompositionLocalOf<Color?> { null }

/**
 * A page that belongs to one plan is of that plan's colours all through (2026-12-28, user: "one in colour and the other
 * just black and silverish grey, it doesn't suit"): its cards are a deep tone of the plate's own hue, or a pale one in the
 * light, and buttons, switches and lines are taken from it, where they were the app's blue and grey. All of it goes
 * through the theme, so nothing on the page has to know of it.
 */
@Composable
internal fun PlanFamily(tier: String, content: @Composable () -> Unit) {
    val app = MaterialTheme.colorScheme
    val dark = app.background.luminance() < 0.5f
    val look = planLook(tier)
    MaterialTheme(colorScheme = remember(app, look) { look.family(app, dark) }) {
        CompositionLocalProvider(LocalPlanTint provides if (dark) look.plate else look.soft, content = content)
    }
}

internal fun PlanLook.family(app: ColorScheme, dark: Boolean): ColorScheme = if (dark) app.copy(
    primary = plate, onPrimary = ink,
    surface = lerp(NIGHT, soft, 0.16f), onSurface = light,
    surfaceVariant = lerp(NIGHT, soft, 0.40f), onSurfaceVariant = lerp(plate, Color(0xFFB4B4BC), 0.45f),
    onBackground = lerp(light, Color.White, 0.35f), outline = plate.copy(alpha = 0.32f),
) else app.copy(
    primary = ink, onPrimary = light,
    surface = lerp(Color.White, plate, 0.10f), onSurface = ink,
    surfaceVariant = lerp(Color.White, plate, 0.24f), onSurfaceVariant = lerp(soft, Color(0xFF5C5C66), 0.35f),
    onBackground = lerp(ink, Color.Black, 0.35f), outline = soft.copy(alpha = 0.28f),
)

/** The black under the coloured cards in the dark. */
private val NIGHT = Color(0xFF111015)

@Composable
internal fun PlanPlate(
    look: PlanLook,
    modifier: Modifier = Modifier,
    padding: Dp = 20.dp,
    shape: Shape = RoundedCornerShape(26.dp),
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) = Column(
    modifier = modifier.fillMaxWidth().clip(shape).background(look.sheen).tapped(onClick).padding(padding),
    content = content,
)

/** A price or a number of days, as large as the page allows; large text does not make it larger than the card. */
@Composable
internal fun PlanFigure(text: String, colour: Color, size: Int, modifier: Modifier = Modifier) {
    // In the page's own measure: large text makes it a little larger, but never wider than the card.
    val shown = with(LocalDensity.current) { (size * fontScale.coerceAtMost(1.15f)).dp.toSp().value }
    Text(
        text = text,
        color = colour,
        // A word of thanks may take two lines, a price never.
        maxLines = if (text.any(Char::isDigit)) 1 else 2,
        softWrap = text.none(Char::isDigit),
        style = TextStyle(
            fontFamily = MaterialTheme.typography.headlineLarge.fontFamily,
            fontSize = shown.sp,
            lineHeight = (shown * 1.05f).sp,
            fontWeight = FontWeight.Normal,
            // Digits stand far apart at this size, letters do not.
            letterSpacing = ((if (text.any(Char::isDigit)) -0.045f else -0.02f) * shown).sp,
            fontFeatureSettings = "tnum",
        ),
        modifier = modifier,
    )
}

/** A narrow phone with large letters: long words need the whole line. */
@Composable
internal fun tightPage(): Boolean = with(androidx.compose.ui.platform.LocalConfiguration.current) { screenWidthDp / fontScale < 290f }

/** The round button of these pages: full in the plan's ink, or quiet beside it. Without a look it has the app's colours. */
@Composable
internal fun PlanButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    look: PlanLook? = null,
    quiet: Boolean = false,
    enabled: Boolean = true,
    busy: Boolean = false,
    icon: ImageVector? = null,
) {
    val ink = look?.ink ?: if (quiet) MaterialTheme.colorScheme.onBackground else MaterialTheme.colorScheme.primary
    val words = when {
        quiet -> ink
        look != null -> look.light
        else -> MaterialTheme.colorScheme.onPrimary
    }
    Row(
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .alpha(if (enabled || busy) 1f else 0.5f)
            .clip(CircleShape)
            .background(if (quiet) (LocalPlanTint.current.takeIf { look == null } ?: ink).copy(alpha = if (look == null && LocalPlanTint.current != null) 0.20f else 0.11f) else ink)
            .clickable(enabled = enabled && !busy, role = Role.Button, onClick = onClick)
            .heightIn(min = 50.dp)
            .padding(PaddingValues(horizontal = 18.dp, vertical = 9.dp)),
    ) {
        if (busy) {
            CircularProgressIndicator(Modifier.size(17.dp), color = words, strokeWidth = 2.dp)
            Spacer(Modifier.width(10.dp))
        } else if (icon != null) {
            Icon(icon, contentDescription = null, tint = words, modifier = Modifier.size(19.dp))
            Spacer(Modifier.width(8.dp))
        }
        // One long word beside a picture would be broken in two on a narrow phone (Russian's "copy").
        val size = if (icon != null && text.length > 9 && ' ' !in text) 14.sp else 16.sp
        Text(text, color = words, fontSize = size, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
    }
}

/** Two buttons beside each other, as high as the one with the longer words; where a word would not fit, one under the other. */
@Composable
internal fun PlanButtonPair(modifier: Modifier = Modifier, first: @Composable (Modifier) -> Unit, second: @Composable (Modifier) -> Unit) {
    if (tightPage()) Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        first(Modifier.fillMaxWidth())
        second(Modifier.fillMaxWidth())
    } else Row(modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        first(Modifier.weight(1f).fillMaxHeight())
        second(Modifier.weight(1f).fillMaxHeight())
    }
}

/** One line of a list with its mark in front. */
@Composable
internal fun PlanPoint(icon: ImageVector, text: String, ink: Color, mark: Color = ink, modifier: Modifier = Modifier) = Row(modifier.padding(vertical = 5.dp)) {
    Box(Modifier.heightIn(min = 20.dp), contentAlignment = Alignment.Center) {
        Icon(icon, contentDescription = null, tint = mark, modifier = Modifier.size(18.dp))
    }
    Spacer(Modifier.width(11.dp))
    Text(text, color = ink, fontSize = 15.sp, lineHeight = 20.sp, modifier = Modifier.weight(1f))
}

private fun Modifier.tapped(onClick: (() -> Unit)?): Modifier = if (onClick == null) this else clickable(role = Role.Button, onClick = onClick)

/** A neutral card between the coloured ones. */
@Composable
internal fun PlanCardPlain(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(22.dp),
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) = Column(
    modifier = modifier.fillMaxWidth().clip(shape).background(MaterialTheme.colorScheme.surfaceVariant).tapped(onClick)
        .padding(horizontal = 18.dp, vertical = 16.dp),
    content = content,
)

@Composable
internal fun PlanHeading(text: String, colour: Color = MaterialTheme.colorScheme.onBackground, modifier: Modifier = Modifier) =
    Text(text, color = colour, fontSize = 19.sp, lineHeight = 24.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.3).sp, modifier = modifier)

@Composable
internal fun PlanSaying(text: String, colour: Color = MaterialTheme.colorScheme.onSurfaceVariant, modifier: Modifier = Modifier, centred: Boolean = false) =
    Text(
        text = text, color = colour, fontSize = 15.sp, lineHeight = 20.sp, textAlign = if (centred) TextAlign.Center else TextAlign.Start, modifier = modifier,
        // In the middle, no single word stays behind on a line of its own.
        style = if (centred) LocalTextStyle.current.copy(lineBreak = LineBreak.Heading) else LocalTextStyle.current,
    )

/** A day as the reader writes days. */
internal fun longDay(seconds: Long): String = DateFormat.getDateInstance(DateFormat.LONG).format(Date(seconds * 1_000))
