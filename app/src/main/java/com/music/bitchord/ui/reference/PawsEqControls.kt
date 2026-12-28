package com.music.bitchord.ui.reference

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitVerticalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.verticalDrag
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.text.KeyboardOptions
import com.music.bitchord.ui.audio.audioText
import java.util.Locale
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.hypot
import kotlin.math.sin

/**
 * The look of Poweramp's equalizer screen, measured from the reference
 * recording: black page, near-black panels, green faders, white pills.
 */
/**
 * Which way the equalizer is drawn: Poweramp's own black, or its light
 * counterpart for the app's light theme (2026-12-22, user: the EQ and Sound
 * Character stayed black in the white theme). Set from the app's theme by the
 * screens that use these colours, before they draw.
 */
internal object PawsTheme {
    @Volatile var light: Boolean = false

    /** The app's face and its accent: the hub was the one page set in the phone's own face and in green (2026-12-28, user). */
    @Volatile var family: androidx.compose.ui.text.font.FontFamily? = null
    @Volatile var accent: Color = Color(0xFF0A84FF)
}

/**
 * A neutral grey of the black design, as the light theme draws it: the same
 * step from the page, the other way (black page to white, white ink to black,
 * a near-black panel to a near-white one). Only greys go through here; the
 * colours of the bands are the same in both.
 */
internal fun pawsTone(colour: Color): Color =
    if (!PawsTheme.light) colour else Color(1f - colour.red, 1f - colour.green, 1f - colour.blue, colour.alpha)

/** Sets [PawsTheme] from the app's own theme for what composes below it. */
@Composable
internal fun FollowAppThemeForPaws() {
    PawsTheme.light = androidx.compose.material3.MaterialTheme.colorScheme.background.luminance() > 0.5f
    PawsTheme.accent = androidx.compose.material3.MaterialTheme.colorScheme.primary
    PawsTheme.family = androidx.compose.material3.MaterialTheme.typography.bodyLarge.fontFamily
}

internal object PawsColors {
    val Page get() = pawsTone(Color(0xFF000000))

    /** Panels and buttons let the page's colour through, and have the fine edge of the app's bars. */
    val Bar get() = if (PawsTheme.light) Color(0x14000000) else Color(0x26FFFFFF)
    val Panel get() = if (PawsTheme.light) Color(0xB8FFFFFF) else Color(0x1CFFFFFF)
    val PillOff get() = pawsTone(Color(0x14FFFFFF))
    val Edge get() = pawsTone(Color(0x1AFFFFFF))
    val Rail get() = pawsTone(Color(0x24FFFFFF))
    val Outline get() = pawsTone(Color(0xFFE6E6E6))
    val Text get() = pawsTone(Color(0xFFFFFFFF))
    // By how much shows through, so that they keep their distance from a page that is lighter in one place.
    val TextDim get() = pawsTone(Color(0xB3FFFFFF))
    val TextOff get() = pawsTone(Color(0x73FFFFFF))
    val Track get() = pawsTone(Color(0xFF555555))
    val Tick get() = pawsTone(Color(0xFF6A6A6A))
    val Thumb get() = pawsTone(Color(0xFF262626))
    val ThumbEdge get() = pawsTone(Color(0xFF454545))
    val Accent get() = PawsTheme.accent
    val Teal = Color(0xFF22E0B0)
    val Volume = Color(0xFFFF1A1A)

    /** A knob is lit from above: its body, and the dish in the middle of it. */
    val KnobTop get() = if (PawsTheme.light) Color.White else Color(0xFF505054)
    val KnobFoot get() = if (PawsTheme.light) Color(0xFFDCDCE2) else Color(0xFF2A2A2D)
    val DishTop get() = if (PawsTheme.light) Color(0xFFE8E8ED) else Color(0xFF313134)
    val DishFoot get() = if (PawsTheme.light) Color(0xFFFCFCFD) else Color(0xFF414145)
}

internal val PawsLabel get() = TextStyle(color = PawsColors.Text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, fontFamily = PawsTheme.family)
internal val PawsValue get() = TextStyle(color = PawsColors.TextDim, fontSize = 12.sp, fontWeight = FontWeight.Medium, fontFamily = PawsTheme.family)

/** How long a control takes to reach a value it was not dragged to: a reset, a preset, an undo. */
internal const val PAWS_GLIDE_MS = 300

/**
 * The share of its travel a control is drawn at. Under the finger it is the
 * value itself; any other change is travelled to, as on Poweramp's faders.
 * Read where it is drawn, so a glide costs no recomposition.
 */
