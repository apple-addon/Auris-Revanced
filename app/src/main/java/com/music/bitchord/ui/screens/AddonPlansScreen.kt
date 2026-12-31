package com.music.bitchord.ui.screens

import com.music.bitchord.ui.components.LocalSidePane
import com.music.bitchord.ui.inOrder
import com.music.bitchord.ui.uiText
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.SystemClock
import android.widget.Toast
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import com.music.bitchord.words.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.music.bitchord.R
import com.music.bitchord.auth.AppAuth
import com.music.bitchord.data.apple.AddonDashboardException
import com.music.bitchord.data.apple.AddonDashboardState
import com.music.bitchord.data.apple.AddonOffline
import com.music.bitchord.data.apple.AddonPaypalOrder
import com.music.bitchord.data.apple.AddonPlan
import com.music.bitchord.data.apple.AddonPlans
import com.music.bitchord.data.apple.AddonUpiReservation
import com.music.bitchord.data.apple.AppleAddonDashboard
import com.music.bitchord.data.apple.FREE_TIER
import com.music.bitchord.data.apple.FULL_TIER
import com.music.bitchord.data.apple.HeldPayment
import com.music.bitchord.data.apple.OWN_TIER
import com.music.bitchord.data.apple.PayDesk
import com.music.bitchord.data.apple.PayServer
import com.music.bitchord.data.apple.PayStep
import com.music.bitchord.data.apple.PlanAccess
import com.music.bitchord.data.apple.PlanCatalogue
import com.music.bitchord.data.apple.PlanGate
import com.music.bitchord.data.apple.PlanMove
import com.music.bitchord.data.apple.PlanOrder
import com.music.bitchord.data.apple.PlanPay
import com.music.bitchord.data.apple.planMove
import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.words.word
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** The way out of the plans page, which a payment on it may want to have a word in. */
internal object PlanPayment {
    internal var guard: ((() -> Unit) -> Unit)? = null

    /** One step back inside the page; false when the page itself is to be left. */
    internal var step: (() -> Boolean)? = null

    val held: Boolean get() = guard != null

    /** The last page of a payment led back here. */
    var cameBack by mutableStateOf(false)

    /** A payment has the page: its title says so. */
    var shown by mutableStateOf(false)
        internal set

    /** Asks before anything leaves an amount that is held; with none, [go] just goes. */
    fun leaving(go: () -> Unit) {
        guard?.invoke(go) ?: go()
    }

    /** The arrow at the top: from a payment to the plans, from the plans to where they were opened. */
    fun back(go: () -> Unit) {
        if (step?.invoke() != true) leaving(go)
    }
}

/** The plan as the server has it now, with its limits. */
private suspend fun refreshPlan(): AddonDashboardState? {
    val token = AppAuth.session.value?.sessionToken?.takeIf { it.isNotBlank() } ?: return null
    return try {
        AppleAddonDashboard.fetchState(token)
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }
}

private class SitePayServer(private val context: Context) : PayServer {
    private fun token(): String {
        AddonOffline.reason(context)?.let { throw AddonDashboardException(it) }
        return AppAuth.session.value?.sessionToken?.takeIf { it.isNotBlank() }
            ?: throw AddonDashboardException(context.word(R.string.plans_sign_in_again))
    }

    override suspend fun reserveUpi(tier: String, months: Int): AddonUpiReservation =
        AppleAddonDashboard.reserveUpi(token(), tier, months).also {
            if (it.upiLink.isBlank()) throw AddonDashboardException(context.word(R.string.plans_no_upi))
        }

    override suspend fun upiPaid(held: AddonUpiReservation) = AppleAddonDashboard.upiPaid(token(), held)
    override suspend fun cancelUpi() = AppleAddonDashboard.cancelUpi(token())
    override suspend fun startPage(door: String, tier: String, months: Int, way: String) = AppleAddonDashboard.startPage(token(), door, tier, months, way)
    override suspend fun pageStatus(order: AddonPaypalOrder) = AppleAddonDashboard.pageStatus(token(), order)

