package com.music.bitchord.ui.reference

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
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
import java.util.Locale
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

/**
 * The look of Poweramp's equalizer screen, measured from the reference
 * recording: black page, near-black panels, green faders, white pills.
 */
internal object PawsColors {
    val Page = Color(0xFF000000)
    val Bar = Color(0xFF1B1B1B)
    val Panel = Color(0xFF151515)
    val PillOn = Color(0xFF262626)
    val PillOff = Color(0xFF101010)
    val Outline = Color(0xFFE6E6E6)
    val Text = Color(0xFFFFFFFF)
    val TextDim = Color(0xFFA8A8A8)
    val TextOff = Color(0xFF6A6A6A)
    val Track = Color(0xFF555555)
    val Tick = Color(0xFF6A6A6A)
    val Thumb = Color(0xFF262626)
    val ThumbEdge = Color(0xFF454545)
    val Green = Color(0xFF22E522)
    val KnobBody = Color(0xFF242424)
    val KnobEdge = Color(0xFF4A4A4A)
    val Teal = Color(0xFF22E0B0)
    val Volume = Color(0xFFFF1A1A)

    /** Band card colours of the parametric page, in the order Poweramp hands them out. */
    val Cards = listOf(
        Color(0xFF1FA83C),
        Color(0xFFA2A238),
        Color(0xFF1C2BB0),
        Color(0xFF8D18AF),
        Color(0xFF8A1010),
        Color(0xFF8C8C8C),
        Color(0xFF0E8A8A),
        Color(0xFFB0651C),
    )
}

internal val PawsLabel = TextStyle(color = PawsColors.Text, fontSize = 14.sp, fontWeight = FontWeight.Bold)
internal val PawsValue = TextStyle(color = PawsColors.TextDim, fontSize = 13.sp, fontWeight = FontWeight.Medium)

/** Value-coloured knob arc: green at the start of travel, yellow, then red at the end. */
internal fun pawsArcColour(fraction: Float): Color = pawsSpectrum(fraction)

/**
 * Poweramp's value spectrum, measured from its EQ: blue at the bottom of a
 * range, teal, green in the middle, then yellow, orange and red at the top.
 */
internal fun pawsSpectrum(fraction: Float): Color = pawsHiliteColour(fraction)