@Composable
internal fun rememberPawsGlide(fraction: Float, held: Boolean): () -> Float {
    val shown = remember { Animatable(fraction) }
    LaunchedEffect(fraction, held) {
        if (held) shown.snapTo(fraction)
        else if (shown.value != fraction) shown.animateTo(fraction, tween(PAWS_GLIDE_MS, easing = FastOutSlowInEasing))
    }
    return { if (held) fraction else shown.value }
}

/**
 * One rotary control. Turned by sliding round its rim (the angle the finger
 * sweeps about the centre), never by an up/down drag. Double tap returns to
 * [default]; a long press asks for a typed value.
 */
@Composable
internal fun PawsKnob(
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    diameter: Dp = 76.dp,
    default: Float = range.start,
    bipolar: Boolean = false,
    logarithmic: Boolean = false,
    /** Poweramp's own spread: the turn is the value's share of the range to this power. 0 leaves it to [logarithmic]. */
    curve: Float = 0f,
    arcColour: Color? = null,
    enabled: Boolean = true,
    description: String = "",
    valueText: String = "",
    onLongPress: (() -> Unit)? = null,
    /** True while a finger is turning it. */
    onHeld: ((Boolean) -> Unit)? = null,
) {
    val spoken = audioText(description)
    val latestValue by rememberUpdatedState(value)
    val latestChange by rememberUpdatedState(onValueChange)
    val latestEnabled by rememberUpdatedState(enabled)
    val latestHeld by rememberUpdatedState(onHeld)
    fun toFraction(v: Float): Float = if (curve > 0f) {
        ((v - range.start) / (range.endInclusive - range.start)).coerceIn(0f, 1f).pow(curve)
    } else if (logarithmic) {
        ((ln(v) - ln(range.start)) / (ln(range.endInclusive) - ln(range.start))).coerceIn(0f, 1f)
    } else {
        ((v - range.start) / (range.endInclusive - range.start)).coerceIn(0f, 1f)
    }
    fun fromFraction(f: Float): Float = if (curve > 0f) {
        range.start + (range.endInclusive - range.start) * f.coerceIn(0f, 1f).pow(1f / curve)
    } else if (logarithmic) {
        (range.start * (range.endInclusive / range.start).pow(f.coerceIn(0f, 1f)))
    } else {
        range.start + (range.endInclusive - range.start) * f.coerceIn(0f, 1f)
    }
    var held by remember { mutableStateOf(false) }
    val shown = rememberPawsGlide(toFraction(value), held)
    Canvas(
        modifier = modifier
            .size(diameter + 16.dp)
            .graphicsLayer { alpha = if (enabled) 1f else 0.45f }
            .semantics {
                contentDescription = spoken
                stateDescription = valueText
            }
            .pointerInput(range, logarithmic) {
                detectTapGestures(
                    onDoubleTap = { if (latestEnabled) latestChange(default) },
                    onLongPress = { if (latestEnabled) onLongPress?.invoke() },
                )
            }
            .pointerInput(range, logarithmic) {
                var current = 0f
                var lastAngle = 0.0
                detectDragGestures(
                    onDragEnd = { held = false; latestHeld?.invoke(false) },
                    onDragCancel = { held = false; latestHeld?.invoke(false) },
                    onDragStart = { start ->
                        held = true
                        latestHeld?.invoke(true)
                        current = toFraction(latestValue)
                        lastAngle = atan2(
                            (start.y - size.height / 2f).toDouble(),
                            (start.x - size.width / 2f).toDouble(),
                        )
                    },
                ) { change, _ ->
                    if (!latestEnabled) return@detectDragGestures
                    change.consume()
                    val angle = atan2(
                        (change.position.y - size.height / 2f).toDouble(),
                        (change.position.x - size.width / 2f).toDouble(),
                    )
                    var delta = angle - lastAngle
                    if (delta > PI) delta -= 2 * PI
                    if (delta < -PI) delta += 2 * PI
                    lastAngle = angle
                    // Across the very middle the angle says nothing: the
                    // smallest slip there is half a turn.
                    val reach = hypot(change.position.x - size.width / 2f, change.position.y - size.height / 2f)
                    if (reach < size.width * 0.1f) return@detectDragGestures
                    // 270 degrees of travel from empty to full, as on the reference.
                    current = (current + (delta / (1.5 * PI)).toFloat()).coerceIn(0f, 1f)
                    latestChange(fromFraction(current))
                }
            },
    ) {
        val fraction = shown()
        val pad = 8.dp.toPx()
        val radius = (size.minDimension - pad * 2) / 2f
        // Squeezed to nothing by its slot: a gradient of no size is a crash.
        if (radius <= 1f) return@Canvas
        val centre = Offset(size.width / 2f, size.height / 2f)
        // Arc just outside the body.
        // A circle about the knob's centre: sized from the slot, it came out
        // oval wherever the slot is wider than the knob.
        val arcRadius = radius + 3.dp.toPx()
        val arcSize = Size(arcRadius * 2, arcRadius * 2)
        val arcTopLeft = Offset(centre.x - arcRadius, centre.y - arcRadius)
        val startAngle = 135f
        // It stands a little over the page.
        val under = Offset(centre.x, centre.y + radius * 0.07f)
        drawCircle(
            Brush.radialGradient(0.80f to Color.Black.copy(alpha = if (PawsTheme.light) 0.16f else 0.42f), 1f to Color.Transparent, center = under, radius = radius * 1.12f),
            radius = radius * 1.12f, center = under,
        )
        // The whole way it can be turned, seen before it is.
        drawArc(PawsColors.Rail, startAngle, 270f, false, arcTopLeft, arcSize, style = Stroke(3.dp.toPx(), cap = StrokeCap.Round))
        val (from, sweep) = if (bipolar) {
            val mid = 270f
            val at = startAngle + 270f * fraction
            if (at >= mid) mid to (at - mid) else at to (mid - at)
        } else {
            startAngle to 270f * fraction
        }
        if (sweep > 0.5f) {
            val colour = arcColour ?: pawsArcColour(fraction)
            drawArc(
                color = colour.copy(alpha = 0.28f),
                startAngle = from,
                sweepAngle = sweep,
                useCenter = false,
                topLeft = arcTopLeft,
                size = arcSize,
                style = Stroke(width = 7.dp.toPx(), cap = StrokeCap.Round),
            )
            drawArc(
                color = colour,
                startAngle = from,
                sweepAngle = sweep,
                useCenter = false,
                topLeft = arcTopLeft,
                size = arcSize,
                style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round),
            )
        }
        val body = radius - 1.5.dp.toPx()
        drawCircle(Brush.verticalGradient(listOf(PawsColors.KnobTop, PawsColors.KnobFoot), centre.y - body, centre.y + body), body, centre)
        val edge = pawsTone(Color.White)
        drawCircle(
            Brush.verticalGradient(listOf(edge.copy(alpha = if (PawsTheme.light) 0.08f else 0.34f), edge.copy(alpha = if (PawsTheme.light) 0.16f else 0.05f)), centre.y - body, centre.y + body),
            body, centre, style = Stroke(1.dp.toPx()),
        )
        val dish = body * 0.80f
        drawCircle(Brush.verticalGradient(listOf(PawsColors.DishTop, PawsColors.DishFoot), centre.y - dish, centre.y + dish), dish, centre)
        // The pointer: a short white stroke just inside the rim.
        val a = Math.toRadians((startAngle + 270f * fraction).toDouble())
        val outer = radius - radius * 0.26f
        val inner = radius - radius * 0.46f
        drawLine(
            color = pawsTone(Color(0xFFE8E8E8)),
            start = Offset(centre.x + (cos(a) * inner).toFloat(), centre.y + (sin(a) * inner).toFloat()),
            end = Offset(centre.x + (cos(a) * outer).toFloat(), centre.y + (sin(a) * outer).toFloat()),
            strokeWidth = 3.5.dp.toPx(),
            cap = StrokeCap.Round,
        )
    }
}