    override suspend fun account(): AddonDashboardState? {
        AppAuth.refresh(context, quiet = true)
        return refreshPlan()
    }

    override suspend fun readAgain() {
        AddonPlans.refresh(context)
        refreshPlan()
    }
}

private fun orderOf(plan: AddonPlan, months: Int, from: PlanCatalogue, have: PlanAccess) =
    PlanOrder(plan.tier, plan.name, months, plan.prices[months], from.pay, planMove(have, plan, System.currentTimeMillis() / 1_000), plan.autopay, "${plan.tier}:$months" in from.cards)

/**
 * The plans as the server lists them for this person: rupees in India, dollars abroad, what can be bought now and how
 * it is paid. Nothing of that is guessed here. Choosing one opens its payment in place of the list.
 */
@Composable
fun AddonPlansScreen(
    contentPadding: PaddingValues,
    modifier: Modifier = Modifier,
    /** The account, where one's own Apple Music is connected. */
    onOpenAccount: () -> Unit = {},
    onContact: () -> Unit = {},
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val scope = rememberCoroutineScope()
    val loaded by AddonPlans.catalogue.collectAsStateWithLifecycle()
    val listed = loaded ?: remember { AddonPlans.saved(context) }
    // The offer ends while the page is open too, and without internet.
    val now by produceState(System.currentTimeMillis() / 1_000, listed.offerEnds) {
        val end = listed.offerEnds ?: return@produceState
        do {
            value = System.currentTimeMillis() / 1_000
            delay(((end - value) * 1_000).coerceIn(1_000, 60_000))
        } while (value < end)
    }
    val catalogue = remember(listed, listed.at(now) == listed) { listed.at(now) }
    val access by PlanGate.access.collectAsStateWithLifecycle()
    var working by remember { mutableStateOf(false) }

    fun say(message: String) = Toast.makeText(context, message, Toast.LENGTH_SHORT).show()

    val desk = remember {
        PayDesk(SitePayServer(context), SystemClock::elapsedRealtime) { AddonOffline.explain(context, it, R.string.plans_failed) }.also { desk ->
            // One that was waiting when Android closed the app goes on waiting.
            HeldPayment.read(context, AppAuth.session.value?.subject)?.let { held ->
                val plan = catalogue.plans.firstOrNull { it.tier == held.tier }
                desk.restore(
                    PlanOrder(
                        held.tier, held.name, held.months, plan?.prices?.get(held.months), if (held.upi != null) PlanPay.UPI else if (catalogue.pay == PlanPay.NONE) PlanPay.PAYPAL else catalogue.pay,
                        plan?.let { planMove(access, it, System.currentTimeMillis() / 1_000) } ?: PlanMove.NEW,
                        plan?.autopay, "${held.tier}:${held.months}" in catalogue.cards,
                    ),
                    held, endsAt = SystemClock.elapsedRealtime() + (held.endsAt - System.currentTimeMillis()),
                )
            }
        }
    }
    LaunchedEffect(desk.order, desk.step) {
        val account = AppAuth.session.value?.subject
        HeldPayment.keep(context, if (account == null) null else heldNow(account, desk.order, desk.step))
    }
    // Asked while the page can be seen, and so at once when they come back from the bank's app or from PayPal.
    // Behind the tab with a page to pay on it goes on, so that the tab closes when the answer is here.
    val onPage = desk.step is PayStep.Paypal
    LaunchedEffect(desk, onPage) { lifecycle.repeatOnLifecycle(if (onPage) Lifecycle.State.CREATED else Lifecycle.State.STARTED) { desk.watch() } }
    LaunchedEffect(desk) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            desk.seen = true
            try {
                awaitCancellation()
            } finally {
                desk.seen = false
            }
        }
    }
    LaunchedEffect(desk) {
        snapshotFlow { desk.step }.collect { step ->
            val answered = step is PayStep.Paid || step == PayStep.Failed || step == PayStep.Closed || step == PayStep.Refunded
            if (answered && !lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) context.toFront()
        }
    }
    // Back from the last page of a payment, wherever they had left this one: its answer is what they came for.
    LaunchedEffect(PlanPayment.cameBack) {
        if (!PlanPayment.cameBack) return@LaunchedEffect
        PlanPayment.cameBack = false
        if (desk.waiting) desk.show()
    }

    // On every visit, and again when the internet comes back.
    LaunchedEffect(Unit) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            AppSettings.effectiveOffline.collect { offline -> if (!offline) AddonPlans.refresh(context) }
        }
    }

    // What was asked for while an amount is held; it happens once the payment is cancelled.
    var afterCancel by remember { mutableStateOf<(() -> Unit)?>(null) }
    var cancelling by remember { mutableStateOf(false) }
    fun leavePayment() {
        if (desk.holding) afterCancel = {} else desk.leave()
    }
    DisposableEffect(desk.holding, desk.open) {
        PlanPayment.guard = if (desk.holding) ({ go -> if (!cancelling) afterCancel = go }) else null
        val step: (() -> Boolean)? = if (desk.open) ({ leavePayment(); true }) else null
        PlanPayment.step = step
        PlanPayment.shown = desk.open
        onDispose {
            // Not what the page of a newer window has put in its place.
            if (PlanPayment.step === step) {
                PlanPayment.guard = null
                PlanPayment.step = null
                PlanPayment.shown = false
            }
        }
    }
    afterCancel?.let { next ->
        CancelQuestion(
            busy = cancelling,
            onKeep = { afterCancel = null },
            onCancel = {
                cancelling = true
                scope.launch {
                    try {
                        val gone = desk.cancel()
                        afterCancel = null
                        if (gone) next()
                    } finally {
                        cancelling = false
                    }
                }
            },
        )
    }

    fun openPage(url: String) = AppAuth.openWebTab(context, Uri.parse(url))

    fun copy(text: String, said: Int) {
        clipboard.setText(AnnotatedString(text))
        say(context.word(said))
    }

    // "Tell me" while a plan is closed; a second tap takes it back.
    fun tell(plan: AddonPlan, months: Int, wished: Boolean) = scope.launch {
        AddonOffline.reason(context)?.let { return@launch say(it) }
        working = true
        try {
            AppleAddonDashboard.tellMe(AppAuth.session.value?.sessionToken.orEmpty(), plan.tier.takeUnless { wished }, months)
            say(context.word(if (wished) R.string.plans_tell_undone else R.string.plans_tell_done))
            refreshPlan()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            say(AddonOffline.explain(context, e, R.string.plans_failed))
        } finally {
            working = false
        }
    }

    var stopAsked by remember { mutableStateOf(false) }
    if (stopAsked) StopAutopayQuestion(::say, onClose = { stopAsked = false })

    fun startFree() = scope.launch {
        AddonOffline.reason(context)?.let { return@launch say(it) }
        working = true
        try {
            AppleAddonDashboard.startTrial(AppAuth.session.value?.sessionToken.orEmpty())
            AppAuth.refresh(context, quiet = true)
            refreshPlan()
            say(context.word(R.string.plans_trial_ready))
            onOpenAccount()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            say(AddonOffline.explain(context, e, R.string.plans_failed))
            AddonPlans.refresh(context)
        } finally {
            working = false
        }
    }

    // Beside the list of Settings the page's name stands over it, not in it.
    LocalSidePane.current?.let { pane ->
        val name = if (desk.open) stringResource(R.string.pay_title) else uiText("Plans")
        SideEffect { if (pane.title != null) pane.title = name }
    }
    AnimatedContent(
        targetState = desk.order.takeIf { desk.open },
        contentKey = { it != null },
        // One goes before the other comes: two pages are never seen through each other.
        transitionSpec = { fadeIn(tween(220, delayMillis = 110)) togetherWith fadeOut(tween(110)) },
        label = "plans",
        modifier = modifier.fillMaxSize().background(MaterialTheme.colorScheme.background),
    ) { paying ->
        if (paying != null) {
            val upi = desk.step as? PayStep.Upi
            val left by produceState(0L, upi) {
                while (upi != null) {
                    value = ((upi.endsAt - SystemClock.elapsedRealtime()) / 1_000).coerceAtLeast(0)
                    delay(500)
                }
            }
            PaymentPage(
                order = paying, step = desk.step, contentPadding = contentPadding, busy = desk.busy, refused = desk.refused,
                left = left, upiApp = remember { hasUpiApp(context) },
                actions = PayActions(
                    pay = { door, way -> scope.launch { desk.pay(door, way, ::openPage) } },
                    openUpi = {
                        upi?.let { now ->
                            runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(now.held.upiLink))) }
                                .onFailure { say(context.word(R.string.plans_no_upi_app)) }
                        }
                    },
                    copyId = { upi?.let { copy(it.held.upiId, R.string.plans_upi_copied) } },
                    copyAmount = { upi?.let { copy(it.held.amount, R.string.pay_amount_copied) } },
                    openPaypal = { (desk.step as? PayStep.Paypal)?.let { openPage(it.order.url) } },
                    cancel = { if (desk.holding) afterCancel = {} else scope.launch { desk.cancel() } },
                    again = desk::again,
                    back = ::leavePayment,
                    contact = onContact,
                    connect = {
                        desk.leave()
                        onOpenAccount()
                    },
                ),
            )
        } else {
            PlanList(
                catalogue = catalogue, access = access, contentPadding = contentPadding, busy = working,
                waits = desk.waiting, onWaiting = desk::show,
                onChoose = { plan, months -> if (months == 0) startFree() else desk.choose(orderOf(plan, months, catalogue, access)) },
                onTell = { plan, months, wished -> tell(plan, months, wished) },
                onStopAutopay = { stopAsked = true },
            )
        }
    }
}

