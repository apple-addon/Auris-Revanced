package com.music.bitchord.ui.screens

import com.music.bitchord.data.apple.HeldPayment
import com.music.bitchord.ui.inOrder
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
import com.music.bitchord.data.apple.ShownPrice
import com.music.bitchord.data.apple.PlanPay
import com.music.bitchord.data.apple.AddonPaypalStatus
import com.music.bitchord.data.apple.AddonPaypalOrder
import com.music.bitchord.data.apple.AddonUpiReservation
import com.music.bitchord.data.apple.AppleAddonDashboard
import com.music.bitchord.data.apple.PlanCatalogue
import com.music.bitchord.data.apple.PlanGate
import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.ui.components.QrCode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Date
import java.util.Locale

@Composable
private fun periodLabel(months: Int): String =
    if (months == 1) stringResource(R.string.plans_one_month) else stringResource(R.string.plans_months, months)

/** An amount held for one plan, and when the server lets go of it (elapsed time). */
private class Checkout(
    val tier: String,
    val name: String,
    val months: Int,
    /** Paid with a UPI app, or, in other countries, on PayPal's page. */
    val upi: AddonUpiReservation?,
    val paypal: AddonPaypalOrder?,
    val endsAt: Long,
)

private fun HeldPayment.checkout() = Checkout(
    tier, name, months, upi, paypal,
    endsAt = SystemClock.elapsedRealtime() + (endsAt - System.currentTimeMillis()),
)

private fun Checkout.held(account: String) = HeldPayment(
    account, tier, name, months, upi, paypal,
    endsAt = System.currentTimeMillis() + (endsAt - SystemClock.elapsedRealtime()),
)

/** Asks before anything leaves a payment that is waiting; with none, [leaving] just goes. */
internal object PlanPayment {
    internal var guard: ((() -> Unit) -> Unit)? = null

    val held: Boolean get() = guard != null

    fun leaving(go: () -> Unit) {
        guard?.invoke(go) ?: go()
    }
}

/** The plan without an Apple account of one's own. */
private const val FULL_TIER = "full"

private const val PAID_CHECK_MS = 3_000L

/** After the time is over the bank's message can still come: asked this often, for ten minutes. */
private const val LATE_CHECK_MS = 10_000L
private const val LATE_CHECKS = 60

/** PayPal's page is open in the browser: asked this often while the app is in front. */
private const val PAYPAL_CHECK_MS = 2_000L

/** PayPal keeps an order for three hours. */
private const val PAYPAL_WAIT_MS = 3 * 60 * 60 * 1_000L

/** One payment at a time: what is being paid, what to tell, and [start] (plan, months). */
private class PlanPayments(
    val busy: Boolean,
    val checkout: Checkout?,
    val notice: String?,
    val say: (String) -> Unit,
    val start: (AddonPlan, Int, PlanPay) -> Unit,
)

