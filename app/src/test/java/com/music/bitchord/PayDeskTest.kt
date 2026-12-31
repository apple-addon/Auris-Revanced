package com.music.bitchord

import androidx.compose.runtime.snapshots.Snapshot
import com.music.bitchord.data.apple.AddonDashboardException
import com.music.bitchord.data.apple.AddonDashboardState
import com.music.bitchord.data.apple.AddonPaypalOrder
import com.music.bitchord.data.apple.AddonPaypalStatus
import com.music.bitchord.data.apple.AddonUpiReservation
import com.music.bitchord.data.apple.HeldPayment
import com.music.bitchord.data.apple.PayDesk
import com.music.bitchord.data.apple.PayServer
import com.music.bitchord.data.apple.PayStep
import com.music.bitchord.data.apple.PlanOrder
import com.music.bitchord.data.apple.PlanPay
import com.music.bitchord.data.apple.ShownPrice
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

/** One payment from the choice to the plan, with every way it can end. */
@OptIn(ExperimentalCoroutinesApi::class)
class PayDeskTest {
    private val held = AddonUpiReservation("299.07", 300, "shop@bank", "upi://pay?am=299.07", renewal = false, starts = 0)
    private val paper = AddonPaypalOrder("7", "https://www.paypal.com/x", "$29.97")
    private val rupees = PlanOrder("full", "Everything included", 3, ShownPrice("₹99", "₹299", 16), PlanPay.UPI)
    private val dollars = rupees.copy(price = ShownPrice("$9.99", "$29.97", 16), pay = PlanPay.PAYPAL)

    /** Answers by the test's clock. */
    private inner class Pretend(private val time: () -> Long) : PayServer {
        var paidAt = Long.MAX_VALUE
        var offlineUntil = 0L
        var refuse: AddonDashboardException? = null
        var cancelRefused: AddonDashboardException? = null
        var paypal: (Long) -> AddonPaypalStatus = { AddonPaypalStatus.WAITING }
        var after: AddonDashboardState? = AddonDashboardState(active = true, expiry = 1_806_200_000, appleLinked = true)
        val asked = mutableListOf<String>()
        val looked = mutableListOf<String>()

        override suspend fun reserveUpi(tier: String, months: Int): AddonUpiReservation {
            asked += "reserve $tier:$months"
            delay(200)
            refuse?.let { throw it }
            return held
        }
        override suspend fun upiPaid(held: AddonUpiReservation): Boolean {
            if (time() < offlineUntil) throw IOException("no way out")
            return time() >= paidAt
        }
        override suspend fun cancelUpi() {
            asked += "cancel"
            cancelRefused?.let { throw it }
        }
        override suspend fun startPage(door: String, tier: String, months: Int, way: String): AddonPaypalOrder {
            asked += "$door $tier:$months $way".trim()
            return paper.copy(door = door)
        }
        override suspend fun pageStatus(order: AddonPaypalOrder): AddonPaypalStatus {
            looked += order.door
            return paypal(time())
        }
        override suspend fun account() = after
        override suspend fun readAgain() {
            asked += "read again"
        }
    }

    private fun desk(test: suspend TestScope.(PayDesk, Pretend) -> Unit) = runTest {
        val server = Pretend { currentTime }
        val desk = PayDesk(server, { currentTime }) { it.message.orEmpty() }
        // What the screen's frames do: tell the readers that something changed.
        backgroundScope.launch { while (isActive) { Snapshot.sendApplyNotifications(); delay(20) } }
        backgroundScope.launch { desk.watch() }
        test(desk, server)
    }

    @Test
    fun `paid by UPI the plan is there by itself`() = desk { desk, server ->
        server.paidAt = 40_000
        desk.choose(rupees)
        assertEquals(PayStep.Review to true, desk.step to desk.open)
        desk.pay {}
        assertEquals(PayStep.Upi(held, 300_200), desk.step)
        assertTrue(desk.holding)
        advanceTimeBy(39_000)
        assertTrue(desk.step is PayStep.Upi)
        advanceTimeBy(5_000)
        assertEquals(PayStep.Paid(0, 1_806_200_000, connect = false), desk.step)
        assertFalse(desk.holding || desk.waiting)
        desk.leave()
        assertNull(desk.order)
    }