/** A band's colour for its gain: green at 0 dB, warm for boosts, cool for cuts. */
internal fun pawsGainColour(db: Float, maxDb: Float): Color =
    pawsSpectrum(0.5f + 0.5f * (db / maxDb.coerceAtLeast(0.1f)))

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
    arcColour: Color? = null,
    enabled: Boolean = true,
    description: String = "",
    valueText: String = "",
    onLongPress: (() -> Unit)? = null,
) {
    val latestValue by rememberUpdatedState(value)
    val latestChange by rememberUpdatedState(onValueChange)
    val latestEnabled by rememberUpdatedState(enabled)
    fun toFraction(v: Float): Float = if (logarithmic) {
        ((ln(v) - ln(range.start)) / (ln(range.endInclusive) - ln(range.start))).coerceIn(0f, 1f)
    } else {
        ((v - range.start) / (range.endInclusive - range.start)).coerceIn(0f, 1f)
    }
    fun fromFraction(f: Float): Float = if (logarithmic) {
        (range.start * (range.endInclusive / range.start).pow(f.coerceIn(0f, 1f)))
    } else {
        range.start + (range.endInclusive - range.start) * f.coerceIn(0f, 1f)
    }
    val fraction = toFraction(value)
    Canvas(
        modifier = modifier
            .size(diameter + 16.dp)
            .graphicsLayer { alpha = if (enabled) 1f else 0.45f }
            .semantics {
                contentDescription = description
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
                    onDragStart = { start ->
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
                    // 270 degrees of travel from empty to full, as on the reference.
                    current = (current + (delta / (1.5 * PI)).toFloat()).coerceIn(0f, 1f)
                    latestChange(fromFraction(current))
                }
            },
    ) {
        val pad = 8.dp.toPx()
        val radius = (size.minDimension - pad * 2) / 2f
        val centre = Offset(size.width / 2f, size.height / 2f)
        // Arc just outside the body.
        val arcInset = pad - 3.dp.toPx()
        val arcSize = Size(size.width - arcInset * 2, size.height - arcInset * 2)
        val arcTopLeft = Offset(arcInset, arcInset)
        val startAngle = 135f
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
        drawCircle(
            brush = Brush.radialGradient(
                listOf(Color(0xFF2C2C2C), PawsColors.KnobBody),
                center = centre,
                radius = radius,
            ),
            radius = radius,
            center = centre,
        )
        drawCircle(PawsColors.KnobEdge, radius = radius, center = centre, style = Stroke(1.5.dp.toPx()))
        // The pointer: a short white stroke just inside the rim.
        val a = Math.toRadians((startAngle + 270f * fraction).toDouble())
        val outer = radius - radius * 0.14f
        val inner = radius - radius * 0.30f
        drawLine(
            color = Color(0xFFE8E8E8),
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
    /** Null: no colour bar. Unspecified: Poweramp's blue-to-red colour for the value. */
    fill: Color? = Color.Unspecified,
    enabled: Boolean = true,
    default: Float = 0f,
    description: String = "",
    onLongPress: (() -> Unit)? = null,
    /** Where the colour bar starts, as a share of the track from the bottom (Poweramp's holeColorStartPoint). */
    fillStart: Float = 0f,
) {
    val latestValue by rememberUpdatedState(value)
    val latestChange by rememberUpdatedState(onValueChange)
    val latestEnabled by rememberUpdatedState(enabled)
    var pressed by remember { mutableStateOf(false) }
    val span = range.endInclusive - range.start
    fun fractionOf(v: Float) = ((v - range.start) / span).coerceIn(0f, 1f)
    fun valueOf(f: Float) = range.start + f.coerceIn(0f, 1f) * span
    Canvas(
        modifier = modifier
            .semantics {
                contentDescription = description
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
                // Only the thumb drags, relative to where it was grabbed; a drag
                // elsewhere on the track is left alone, as in Poweramp.
                var startFraction = 0f
                var startY = 0f
                var grabbed = false
                detectVerticalDragGestures(
                    onDragStart = { pos ->
                        val g = PawsFaderGeometry(size.height.toFloat(), this, fractionOf(latestValue))
                        val reach = maxOf(g.thumbH, PAWS_THUMB_MIN_TOUCH.toPx()) / 2f
                        grabbed = latestEnabled && kotlin.math.abs(pos.y - g.thumbCentre) <= reach
                        startFraction = fractionOf(latestValue)
                        startY = pos.y
                        pressed = grabbed
                    },
                    onDragEnd = { pressed = false; grabbed = false },
                    onDragCancel = { pressed = false; grabbed = false },
                ) { change, _ ->
                    if (!grabbed) return@detectVerticalDragGestures
                    change.consume()
                    val g = PawsFaderGeometry(size.height.toFloat(), this, startFraction)
                    val travel = g.full - g.thumbH
                    if (travel <= 0f) return@detectVerticalDragGestures
                    val f = startFraction + (startY - change.position.y) / travel
                    latestChange(valueOf(f))
                }
            },
    ) {
        val fraction = fractionOf(value)
        val g = PawsFaderGeometry(size.height, this, fraction)
        val cx = size.width / 2f
        // Dashed marks: the thumb's top limit, the middle and its bottom limit.
        val stroke = 1.dp.toPx()
        listOf(
            g.pad + g.thumbH / 2f to PawsFaderColours.Lines13,
            g.pad + g.full / 2f to PawsFaderColours.Lines2,
            g.pad + g.full - g.thumbH / 2f to PawsFaderColours.Lines13,
        ).forEach { (y, colour) ->
            listOf(-12f, 9f).forEach { from ->
                val x0 = cx + from.dp.toPx()
                drawLine(colour, Offset(x0, y), Offset(x0 + 3.dp.toPx(), y), strokeWidth = stroke)
            }
        }
        // The hole (track).
        val holeW = 3.dp.toPx()
        val holeTop = g.pad + 20.dp.toPx()
        val holeBottom = g.pad + g.full - 20.dp.toPx()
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
            val barW = 2.5.dp.toPx()
            val from = g.pad + (1f - fraction) * g.full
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
        // The thumb: 24 x 48 dp, rounded, with a short indicator bar.
        val thumbLeft = cx - g.thumbW / 2f
        val radius = minOf(16.dp.toPx(), g.thumbW / 2f)
        drawRoundRect(
            PawsFaderColours.ThumbBg,
            topLeft = Offset(thumbLeft, g.thumbTop),
            size = Size(g.thumbW, g.thumbH),
            cornerRadius = CornerRadius(radius),
        )
        val edgeW = if (pressed) 3.5.dp.toPx() else 2.dp.toPx()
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
            topLeft = Offset(thumbLeft + 7.5.dp.toPx(), g.thumbTop + 23.dp.toPx()),
            size = Size(g.thumbW - 15.dp.toPx(), g.thumbH - 46.dp.toPx()),
            cornerRadius = CornerRadius(2.dp.toPx()),
        )
    }
}

/** LinearKnob's layout: 2 dp padding, a 24 x 48 dp thumb travelling the rest. */
private class PawsFaderGeometry(height: Float, density: androidx.compose.ui.unit.Density, fraction: Float) {
    val pad = with(density) { 2.dp.toPx() }
    val full = (height - pad * 2f).coerceAtLeast(1f)
    val thumbW = with(density) { 24.dp.toPx() }
    val thumbH = with(density) { 48.dp.toPx() }.coerceAtMost(full)
    val thumbTop = pad + (1f - fraction) * (full - thumbH)
    val thumbCentre = thumbTop + thumbH / 2f
}

/** Poweramp's Black theme colours for the EQ faders (styles.xml, ActivityTheme_Black). */
private object PawsFaderColours {
    val Lines13 = Color(0xFFAAAAAA)
    val Lines2 = Color(0xFF333333)
    val Hole = Color(0xFF555555)
    val HolePressed = Color(0xFFCCCCCC)
    val HoleDisabled = Color(0x77444444)
    val ThumbBg = Color(0xFF222222)
    val ThumbEdge = Color(0xFF484848)
    val ThumbPressed = Color(0xFFFFFFFF)
    val ThumbDisabled = Color(0x77444444)
    val Indicator = Color(0xFFCCCCCC)
    val IndicatorPressed = Color(0xFFFFFFFF)
    val IndicatorDisabled = Color(0xFF333333)
}

private val PAWS_HOLE_GLOW = 6.dp
private val PAWS_THUMB_MIN_TOUCH = 48.dp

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

/** Poweramp's rounded toggle pill: filled when on, dim when off. */
@Composable
internal fun PawsTogglePill(
    label: String,
    on: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    width: Dp = 72.dp,
    enabled: Boolean = true,
) {
    Box(
        modifier = modifier
            .width(width)
            .height(36.dp)
            .clip(CircleShape)
            .background(if (on) PawsColors.PillOn else PawsColors.PillOff)
            .then(if (on) Modifier else Modifier.border(1.dp, Color(0xFF2E2E2E), CircleShape))
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            style = PawsLabel.copy(
                fontSize = 16.sp,
                color = if (on) PawsColors.Text else PawsColors.TextOff,
            ),
        )
    }
}