/** The plan as the server has it now, with its limits. */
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
    // One that was waiting when Android closed the app goes on waiting.
    val kept = remember { HeldPayment.read(context, AppAuth.session.value?.subject) }
    var checkout by remember {
        mutableStateOf(kept?.checkout()?.takeIf { SystemClock.elapsedRealtime() < it.endsAt })
    }
    var notice by rememberSaveable { mutableStateOf<String?>(null) }
    // What was asked for while a payment waits; it happens once the payment is cancelled.
    var afterCancel by remember { mutableStateOf<(() -> Unit)?>(null) }
    var cancelling by remember { mutableStateOf(false) }
    // Ran out of time, but may have been paid in it.
    var late by remember { mutableStateOf(kept?.checkout()?.takeIf { checkout == null }) }

    fun say(message: String) = Toast.makeText(context, message, Toast.LENGTH_SHORT).show()

    fun token() = AppAuth.session.value?.sessionToken.orEmpty()

    suspend fun paid(open: Checkout): Boolean = try {
        when {
            open.upi != null -> AppleAddonDashboard.upiPaid(token(), open.upi)
            else -> open.paypal != null &&
                AppleAddonDashboard.paypalStatus(token(), open.paypal.id) == AddonPaypalStatus.PAID
        }
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        false // Asked again in a moment.
    }

    suspend fun finish(open: Checkout) {
        val starts = (open.upi?.starts ?: 0L) * 1000
        notice = when {
            starts > System.currentTimeMillis() + 60_000 ->
                context.getString(R.string.plans_paid_starts, open.name, DateFormat.getDateInstance().format(Date(starts)))
            open.upi?.renewal == true -> context.getString(R.string.plans_paid_renewed, open.name)
            // Nothing to link: this plan brings its own Apple Music.
            open.tier == FULL_TIER -> context.getString(R.string.plans_paid_full, open.name)
            else -> context.getString(R.string.plans_paid_new, open.name)
        }
        afterCancel = null
        // Before the box goes: closing it ends the wait this may run in.
        AppAuth.refresh(context, quiet = true)
        checkout = null
        refreshPlan()
    }

    LaunchedEffect(checkout, late) {
        val open = checkout ?: late
        val account = AppAuth.session.value?.subject
        HeldPayment.keep(context, if (open == null || account == null) null else open.held(account))
    }

    DisposableEffect(checkout) {
        PlanPayment.guard = if (checkout == null) null else { go -> if (!cancelling) afterCancel = go }
        onDispose { PlanPayment.guard = null }
    }

    // Waits for the payment. Leaving for the UPI app and coming back keeps it going.
    LaunchedEffect(checkout) {
        val open = checkout?.takeIf { it.upi != null } ?: return@LaunchedEffect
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

    // PayPal is paid on its own page, in the browser: asked while the app is in
    // front, and so at once when the listener comes back from there.
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(checkout) {
        val open = checkout ?: return@LaunchedEffect
        val order = open.paypal ?: return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (checkout === open) {
                val status = try {
                    AppleAddonDashboard.paypalStatus(token(), order.id)
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    AddonPaypalStatus.WAITING // Asked again in a moment.
                }
                val over = when (status) {
                    AddonPaypalStatus.PAID -> return@repeatOnLifecycle finish(open)
                    AddonPaypalStatus.CHECKING -> R.string.plans_paypal_checking
                    AddonPaypalStatus.REFUNDED -> R.string.plans_paypal_refunded
                    AddonPaypalStatus.OVER -> R.string.plans_paypal_over
                    AddonPaypalStatus.WAITING ->
                        if (SystemClock.elapsedRealtime() > open.endsAt) R.string.plans_paypal_over else null
                }
                if (over != null) {
                    notice = context.getString(over)
                    afterCancel = null
                    checkout = null
                    return@repeatOnLifecycle
                }
                delay(PAYPAL_CHECK_MS)
            }
        }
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

    val start: (AddonPlan, Int, PlanPay) -> Unit = choose@{ plan, months, pay ->
        if (busy) return@choose
        AddonOffline.reason(context)?.let { return@choose say(it) }
        val token = token()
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
                } else if (pay == PlanPay.PAYPAL) {
                    val order = AppleAddonDashboard.startPaypal(token, plan.tier, months)
                    checkout = Checkout(
                        plan.tier, plan.name, months, upi = null, paypal = order,
                        endsAt = SystemClock.elapsedRealtime() + PAYPAL_WAIT_MS,
                    )
                    AppAuth.openWebTab(context, Uri.parse(order.url))
                } else {
                    val held = AppleAddonDashboard.reserveUpi(token, plan.tier, months)
                    if (held.upiLink.isBlank()) throw AddonDashboardException(context.getString(R.string.plans_no_upi))
                    checkout = Checkout(
                        plan.tier, plan.name, months, upi = held, paypal = null,
                        endsAt = SystemClock.elapsedRealtime() + held.expiresIn * 1000,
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
                                    if (open.upi != null) runCatching { AppleAddonDashboard.cancelUpi(token()) }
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
    val access by PlanGate.access.collectAsStateWithLifecycle()
    val payments = rememberPlanPayments()
    val scope = rememberCoroutineScope()
    var telling by remember { mutableStateOf(false) }

    // "Tell me" while a plan is closed; a second tap takes it back.
    fun tell(plan: AddonPlan, months: Int, wished: Boolean) {
        val reason = AddonOffline.reason(context)
        if (reason != null) return payments.say(reason)
        telling = true
        scope.launch {
            try {
                AppleAddonDashboard.tellMe(AppAuth.session.value?.sessionToken.orEmpty(), plan.tier.takeUnless { wished }, months)
                payments.say(context.getString(if (wished) R.string.plans_tell_undone else R.string.plans_tell_done))
                refreshPlan()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                payments.say(AddonOffline.explain(context, e, R.string.plans_failed))
            } finally {
                telling = false
            }
        }
    }

    // On every visit, and again when the internet comes back.
    LaunchedEffect(Unit) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            AppSettings.effectiveOffline.collect { offline -> if (!offline) AddonPlans.refresh(context) }
        }
    }

    val card: @Composable (AddonPlan, Modifier) -> Unit = { plan, place ->
        // The longest period first: it costs the least a month.
        var chosen by rememberSaveable(plan.tier) { mutableIntStateOf(plan.periods.last()) }
        val months = chosen.takeIf { it in plan.prices } ?: plan.periods.last()
        PlanCard(
            plan = plan,
            months = months,
            onMonths = { picked -> if (picked != months) PlanPayment.leaving { chosen = picked } },
            mine = access.tier == plan.tier,
            onSale = catalogue.onSale(plan, months) && (months > 0 || access.trialAvailable),
            wished = access.wish == "${plan.tier}:$months",
            onTell = { tell(plan, months, access.wish == "${plan.tier}:$months") },
            freeDays = catalogue.trialDays,
            busy = payments.busy || telling,
            checkout = payments.checkout?.takeIf { it.tier == plan.tier && it.months == months },
            onChoose = { PlanPayment.leaving { payments.start(plan, months, catalogue.pay) } },
            onCancel = { PlanPayment.leaving { payments.say(context.getString(R.string.plans_cancelled)) } },
            say = payments.say,
            modifier = place,
        )
    }

    BoxWithConstraints(modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        val wide = maxWidth >= 700.dp
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(contentPadding)
                .padding(horizontal = 16.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            payments.notice?.let { PlanNotice(it) }
            catalogue.note.takeIf { it.isNotBlank() }?.let { PlanNotice(it) }
            if (wide && catalogue.plans.size > 1) {
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    catalogue.plans.forEach { plan -> card(plan, Modifier.weight(1f)) }
                }
            } else {
                catalogue.plans.forEach { plan ->
                    card(plan, Modifier.align(Alignment.CenterHorizontally).widthIn(max = 560.dp))
                }
            }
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

/** In place of a page the listener's plan leaves out: says so, with the way to the plans. */
@Composable
internal fun PlanNeededPage(
    title: String?,
    contentPadding: PaddingValues,
    onOpenPlans: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val access by PlanGate.access.collectAsStateWithLifecycle()
    // Perhaps the plan has changed since: then the page opens by itself.
    LaunchedEffect(Unit) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            AppSettings.effectiveOffline.collect { offline -> if (!offline) refreshPlan() }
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
            Button(onClick = onOpenPlans, shape = CircleShape) { Text(stringResource(R.string.plans_see)) }
        }
    }
}

