package com.music.bitchord.ui.screens

import androidx.compose.ui.graphics.drawscope.translate
import com.music.bitchord.ui.motion.titleFrom
import com.music.bitchord.ui.motion.rememberTitleWords
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.data.settings.MotionMode
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

/**
 * Each part of Settings has a colour, as each album has: it is on its tile, in the light over its page and in the signs of its
 * rows, so one knows where one is before reading. The pages were eleven grey cards of the same grey (2026-12-30, the user:
 * "make it better looking according to our app").
 */
internal enum class SettingsHue(private val night: Long, private val day: Long) {
    GENERAL(0xFF7DB9FF, 0xFF0B62C4),
    SOUND(0xFFFFC674, 0xFF935600),
    PLAYBACK(0xFFFF8599, 0xFFBE2039),
    PLAYER(0xFFFFA9DC, 0xFFA62A78),
    APPEARANCE(0xFFC2A8FF, 0xFF6A3BC0),
    ADVANCED(0xFF7ADCD2, 0xFF0A6F67),
    SUPPORT(0xFF94E0A2, 0xFF1C7533),
    /** Discord's own. */
    DISCORD(0xFFA3ADFF, 0xFF4752C4),
    ;

    val tint: Color
        @Composable get() = Color(if (isNight()) night else day)
}

@Composable
internal fun isNight(): Boolean = MaterialTheme.colorScheme.background.luminance() < 0.5f

internal val SettingsPage.hue: SettingsHue
    get() = when (this) {
        SettingsPage.GENERAL -> SettingsHue.GENERAL
        SettingsPage.APPEARANCE -> SettingsHue.APPEARANCE
        SettingsPage.PLAYBACK -> SettingsHue.PLAYBACK
        SettingsPage.NOW_PLAYING -> SettingsHue.PLAYER
        SettingsPage.ADVANCED -> SettingsHue.ADVANCED
    }

/** The colour of the signs in front of a page's rows; the text's own on a page without one. */
internal val LocalSectionTint = staticCompositionLocalOf<Color?> { null }

/** What a card of rows is made of: a breath of light, so that the page's own colour comes through it. */
@Composable
internal fun cardGround(): Color = MaterialTheme.colorScheme.onBackground.copy(alpha = if (isNight()) 0.105f else 0.055f)

/** The section's light at the top of its page. It lies on what is scrolled and goes with it. */
@Composable
internal fun Modifier.sectionLight(tint: Color?): Modifier {
    // Beside the list a page opened from another has a bar of its own over it, and the light would begin under that.
    if (tint == null || com.music.bitchord.ui.components.LocalSidePane.current?.title != null) return this
    val strength = lightStrength()
    return drawBehind { sectionLight(tint, strength, 330.dp.toPx()) }
}

/** The same on a list: it goes with the first two rows, by the end of which it is out of sight. */
@Composable
internal fun Modifier.sectionLight(tint: Color, list: androidx.compose.foundation.lazy.LazyListState): Modifier {
    if (com.music.bitchord.ui.components.LocalSidePane.current?.title != null) return this
    val strength = lightStrength()
    val head = remember { IntArray(1) }
    return drawBehind {
        val first = list.layoutInfo.visibleItemsInfo.firstOrNull() ?: return@drawBehind
        if (first.index == 0) head[0] = first.size
        if (first.index > 1) return@drawBehind
        translate(top = first.offset.toFloat() - if (first.index == 1) head[0] else 0) { sectionLight(tint, strength, 330.dp.toPx()) }
    }
}

@Composable
private fun lightStrength() = if (isNight()) 0.30f else 0.20f

private fun DrawScope.sectionLight(tint: Color, strength: Float, far: Float) = drawRect(
    Brush.verticalGradient(
        0f to tint.copy(alpha = strength), 0.45f to tint.copy(alpha = strength * 0.36f), 1f to Color.Transparent, startY = 0f, endY = far,
    ),
    size = Size(size.width, far),
)

/** The page of a section that is not one of the categories: its light is put on with [sectionLight], and the signs of its rows wear [hue]. */
@Composable
internal fun SectionPage(hue: SettingsHue, content: @Composable () -> Unit) =
    androidx.compose.runtime.CompositionLocalProvider(LocalSectionTint provides hue.tint, content = content)

private val TILE = RoundedCornerShape(20.dp)