    @Test
    fun `money that comes after the time is not lost`() = desk { desk, server ->
        server.paidAt = 420_000
        desk.choose(rupees)
        desk.pay {}
        advanceTimeBy(301_000)
        assertEquals(PayStep.TimeOver(held, 300_200), desk.step)
        assertFalse(desk.holding)
        // Back to the plans meanwhile: it is asked for all the same, and comes to the front.
        desk.leave()
        assertEquals(false to true, desk.open to desk.waiting)
        advanceTimeBy(130_000)
        assertEquals(true to true, (desk.step is PayStep.Paid) to desk.open)
    }

    @Test
    fun `without internet it goes on asking`() = desk { desk, server ->
        server.offlineUntil = 60_000
        server.paidAt = 10_000
        desk.choose(rupees)
        desk.pay {}
        advanceTimeBy(50_000)
        assertTrue(desk.step is PayStep.Upi)
        advanceTimeBy(15_000)
        assertTrue(desk.step is PayStep.Paid)
    }

    @Test
    fun `cancelled it lets go of the amount`() = desk { desk, server ->
        desk.choose(rupees)
        desk.pay {}
        assertTrue(desk.cancel())
        assertEquals(listOf("reserve full:3", "cancel"), server.asked)
        assertNull(desk.order)
        assertFalse(desk.open)
    }

    @Test
    fun `cancelled too late the plan is there`() = desk { desk, server ->
        desk.choose(rupees)
        desk.pay {}
        server.paidAt = 0
        assertFalse(desk.cancel())
        assertTrue(desk.step is PayStep.Paid)
        assertEquals(listOf("reserve full:3"), server.asked)
        // And when the bank was faster than the question.
        server.paidAt = Long.MAX_VALUE
        server.cancelRefused = AddonDashboardException("Your payment has already arrived.", 409)
        desk.choose(rupees)
        desk.pay {}
        assertFalse(desk.cancel())
        assertTrue(desk.step is PayStep.Paid)
    }

    @Test
    fun `a refusal is told in the server's words`() = desk { desk, server ->
        server.refuse = AddonDashboardException("This plan is not open yet.", 403)
        desk.choose(rupees)
        desk.pay {}
        assertEquals(PayStep.Review to "This plan is not open yet.", desk.step to desk.refused)
        assertTrue("read again" in server.asked)
        assertFalse(desk.busy || desk.holding)
        server.refuse = null
        desk.pay {}
        assertNull(desk.refused)
        assertTrue(desk.step is PayStep.Upi)
    }

    @Test
    fun `two taps hold one amount`() = desk { desk, server ->
        desk.choose(rupees)
        val first = launch { desk.pay {} }
        val second = launch { desk.pay {} }
        first.join()
        second.join()
        assertEquals(listOf("reserve full:3"), server.asked)
    }

    @Test
    fun `PayPal's page is opened once and its answer waited for`() = desk { desk, server ->
        val pages = mutableListOf<String>()
        server.paypal = { now -> if (now < 60_000) AddonPaypalStatus.WAITING else if (now < 200_000) AddonPaypalStatus.CHECKING else AddonPaypalStatus.PAID }
        desk.choose(dollars)
        desk.pay { pages += it }
        assertEquals(listOf(paper.url), pages)
        // No amount is held for them: they may walk away without being asked.
        assertEquals(false to true, desk.holding to desk.waiting)
        advanceTimeBy(65_000)
        assertTrue(desk.step is PayStep.Checking)
        desk.leave()
        assertFalse(desk.open)
        advanceTimeBy(150_000)
        assertEquals(true to true, (desk.step is PayStep.Paid) to desk.open)
        assertEquals(listOf("paypal full:3"), server.asked)
    }

    @Test
    fun `what comes to nothing says so and can be tried again`() {
        mapOf(
            AddonPaypalStatus.FAILED to PayStep.Failed, AddonPaypalStatus.CLOSED to PayStep.Closed, AddonPaypalStatus.REFUNDED to PayStep.Refunded,
        ).forEach { (said, shown) ->
            desk { desk, server ->
                server.paypal = { said }
                desk.choose(dollars)
                desk.pay {}
                advanceTimeBy(3_000)
                assertEquals(shown, desk.step)
                assertFalse(desk.waiting)
                desk.again()
                assertEquals(PayStep.Review to dollars, desk.step to desk.order)
            }
        }
    }

