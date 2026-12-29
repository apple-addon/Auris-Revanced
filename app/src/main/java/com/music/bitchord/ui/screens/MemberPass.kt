package com.music.bitchord.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.music.bitchord.R
import com.music.bitchord.auth.AppAuth
import com.music.bitchord.data.apple.AddonDashboardState
import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.data.settings.MotionMode
import com.music.bitchord.ui.components.AppleAccountAvatar
import com.music.bitchord.ui.components.FaceFlight
import com.music.bitchord.ui.inOrder
import com.music.bitchord.words.stringResource
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlin.random.Random

/** Which part of the pass has its page open beside the list. */
internal enum class PassPart { WHO, PLAN }

/**
 * The listener's pass at the head of Settings, as a ticket is made: who it is for, a line to tear along with a notch at
 * each end, and the plan on its stub, in the plan's own colour. It was a picture over three equal tiles, as other apps
 * have it (2026-12-29, the user: "something new, something unique, something better").
 *
 * The time of the plan is drawn as a song is: a line of sound, no two members' the same, full as far as there are days left.
 * The upper part opens Accounts, the stub My plan. On its side the ticket lies [wide], the stub at its end.
 */
@Composable
internal fun MemberPass(
    name: String,
    plan: AddonDashboardState?,
    onAccounts: () -> Unit,
    onPlan: () -> Unit,
    modifier: Modifier = Modifier,
    wide: Boolean = false,
    chosen: PassPart? = null,
) {
    val scheme = MaterialTheme.colorScheme
    val look = plan?.takeIf { it.active }?.let { planLook(it.tier) }
    val ink = look?.ink ?: scheme.onBackground
    val soft = look?.soft ?: scheme.onSurfaceVariant
    val plate = look?.plate ?: scheme.surfaceVariant
    // One light over both parts: it comes from the upper edge and meets itself at the line.
    val first = if (look == null) listOf(plate, plate) else listOf(lerp(plate, Color.White, 0.24f), plate)
    val last = if (look == null) listOf(plate, plate) else listOf(plate, lerp(plate, look.soft, 0.06f))

    @Composable
    fun part(which: PassPart, place: Modifier, onClick: () -> Unit, content: @Composable () -> Unit) {
        val mark by animateColorAsState(ink.copy(alpha = if (chosen == which) 0.12f else 0f), tween(180), label = "passMark")
        val top = which == PassPart.WHO
        val colours = if (top) first else last
        Column(
            verticalArrangement = Arrangement.Center,
            modifier = place
                .clip(PassShape(top, wide))
                .background(if (wide) Brush.horizontalGradient(colours) else Brush.verticalGradient(colours))
                .drawBehind {
                    drawRect(mark)
                    tearLine(top, wide, ink.copy(alpha = 0.34f))
                }
                .clickable(role = Role.Button, onClick = onClick)
                .padding(horizontal = 16.dp, vertical = 12.dp),
        ) { content() }
    }

    val who: @Composable () -> Unit = {
        Row(verticalAlignment = Alignment.CenterVertically) {
            AppleAccountAvatar(size = 46.dp, modifier = with(FaceFlight) { Modifier.faceHead() })
            Spacer(Modifier.width(13.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    name, color = ink, fontSize = 19.sp, lineHeight = 24.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.3).sp,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                val accounts = stringResource(R.string.accounts)
                if (name != accounts) Text(accounts, color = soft, fontSize = 13.5.sp, lineHeight = 18.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
    val stub: @Composable () -> Unit = {
        val days = if (look == null) 0 else plan.daysNow(System.currentTimeMillis() / 1_000)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = (if (look == null) "" else plan.plan).ifBlank { stringResource(R.string.my_plan) }.inOrder(),
                color = ink, fontSize = 15.sp, lineHeight = 19.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f),
            )
            if (look != null) Text(
                "$days ${daysLeftWord(days)}", color = ink, fontSize = 14.sp, lineHeight = 19.sp, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(start = 12.dp),
            )
        }
        if (look != null) PlanWave(plan.partLeft(days), ink, Modifier.padding(vertical = 7.dp))
        val under = if (look != null) runsUntil(plan) else plan?.let { stringResource(if (it.expiry > 0) R.string.plan_ended else R.string.plan_none) }
        if (under != null) Text(under, color = soft, fontSize = 13.sp, lineHeight = 17.sp, modifier = Modifier.padding(top = if (look == null) 2.dp else 0.dp))
    }

    if (wide) Row(modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
        part(PassPart.WHO, Modifier.weight(1f).fillMaxHeight(), onAccounts, who)
        part(PassPart.PLAN, Modifier.weight(1.2f).fillMaxHeight(), onPlan, stub)
    } else Column(modifier.fillMaxWidth()) {
        part(PassPart.WHO, Modifier.fillMaxWidth(), onAccounts, who)
        part(PassPart.PLAN, Modifier.fillMaxWidth(), onPlan, stub)
    }
}

/** One of the two parts: round where the pass ends, a quarter of a hole where it is torn. */
private class PassShape(private val first: Boolean, private val wide: Boolean) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val r = with(density) { CORNER.toPx() }
        val n = with(density) { NOTCH.toPx() }
        val w = size.width
        val h = size.height
        // The side of this part that lies at the line.
        val start = wide && first != (layoutDirection == LayoutDirection.Ltr)
        val end = wide && !start
        val top = !wide && !first
        val bottom = !wide && first
        return Outline.Generic(
            Path().apply {
                moveTo(0f, h / 2)
                if (top || start) arcTo(Rect(-n, -n, n, n), 90f, -90f, false) else arcTo(Rect(0f, 0f, 2 * r, 2 * r), 180f, 90f, false)
                if (top || end) arcTo(Rect(w - n, -n, w + n, n), 180f, -90f, false) else arcTo(Rect(w - 2 * r, 0f, w, 2 * r), 270f, 90f, false)
                if (bottom || end) arcTo(Rect(w - n, h - n, w + n, h + n), 270f, -90f, false) else arcTo(Rect(w - 2 * r, h - 2 * r, w, h), 0f, 90f, false)
                if (bottom || start) arcTo(Rect(-n, h - n, n, h + n), 0f, -90f, false) else arcTo(Rect(0f, h - 2 * r, 2 * r, h), 90f, 90f, false)
                close()
            },
        )
    }

    override fun equals(other: Any?) = other is PassShape && other.first == first && other.wide == wide
    override fun hashCode() = (if (first) 1 else 0) + (if (wide) 2 else 0)
}