/** The way into one section: its name, what is set there now, and a small drawing of what it is about. */
@Composable
internal fun SectionTile(
    hue: SettingsHue,
    title: String,
    state: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    turn: Int = 0,
    picture: DrawScope.(tint: Color, up: Float) -> Unit,
) {
    val night = isNight()
    val tint = hue.tint
    val floor = if (night) Color(0xFF0D0D0F) else Color.White
    val ground = Brush.linearGradient(listOf(lerp(floor, tint, if (night) 0.36f else 0.24f), lerp(floor, tint, if (night) 0.13f else 0.10f)))
    val up = remember { Animatable(if (tilesShown) 1f else 0f) }
    val motion by AppSettings.effectiveMotionMode.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) {
        if (motion == MotionMode.OFF) up.snapTo(1f) else up.animateTo(1f, tween(620, delayMillis = 60 + 45 * turn, easing = FastOutSlowInEasing))
        tilesShown = true
    }
    val mirrored = LocalLayoutDirection.current == LayoutDirection.Rtl
    Box(
        modifier
            .heightIn(min = 100.dp)
            .clip(TILE)
            .background(ground)
            .border(0.5.dp, tint.copy(alpha = if (night) 0.20f else 0.24f), TILE)
            .clickable(role = Role.Button, onClick = onClick),
    ) {
        Canvas(Modifier.matchParentSize().clearAndSetSemantics {}) {
            scale(if (mirrored) -1f else 1f, 1f) { picture(tint, up.value) }
        }
        Column(Modifier.align(Alignment.BottomStart).padding(start = 14.dp, end = 14.dp, top = 48.dp, bottom = 11.dp)) {
            val words = rememberTitleWords()
            Text(
                title, color = MaterialTheme.colorScheme.onBackground, fontSize = 17.sp, lineHeight = 21.sp, fontWeight = FontWeight.SemiBold,
                letterSpacing = (-0.2).sp, maxLines = 2, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.titleFrom(words),
                onTextLayout = words.read,
            )
            // A long word in another language is written a little smaller before it is cut.
            androidx.compose.foundation.text.BasicText(
                state, maxLines = 1, overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodyMedium.copy(
                    color = lerp(MaterialTheme.colorScheme.onBackground, tint, 0.55f).copy(alpha = 0.86f), fontSize = 13.sp, lineHeight = 17.sp,
                ),
                autoSize = androidx.compose.foundation.text.TextAutoSize.StepBased(minFontSize = 10.sp, maxFontSize = 13.sp, stepSize = 0.5.sp),
            )
        }
    }
}

private var tilesShown = false

/** The drawings on the tiles. Each stands in the upper corner at the end of the line, about 60 dp of it. */
internal object SectionPictures {
    /** Waves out of the corner, as many of them bright as the quality has steps. */
    fun DrawScope.waves(tint: Color, up: Float, bright: Int) {
        val from = Offset(size.width - 18.dp.toPx(), 18.dp.toPx())
        drawCircle(tint, 4.5.dp.toPx(), from)
        for (i in 0 until 4) {
            val at = ((up * 1.6f) - i * 0.2f).coerceIn(0f, 1f)
            val r = (12 + 10 * i).dp.toPx() * (0.7f + 0.3f * at)
            drawArc(
                tint.copy(alpha = (if (i < bright) 0.95f - i * 0.17f else 0.16f) * at), 90f, 90f, false,
                Offset(from.x - r, from.y - r), Size(2 * r, 2 * r), style = Stroke(4.dp.toPx(), cap = StrokeCap.Round),
            )
        }
    }

    /** The equalizer's bars in the equalizer's own colours, red for the low and blue for the high. */
    fun DrawScope.bands(up: Float) {
        val count = 11
        val thick = 4.dp.toPx()
        val step = 7.6.dp.toPx()
        val right = size.width - 18.dp.toPx()
        val middle = 28.dp.toPx()
        for (i in 0 until count) {
            val at = ((up * 1.7f) - 0.7f * i / count).coerceIn(0f, 1f)
            val tall = (5 + 12 * abs(sin(i * 0.72 + 0.5)) * (0.55 + 0.45 * abs(sin(i * 1.9)))).toFloat().dp.toPx() * at
            val x = right - (count - 1 - i) * step
            drawLine(Color.hsv(4f + 212f * i / (count - 1), 0.62f, 1f), Offset(x, middle - tall), Offset(x, middle + tall), thick, StrokeCap.Round)
        }
    }