    @Test
    fun `an order nobody pays is closed after three hours`() = desk { desk, _ ->
        desk.choose(dollars)
        desk.pay {}
        advanceTimeBy(PayDesk.PAYPAL_WAIT_MS - 10_000)
        assertTrue(desk.step is PayStep.Paypal)
        advanceTimeBy(20_000)
        assertEquals(PayStep.Closed, desk.step)
    }

    @Test
    fun `a plan with one's own Apple Music leads to connecting it`() = desk { desk, server ->
        server.paidAt = 0
        server.after = AddonDashboardState(active = true, expiry = 1_801_000_000, appleLinked = false)
        desk.choose(rupees.copy(tier = "own", months = 1))
        desk.pay {}
        advanceTimeBy(1_000)
        assertTrue((desk.step as PayStep.Paid).connect)
    }

    @Test
    fun `more days are told by the new end, a plan that waits by its first day`() = desk { desk, server ->
        val soon = System.currentTimeMillis() / 1_000 + 4 * 86_400
        server.paidAt = 0
        desk.choose(rupees)
        desk.pay {}
        advanceTimeBy(1_000)
        assertEquals(PayStep.Paid(0, 1_806_200_000, connect = false), desk.step)
        server.after = AddonDashboardState(active = true, tier = "full", expiry = soon + 30 * 86_400, nextName = "Your Apple Music", nextStart = soon)
        desk.choose(rupees.copy(tier = "own", name = "Your Apple Music", months = 1))
        desk.pay {}
        advanceTimeBy(1_000)
        assertEquals(PayStep.Paid(soon * 1_000, soon + 30 * 86_400, connect = false), desk.step)
    }

    @Test
    fun `after the app was closed it goes on where it was`() = desk { desk, server ->
        val kept = HeldPayment("me", "full", "Everything included", 3, held, null, endsAt = 0)
        desk.restore(rupees, kept, endsAt = currentTime + 100_000)
        assertEquals(true to true, desk.open to desk.holding)
        advanceTimeBy(101_000)
        assertTrue(desk.step is PayStep.TimeOver)
        // Long over: the plans are shown, and it is asked for behind them.
        desk.restore(rupees, kept, endsAt = currentTime - 1)
        assertEquals(false to true, desk.open to desk.waiting)
        server.paidAt = currentTime + 5_000
        advanceTimeBy(25_000)
        assertTrue(desk.open && desk.step is PayStep.Paid)
    }

    @Test
    fun `an autopay is started and asked for by its own address, also where paying once is UPI`() = desk { desk, server ->
        desk.choose(rupees)
        var opened = ""
        desk.pay("autopay", "card") { opened = it }
        assertEquals("https://www.paypal.com/x", opened)
        assertEquals(listOf("autopay full:3 card"), server.asked.toList())
        assertFalse(desk.holding)
        val watching = launch { desk.watch() }
        advanceTimeBy(100)
        server.paypal = { AddonPaypalStatus.PAID }
        advanceTimeBy(5_000)
        assertTrue(desk.step is PayStep.Paid)
        assertEquals(setOf("autopay"), server.looked.toSet())
        watching.cancel()
    }

    @Test
    fun `behind the tab it is asked for twenty minutes, then again when they are back`() = desk { desk, server ->
        desk.choose(dollars)
        desk.pay {}
        desk.seen = false
        val watching = launch { desk.watch() }
        advanceTimeBy(10 * 60_000)
        val soon = server.looked.size
        assertTrue(soon > 100)
        advanceTimeBy(20 * 60_000)
        val then = server.looked.size
        advanceTimeBy(60 * 60_000)
        assertEquals(then, server.looked.size)
        server.paypal = { AddonPaypalStatus.PAID }
        desk.seen = true
        Snapshot.sendApplyNotifications()
        advanceTimeBy(1_000)
        assertTrue(desk.step is PayStep.Paid)
        watching.cancel()
    }
}