/** Lays the app over the tab that was opened from it; Android lets it only while that tab is what they look at. */
private fun Context.toFront() {
    val activity = generateSequence(this) { (it as? android.content.ContextWrapper)?.baseContext }.filterIsInstance<android.app.Activity>().firstOrNull() ?: return
    runCatching { activity.startActivity(Intent(activity, activity.javaClass).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)) }
}

private fun heldNow(account: String, order: PlanOrder?, step: PayStep): HeldPayment? {
    if (order == null) return null
    fun held(upi: AddonUpiReservation?, paypal: AddonPaypalOrder?, endsAt: Long) = HeldPayment(
        account, order.tier, order.name, order.months, upi, paypal, System.currentTimeMillis() + (endsAt - SystemClock.elapsedRealtime()),
    )
    return when (step) {
        is PayStep.Upi -> held(step.held, null, step.endsAt)
        is PayStep.TimeOver -> held(step.held, null, step.endsAt)
        is PayStep.Paypal -> held(null, step.order, step.endsAt)
        is PayStep.Checking -> held(null, step.order, step.endsAt)
        else -> null
    }
}

/** A tablet or a computer mostly has none: there the code is read with the phone that has one. */
private fun hasUpiApp(context: Context): Boolean = runCatching {
    context.packageManager.queryIntentActivities(Intent(Intent.ACTION_VIEW, Uri.parse("upi://pay")), 0).isNotEmpty()
}.getOrDefault(true)

