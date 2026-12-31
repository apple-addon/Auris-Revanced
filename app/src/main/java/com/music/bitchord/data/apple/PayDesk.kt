package com.music.bitchord.data.apple

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first

/** What buying a plan does to the days somebody already has; the server's own rules (plans.schedule). */
internal enum class PlanMove {
    /** No plan is running. */
    NEW,

    /** The same plan again: its days come after the ones there are. */
    SAME,

    /** From one's own Apple Music to everything: at once, the days left count towards it. */
    UP,

    /** The smaller plan waits until the bigger one is over. */
    AFTER,

    /** Out of the free days: at once, and what is left of them is added. */
    FROM_FREE,

    /** A running plan is renewed or changed in its last days only. */
    TOO_EARLY,

    /** Another plan is paid already and waits for its turn. */
    OTHER_WAITS,

    /** This plan pays for itself: paying by hand as well would be paying twice. */
    BY_ITSELF,

    /** Another plan pays for itself, and would go on beside this one. */
    AUTOPAY_FIRST;

    val possible: Boolean get() = this != TOO_EARLY && this != OTHER_WAITS && this != BY_ITSELF && this != AUTOPAY_FIRST
}

internal fun planMove(have: PlanAccess, plan: AddonPlan, nowSeconds: Long): PlanMove = when {
    have.autopay != null -> if (have.autopay.tier == plan.tier) PlanMove.BY_ITSELF else PlanMove.AUTOPAY_FIRST
    have.tier.isBlank() -> PlanMove.NEW
    have.tier == FREE_TIER -> PlanMove.FROM_FREE
    have.nextName.isNotBlank() && have.nextName != plan.name -> PlanMove.OTHER_WAITS
    have.nextName.isBlank() && have.tier == OWN_TIER && plan.tier == FULL_TIER -> PlanMove.UP
    have.renewAt > nowSeconds -> PlanMove.TOO_EARLY
    have.nextName.isNotBlank() || have.tier == plan.tier -> PlanMove.SAME
    else -> PlanMove.AFTER
}

internal const val OWN_TIER = "own"

/** The plan without an Apple account of one's own. */
internal const val FULL_TIER = "full"
internal const val FREE_TIER = "prelude"

/** One plan somebody is about to pay for, with the price as the server writes it. */
internal data class PlanOrder(
    val tier: String,
    val name: String,
    val months: Int,
    val price: ShownPrice?,
    val pay: PlanPay,
    val move: PlanMove = PlanMove.NEW,
    /** What can be chosen instead of paying once. */
    val autopay: PlanAutopay? = null,
    /** Rupees can be paid on a page too, by card or UPI. */
    val card: Boolean = false,
)

/** Where a payment stands. */
internal sealed interface PayStep {
    /** Chosen, nothing asked for yet. */
    data object Review : PayStep

    /** An amount of its own is held until [endsAt] (the phone's running clock). */
    data class Upi(val held: AddonUpiReservation, val endsAt: Long) : PayStep

    /** The time is over; the bank's word can still come. */
    data class TimeOver(val held: AddonUpiReservation, val endsAt: Long) : PayStep

    /** The page to pay on is open in the browser: PayPal's, or the one of an autopay. */
    data class Paypal(val order: AddonPaypalOrder, val endsAt: Long) : PayStep

    /** Agreed to, and PayPal looks at it itself. */
    data class Checking(val order: AddonPaypalOrder, val endsAt: Long) : PayStep

    /** Refused: no money was taken. */
    data object Failed : PayStep

    /** Cancelled, too late or replaced by another order: nothing was paid. */
    data object Closed : PayStep
    data object Refunded : PayStep

    data class Paid(
        /** In milliseconds, when the plan waits for its turn; 0 when it runs. */
        val startsAt: Long,
        /** The end in seconds, 0 when it could not be asked. */
        val until: Long,
        /** Their own Apple Music is still to be connected. */
        val connect: Boolean,
    ) : PayStep
}