/**
 * One vertical fader: dashed limit marks top and bottom, a thin track, the
 * green level from the handle down, and the rounded handle with its bar.
 * Dragged vertically only, so a row of them still scrolls sideways.
 */
@Composable
internal fun PawsFader(
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    /** Null: no colour bar. Unspecified: the app's own colour. */
    fill: Color? = Color.Unspecified,
    enabled: Boolean = true,
    default: Float = 0f,
    description: String = "",
    onLongPress: (() -> Unit)? = null,
    /** Where the colour bar starts, as a share of the track from the bottom (Poweramp's holeColorStartPoint). */
    fillStart: Float = 0f,
) {
    val spoken = audioText(description)
    val latestValue by rememberUpdatedState(value)
    val latestChange by rememberUpdatedState(onValueChange)
    val latestEnabled by rememberUpdatedState(enabled)
    var pressed by remember { mutableStateOf(false) }
    val span = range.endInclusive - range.start
    fun fractionOf(v: Float) = ((v - range.start) / span).coerceIn(0f, 1f)
    fun valueOf(f: Float) = range.start + f.coerceIn(0f, 1f) * span
    val shown = rememberPawsGlide(fractionOf(value), pressed)
    Canvas(
        modifier = modifier
            .semantics {
                contentDescription = spoken
                stateDescription = String.format(Locale.US, "%.1f", value)
            }
            .pointerInput(range) {
                // Poweramp (LinearKnob): a tap on the track above or below the
                // thumb steps the value 1/20 of the range towards the tap.
                detectTapGestures(
                    onTap = { pos ->
                        if (!latestEnabled) return@detectTapGestures
                        val g = PawsFaderGeometry(size.height.toFloat(), this, fractionOf(latestValue))
                        val f = fractionOf(latestValue)
                        val next = when {
                            pos.y < g.thumbTop -> Math.round((f + 0.05f) * 20f) / 20f
                            pos.y > g.thumbTop + g.thumbH -> Math.round((f - 0.05f) * 20f) / 20f
                            else -> return@detectTapGestures
                        }
                        latestChange(valueOf(next))
                    },
                    onDoubleTap = { if (latestEnabled) latestChange(default) },
                    onLongPress = { if (latestEnabled) onLongPress?.invoke() },
                )
            }
            .pointerInput(range) {
                // Dragged up or down from anywhere on the track, relative to where
                // the finger landed, so the value never jumps. Grabbing used to be
                // judged where the finger was after the touch slop: a quick drag
                // had already left the thumb and was ignored.
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    if (!latestEnabled) return@awaitEachGesture
                    var startY = 0f
                    val first = awaitVerticalTouchSlopOrCancellation(down.id) { change, overSlop ->
                        change.consume()
                        startY = change.position.y - overSlop
                    } ?: return@awaitEachGesture
                    val startFraction = fractionOf(latestValue)
                    val g = PawsFaderGeometry(size.height.toFloat(), this, startFraction)
                    val travel = (g.full - g.thumbH).coerceAtLeast(1f)
                    fun follow(y: Float) = latestChange(valueOf(startFraction + (startY - y) / travel))
                    pressed = true
                    try {
                        follow(first.position.y)
                        verticalDrag(first.id) { change ->
                            change.consume()
                            follow(change.position.y)
                        }
                    } finally {
                        pressed = false
                    }
                }
            },
    ) {
        val fraction = shown()
        val g = PawsFaderGeometry(size.height, this, fraction)
        val cx = size.width / 2f
        // Dashed marks: the thumb's top limit, the middle and its bottom limit.
        val stroke = 1.dp.toPx()
        // One quiet tick at 0 dB either side; the old top and bottom dashes
        // were noise on a row of nine faders (2026-12-15 redesign).
        val zeroY = g.pad + g.full / 2f
        listOf(-11f, 7f).forEach { from ->
            val x0 = cx + from.dp.toPx()
            drawLine(PawsFaderColours.Lines13, Offset(x0, zeroY), Offset(x0 + 4.dp.toPx(), zeroY), strokeWidth = stroke)
        }
        // The hole (track).
        val holeW = 4.dp.toPx()
        val holeTop = g.pad + g.thumbH / 2f
        val holeBottom = g.pad + g.full - g.thumbH / 2f
        val holeColour = when {
            !enabled -> PawsFaderColours.HoleDisabled
            pressed -> PawsFaderColours.HolePressed
            else -> PawsFaderColours.Hole
        }
        drawRoundRect(
            holeColour,
            topLeft = Offset(cx - holeW / 2f, holeTop),
            size = Size(holeW, (holeBottom - holeTop).coerceAtLeast(0f)),
            cornerRadius = CornerRadius(3.dp.toPx()),
        )
        // The colour bar, from the value down to its start point, with the
        // same colour as a soft glow behind it.
        if (fill != null && enabled) {
            val colour = if (fill == Color.Unspecified) pawsHiliteColour(fraction, pressed) else fill
            val barW = 4.dp.toPx()
            // From the thumb's centre, which is where the value is read.
            val from = g.thumbCentre
            val to = holeBottom - fillStart * (holeBottom - holeTop)
            val top = minOf(from, to)
            val bottom = maxOf(from, to)
            if (bottom - top > 0.5f) {
                drawIntoCanvas { canvas ->
                    val paint = android.graphics.Paint().apply {
                        isAntiAlias = true
                        color = colour.toArgb()
                        setShadowLayer(PAWS_HOLE_GLOW.toPx(), 0f, 0f, colour.toArgb())
                    }
                    canvas.nativeCanvas.drawRoundRect(
                        cx - barW / 2f, top, cx + barW / 2f, bottom,
                        barW, barW, paint,
                    )
                }
            }
        }
        // The thumb: a 20 x 34 dp capsule with a short indicator bar.
        val thumbLeft = cx - g.thumbW / 2f
        val radius = g.thumbW / 2f
        // Over the page, and lit from above as the knobs are.
        for (step in 3 downTo 1) {
            val out = step * 1.2.dp.toPx()
            drawRoundRect(
                Color.Black.copy(alpha = if (PawsTheme.light) 0.035f else 0.09f),
                topLeft = Offset(thumbLeft - out, g.thumbTop - out + 2.dp.toPx()),
                size = Size(g.thumbW + out * 2, g.thumbH + out * 2),
                cornerRadius = CornerRadius(radius + out),
            )
        }
        drawRoundRect(
            Brush.verticalGradient(listOf(PawsColors.KnobTop, PawsColors.KnobFoot), g.thumbTop, g.thumbTop + g.thumbH),
            topLeft = Offset(thumbLeft, g.thumbTop),
            size = Size(g.thumbW, g.thumbH),
            cornerRadius = CornerRadius(radius),
        )
        val edgeW = if (pressed) 2.dp.toPx() else 1.dp.toPx()
        val edge = when {
            !enabled -> PawsFaderColours.ThumbDisabled
            pressed -> PawsFaderColours.ThumbPressed
            else -> PawsFaderColours.ThumbEdge
        }
        drawRoundRect(
            edge,
            topLeft = Offset(thumbLeft + edgeW / 2f, g.thumbTop + edgeW / 2f),
            size = Size(g.thumbW - edgeW, g.thumbH - edgeW),
            cornerRadius = CornerRadius(radius - edgeW / 2f),
            style = Stroke(edgeW),
        )
        val indicator = when {
            !enabled -> PawsFaderColours.IndicatorDisabled
            pressed -> PawsFaderColours.IndicatorPressed
            else -> PawsFaderColours.Indicator
        }
        drawRoundRect(
            indicator,
            topLeft = Offset(thumbLeft + 6.dp.toPx(), g.thumbCentre - 1.dp.toPx()),
            size = Size(g.thumbW - 12.dp.toPx(), 2.dp.toPx()),
            cornerRadius = CornerRadius(1.dp.toPx()),
        )
    }
}

