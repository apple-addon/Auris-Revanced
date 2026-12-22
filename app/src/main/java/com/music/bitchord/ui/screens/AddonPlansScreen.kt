package com.music.bitchord.ui.screens

import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.ui.res.stringResource
import com.music.bitchord.R
import android.content.Intent
import android.net.Uri
import android.os.SystemClock
import android.widget.Toast
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.music.bitchord.auth.AppAuth
import com.music.bitchord.data.apple.AddonDashboardException
import com.music.bitchord.data.apple.AddonOffline
import com.music.bitchord.data.apple.AddonPlan
import com.music.bitchord.data.apple.AddonPlans
import com.music.bitchord.data.apple.AddonUpiReservation
import com.music.bitchord.data.apple.AppleAddonDashboard
import com.music.bitchord.data.apple.PlanCatalogue
import com.music.bitchord.data.apple.PlanGate
import com.music.bitchord.data.apple.PlanUpgrade
import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.ui.components.QrCode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Date
import java.util.Locale

@Composable
private fun periodLabel(months: Int): String = when (months) {
    0 -> stringResource(R.string.plans_free)
    1 -> stringResource(R.string.plans_one_month)
    else -> stringResource(R.string.plans_months, months)
}

/** An amount held for one plan, and when the server lets go of it (elapsed time). */
private class Checkout(
    val tier: String,
    val name: String,
    val months: Int,
    val reservation: AddonUpiReservation,
    val endsAt: Long,
)

/** Asks before anything leaves a payment that is waiting; with none, [leaving] just goes. */
internal object PlanPayment {
    internal var guard: ((() -> Unit) -> Unit)? = null

    val held: Boolean get() = guard != null

    fun leaving(go: () -> Unit) {
        guard?.invoke(go) ?: go()
    }
}

private const val PAID_CHECK_MS = 3_000L

/** After the time is over the bank's message can still come: asked this often, for ten minutes. */
private const val LATE_CHECK_MS = 10_000L
private const val LATE_CHECKS = 60

/** Stands for a payment that upgrades the days already paid, in place of a number of months. */
private const val UPGRADE = -1

/** One payment at a time: what is being paid, what to tell, and [start] (tier, name, months or [UPGRADE]). */
private class PlanPayments(
    val busy: Boolean,
    val checkout: Checkout?,
    val notice: String?,
    val say: (String) -> Unit,
    val start: (String, String, Int) -> Unit,
)

/** The plan as the server has it now, with its limits and upgrades. */
private suspend fun refreshPlan() {
    val token = AppAuth.session.value?.sessionToken?.takeIf { it.isNotBlank() } ?: return
    runCatching { AppleAddonDashboard.fetchState(token) }
        .onFailure { if (it is CancellationException) throw it }
}