/** The server's side of a payment. */
internal interface PayServer {
    suspend fun reserveUpi(tier: String, months: Int): AddonUpiReservation
    suspend fun upiPaid(held: AddonUpiReservation): Boolean
    suspend fun cancelUpi()
    suspend fun startPage(door: String, tier: String, months: Int, way: String): AddonPaypalOrder
    suspend fun pageStatus(order: AddonPaypalOrder): AddonPaypalStatus

    /** The account as it is after the payment. */
    suspend fun account(): AddonDashboardState?

    /** Something was refused: perhaps what is on sale, or the plan, changed since the page was read. */
    suspend fun readAgain()
}

/**
 * One payment from the choice of a plan to the plan itself. The money's way is the server's business: it hears from the
 * bank and from PayPal by itself, and everything here only asks how it stands, so an app that was closed in between
 * loses nothing.
 */
@Stable
internal class PayDesk(
    private val server: PayServer,
    /** Milliseconds that only go forward. */
    private val clock: () -> Long,
    private val inWords: (Exception) -> String,
) {
    var order by mutableStateOf<PlanOrder?>(null)
        private set
    var step by mutableStateOf<PayStep>(PayStep.Review)
        private set

    /** The payment has the page; closed, one that waits goes on being asked for behind the plans. */
    var open by mutableStateOf(false)
        private set
    var busy by mutableStateOf(false)
        private set

    /** Why the last try was refused, in the server's words. */
    var refused by mutableStateOf<String?>(null)
        private set

    /** An amount is held for this person: leaving asks first. */
    val holding: Boolean get() = order != null && step is PayStep.Upi

    /** Something may still arrive. */
    val waiting: Boolean
        get() = order != null && when (step) {
            is PayStep.Upi, is PayStep.TimeOver, is PayStep.Paypal, is PayStep.Checking -> true
            else -> false
        }

    fun choose(next: PlanOrder) {
        order = next
        step = PayStep.Review
        refused = null
        open = true
    }

    /** One that was waiting when Android closed the app; long over, it is only asked for behind the plans. */
    fun restore(next: PlanOrder, held: HeldPayment, endsAt: Long) {
        order = next
        val over = clock() >= endsAt
        step = when {
            held.upi != null -> if (over) PayStep.TimeOver(held.upi, endsAt) else PayStep.Upi(held.upi, endsAt)
            held.paypal != null -> PayStep.Paypal(held.paypal, endsAt)
            else -> return forget()
        }
        open = !over
    }

    /** The page can be seen. Behind the tab it is still asked for a while, so that the tab can be closed for them. */
    var seen by mutableStateOf(true)

    /** [door] is one of [PayDoor], blank for the QR code of UPI; [openPage] shows the page to pay on. */
    suspend fun pay(door: String = if (order?.pay == PlanPay.PAYPAL) PayDoor.PAYPAL else "", way: String = "", openPage: (String) -> Unit) {
        val wanted = order ?: return
        if (busy) return
        busy = true
        refused = null
        try {
            if (door.isNotBlank()) {
                val made = server.startPage(door, wanted.tier, wanted.months, way)
                step = PayStep.Paypal(made, clock() + PAYPAL_WAIT_MS)
                openPage(made.url)
            } else {
                val held = server.reserveUpi(wanted.tier, wanted.months)
                step = PayStep.Upi(held, clock() + held.expiresIn * 1_000)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            step = PayStep.Review
            refused = inWords(e)
            server.readAgain()
        } finally {
            busy = false
        }
    }

    /** Asks how the payment stands for as long as it can arrive; runs while the page can be seen. */
    suspend fun watch() = snapshotFlow { step }.collectLatest { now ->
        when (now) {
            is PayStep.Upi -> while (true) {
                if (arrived(now.held)) return@collectLatest finish(now.held.starts)
                val left = now.endsAt - clock()
                if (left <= 0) {
                    step = PayStep.TimeOver(now.held, now.endsAt)
                    return@collectLatest
                }
                delay(minOf(UPI_ASK_MS, left))
            }
            is PayStep.TimeOver -> while (clock() < now.endsAt + HeldPayment.LATE_MS) {
                if (arrived(now.held)) return@collectLatest finish(now.held.starts)
                delay(LATE_ASK_MS)
            }
            is PayStep.Paypal -> askPaypal(now.order, now.endsAt, PAYPAL_ASK_MS)
            is PayStep.Checking -> askPaypal(now.order, now.endsAt, LATE_ASK_MS)
            else -> Unit
        }
    }

    private suspend fun askPaypal(made: AddonPaypalOrder, endsAt: Long, every: Long) {
        while (true) {
            val next = when (quietly { server.pageStatus(made) } ?: AddonPaypalStatus.WAITING) {
                AddonPaypalStatus.PAID -> return finish(0)
                AddonPaypalStatus.CHECKING -> PayStep.Checking(made, endsAt)
                AddonPaypalStatus.FAILED -> PayStep.Failed
                AddonPaypalStatus.CLOSED -> PayStep.Closed
                AddonPaypalStatus.REFUNDED -> PayStep.Refunded
                AddonPaypalStatus.WAITING -> if (clock() >= endsAt && step is PayStep.Paypal) PayStep.Closed else step
            }
            if (next != step) {
                step = next
                return
            }
            delay(every)
            // Gone for long: asked again at once when they are back.
            if (!seen && clock() > endsAt - PAYPAL_WAIT_MS + BEHIND_MS) snapshotFlow { seen }.first { it }
        }
    }

    /** Lets go of the amount. False when the money had arrived already: then the plan is there. */
    suspend fun cancel(): Boolean {
        val now = step
        if (now is PayStep.Upi) {
            if (arrived(now.held)) {
                finish(now.held.starts)
                return false
            }
            try {
                server.cancelUpi()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Paid in the moment before. Anything else: the server lets go of it by itself in a few minutes.
                if ((e as? AddonDashboardException)?.code == 409) {
                    finish(now.held.starts)
                    return false
                }
            }
        }
        forget()
        return true
    }

    /** Chosen again after it came to nothing. */
    fun again() {
        step = PayStep.Review
        refused = null
    }

    fun show() {
        open = true
    }

    /** Back to the plans. What can still arrive goes on being asked for. */
    fun leave() {
        if (waiting) open = false else forget()
    }

    private fun forget() {
        order = null
        step = PayStep.Review
        refused = null
        open = false
    }

    private suspend fun arrived(held: AddonUpiReservation): Boolean = quietly { server.upiPaid(held) } == true

    private suspend fun finish(startsSeconds: Long) {
        val account = quietly { server.account() }
        val soon = System.currentTimeMillis() / 1_000 + 60
        // More days of the plan that runs are told by its new end; only another plan waits for its turn.
        val starts = when {
            account == null -> startsSeconds
            account.nextName == order?.name -> account.nextStart
            else -> 0
        }.takeIf { it > soon } ?: 0
        step = PayStep.Paid(
            startsAt = starts * 1_000,
            until = account?.expiry ?: 0,
            connect = starts == 0L && order?.tier == OWN_TIER && account != null && !account.appleLinked,
        )
        open = true
    }

    /** An answer that did not come is asked for again in a moment. */
    private suspend fun <T> quietly(ask: suspend () -> T): T? = try {
        ask()
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }

    companion object {
        private const val UPI_ASK_MS = 3_000L
        private const val LATE_ASK_MS = 10_000L
        private const val PAYPAL_ASK_MS = 2_000L

        /** Paying rarely takes longer than this; after it nothing is asked while nobody looks. */
        private const val BEHIND_MS = 20 * 60 * 1_000L

        /** The server watches an order for three hours. */
        const val PAYPAL_WAIT_MS = 3 * 60 * 60 * 1_000L
    }
}