    /** The player: a cover, and under it the line of the song. */
    fun DrawScope.player(tint: Color, up: Float) {
        val side = 26.dp.toPx()
        val right = size.width - 16.dp.toPx()
        val long = 54.dp.toPx()
        val left = right - long
        val top = 11.dp.toPx()
        drawRoundRect(tint, Offset(left, top), Size(side, side), CornerRadius(7.dp.toPx()))
        // A note on the cover.
        val note = Color.Black.copy(alpha = 0.66f)
        drawCircle(note, 4.dp.toPx(), Offset(left + side * 0.40f, top + side * 0.67f))
        drawLine(note, Offset(left + side * 0.40f + 3.1.dp.toPx(), top + side * 0.67f), Offset(left + side * 0.40f + 3.1.dp.toPx(), top + side * 0.24f), 1.9.dp.toPx(), StrokeCap.Round)
        drawLine(note, Offset(left + side * 0.40f + 3.1.dp.toPx(), top + side * 0.24f), Offset(left + side * 0.76f, top + side * 0.36f), 1.9.dp.toPx(), StrokeCap.Round)
        listOf(0.86f to 0.85f, 1f to 0.42f, 0.7f to 0.42f).forEachIndexed { i, (wide, strong) ->
            val y = top + (4 + 9 * i).dp.toPx()
            val from = left + side + 8.dp.toPx()
            drawLine(tint.copy(alpha = strong), Offset(from, y), Offset(from + (right - from) * wide * (0.4f + 0.6f * up), y), 3.dp.toPx(), StrokeCap.Round)
        }
        val y = top + side + 8.dp.toPx()
        drawLine(tint.copy(alpha = 0.26f), Offset(left + 2.dp.toPx(), y), Offset(right, y), 4.dp.toPx(), StrokeCap.Round)
        drawLine(tint, Offset(left + 2.dp.toPx(), y), Offset(left + 2.dp.toPx() + (long - 2.dp.toPx()) * 0.6f * up, y), 4.dp.toPx(), StrokeCap.Round)
    }

    /** One cover giving way to the next. */
    fun DrawScope.covers(tint: Color, up: Float) {
        val side = 35.dp.toPx()
        val round = CornerRadius(10.dp.toPx())
        val top = 11.dp.toPx()
        val right = size.width - 16.dp.toPx()
        val gone = 22.dp.toPx() * up
        drawRoundRect(tint.copy(alpha = 0.22f), Offset(right - side - 2 * gone, top + 5.dp.toPx()), Size(side - 10.dp.toPx(), side - 10.dp.toPx()), round)
        drawRoundRect(tint.copy(alpha = 0.42f), Offset(right - side - gone, top + 2.5.dp.toPx()), Size(side - 5.dp.toPx(), side - 5.dp.toPx()), round)
        drawRoundRect(tint, Offset(right - side, top), Size(side, side), round)
        val c = Offset(right - side / 2 + 1.5.dp.toPx(), top + side / 2)
        val r = 9.dp.toPx()
        drawPath(
            Path().apply {
                moveTo(c.x - r * 0.62f, c.y - r)
                lineTo(c.x + r, c.y)
                lineTo(c.x - r * 0.62f, c.y + r)
                close()
            },
            Color.Black.copy(alpha = 0.72f),
        )
    }

    /** The app's colours laid over each other as glass. */
    fun DrawScope.glass(tint: Color, accent: Color, words: Color, up: Float) {
        val r = 17.dp.toPx()
        val y = 28.dp.toPx()
        val right = size.width - 16.dp.toPx() - r
        val apart = 20.dp.toPx() * up
        listOf(words.copy(alpha = 0.88f), accent.copy(alpha = 0.86f), tint.copy(alpha = 0.80f)).forEachIndexed { i, colour ->
            val at = Offset(right - (2 - i) * apart, y)
            drawCircle(colour, r, at)
            drawCircle(Color.White.copy(alpha = 0.34f), r - 0.5.dp.toPx(), at, style = Stroke(1.dp.toPx()))
        }
    }

    /** Three sliders. */
    fun DrawScope.sliders(tint: Color, up: Float) {
        val right = size.width - 18.dp.toPx()
        val long = 64.dp.toPx()
        listOf(0.72f, 0.30f, 0.56f).forEachIndexed { i, to ->
            val y = (15 + 13 * i).dp.toPx()
            val at = right - long + long * (0.5f + (to - 0.5f) * up)
            drawLine(tint.copy(alpha = 0.26f), Offset(right - long, y), Offset(right, y), 4.dp.toPx(), StrokeCap.Round)
            drawLine(tint.copy(alpha = 0.9f), Offset(right - long, y), Offset(at, y), 4.dp.toPx(), StrokeCap.Round)
            drawCircle(tint, 6.dp.toPx(), Offset(at, y))
        }
    }
}
