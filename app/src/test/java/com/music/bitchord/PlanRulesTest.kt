package com.music.bitchord

import com.music.bitchord.data.apple.AddonPlans
import com.music.bitchord.data.apple.AppleAddonDashboard
import com.music.bitchord.data.apple.PlanGate
import com.music.bitchord.data.apple.PlanMove
import com.music.bitchord.data.apple.PlanPay
import com.music.bitchord.data.apple.planMove
import com.music.bitchord.ui.screens.inShownOrder
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * What each country is offered and what each member may buy, with the website's own answers of 2026-12-28 for made-up
 * members (`resources/plans`).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class PlanRulesTest {
    private fun answer(name: String): String = javaClass.getResource("/plans/$name.json")!!.readText()
    private fun offer(country: String) = AddonPlans.parse(answer("offer_$country"))
    private fun me(name: String) = JSONObject(answer("me_$name"))

    /** To the plan with everything, and to the one with one's own Apple Music. */
    private fun moves(member: String): Pair<PlanMove, PlanMove> {
        val said = me(member)
        val (full, own) = inShownOrder(offer("in").plans)
        val have = PlanGate.read(said)
        return planMove(have, full, said.getLong("server_time")) to planMove(have, own, said.getLong("server_time"))
    }

    @Test
    fun `every country pays in its own way`() {
        assertEquals(listOf(PlanPay.UPI, PlanPay.PAYPAL, PlanPay.PAYPAL, PlanPay.NONE), listOf("in", "us", "np", "pk").map { offer(it).pay })
        val asked = listOf("in", "us", "np", "pk").associateWith { country ->
            offer(country).plans.filter { it.tier != "prelude" }.flatMap { plan -> plan.prices.values.flatMap { listOf(it.price, it.total) } }
        }
        assertEquals(listOf("₹39", "₹39", "₹119", "₹119", "₹99", "₹299"), asked["in"])
        assertEquals(asked["in"], asked["pk"])
        assertEquals(listOf("$3.99", "$3.99", "$11.99", "$11.99", "$9.99", "$29.97"), asked["us"])
        assertEquals(asked["us"], asked["np"])
    }

    @Test
    fun `nothing is sold where nothing can be paid`() {
        val pakistan = offer("pk")
        assertTrue(pakistan.note.isNotBlank())
        assertTrue(pakistan.plans.none { plan -> plan.periods.any { pakistan.onSale(plan, it) } })
        listOf("in", "us", "np").map(::offer).forEach { shop -> shop.plans.forEach { plan -> plan.periods.forEach { assertTrue(shop.onSale(plan, it)) } } }
    }

    @Test
    fun `the plan with everything stands first and the free days last`() =
        assertEquals(listOf("full", "own", "prelude"), inShownOrder(offer("in").plans).map { it.tier })

    /** As the server decides it in `plans.schedule` and `plans.renewal_opens`. */
    @Test
    fun `what buying does to the days there are`() {
        assertEquals(PlanMove.NEW to PlanMove.NEW, moves("new"))
        assertEquals(PlanMove.NEW to PlanMove.NEW, moves("ended"))
        assertEquals(PlanMove.FROM_FREE to PlanMove.FROM_FREE, moves("trial"))
        // Twenty days left: the bigger plan on any day, the same one only at the end.
        assertEquals(PlanMove.UP to PlanMove.TOO_EARLY, moves("own"))
        assertEquals(PlanMove.UP to PlanMove.SAME, moves("renew"))
        assertEquals(PlanMove.TOO_EARLY to PlanMove.TOO_EARLY, moves("full"))
        // The smaller plan is paid and waits: only that one can be made longer, and in its time.
        assertEquals(PlanMove.OTHER_WAITS to PlanMove.TOO_EARLY, moves("next"))
        assertFalse(PlanMove.TOO_EARLY.possible || PlanMove.OTHER_WAITS.possible)
    }

    @Test
    fun `in the last days the smaller plan waits behind the bigger one`() {
        val said = me("full")
        val have = PlanGate.read(said)
        val own = offer("in").plans.first { it.tier == "own" }
        assertEquals(PlanMove.AFTER, planMove(have, own, have.renewAt))
        val waiting = PlanGate.read(me("next"))
        assertEquals(PlanMove.SAME, planMove(waiting, own, waiting.renewAt))
    }

    @Test
    fun `the days shown are those of the plan that runs now`() {
        val said = me("next")
        val state = AppleAddonDashboard.parseState(said)
        val now = said.getLong("server_time")
        assertEquals("Everything included" to "Your Apple Music", state.plan to state.nextName)
        assertEquals(34, state.daysLeft)
        assertEquals(3, state.daysNow(now))
        assertEquals(34, state.daysNow(state.nextStart))
        assertEquals(20, AppleAddonDashboard.parseState(me("own")).daysNow(now))
    }

    /** `plan` at the top of the answer is "30-day addon period" for everybody without a plan. */
    @Test
    fun `the plan has its name and what is wrong is said`() {
        val named = listOf("own", "full", "trial").map { AppleAddonDashboard.parseState(me(it)) }
        assertEquals(listOf("Your Apple Music" to "own", "Everything included" to "full", "3 free days" to "prelude"), named.map { it.plan to it.tier })
        assertTrue(AppleAddonDashboard.parseState(me("trial")).trialWaiting)
        assertTrue(AppleAddonDashboard.parseState(me("again")).reauthRequired)
        assertEquals("Your place is stopped.", AppleAddonDashboard.parseState(me("own").put("stopped", "Your place is stopped.")).stopped)
        assertEquals("", AppleAddonDashboard.parseState(me("own")).stopped)
        val ended = AppleAddonDashboard.parseState(me("ended"))
        assertEquals("" to false, ended.tier to ended.active)
    }
}