/** PayPal's page is open in the browser: the way back to it, and out of it. */
@Composable
private fun PaypalBox(order: AddonPaypalOrder, total: String, onCancel: () -> Unit) {
    val context = LocalContext.current
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = stringResource(R.string.plans_paypal_waiting),
            fontSize = 15.sp,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onBackground,
        )
        Text(
            text = stringResource(R.string.plans_paypal_note),
            fontSize = 12.sp,
            lineHeight = 16.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 3.dp, bottom = 10.dp),
        )
        Button(
            onClick = { AppAuth.openWebTab(context, Uri.parse(order.url)) },
            modifier = Modifier.fillMaxWidth().height(40.dp),
            shape = CircleShape,
            contentPadding = PaddingValues(horizontal = 12.dp),
        ) { Text(stringResource(R.string.plans_pay_paypal, order.total.ifBlank { total }), fontSize = 14.sp, fontWeight = FontWeight.SemiBold) }
        Spacer(Modifier.height(8.dp))
        OutlinedButton(
            onClick = onCancel,
            modifier = Modifier.fillMaxWidth().height(40.dp),
            shape = CircleShape,
            contentPadding = PaddingValues(horizontal = 12.dp),
        ) { Text(stringResource(R.string.plans_cancel_payment), fontSize = 14.sp, fontWeight = FontWeight.SemiBold) }
    }
}