/** 2 dp padding, a 20 x 34 dp thumb travelling the rest. */
private class PawsFaderGeometry(height: Float, density: androidx.compose.ui.unit.Density, fraction: Float) {
    val pad = with(density) { 2.dp.toPx() }
    val full = (height - pad * 2f).coerceAtLeast(1f)
    val thumbW = with(density) { 20.dp.toPx() }
    val thumbH = with(density) { 34.dp.toPx() }.coerceAtMost(full)
    val thumbTop = pad + (1f - fraction) * (full - thumbH)
    val thumbCentre = thumbTop + thumbH / 2f
}

/** Poweramp's Black theme colours for the EQ faders (styles.xml, ActivityTheme_Black). */
private object PawsFaderColours {
    val Lines13 get() = pawsTone(Color(0xFF5A5A5A))
    val Hole get() = PawsColors.Rail
    val HolePressed get() = pawsTone(Color(0x59FFFFFF))
    val HoleDisabled get() = pawsTone(Color(0x14FFFFFF))
    val ThumbEdge get() = pawsTone(Color(0x38FFFFFF))
    val ThumbPressed get() = pawsTone(Color(0xFFFFFFFF))
    val ThumbDisabled get() = pawsTone(Color(0x1FFFFFFF))
    val Indicator get() = pawsTone(Color(0xFFCCCCCC))
    val IndicatorPressed get() = pawsTone(Color(0xFFFFFFFF))
    val IndicatorDisabled get() = pawsTone(Color(0xFF777777))
}