@Composable
internal fun CancelQuestion(busy: Boolean, onKeep: () -> Unit, onCancel: () -> Unit) = AlertDialog(
    onDismissRequest = { if (!busy) onKeep() },
    title = { Text(stringResource(R.string.plans_cancel_title)) },
    text = { Text(stringResource(R.string.plans_cancel_text)) },
    confirmButton = {
        TextButton(enabled = !busy, onClick = onCancel) { Text(stringResource(R.string.plans_cancel_payment), color = MaterialTheme.colorScheme.error) }
    },
    dismissButton = { TextButton(enabled = !busy, onClick = onKeep) { Text(stringResource(R.string.plans_keep_waiting)) } },
)

/** The one that brings everything stands first, as on the website; the free days, if there are any, last. */
internal fun inShownOrder(plans: List<AddonPlan>): List<AddonPlan> =
    listOf(FULL_TIER, OWN_TIER, FREE_TIER).let { order -> plans.sortedBy { plan -> order.indexOf(plan.tier).takeIf { it >= 0 } ?: order.size } }

@Composable
internal fun PlanList(
    catalogue: PlanCatalogue,
    access: PlanAccess,
    contentPadding: PaddingValues,
    busy: Boolean,
    /** A payment may still arrive. */
    waits: Boolean,
    onWaiting: () -> Unit,
    onChoose: (AddonPlan, Int) -> Unit,
    onTell: (AddonPlan, Int, Boolean) -> Unit,
    onStopAutopay: () -> Unit = {},
) = PlanFamily(FULL_TIER) { BoxWithConstraints(Modifier.fillMaxSize()) {
    val plans = remember(catalogue, access.trialAvailable) { inShownOrder(catalogue.plans).filter { it.tier != FREE_TIER || catalogue.onSale(it, 0) && access.trialAvailable } }
    val paid = plans.filter { it.tier != FREE_TIER }
    // What every plan brings is said once, under them; a card has what is its own.
    val shared = remember(plans) { paid.map { it.features }.takeIf { it.size > 1 }?.reduce { all, next -> all.filter { it in next } }.orEmpty() }
    val sideBySide = maxWidth >= 640.dp && paid.size > 1
    val card: @Composable (AddonPlan, Modifier) -> Unit = { plan, place ->
        // The longest period first: it costs the least a month.
        var chosen by rememberSaveable(plan.tier) { mutableIntStateOf(plan.periods.last()) }
        val months = chosen.takeIf { it in plan.prices } ?: plan.periods.last()
        PlanCard(
            plan = plan, own = plan.features - shared.toSet(), months = months, onMonths = { chosen = it }, access = access,
            onSale = catalogue.onSale(plan, months), freeDays = catalogue.trialDays, offerEnds = catalogue.offerEnds, busy = busy,
            onChoose = { onChoose(plan, months) }, onTell = { onTell(plan, months, it) }, modifier = place,
        )
    }
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(contentPadding).padding(horizontal = 16.dp).padding(bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp), horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        val width = Modifier.widthIn(max = if (sideBySide) 980.dp else 560.dp).fillMaxWidth()
        Column(width) { com.music.bitchord.ui.components.PageTitle(uiText("Plans"), inset = 4.dp, below = 0.dp) }
        if (waits) PlanCardPlain(width, onClick = onWaiting) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                WaitingDot()
                Spacer(Modifier.width(12.dp))
                PlanHeading(stringResource(R.string.plans_payment_waits), modifier = Modifier.weight(1f))
                Chevron()
            }
        }
        access.autopay?.let { AutopayCard(it, onStopAutopay, width) }
        if (catalogue.note.isNotBlank()) PlanCardPlain(width) { PlanSaying(catalogue.note, MaterialTheme.colorScheme.onBackground, Modifier.semantics { liveRegion = LiveRegionMode.Polite }) }
        if (sideBySide) {
            Row(width.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(14.dp)) { paid.forEach { card(it, Modifier.weight(1f).fillMaxHeight()) } }
            (plans - paid.toSet()).forEach { card(it, width) }
        } else {
            plans.forEach { key(it.tier) { card(it, width) } }
        }
        if (shared.isNotEmpty()) PlanCardPlain(width) {
            PlanHeading(stringResource(R.string.plans_in_both))
            Spacer(Modifier.height(8.dp))
            shared.forEach { PlanPoint(Icons.Rounded.Check, it.inOrder(), MaterialTheme.colorScheme.onBackground, planGreen()) }
        }
        if (catalogue.pay != PlanPay.NONE) PlanCardPlain(width) {
            PlanHeading(stringResource(R.string.plans_how_you_pay))
            Spacer(Modifier.height(8.dp))
            val points = listOf(
                if (catalogue.pay == PlanPay.PAYPAL) R.string.plans_by_paypal else R.string.plans_by_upi,
                if (paid.any { it.autopay != null }) R.string.auto_if_chosen else R.string.plans_nothing_renews,
            )
            points.forEach { PlanPoint(Icons.Rounded.Check, stringResource(it), MaterialTheme.colorScheme.onBackground, planGreen()) }
        }
    }
} }