/** The QR for [checkout], a button for paying on this phone, and the time left. */
@Composable
private fun PayBox(checkout: Checkout, held: AddonUpiReservation, onCancel: () -> Unit, say: (String) -> Unit) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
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
    plan: AddonPlan,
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
        plan.periods.forEach { period ->
            val on = period == selected
            val fill by animateColorAsState(
                if (on) MaterialTheme.colorScheme.background.copy(alpha = 0.7f) else Color.Transparent,
                label = "period",
            )
            val less = plan.prices.getValue(period).percentLess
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
                if (less > 0) {
                    Text(
                        text = stringResource(R.string.plans_less, less),
                        fontSize = 10.5.sp,
                        lineHeight = 14.sp,
                        maxLines = 1,
                        fontWeight = FontWeight.Bold,
                        color = savingGreen(),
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
    onMonths: (Int) -> Unit,
    /** The listener has this plan now. */
    mine: Boolean,
    onSale: Boolean,
    /** Not on sale, and the listener asked to hear when it is. */
    wished: Boolean,
    onTell: () -> Unit,
    freeDays: Int,
    busy: Boolean,
    checkout: Checkout?,
    onChoose: () -> Unit,
    onCancel: () -> Unit,
    say: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val price = plan.prices.getValue(months)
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
                if (mine) MineBadge()
            }
            Spacer(Modifier.height(5.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                plan.chips.forEach { chip ->
                    Text(
                        text = chip.inOrder(),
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
            Crossfade(targetState = price, label = "price") { shown -> PlanPrice(shown, monthly = months > 0) }
            if (plan.periods.size > 1) {
                Spacer(Modifier.height(8.dp))
                PeriodSwitch(plan, months, onMonths)
            }
            Spacer(Modifier.height(10.dp))

            val text = when {
                months == 0 -> stringResource(if (onSale) R.string.plans_start_now else R.string.plans_new_members)
                onSale -> stringResource(R.string.plans_get, plan.name)
                else -> stringResource(if (wished) R.string.plans_tell_waiting else R.string.plans_tell_me)
            }
            // Months that are not open yet: there is nothing to buy, but something to ask for.
            val closed = !onSale && months > 0
            val enabled = (onSale || closed) && !busy
            val onClick = if (closed) onTell else onChoose
            val size = Modifier.fillMaxWidth().height(40.dp)
            val inside = PaddingValues(horizontal = 12.dp)
            if (checkout != null) {
                checkout.upi?.let { PayBox(checkout, it, onCancel, say) }
                checkout.paypal?.let { PaypalBox(it, price.total, onCancel) }
            } else if (plan.best) {
                Button(
                    onClick = onClick,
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
                    onClick = onClick,
                    enabled = enabled,
                    modifier = size,
                    shape = CircleShape,
                    contentPadding = inside,
                ) { Text(text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold) }
            }
            Spacer(Modifier.height(9.dp))
            Text(
                text = plan.headline,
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
            Spacer(Modifier.height(7.dp))
            Box(
                Modifier.fillMaxWidth().height(1.dp)
                    .background(MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)),
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = if (months == 0) stringResource(R.string.plans_free_days, freeDays)
                else stringResource(R.string.plans_paid_once, price.total, periodLabel(months)),
                fontSize = 11.sp,
                lineHeight = 15.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun PlanPrice(price: ShownPrice, monthly: Boolean) {
    Row {
        Text(
            text = price.price,
            fontSize = 27.sp,
            lineHeight = 31.sp,
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.alignByBaseline(),
        )
        if (!monthly) return@Row
        Spacer(Modifier.width(5.dp))
        Text(
            text = stringResource(R.string.plans_per_month),
            fontSize = 12.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.alignByBaseline(),
        )
    }
}

@Composable
private fun MineBadge() {
    Text(
        text = stringResource(R.string.plans_yours),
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