/** The dots along the line. Each part draws the half that lies on it. */
private fun DrawScope.tearLine(first: Boolean, wide: Boolean, colour: Color) {
    val length = if (wide) size.height else size.width
    val room = NOTCH.toPx() + 7.dp.toPx()
    val dots = ((length - 2 * room) / 7.dp.toPx()).toInt()
    if (dots <= 0) return
    val across = when {
        !wide -> if (first) size.height else 0f
        first == (layoutDirection == LayoutDirection.Ltr) -> size.width
        else -> 0f
    }
    for (i in 0..dots) {
        val along = room + (length - 2 * room) * i / dots
        drawCircle(colour, 1.3.dp.toPx(), if (wide) Offset(across, along) else Offset(along, across))
    }
}

/** The plan's time wherever it is shown: the member's own line of sound, full as far as there are days [left], from the side one reads from. */
@Composable
internal fun PlanWave(left: Float, ink: Color, modifier: Modifier = Modifier, height: Dp = 24.dp) {
    val session by AppAuth.session.collectAsStateWithLifecycle()
    val heights = remember(session?.subject) { waveOf(session?.subject.hashCode()) }
    val motion by AppSettings.effectiveMotionMode.collectAsStateWithLifecycle()
    // It comes up once, when Settings is first opened after a start of the app.
    val risen = remember { Animatable(if (motion == MotionMode.OFF || waveShown) 1f else 0f) }
    LaunchedEffect(Unit) {
        waveShown = true
        risen.animateTo(1f, tween(720, easing = FastOutSlowInEasing))
    }
    Canvas(modifier.fillMaxWidth().height(height).clearAndSetSemantics {}) {
        val thick = 2.6.dp.toPx()
        val count = ((size.width - thick) / 5.2.dp.toPx()).toInt().coerceAtLeast(2)
        val step = (size.width - thick) / (count - 1)
        val full = left * count
        for (i in 0 until count) {
            val up = (risen.value * 1.7f - 0.7f * i / count).coerceIn(0f, 1f)
            val tall = (size.height - thick) * heights[i % heights.size] * up / 2
            val at = thick / 2 + step * i
            val x = if (layoutDirection == LayoutDirection.Rtl) size.width - at else at
            drawLine(
                color = if (i < full) ink else ink.copy(alpha = 0.26f),
                start = Offset(x, size.height / 2 - tall), end = Offset(x, size.height / 2 + tall),
                strokeWidth = thick, cap = StrokeCap.Round,
            )
        }
    }
}

private var waveShown = false

/** A line of sound out of a number: the same for the same number, with the swell and the rests of a song. */
internal fun waveOf(seed: Int, count: Int = 180): FloatArray {
    val chance = Random(seed)
    val slow = 0.09 + chance.nextDouble() * 0.05
    val quick = 0.41 + chance.nextDouble() * 0.23
    val turn = chance.nextDouble() * 2 * PI
    return FloatArray(count) { i ->
        val swell = 0.45 + 0.55 * abs(sin(i * slow + turn))
        val beat = 0.55 + 0.45 * abs(sin(i * quick))
        (swell * beat * (0.62 + 0.38 * chance.nextDouble())).toFloat().coerceIn(0.14f, 1f)
    }
}

private val CORNER: Dp = 18.dp
private val NOTCH: Dp = 8.dp
