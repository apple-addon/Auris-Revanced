package com.music.bitchord.ui.screens

import com.music.bitchord.ui.components.PageTitle
import com.music.bitchord.ui.inLine
import com.music.bitchord.ui.inOrder
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.HourglassEmpty
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import com.music.bitchord.words.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.music.bitchord.R
import com.music.bitchord.data.apple.PayDoor
import com.music.bitchord.data.apple.PayStep
import com.music.bitchord.data.apple.PlanMove
import com.music.bitchord.data.apple.PlanOrder
import com.music.bitchord.data.apple.PlanPay
import com.music.bitchord.ui.components.QrCode
import java.util.Locale

/** What can be done on the payment page. */
internal class PayActions(
    /** Which page to pay on ([PayDoor], blank for the QR code of UPI) and, for an autopay, by what. */
    val pay: (String, String) -> Unit = { _, _ -> },
    val openUpi: () -> Unit = {},
    val copyId: () -> Unit = {},
    val copyAmount: () -> Unit = {},
    val openPaypal: () -> Unit = {},
    val cancel: () -> Unit = {},
    val again: () -> Unit = {},
    val back: () -> Unit = {},
    val contact: () -> Unit = {},
    val connect: () -> Unit = {},
)

/**
 * One payment from "this is what you buy" to "it runs", a page of its own: it stood inside the plan's card, between the
 * price and the list of what is in it, and nothing said where one was (2026-12-28, user: improve the payment page).
 * Rupees by UPI and dollars with PayPal are one page with two middles; which of them it is, the server says.
 */
@Composable
internal fun PaymentPage(
    order: PlanOrder,
    step: PayStep,
    contentPadding: PaddingValues,
    actions: PayActions,
    modifier: Modifier = Modifier,
    busy: Boolean = false,
    refused: String? = null,
    /** Seconds the amount is still held. */
    left: Long = 0,
    /** This phone has an app that pays by UPI. */
    upiApp: Boolean = true,
) = PlanFamily(order.tier) { BoxWithConstraints(modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
    val wide = maxWidth >= 700.dp
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(contentPadding).padding(horizontal = 16.dp).padding(bottom = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        val width = Modifier.widthIn(max = if (wide && step is PayStep.Upi) 760.dp else 480.dp).fillMaxWidth()
        Column(width) { PageTitle(stringResource(R.string.pay_title), inset = 4.dp) }
        // The old step goes before the new one comes: the two are never seen through each other.
        AnimatedContent(
            targetState = step,
            contentKey = { it::class },
            transitionSpec = { fadeIn(tween(220, delayMillis = 110)) togetherWith fadeOut(tween(110)) },
            contentAlignment = Alignment.TopCenter,
            label = "payment",
            modifier = width,
        ) { now ->
            Column(verticalArrangement = Arrangement.spacedBy(14.dp), modifier = Modifier.fillMaxWidth()) {
                when (now) {
                    PayStep.Review -> Review(order, busy, refused, actions)
                    is PayStep.Upi -> UpiStep(order, now, left, upiApp, wide, actions)
                    is PayStep.TimeOver -> Told(Icons.Rounded.Schedule, stringResource(R.string.pay_time_over), stringResource(R.string.pay_time_over_text), waits = true) {
                        PlanButton(stringResource(R.string.pay_new_qr), actions.again, Modifier.fillMaxWidth())
                        PlanButton(stringResource(R.string.pay_write), actions.contact, Modifier.fillMaxWidth(), quiet = true)
                    }
                    is PayStep.Paypal -> Told(null, stringResource(R.string.plans_paypal_waiting), stringResource(if (now.order.door == PayDoor.PAYPAL) R.string.plans_paypal_note else R.string.pay_step_page), waits = true, plate = { OrderPlate(order) }) {
                        PlanButton(stringResource(if (now.order.door == PayDoor.PAYPAL) R.string.pay_open_paypal_again else R.string.pay_open_page_again), actions.openPaypal, Modifier.fillMaxWidth(), icon = Icons.AutoMirrored.Rounded.OpenInNew)
                        PlanButton(stringResource(R.string.plans_cancel_payment), actions.cancel, Modifier.fillMaxWidth(), quiet = true)
                    }
                    is PayStep.Checking -> Told(Icons.Rounded.HourglassEmpty, stringResource(R.string.pay_checking), stringResource(R.string.pay_checking_text), waits = true) {
                        PlanButton(stringResource(R.string.pay_back_to_plans), actions.back, Modifier.fillMaxWidth(), quiet = true)
                    }
                    PayStep.Failed -> Told(Icons.Rounded.Close, stringResource(R.string.pay_failed), stringResource(R.string.pay_failed_text)) { Retry(actions) }
                    PayStep.Closed -> Told(Icons.Rounded.Close, stringResource(R.string.pay_nothing), stringResource(R.string.pay_nothing_text)) { Retry(actions) }
                    PayStep.Refunded -> Told(Icons.Rounded.Replay, stringResource(R.string.pay_sent_back), stringResource(R.string.pay_nothing_text)) { Retry(actions) }
                    is PayStep.Paid -> PaidStep(order, now, actions)
                }
            }
        }
    }
} }