/** The white-outlined action pill (Preset, Save, Reset…). */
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
            .border(1.5.dp, if (enabled) PawsColors.Outline else PawsColors.TextOff, CircleShape)
            .pointerInput(enabled, onLongClick) {
                detectTapGestures(
                    onTap = { if (enabled) onClick() },
                    onLongPress = { if (enabled) onLongClick?.invoke() },
                )
            }
            .padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            style = PawsLabel.copy(fontSize = 16.sp, color = if (enabled) PawsColors.Text else PawsColors.TextOff),
            maxLines = 1,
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
        Text(label, style = PawsLabel)
        Text(value, style = PawsValue)
    }
}

/** The black tag Poweramp prints under a band card's knobs: "Q / 7.98". */
@Composable
internal fun PawsTag(label: String, value: String, modifier: Modifier = Modifier, onLongPress: (() -> Unit)? = null) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(Color(0xE6000000))
            .then(
                if (onLongPress == null) Modifier
                else Modifier.pointerInput(Unit) { detectTapGestures(onLongPress = { onLongPress() }) },
            )
            .padding(horizontal = 10.dp, vertical = 3.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(label, style = PawsLabel.copy(fontSize = 13.sp))
        Text(value, style = PawsValue.copy(color = Color(0xFFDDDDDD), fontSize = 12.sp))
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
        containerColor = Color(0xFF1E1E1E),
        titleContentColor = PawsColors.Text,
        textContentColor = PawsColors.TextDim,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                )
                Text(hint)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
        confirmButton = {
            TextButton(enabled = parsed != null, onClick = { parsed?.let(onValue); onDismiss() }) { Text("OK") }
        },
    )
}

/** Icons of the three page tabs, drawn as on the reference rather than taken from a set. */
@Composable
internal fun PawsTabIcon(page: PowerampEqPage, selected: Boolean, modifier: Modifier = Modifier) {
    val colour = if (selected) Color.White else Color(0xFF9A9A9A)
    Canvas(modifier.size(30.dp)) {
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
                    Color(0xFF1B1B1B),
                    Offset(c.x + (cos(a) * w * 0.14f).toFloat(), c.y + (sin(a) * w * 0.14f).toFloat()),
                    Offset(c.x + (cos(a) * w * 0.32f).toFloat(), c.y + (sin(a) * w * 0.32f).toFloat()),
                    strokeWidth = 3.dp.toPx(),
                    cap = StrokeCap.Round,
                )
            }
            PowerampEqPage.REVERB -> {
                drawRoundRect(colour, topLeft = Offset(0f, h * 0.12f), size = Size(w, h * 0.76f), cornerRadius = CornerRadius(5.dp.toPx()))
                val c = Offset(w / 2f, h / 2f)
                val bg = Color(0xFF1B1B1B)
                drawCircle(bg, radius = w * 0.11f, center = c, style = Stroke(2.4.dp.toPx()))
                listOf(0.22f, 0.33f).forEach { r ->
                    drawArc(bg, 140f, 80f, false, Offset(c.x - w * r, c.y - w * r), Size(w * r * 2, w * r * 2), style = Stroke(2.2.dp.toPx(), cap = StrokeCap.Round))
                    drawArc(bg, -40f, 80f, false, Offset(c.x - w * r, c.y - w * r), Size(w * r * 2, w * r * 2), style = Stroke(2.2.dp.toPx(), cap = StrokeCap.Round))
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