@Composable
private fun PlanCard(
    plan: AddonPlan,
    /** What this plan has and the other one has not. */
    own: List<String>,
    months: Int,
    onMonths: (Int) -> Unit,
    access: PlanAccess,
    onSale: Boolean,
    freeDays: Int,
    /** The offer's last second; null with none. */
    offerEnds: Long?,
    busy: Boolean,
    onChoose: () -> Unit,
    /** With whether it was asked for already. */
    onTell: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val look = planLook(plan.tier)
    val mine = access.tier == plan.tier
    val price = plan.prices.getValue(months)
    val move = planMove(access, plan, System.currentTimeMillis() / 1_000)
    PlanPlate(look, modifier) {
        // Beside a long word there is no room for it on a narrow phone with large letters: it stands over the name.
        val tight = tightPage()
        val badge: @Composable (Modifier) -> Unit = {
            Text(
                text = stringResource(R.string.plans_yours), color = look.light, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1,
                modifier = it.clip(CircleShape).background(look.ink).padding(horizontal = 11.dp, vertical = 5.dp),
            )
        }
        if (mine && tight) badge(Modifier.padding(bottom = 10.dp))
        Row(verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f)) {
                PlanHeading(plan.name.inOrder(), look.ink)
                PlanSaying(plan.headline.inOrder(), look.soft, Modifier.padding(top = 2.dp))
            }
            if (mine && !tight) badge(Modifier.padding(start = 10.dp))
        }
        Crossfade(targetState = price, animationSpec = tween(180), label = "price", modifier = Modifier.padding(top = 14.dp)) { shown ->
            Row {
                PlanFigure(shown.price, look.ink, 60, Modifier.alignByBaseline())
                if (months > 0) PlanSaying(stringResource(R.string.plans_a_month), look.ink, Modifier.padding(start = 8.dp).alignByBaseline())
            }
        }
        if (offerEnds != null && price.usual.isNotBlank() && price.usual != price.price) OfferLine(price.usual, offerEnds, look, Modifier.padding(top = 2.dp))
        if (plan.periods.size > 1) {
            Spacer(Modifier.height(14.dp))
            Periods(plan, months, look, onMonths)
        } else {
            PlanSaying(if (months == 0) stringResource(R.string.plans_free_days, freeDays) else stringResource(R.string.plans_one_at_a_time), look.soft, Modifier.padding(top = 6.dp))
        }
        Spacer(Modifier.height(16.dp))
        val wished = access.wish == "${plan.tier}:$months"
        // Months that are not open: nothing to buy, but something to ask for.
        val closed = !onSale && months > 0
        PlanButton(
            text = when {
                months == 0 -> stringResource(R.string.plans_start_now)
                closed -> stringResource(if (wished) R.string.plans_tell_waiting else R.string.plans_tell_me)
                mine || move == PlanMove.SAME -> stringResource(R.string.addon_renew)
                move == PlanMove.UP || move == PlanMove.AFTER -> stringResource(R.string.plans_change_to, plan.name.inOrder())
                else -> stringResource(R.string.plans_choose_this)
            },
            onClick = { if (closed) onTell(wished) else onChoose() },
            look = look, quiet = closed, busy = busy, enabled = closed || onSale && move.possible, modifier = Modifier.fillMaxWidth(),
        )
        val note = when {
            closed || months == 0 -> null
            move == PlanMove.OTHER_WAITS -> stringResource(R.string.plans_next_paid, access.nextName.inOrder(), longDay(access.nextStart))
            move == PlanMove.TOO_EARLY -> access.renewNote
            move == PlanMove.BY_ITSELF -> stringResource(R.string.auto_on)
            move == PlanMove.AUTOPAY_FIRST -> stringResource(R.string.auto_stop_first)
            else -> moveWords(move)
        }
        if (!note.isNullOrBlank()) PlanSaying(note, look.ink, Modifier.fillMaxWidth().padding(top = 10.dp), centred = true)
        if (own.isNotEmpty()) {
            Spacer(Modifier.height(12.dp))
            own.forEach { PlanPoint(Icons.Rounded.Check, it.inOrder(), look.ink) }
        }
    }
}