@Composable
internal fun periodLabel(months: Int): String =
    if (months == 1) stringResource(R.string.plans_one_month) else stringResource(R.string.plans_months, months)

/** What happens to the days somebody already has; null for a first plan. */
@Composable
internal fun moveWords(move: PlanMove): String? = when (move) {
    PlanMove.SAME -> stringResource(R.string.plans_move_same)
    PlanMove.UP -> stringResource(R.string.plans_move_up)
    PlanMove.AFTER -> stringResource(R.string.plans_move_after)
    PlanMove.FROM_FREE -> stringResource(R.string.plans_move_free)
    else -> null
}

/** One of two ways to go on, with what it means under it. */
@Composable
private fun Choice(title: String, text: String, on: Boolean, enabled: Boolean, onChoose: () -> Unit) {
    val ink = MaterialTheme.colorScheme.onBackground
    val shape = RoundedCornerShape(22.dp)
    val edge by animateColorAsState(if (on) planGreen() else ink.copy(alpha = 0f), label = "edge")
    Row(
        modifier = Modifier.fillMaxWidth().clip(shape).background(ink.copy(alpha = 0.06f)).border(2.dp, edge, shape)
            .selectable(selected = on, enabled = enabled, role = Role.RadioButton, onClick = onChoose)
            .padding(horizontal = 18.dp, vertical = 15.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            PlanHeading(title)
            if (text.isNotBlank()) PlanSaying(text, modifier = Modifier.padding(top = 3.dp))
        }
        Spacer(Modifier.width(12.dp))
        Icon(
            if (on) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked, contentDescription = null,
            tint = if (on) planGreen() else ink.copy(alpha = 0.35f), modifier = Modifier.size(24.dp),
        )
    }
}

/** What is bought, in the plan's colours: its name, how long, and all of what it costs. */
@Composable
private fun OrderPlate(order: PlanOrder) {
    val look = planLook(order.tier)
    PlanPlate(look) {
        PlanHeading(order.name.inOrder(), look.ink)
        PlanSaying(periodLabel(order.months), look.soft, Modifier.padding(top = 2.dp))
        order.price?.let { price ->
            PlanFigure(price.total, look.ink, 54, Modifier.padding(top = 14.dp))
            if (order.months > 1) PlanSaying(stringResource(R.string.pay_that_is, price.price.inOrder()), look.soft, Modifier.padding(top = 2.dp))
        }
        moveWords(order.move)?.let { PlanSaying(it, look.ink, Modifier.padding(top = 12.dp)) }
    }
}