private val PAWS_HOLE_GLOW = 3.dp

/** A rounded toggle: the app's accent when on, as its switches are, quiet when off. */
@Composable
internal fun PawsTogglePill(
    label: String,
    on: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    width: Dp = 72.dp,
    enabled: Boolean = true,
) {
    val fill by androidx.compose.animation.animateColorAsState(if (on) PawsColors.Accent else PawsColors.PillOff, tween(160), label = "pill")
    Box(
        modifier = modifier
            .width(width)
            .height(36.dp)
            .graphicsLayer { alpha = if (enabled) 1f else 0.45f }
            .clip(CircleShape)
            .background(fill)
            .border(0.5.dp, PawsColors.Edge, CircleShape)
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            audioText(label),
            style = PawsLabel.copy(
                fontSize = 14.sp,
                color = if (on) Color.White else PawsColors.TextDim,
            ),
            maxLines = 1,
        )
    }
}

/** The action pill (Preset, Save, Reset…). */
@Composable
internal fun PawsOutlinePill(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onLongClick: (() -> Unit)? = null,
) {
    Box(
        modifier = modifier
            .height(36.dp)
            .clip(CircleShape)
            .background(PawsColors.Bar)
            .border(0.5.dp, PawsColors.Edge, CircleShape)
            .pointerInput(enabled, onLongClick) {
                detectTapGestures(
                    onTap = { if (enabled) onClick() },
                    onLongPress = { if (enabled) onLongClick?.invoke() },
                )
            }
            .padding(horizontal = if (androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp < 340) 7.dp else 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            audioText(label),
            style = PawsLabel.copy(fontSize = 14.sp, color = if (enabled) PawsColors.Text else PawsColors.TextOff),
            maxLines = 1,
            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
        )
    }
}