/** The price without the offer, crossed out, and how long the offer lasts. */
@Composable
private fun OfferLine(usual: String, ends: Long, look: PlanLook, modifier: Modifier = Modifier) {
    val until = stringResource(R.string.plans_offer_until, longDay(ends))
    // A crossed-out price is read out like any other: said in words.
    val spoken = stringResource(R.string.plans_usually, usual.inOrder()) + ". " + until
    Text(
        text = buildAnnotatedString {
            withStyle(SpanStyle(color = look.soft, textDecoration = TextDecoration.LineThrough)) { append(usual.inOrder()) }
            append("   ")
            withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) { append(until) }
        },
        color = look.ink, fontSize = 15.sp, lineHeight = 20.sp,
        modifier = modifier.clearAndSetSemantics { contentDescription = spoken },
    )
}

/** One month or three, each with what it costs a month and what is paid: nobody finds out about the sum at the end. */
@Composable
private fun Periods(plan: AddonPlan, selected: Int, look: PlanLook, onSelect: (Int) -> Unit) = Row(
    modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min).selectableGroup(),
    horizontalArrangement = Arrangement.spacedBy(10.dp),
) {
    plan.periods.forEach { period ->
        val on = period == selected
        val price = plan.prices.getValue(period)
        val fill by animateColorAsState(if (on) look.light else look.tile, label = "period")
        val edge by animateColorAsState(if (on) look.ink else look.ink.copy(alpha = 0f), label = "edge")
        val shape = RoundedCornerShape(18.dp)
        Column(
            modifier = Modifier.weight(1f).fillMaxHeight().clip(shape).background(fill).border(2.dp, edge, shape)
                .selectable(selected = on, role = Role.RadioButton) { onSelect(period) }
                .padding(horizontal = 14.dp, vertical = 13.dp),
        ) {
            Text(periodLabel(period), color = look.ink, fontSize = 16.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold)
            Text(
                text = if (period == 1) stringResource(R.string.plans_one_at_a_time)
                else if (price.percentLess > 0) stringResource(R.string.plans_pay_once_less, price.total.inOrder(), price.percentLess)
                else stringResource(R.string.plans_pay_once, price.total.inOrder()),
                color = look.soft, fontSize = 13.sp, lineHeight = 17.sp, modifier = Modifier.padding(top = 4.dp).weight(1f, fill = false),
            )
            if (price.percentLess > 0) {
                Spacer(Modifier.height(8.dp))
                Text(
                    text = stringResource(R.string.plans_best_value), color = look.light, fontSize = 12.sp, lineHeight = 15.sp, fontWeight = FontWeight.SemiBold,
                    // Two lines in some languages: a circle would cut their corners.
                    modifier = Modifier.clip(RoundedCornerShape(11.dp)).background(look.ink).padding(horizontal = 9.dp, vertical = 3.dp),
                )
            }
        }
    }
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

/** The mark of what is included, dark enough to read on the light theme's cards. */
@Composable
internal fun planGreen(): Color =
    if (MaterialTheme.colorScheme.background.luminance() > 0.5f) Color(0xFF087443) else Color(0xFF34D399)