@Composable
private fun Review(order: PlanOrder, busy: Boolean, refused: String?, actions: PayActions) {
    val paypal = order.pay == PlanPay.PAYPAL
    // Paying once is what is chosen until they choose otherwise: nothing goes on taking money by accident.
    var byItself by rememberSaveable(order.tier, order.months) { mutableStateOf(false) }
    val auto = order.autopay?.takeIf { byItself }
    OrderPlate(order)
    order.autopay?.let { offered ->
        Column(Modifier.fillMaxWidth().selectableGroup(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Choice(stringResource(R.string.auto_once), stringResource(R.string.plans_nothing_renews), auto == null, !busy) { byItself = false }
            Choice(offered.title.inOrder(), offered.text.inOrder(), auto != null, !busy) { byItself = true }
        }
    }
    PlanCardPlain {
        PlanHeading(stringResource(R.string.plans_how_you_pay))
        Spacer(Modifier.height(8.dp))
        val points = when {
            auto != null || order.card && !paypal -> listOf(R.string.pay_step_page)
            paypal -> listOf(R.string.pay_step_paypal)
            else -> listOf(R.string.pay_step_qr, R.string.pay_step_paise)
        } + if (order.autopay == null) listOf(R.string.plans_nothing_renews) else emptyList() // else the choice above says it
        points.forEach { PlanPoint(Icons.Rounded.Check, stringResource(it), MaterialTheme.colorScheme.onBackground, planGreen()) }
    }
    refused?.takeIf { it.isNotBlank() }?.let {
        PlanSaying(it, MaterialTheme.colorScheme.error, Modifier.fillMaxWidth().padding(horizontal = 6.dp).semantics { liveRegion = LiveRegionMode.Polite }, centred = true)
    }
    val total = order.price?.total.orEmpty().inOrder()
    if (auto == null) {
        val card = order.card && !paypal
        if (card) PlanButton(stringResource(R.string.pay_sum, total), { actions.pay(PayDoor.RAZORPAY, "") }, Modifier.fillMaxWidth(), busy = busy)
        PlanButton(
            text = stringResource(if (paypal) R.string.plans_pay_paypal else R.string.pay_by_upi, total),
            onClick = { actions.pay(if (paypal) PayDoor.PAYPAL else "", "") }, busy = busy && !card, enabled = !busy, quiet = card, modifier = Modifier.fillMaxWidth(),
        )
    } else auto.ways.forEachIndexed { index, way ->
        PlanButton(
            text = stringResource(
                when (way) {
                    "paypal" -> R.string.plans_pay_paypal
                    "card" -> R.string.pay_by_card
                    else -> R.string.pay_sum
                },
                total,
            ),
            onClick = { actions.pay(PayDoor.AUTOPAY, way) }, busy = busy && index == 0, enabled = !busy, quiet = index > 0, modifier = Modifier.fillMaxWidth(),
        )
    }
    PlanButton(stringResource(R.string.pay_back_to_plans), actions.back, Modifier.fillMaxWidth(), quiet = true, enabled = !busy)
}

@Composable
private fun UpiStep(order: PlanOrder, now: PayStep.Upi, left: Long, upiApp: Boolean, wide: Boolean, actions: PayActions) {
    val look = planLook(order.tier)
    val code: @Composable () -> Unit = {
        Box(Modifier.clip(RoundedCornerShape(22.dp)).background(Color.White).padding(6.dp)) { QrCode(content = now.held.upiLink, size = 216.dp) }
    }
    val words: @Composable ColumnScope.() -> Unit = {
        Row(verticalAlignment = Alignment.CenterVertically) {
            PlanSaying(listOf(order.name, periodLabel(order.months)).inLine(", "), look.soft, Modifier.weight(1f))
            Spacer(Modifier.width(10.dp))
            Text(
                text = "%d:%02d".format(Locale.US, left / 60, left % 60),
                color = look.light, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1,
                modifier = Modifier.clip(CircleShape).background(look.ink).padding(horizontal = 12.dp, vertical = 5.dp),
            )
        }
        PlanFigure("₹${now.held.amount}", look.ink, 52, Modifier.padding(top = 10.dp))
        PlanSaying(stringResource(R.string.pay_exactly_this, (now.held.expiresIn / 60).toInt().coerceAtLeast(1)), look.ink, Modifier.padding(top = 4.dp))
        if (now.held.renewal && now.held.starts * 1_000 > System.currentTimeMillis() + 60_000) {
            PlanSaying(stringResource(R.string.pay_new_days, longDay(now.held.starts)), look.ink, Modifier.padding(top = 8.dp))
        }
    }
    PlanPlate(look) {
        if (wide) Row(horizontalArrangement = Arrangement.spacedBy(26.dp), verticalAlignment = Alignment.CenterVertically) {
            code()
            Column(Modifier.weight(1f), content = words)
        } else {
            words()
            Spacer(Modifier.height(18.dp))
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { code() }
        }
        Spacer(Modifier.height(16.dp))
        if (upiApp) PlanButton(stringResource(R.string.pay_open_upi), actions.openUpi, Modifier.fillMaxWidth(), look = look)
        else PlanSaying(stringResource(R.string.pay_scan), look.ink, Modifier.fillMaxWidth(), centred = true)
        Spacer(Modifier.height(10.dp))
        PlanButtonPair(
            first = { PlanButton(stringResource(R.string.plans_copy_upi), actions.copyId, it, look = look, quiet = true) },
            second = { PlanButton(stringResource(R.string.pay_copy_amount), actions.copyAmount, it, look = look, quiet = true) },
        )
    }
    PlanCardPlain {
        Row(verticalAlignment = Alignment.CenterVertically) {
            WaitingDot()
            Spacer(Modifier.width(12.dp))
            PlanHeading(stringResource(R.string.plans_paypal_waiting), modifier = Modifier.weight(1f))
        }
        PlanSaying(stringResource(R.string.pay_comes_by_itself), modifier = Modifier.padding(top = 6.dp))
    }
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        TextButton(onClick = actions.cancel) {
            Text(stringResource(R.string.plans_cancel_payment), color = MaterialTheme.colorScheme.error, fontSize = 15.sp, fontWeight = FontWeight.Medium)
        }
    }
}