/** A label and its value, stacked: "Bass / 0%". */
@Composable
internal fun PawsCaption(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    align: Alignment.Horizontal = Alignment.CenterHorizontally,
    /** Ten bands side by side: one size down, never wrapped. */
    compact: Boolean = false,
    onLongPress: (() -> Unit)? = null,
) {
    Column(
        modifier = modifier.then(
            if (onLongPress == null) Modifier
            else Modifier.pointerInput(Unit) { detectTapGestures(onLongPress = { onLongPress() }) },
        ),
        horizontalAlignment = align,
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Text(audioText(label), style = if (compact) PawsLabel.copy(fontSize = 12.sp) else PawsLabel, maxLines = 1, softWrap = false)
        Text(value, style = if (compact) PawsValue.copy(fontSize = 11.sp) else PawsValue, maxLines = 1, softWrap = false)
    }
}

/** The black tag Poweramp prints under a band card's knobs: "Q / 7.98". */
@Composable
internal fun PawsTag(label: String, value: String, modifier: Modifier = Modifier, onLongPress: (() -> Unit)? = null) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(pawsTone(Color(0xE6000000)))
            .then(
                if (onLongPress == null) Modifier
                else Modifier.pointerInput(Unit) { detectTapGestures(onLongPress = { onLongPress() }) },
            )
            .padding(horizontal = 10.dp, vertical = 3.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(audioText(label), style = PawsLabel.copy(fontSize = 13.sp))
        Text(value, style = PawsValue.copy(color = pawsTone(Color(0xFFDDDDDD)), fontSize = 12.sp))
    }
}

/** Typed entry for any control ("Long press value to edit"). */
@Composable
internal fun PawsValueDialog(
    title: String,
    initial: String,
    hint: String,
    onDismiss: () -> Unit,
    onValue: (Float) -> Unit,
) {
    var text by remember(initial) { mutableStateOf(initial) }
    val parsed = text.trim().replace(',', '.').let { raw ->
        val k = raw.endsWith("k", ignoreCase = true)
        raw.removeSuffix("k").removeSuffix("K").removeSuffix("%").removeSuffix("x").toFloatOrNull()
            ?.let { if (k) it * 1000f else it }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = pawsTone(Color(0xFF1E1E1E)),
        titleContentColor = PawsColors.Text,
        textContentColor = PawsColors.TextDim,
        title = { Text(audioText(title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                )
                Text(audioText(hint))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(audioText("Cancel")) } },
        confirmButton = {
            TextButton(enabled = parsed != null, onClick = { parsed?.let(onValue); onDismiss() }) { Text(audioText("OK")) }
        },
    )
}