/** Holds the amount, waits for the payment and asks before one is left. */
@Composable
private fun rememberPlanPayments(): PlanPayments {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var checkout by remember { mutableStateOf<Checkout?>(null) }
    var notice by rememberSaveable { mutableStateOf<String?>(null) }
    // What was asked for while a payment waits; it happens once the payment is cancelled.
    var afterCancel by remember { mutableStateOf<(() -> Unit)?>(null) }
    var cancelling by remember { mutableStateOf(false) }
    // Ran out of time, but may have been paid in it.
    var late by remember { mutableStateOf<Checkout?>(null) }

    fun say(message: String) = Toast.makeText(context, message, Toast.LENGTH_SHORT).show()

    suspend fun paid(open: Checkout): Boolean = try {
        AppleAddonDashboard.upiPaid(AppAuth.session.value?.sessionToken.orEmpty(), open.reservation)
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        false // Asked again in a moment.
    }

    suspend fun finish(open: Checkout) {
        val starts = open.reservation.starts * 1000
        notice = when {
            starts > System.currentTimeMillis() + 60_000 ->
                context.getString(R.string.plans_paid_starts, open.name, DateFormat.getDateInstance().format(Date(starts)))
            open.reservation.renewal -> context.getString(R.string.plans_paid_renewed, open.name)
            else -> context.getString(R.string.plans_paid_new, open.name)
        }
        afterCancel = null
        // Before the box goes: closing it ends the wait this may run in.
        AppAuth.refresh(context, quiet = true)
        // An upgrade opens what this page stood in front of, and the notice goes with it.
        if (open.months == UPGRADE) notice?.let(::say)
        checkout = null
        refreshPlan()
    }

    DisposableEffect(checkout) {
        PlanPayment.guard = if (checkout == null) null else { go -> if (!cancelling) afterCancel = go }
        onDispose { PlanPayment.guard = null }
    }

    // Waits for the payment. Leaving for the UPI app and coming back keeps it going.
    LaunchedEffect(checkout) {
        val open = checkout ?: return@LaunchedEffect
        while (SystemClock.elapsedRealtime() < open.endsAt) {
            delay(PAID_CHECK_MS)
            if (paid(open)) {
                finish(open)
                return@LaunchedEffect
            }
        }
        notice = context.getString(R.string.plans_qr_expired)
        afterCancel = null
        late = open
        checkout = null
    }

    LaunchedEffect(late) {
        val open = late ?: return@LaunchedEffect
        repeat(LATE_CHECKS) {
            delay(LATE_CHECK_MS)
            if (paid(open)) {
                finish(open)
                late = null
                return@LaunchedEffect
            }
        }
        late = null
    }

    val start: (String, String, Int) -> Unit = choose@{ tier, name, months ->
        if (busy) return@choose
        AddonOffline.reason(context)?.let { return@choose say(it) }
        val token = AppAuth.session.value?.sessionToken.orEmpty()
        if (token.isBlank()) return@choose say(context.getString(R.string.plans_sign_in_again))
        busy = true
        notice = null
        late = null
        scope.launch {
            try {
                if (months == 0) {
                    AppleAddonDashboard.startTrial(token)
                    notice = context.getString(R.string.plans_trial_ready)
                    AppAuth.refresh(context, quiet = true)
                    refreshPlan()
                } else {
                    val reservation = if (months == UPGRADE) {
                        AppleAddonDashboard.reserveUpgrade(token, tier)
                    } else {
                        AppleAddonDashboard.reserveUpi(token, tier, months)
                    }
                    if (reservation.upiLink.isBlank()) throw AddonDashboardException(context.getString(R.string.plans_no_upi))
                    checkout = Checkout(
                        tier, name, months, reservation,
                        endsAt = SystemClock.elapsedRealtime() + reservation.expiresIn * 1000,
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                say(AddonOffline.explain(context, e, R.string.plans_failed))
                // Perhaps the plan closed or changed since this page was loaded.
                AddonPlans.refresh(context)
                refreshPlan()
            } finally {
                busy = false
            }
        }
    }
    afterCancel?.let { next ->
        AlertDialog(
            onDismissRequest = { if (!cancelling) afterCancel = null },
            title = { Text(stringResource(R.string.plans_cancel_title)) },
            text = { Text(stringResource(R.string.plans_cancel_text)) },
            confirmButton = {
                TextButton(
                    enabled = !cancelling,
                    onClick = {
                        val open = checkout
                        cancelling = true
                        scope.launch {
                            try {
                                // Without internet the server lets go of the amount by itself in a few minutes.
                                if (open != null && AddonOffline.reason(context) == null) {
                                    if (paid(open)) {
                                        finish(open)
                                        return@launch
                                    }
                                    runCatching { AppleAddonDashboard.cancelUpi(AppAuth.session.value?.sessionToken.orEmpty()) }
                                        .onFailure {
                                            if (it is CancellationException) throw it
                                            // It was paid a moment before the cancel.
                                            if ((it as? AddonDashboardException)?.code == 409) {
                                                finish(open)
                                                return@launch
                                            }
                                        }
                                }
                                checkout = null
                                afterCancel = null
                                next()
                            } finally {
                                cancelling = false
                            }
                        }
                    },
                ) { Text(stringResource(R.string.plans_cancel_payment), color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(enabled = !cancelling, onClick = { afterCancel = null }) { Text(stringResource(R.string.plans_keep_waiting)) }
            },
        )
    }
    return PlanPayments(busy, checkout, notice, ::say, start)
}

/**
 * The plans behind the dashboard's Renew button, as the server lists them, or
 * as it last did when there is no internet. Choosing one asks the server for
 * an amount of its own and shows its QR in the plan's card.
 */
@Composable
fun AddonPlansScreen(contentPadding: PaddingValues, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val loaded by AddonPlans.catalogue.collectAsStateWithLifecycle()
    val catalogue = loaded ?: remember { AddonPlans.saved(context) }
    var chosen by rememberSaveable { mutableIntStateOf(3) }
    val months = chosen.takeIf { it in catalogue.periods } ?: catalogue.periods.first()
    val payments = rememberPlanPayments()

    // On every visit, and again when the internet comes back.
    LaunchedEffect(Unit) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            AppSettings.effectiveOffline.collect { offline -> if (!offline) AddonPlans.refresh(context) }
        }
    }

    val plans = catalogue.plansFor(months)
    val card: @Composable (AddonPlan, Modifier) -> Unit = { plan, place ->
        PlanCard(
            plan = plan,
            months = months,
            trialDays = catalogue.trialDays,
            onSale = catalogue.onSale(plan, months),
            busy = payments.busy,
            checkout = payments.checkout?.takeIf { it.tier == plan.tier && it.months == months },
            onChoose = { PlanPayment.leaving { payments.start(plan.tier, plan.name, months) } },
            onCancel = { PlanPayment.leaving { payments.say(context.getString(R.string.plans_cancelled)) } },
            say = payments.say,
            modifier = place,
        )
    }

    BoxWithConstraints(modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        val wide = maxWidth >= 840.dp
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(contentPadding)
                .padding(horizontal = 16.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            PeriodSwitch(
                catalogue = catalogue,
                selected = months,
                onSelect = { picked -> if (picked != months) PlanPayment.leaving { chosen = picked } },
                modifier = Modifier.align(Alignment.End).widthIn(max = 420.dp),
            )
            payments.notice?.let { PlanNotice(it) }
            UpgradeCards(payments)
            if (wide && plans.size > 1) {
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    plans.forEach { plan -> card(plan, Modifier.weight(1f)) }
                }
            } else {
                plans.forEach { plan ->
                    card(plan, Modifier.align(Alignment.CenterHorizontally).widthIn(max = 560.dp))
                }
            }
            Text(
                text = stringResource(R.string.plans_need_apple),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun PlanNotice(text: String) {
    // The payment box closing above it would leave it off the screen.
    val shown = remember { BringIntoViewRequester() }
    LaunchedEffect(text) {
        delay(350)
        shown.bringIntoView()
    }
    Text(
        text = text,
        fontSize = 14.sp,
        lineHeight = 19.sp,
        color = MaterialTheme.colorScheme.onBackground,
        modifier = Modifier
            .fillMaxWidth()
            .bringIntoViewRequester(shown)
            .clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .semantics { liveRegion = LiveRegionMode.Polite }
            .padding(14.dp),
    )
}

/** The bigger plans for the days already paid, at the difference only. */
@Composable
private fun UpgradeCards(payments: PlanPayments, lacks: (PlanUpgrade) -> String? = { null }) {
    val context = LocalContext.current
    val access by PlanGate.access.collectAsStateWithLifecycle()
    val loaded by AddonPlans.catalogue.collectAsStateWithLifecycle()
    val catalogue = loaded ?: remember { AddonPlans.saved(context) }
    val offers = access.upgrades.mapNotNull { offer ->
        catalogue.plans.firstOrNull { it.tier == offer.tier }?.let { offer to it }
    }
    if (offers.isEmpty()) return
    UpgradeWords(access.title.ifBlank { stringResource(R.string.plans_upgrade_title) }, access.text)
    offers.forEach { (offer, plan) ->
        PlanCard(
            plan = plan,
            months = UPGRADE,
            trialDays = 0,
            onSale = offer.onSale,
            busy = payments.busy,
            checkout = payments.checkout?.takeIf { it.tier == plan.tier && it.months == UPGRADE },
            onChoose = { PlanPayment.leaving { payments.start(plan.tier, plan.name, UPGRADE) } },
            onCancel = { PlanPayment.leaving { payments.say(context.getString(R.string.plans_cancelled)) } },
            say = payments.say,
            modifier = Modifier.widthIn(max = 560.dp),
            upgrade = offer,
            lacks = lacks(offer),
        )
    }
}

@Composable
private fun UpgradeWords(title: String, text: String) {
    Column(Modifier.fillMaxWidth().padding(top = 6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            text = title,
            fontSize = 20.sp,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onBackground,
        )
        if (text.isNotBlank()) {
            Text(
                text = text,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** The dashboard's upgrade section: the bigger plans, or why there is none to offer. */
@Composable
internal fun DashboardUpgrades() {
    val access by PlanGate.access.collectAsStateWithLifecycle()
    val payments = rememberPlanPayments()
    Column(
        verticalArrangement = Arrangement.spacedBy(10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        payments.notice?.let { PlanNotice(it) }
        if (access.upgrades.isNotEmpty()) UpgradeCards(payments)
        else if (access.title.isNotBlank()) UpgradeWords(access.title, access.text)
    }
}

/** In place of a page the listener's plan leaves out: says so, with the upgrades below it. */
@Composable
internal fun PlanNeededPage(
    title: String?,
    radio: Boolean,
    contentPadding: PaddingValues,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val access by PlanGate.access.collectAsStateWithLifecycle()
    val payments = rememberPlanPayments()
    // The price goes by the days left, so it is asked for on every visit.
    LaunchedEffect(Unit) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            AppSettings.effectiveOffline.collect { offline ->
                if (!offline) {
                    refreshPlan()
                    AddonPlans.refresh(context)
                }
            }
        }
    }
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .verticalScroll(rememberScrollState())
            .padding(contentPadding)
            .padding(bottom = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        title?.let { com.music.bitchord.ui.components.AppleLargeTitle(title = it, topPadding = 0.dp) }
        Column(
            modifier = Modifier.padding(horizontal = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(
                Icons.Rounded.Lock,
                contentDescription = null,
                modifier = Modifier.padding(top = 24.dp).size(40.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = stringResource(R.string.plans_not_in_plan),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onBackground,
                textAlign = TextAlign.Center,
            )
            if (access.plan.isNotBlank()) {
                Text(
                    text = stringResource(R.string.plans_you_have, access.plan),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            payments.notice?.let { PlanNotice(it) }
            UpgradeCards(payments) { offer ->
                when {
                    radio && !offer.radio -> context.getString(R.string.plans_no_radio, offer.name)
                    !radio && !offer.video -> context.getString(R.string.plans_no_video, offer.name)
                    else -> null
                }
            }
        }
    }
}

/** The QR for [checkout], a button for paying on this phone, and the time left. */
@Composable
private fun PayBox(checkout: Checkout, onCancel: () -> Unit, say: (String) -> Unit) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val held = checkout.reservation
    val left by produceState(held.expiresIn, checkout) {
        while (true) {
            value = ((checkout.endsAt - SystemClock.elapsedRealtime()) / 1000).coerceAtLeast(0)
            delay(500)
        }
    }
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        QrCode(content = held.upiLink, size = 200.dp)
        Spacer(Modifier.height(8.dp))
        Text(
            text = stringResource(R.string.plans_pay_exactly, held.amount),
            fontSize = 19.sp,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onBackground,
        )
        Text(
            text = stringResource(R.string.plans_qr_note),
            fontSize = 12.sp,
            lineHeight = 16.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Text(
            text = stringResource(R.string.plans_waiting, "%d:%02d".format(Locale.US, left / 60, left % 60)),
            fontSize = 12.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(vertical = 6.dp),
        )
        Button(
            onClick = {
                val reason = AddonOffline.reason(context)
                if (reason != null) {
                    say(reason)
                } else {
                    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(held.upiLink))) }
                        .onFailure { say(context.getString(R.string.plans_no_upi_app)) }
                }
            },
            modifier = Modifier.fillMaxWidth().height(40.dp),
            shape = CircleShape,
            contentPadding = PaddingValues(horizontal = 12.dp),
        ) { Text(stringResource(R.string.plans_pay_with_app, held.amount), fontSize = 14.sp, fontWeight = FontWeight.SemiBold) }
        Spacer(Modifier.height(8.dp))
        OutlinedButton(
            onClick = onCancel,
            modifier = Modifier.fillMaxWidth().height(40.dp),
            shape = CircleShape,
            contentPadding = PaddingValues(horizontal = 12.dp),
        ) { Text(stringResource(R.string.plans_cancel_payment), fontSize = 14.sp, fontWeight = FontWeight.SemiBold) }
        TextButton(onClick = {
            clipboard.setText(AnnotatedString(held.upiId))
            say(context.getString(R.string.plans_upi_copied))
        }) { Text(stringResource(R.string.plans_copy_upi), fontSize = 13.sp) }
    }
}

@Composable
private fun PeriodSwitch(
    catalogue: PlanCatalogue,
    selected: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(26.dp))
            .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f), RoundedCornerShape(26.dp))
            .padding(4.dp)
            .selectableGroup(),
    ) {
        catalogue.periods.forEach { period ->
            val on = period == selected
            val fill by animateColorAsState(
                if (on) MaterialTheme.colorScheme.surfaceVariant else Color.Transparent,
                label = "period",
            )
            val off = catalogue.plans.maxOf { it.percentOff(period) }
            Column(
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 44.dp)
                    .clip(RoundedCornerShape(22.dp))
                    .background(fill)
                    .selectable(selected = on, role = Role.Tab, onClick = { onSelect(period) })
                    .padding(vertical = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Text(
                    text = periodLabel(period),
                    fontSize = 14.sp,
                    lineHeight = 18.sp,
                    maxLines = 1,
                    fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal,
                    color = if (on) {
                        MaterialTheme.colorScheme.onBackground
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                )
                if (off > 0) {
                    Text(
                        text = stringResource(R.string.plans_up_to_off, off),
                        fontSize = 9.5.sp,
                        lineHeight = 13.sp,
                        maxLines = 1,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
        }
    }
}

/** The best deal's label and button: red at both ends, blue in the middle. */
private val BEST_COLOURS = listOf(
    Color(0xFFFF3B6B), Color(0xFFB14CF0), Color(0xFF4F7BFF), Color(0xFFB14CF0), Color(0xFFFF3B6B),
)

/** One round glow of the website's page background, placed by fractions of the card. */
private class Glow(val x: Float, val y: Float, val colour: Color, val reach: Float)

/** The website's own background (landing.html): red top left, greens right and below. */
private val WEBSITE_GLOWS = listOf(
    Glow(0.5f, 1f, Color(0xFF34D399).copy(alpha = 0.15f), 0.50f),
    Glow(0.9f, 0.2f, Color(0xFF10B981).copy(alpha = 0.20f), 0.40f),
    Glow(0.1f, 0f, Color(0xFFFA2D48).copy(alpha = 0.25f), 0.45f),
)
private val WEBSITE_BASE = Color(0xFF070B12)

private fun Modifier.websiteGlow(base: Color): Modifier = drawBehind {
    drawRect(base)
    WEBSITE_GLOWS.forEach { glow ->
        val centre = Offset(size.width * glow.x, size.height * glow.y)
        // As CSS sizes a circle: out to the farthest corner.
        val corner = Offset(
            maxOf(centre.x, size.width - centre.x),
            maxOf(centre.y, size.height - centre.y),
        ).getDistance()
        drawRect(
            Brush.radialGradient(
                listOf(glow.colour, glow.colour.copy(alpha = 0f)),
                center = centre,
                radius = (corner * glow.reach).coerceAtLeast(1f),
            ),
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PlanCard(
    plan: AddonPlan,
    months: Int,
    trialDays: Int,
    onSale: Boolean,
    busy: Boolean,
    checkout: Checkout?,
    onChoose: () -> Unit,
    onCancel: () -> Unit,
    say: (String) -> Unit,
    modifier: Modifier = Modifier,
    upgrade: PlanUpgrade? = null,
    lacks: String? = null,
) {
    val shape = RoundedCornerShape(18.dp)
    val ribbon = Brush.horizontalGradient(BEST_COLOURS)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .then(
                if (plan.best) {
                    // The website is dark only; the light theme keeps its own card under the glows.
                    val light = MaterialTheme.colorScheme.background.luminance() > 0.5f
                    Modifier.websiteGlow(if (light) MaterialTheme.colorScheme.surfaceVariant else WEBSITE_BASE)
                        .border(1.dp, MaterialTheme.colorScheme.onBackground.copy(alpha = 0.16f), shape)
                } else {
                    Modifier.background(MaterialTheme.colorScheme.surfaceVariant)
                },
            ),
    ) {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 11.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = plan.name,
                    fontSize = 19.sp,
                    lineHeight = 23.sp,
                    color = MaterialTheme.colorScheme.onBackground,
                )
                if (plan.tag.isNotBlank()) {
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = plan.tag,
                        fontSize = 10.sp,
                        lineHeight = 14.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.6.sp,
                        maxLines = 1,
                        color = Color.White,
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(ribbon)
                            .padding(horizontal = 9.dp, vertical = 3.dp),
                    )
                }
                Spacer(Modifier.weight(1f))
                plan.percentOff(months).takeIf { it > 0 }?.let { OffBadge(it) }
            }
            Spacer(Modifier.height(5.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                plan.chips.forEach { chip ->
                    Text(
                        text = chip,
                        fontSize = 10.sp,
                        lineHeight = 13.sp,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onBackground,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(MaterialTheme.colorScheme.background.copy(alpha = 0.6f))
                            .padding(horizontal = 7.dp, vertical = 3.dp),
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            if (upgrade != null) {
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(
                        text = "₹${upgrade.rupees}",
                        fontSize = 26.sp,
                        lineHeight = 30.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                    Spacer(Modifier.width(7.dp))
                    Text(
                        text = if (upgrade.days == 1) stringResource(R.string.plans_last_day) else stringResource(R.string.plans_days_left, upgrade.days),
                        fontSize = 12.sp,
                        lineHeight = 20.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                lacks?.let {
                    Text(text = it, fontSize = 12.sp, lineHeight = 16.sp, color = MaterialTheme.colorScheme.error)
                }
            } else Crossfade(targetState = months, label = "price") { shown -> PlanPrice(plan, shown, trialDays) }
            Spacer(Modifier.height(8.dp))

            val text = when {
                !onSale -> stringResource(R.string.plans_opening_soon)
                upgrade != null -> stringResource(R.string.plans_upgrade_for, upgrade.rupees)
                months == 0 -> stringResource(R.string.plans_start, plan.name)
                else -> stringResource(R.string.plans_get, plan.name)
            }
            val enabled = onSale && !busy
            val size = Modifier.fillMaxWidth().height(40.dp)
            val inside = PaddingValues(horizontal = 12.dp)
            if (checkout != null) {
                PayBox(checkout, onCancel, say)
            } else if (plan.best) {
                Button(
                    onClick = onChoose,
                    enabled = enabled,
                    modifier = size,
                    shape = CircleShape,
                    contentPadding = PaddingValues(0.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color.Transparent,
                        contentColor = Color.White,
                        disabledContainerColor = Color.Transparent,
                        disabledContentColor = Color.White.copy(alpha = 0.85f),
                    ),
                ) {
                    // Drawn inside: behind the button it filled the taller touch area.
                    Box(Modifier.fillMaxSize().background(ribbon, alpha = if (enabled) 1f else 0.6f), contentAlignment = Alignment.Center) {
                        Text(text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            } else {
                OutlinedButton(
                    onClick = onChoose,
                    enabled = enabled,
                    modifier = size,
                    shape = CircleShape,
                    contentPadding = inside,
                ) { Text(text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold) }
            }
            Spacer(Modifier.height(9.dp))
            Text(
                text = upgrade?.pitch?.ifBlank { null } ?: plan.headline,
                fontSize = 14.sp,
                lineHeight = 18.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground,
            )
            Spacer(Modifier.height(3.dp))
            plan.features.forEach { feature ->
                Row(Modifier.padding(vertical = 1.5.dp)) {
                    Icon(
                        imageVector = Icons.Rounded.Check,
                        contentDescription = null,
                        tint = savingGreen(),
                        modifier = Modifier.size(15.dp),
                    )
                    Spacer(Modifier.width(7.dp))
                    Text(
                        text = feature,
                        fontSize = 12.sp,
                        lineHeight = 15.sp,
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                }
            }
            if (upgrade != null) {
                Spacer(Modifier.height(8.dp))
                Text(
                    text = stringResource(R.string.plans_difference),
                    fontSize = 10.5.sp,
                    lineHeight = 14.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            plan.rupees[months]?.let { price ->
                Spacer(Modifier.height(7.dp))
                Box(
                    Modifier.fillMaxWidth().height(1.dp)
                        .background(MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)),
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = if (price == 0) {
                        stringResource(R.string.plans_free_days, trialDays)
                    } else {
                        stringResource(R.string.plans_paid_once, price, periodLabel(months))
                    },
                    fontSize = 10.5.sp,
                    lineHeight = 14.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

@Composable
private fun PlanPrice(plan: AddonPlan, months: Int, trialDays: Int) {
    val price = plan.rupees[months] ?: return
    val saving = plan.saving(months)
    Column {
        if (saving > 0) {
            Text(
                text = "₹${plan.fullPrice(months)}",
                fontSize = 12.sp,
                lineHeight = 14.sp,
                textDecoration = TextDecoration.LineThrough,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Row {
            Text(
                text = "₹$price",
                fontSize = 27.sp,
                lineHeight = 31.sp,
                color = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.alignByBaseline(),
            )
            Spacer(Modifier.width(5.dp))
            Text(
                text = when (months) {
                    0 -> stringResource(R.string.plans_for_days, trialDays)
                    1 -> stringResource(R.string.plans_per_month)
                    else -> stringResource(R.string.plans_for_period, periodLabel(months))
                },
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.alignByBaseline(),
            )
        }
        if (saving > 0) {
            val exact = price % months == 0
            val monthly = Math.round(price.toFloat() / months)
            Text(
                text = stringResource(if (exact) R.string.plans_save else R.string.plans_save_about, saving, monthly),
                fontSize = 12.sp,
                lineHeight = 15.sp,
                color = savingGreen(),
            )
        }
    }
}

@Composable
private fun OffBadge(percent: Int) {
    Text(
        text = stringResource(R.string.plans_off, percent),
        fontSize = 11.sp,
        lineHeight = 14.sp,
        fontWeight = FontWeight.Bold,
        maxLines = 1,
        color = savingGreen(),
        modifier = Modifier
            .clip(RoundedCornerShape(7.dp))
            .background(savingGreen().copy(alpha = 0.16f))
            .padding(horizontal = 8.dp, vertical = 3.dp),
    )
}

/** The saving colour, dark enough to read on the light theme's cards. */
@Composable
private fun savingGreen(): Color =
    if (MaterialTheme.colorScheme.background.luminance() > 0.5f) Color(0xFF087443) else Color(0xFF34D399)