/** A step with one thing to say. */
@Composable
private fun ColumnScope.Told(
    icon: ImageVector?,
    title: String,
    text: String,
    waits: Boolean = false,
    plate: (@Composable () -> Unit)? = null,
    buttons: @Composable ColumnScope.() -> Unit,
) {
    plate?.invoke()
    PlanCardPlain {
        Column(Modifier.fillMaxWidth().padding(vertical = 8.dp).semantics { liveRegion = LiveRegionMode.Polite }, horizontalAlignment = Alignment.CenterHorizontally) {
            if (icon != null) {
                Box(Modifier.size(60.dp).clip(CircleShape).background(MaterialTheme.colorScheme.onBackground.copy(alpha = 0.09f)), contentAlignment = Alignment.Center) {
                    Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onBackground, modifier = Modifier.size(28.dp))
                }
                Spacer(Modifier.height(14.dp))
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (waits) {
                    WaitingDot()
                    Spacer(Modifier.width(11.dp))
                }
                PlanHeading(title)
            }
            PlanSaying(text, modifier = Modifier.padding(top = 6.dp), centred = true)
        }
    }
    buttons()
}

@Composable
private fun ColumnScope.Retry(actions: PayActions) {
    PlanButton(stringResource(R.string.retry), actions.again, Modifier.fillMaxWidth())
    PlanButton(stringResource(R.string.pay_back_to_plans), actions.back, Modifier.fillMaxWidth(), quiet = true)
}

@Composable
private fun PaidStep(order: PlanOrder, now: PayStep.Paid, actions: PayActions) {
    val look = planLook(order.tier)
    PlanPlate(look, padding = 26.dp) {
        Column(Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite }, horizontalAlignment = Alignment.CenterHorizontally) {
            DrawnCheck(look)
            PlanFigure(stringResource(R.string.pay_thanks), look.ink, 40, Modifier.padding(top = 18.dp))
            PlanSaying(
                when {
                    now.startsAt > 0 -> stringResource(R.string.pay_arrived_starts, order.name.inOrder(), longDay(now.startsAt / 1_000))
                    now.until > 0 -> stringResource(R.string.pay_arrived_until, order.name.inOrder(), longDay(now.until))
                    else -> stringResource(R.string.plans_paid_renewed, order.name.inOrder())
                },
                look.ink, Modifier.padding(top = 8.dp), centred = true,
            )
            if (now.connect) PlanSaying(stringResource(R.string.pay_connect_text), look.ink, Modifier.padding(top = 8.dp), centred = true)
        }
        Spacer(Modifier.height(22.dp))
        if (now.connect) PlanButton(stringResource(R.string.pay_connect), actions.connect, Modifier.fillMaxWidth(), look = look)
        else PlanButton(stringResource(R.string.done), actions.connect, Modifier.fillMaxWidth(), look = look)
    }
}

/** The check is drawn once, as with a pen. */
@Composable
private fun DrawnCheck(look: PlanLook) {
    val drawn = remember { Animatable(0f) }
    LaunchedEffect(Unit) { drawn.animateTo(1f, tween(620, delayMillis = 180, easing = FastOutSlowInEasing)) }
    Canvas(Modifier.size(84.dp)) {
        drawCircle(look.ink)
        val whole = Path().apply {
            moveTo(size.width * 0.29f, size.height * 0.52f)
            lineTo(size.width * 0.44f, size.height * 0.66f)
            lineTo(size.width * 0.71f, size.height * 0.37f)
        }
        val part = Path()
        PathMeasure().apply { setPath(whole, false) }.let { it.getSegment(0f, it.length * drawn.value, part, true) }
        drawPath(part, look.light, style = Stroke(6.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

/** Something is being waited for: a dot that breathes. */
@Composable
internal fun WaitingDot(colour: Color = planGreen()) {
    val breath by rememberInfiniteTransition(label = "waiting").animateFloat(
        0.35f, 1f, infiniteRepeatable(tween(900, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "breath",
    )
    Canvas(Modifier.size(11.dp).graphicsLayer { alpha = breath }) { drawCircle(colour, size.minDimension / 2f, Offset(size.width / 2f, size.height / 2f)) }
}