/** Icons of the three page tabs, drawn as on the reference rather than taken from a set. */
@Composable
internal fun PawsTabIcon(
    page: PowerampEqPage,
    selected: Boolean,
    modifier: Modifier = Modifier,
    iconSize: Dp = 30.dp,
    colour: Color = if (selected) pawsTone(Color.White) else pawsTone(Color(0xFF8A8A8A)),
) {
    // What is cut out of a picture is cut out of it, whatever it stands on.
    Canvas(modifier.size(iconSize).graphicsLayer { compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen }) {
        val clear = androidx.compose.ui.graphics.BlendMode.Clear
        val w = size.width
        val h = size.height
        when (page) {
            PowerampEqPage.EQUALIZER -> {
                val xs = listOf(0.2f, 0.4f, 0.6f, 0.8f)
                val knobs = listOf(0.62f, 0.35f, 0.55f, 0.3f)
                xs.forEachIndexed { i, fx ->
                    val x = w * fx
                    drawLine(colour, Offset(x, h * 0.08f), Offset(x, h * 0.92f), strokeWidth = 2.4.dp.toPx(), cap = StrokeCap.Round)
                    drawRoundRect(
                        colour,
                        topLeft = Offset(x - w * 0.085f, h * knobs[i] - h * 0.1f),
                        size = Size(w * 0.17f, h * 0.2f),
                        cornerRadius = CornerRadius(2.dp.toPx()),
                    )
                }
            }
            PowerampEqPage.MSEB -> {
                val ys = listOf(0.25f, 0.5f, 0.75f)
                val dots = listOf(0.65f, 0.35f, 0.55f)
                ys.forEachIndexed { i, fy ->
                    val y = h * fy
                    drawLine(colour, Offset(w * 0.06f, y), Offset(w * 0.94f, y), strokeWidth = 2.4.dp.toPx(), cap = StrokeCap.Round)
                    drawCircle(colour, radius = w * 0.1f, center = Offset(w * dots[i], y))
                }
            }
            PowerampEqPage.PLAYBACK -> {
                drawCircle(colour, radius = w * 0.46f)
                val a = Math.toRadians(-50.0)
                val c = Offset(w / 2f, h / 2f)
                drawLine(
                    Color.Black,
                    Offset(c.x + (cos(a) * w * 0.14f).toFloat(), c.y + (sin(a) * w * 0.14f).toFloat()),
                    Offset(c.x + (cos(a) * w * 0.32f).toFloat(), c.y + (sin(a) * w * 0.32f).toFloat()),
                    strokeWidth = 3.dp.toPx(),
                    cap = StrokeCap.Round,
                    blendMode = clear,
                )
            }
            PowerampEqPage.REVERB -> {
                drawRoundRect(colour, topLeft = Offset(0f, h * 0.12f), size = Size(w, h * 0.76f), cornerRadius = CornerRadius(5.dp.toPx()))
                val c = Offset(w / 2f, h / 2f)
                val bg = Color.Black
                drawCircle(bg, radius = w * 0.11f, center = c, style = Stroke(2.4.dp.toPx()), blendMode = clear)
                listOf(0.22f, 0.33f).forEach { r ->
                    drawArc(bg, 140f, 80f, false, Offset(c.x - w * r, c.y - w * r), Size(w * r * 2, w * r * 2), style = Stroke(2.2.dp.toPx(), cap = StrokeCap.Round), blendMode = clear)
                    drawArc(bg, -40f, 80f, false, Offset(c.x - w * r, c.y - w * r), Size(w * r * 2, w * r * 2), style = Stroke(2.2.dp.toPx(), cap = StrokeCap.Round), blendMode = clear)
                }
            }
        }
    }
}

/** Filter-shape glyph for a parametric band's shape pill. */
@Composable
internal fun PawsShapeIcon(shape: PowerampFilterShape, modifier: Modifier = Modifier, colour: Color = Color.White) {
    Canvas(modifier.size(width = 34.dp, height = 20.dp)) {
        val w = size.width
        val h = size.height
        val stroke = Stroke(2.2.dp.toPx(), cap = StrokeCap.Round)
        val p = androidx.compose.ui.graphics.Path()
        val base = h * 0.85f
        val high = h * 0.15f
        when (shape) {
            PowerampFilterShape.PEAK -> {
                p.moveTo(0f, base); p.lineTo(w * 0.3f, base)
                p.cubicTo(w * 0.4f, base, w * 0.4f, high, w * 0.5f, high)
                p.cubicTo(w * 0.6f, high, w * 0.6f, base, w * 0.7f, base); p.lineTo(w, base)
            }
            PowerampFilterShape.LOW_SHELF -> {
                p.moveTo(0f, high); p.lineTo(w * 0.3f, high)
                p.cubicTo(w * 0.5f, high, w * 0.5f, base, w * 0.7f, base); p.lineTo(w, base)
            }
            PowerampFilterShape.HIGH_SHELF -> {
                p.moveTo(0f, base); p.lineTo(w * 0.3f, base)
                p.cubicTo(w * 0.5f, base, w * 0.5f, high, w * 0.7f, high); p.lineTo(w, high)
            }
            PowerampFilterShape.LOW_PASS -> {
                p.moveTo(0f, high); p.lineTo(w * 0.5f, high)
                p.cubicTo(w * 0.7f, high, w * 0.75f, base, w * 0.85f, h)
            }
            PowerampFilterShape.HIGH_PASS -> {
                p.moveTo(w * 0.15f, h); p.cubicTo(w * 0.25f, base, w * 0.3f, high, w * 0.5f, high)
                p.lineTo(w, high)
            }
            PowerampFilterShape.NOTCH -> {
                p.moveTo(0f, high); p.lineTo(w * 0.35f, high)
                p.cubicTo(w * 0.45f, high, w * 0.47f, h, w * 0.5f, h)
                p.cubicTo(w * 0.53f, h, w * 0.55f, high, w * 0.65f, high); p.lineTo(w, high)
            }
            PowerampFilterShape.BAND_PASS -> {
                p.moveTo(w * 0.1f, h); p.cubicTo(w * 0.35f, h, w * 0.4f, high, w * 0.5f, high)
                p.cubicTo(w * 0.6f, high, w * 0.65f, h, w * 0.9f, h)
            }
        }
        drawPath(p, colour, style = stroke)
    }
}

/**
 * Poweramp's band label (za0.m3678): over 9.5 kHz to the nearest 0.5K,
 * 951 Hz..9.5 kHz to the nearest 0.1K, 196..950 Hz to 10 Hz, 96..195 Hz to
 * 5 Hz, below that the whole number. So 996 Hz reads "1K" and 124 Hz "125".
 */
internal fun pawsFrequencyLabel(hz: Float): String {
    var i = Math.round(hz)
    fun k(step: Float): String {
        val m = Math.round(i / (1000f * step)) * step
        return if (Math.round(i / 1000f).toFloat() == m) {
            String.format(Locale.US, "%.0fK", m)
        } else {
            String.format(Locale.US, "%.1fK", m)
        }
    }
    if (i > 9500) return k(0.5f)
    if (i <= 950) {
        if (i > 195) i = Math.round(i / 10f) * 10
        if (i > 95) i = Math.round(i / 5f) * 5
        return i.toString()
    }
    return k(0.1f)
}

internal fun pawsFrequencyValue(hz: Float): String = when {
    hz >= 10_000f -> String.format(Locale.US, "%.1fK", hz / 1000f)
    hz >= 1000f -> String.format(Locale.US, "%.2fK", hz / 1000f)
    else -> hz.toInt().toString()
}

internal fun pawsDb(db: Float): String = String.format(Locale.US, "%.1f", db)



/** Band gain caption per Settings › Equalizer › Equalizer Values. */
internal fun pawsBandValue(
    db: Float,
    maxDb: Float,
    labels: com.music.bitchord.ui.audiophile.EqValueLabels,
): String = when (labels) {
    com.music.bitchord.ui.audiophile.EqValueLabels.HIDDEN -> ""
    com.music.bitchord.ui.audiophile.EqValueLabels.DB -> pawsDb(db)
    com.music.bitchord.ui.audiophile.EqValueLabels.PERCENT ->
        "${Math.round(db / maxDb.coerceAtLeast(1f) * 100f)}%"
}

/** Bass/Treble caption per Settings › Equalizer › Tone Values (full travel = 12.5 dB). */
internal fun pawsToneValue(
    fraction: Float,
    labels: com.music.bitchord.ui.audiophile.EqValueLabels,
): String = when (labels) {
    com.music.bitchord.ui.audiophile.EqValueLabels.HIDDEN -> ""
    com.music.bitchord.ui.audiophile.EqValueLabels.DB ->
        pawsDb(fraction * 12.5f)
    com.music.bitchord.ui.audiophile.EqValueLabels.PERCENT -> "${Math.round(fraction * 100f)}%"
}

/**
 * Poweramp's value spectrum, measured from its EQ: blue at the bottom of a
 * range, teal, green in the middle, then yellow, orange and red at the top.
 */
internal fun pawsSpectrum(fraction: Float): Color = pawsHiliteColour(fraction)

/** Value-coloured knob arc: green at the start of travel, yellow, then red at the end. */
internal fun pawsArcColour(fraction: Float): Color = pawsSpectrum(fraction)

/**
 * Poweramp's "colourful" highlight (EqKnobsHiliteColorful): the colour is a
 * straight HSV blend from blue #0000FF at the bottom of the range to red
 * #FF0000 at the top, so 0 dB is pure green. Pressed blends #8888FF..#FF8888.
 */
internal fun pawsHiliteColour(fraction: Float, pressed: Boolean = false): Color {
    val f = fraction.coerceIn(0f, 1f)
    val hue = 240f * (1f - f)
    val sat = if (pressed) 0.46666667f else 1f
    return Color(android.graphics.Color.HSVToColor(floatArrayOf(hue, sat, 1f)))
}
