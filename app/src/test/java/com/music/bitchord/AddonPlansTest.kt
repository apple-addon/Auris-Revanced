package com.music.bitchord

import com.music.bitchord.data.apple.AddonPlans
import com.music.bitchord.data.apple.ShownPrice
import com.music.bitchord.data.apple.PlanPay
import com.music.bitchord.data.apple.AddonPaypalStatus
import com.music.bitchord.data.apple.AppleAddonDashboard
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Robolectric for the real org.json. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class AddonPlansTest {
    private val builtIn = AddonPlans.BUILT_IN

    /** The answer of `/api/plans` for the US on 2026-12-25, shortened, with a plan the app has never heard of. */
    private val answer = """
        {"plans":[
          {"tier":"own","name":"Your Apple Music","headline":"If you already have Apple Music","chips":["Dolby"],
           "features":["No limit on songs"],"best":false,"tag":"","prices":{"1":39},
           "shown":{"1":{"price":"$3.99","total":"$3.99","percent_less":0}}},
          {"tier":"full","name":"Everything included","headline":"No Apple Music needed","chips":[],"features":[],
           "best":true,"tag":"NEW","prices":{"1":139,"3":357},
           "shown":{"1":{"price":"$11.99","total":"$11.99","percent_less":0},"3":{"price":"$9.99","total":"$29.97","percent_less":16}}},
          {"tier":"family","name":"Family","prices":{"1":999}}],
         "open":false,"open_plans":["own:1","full:3"],"trial_days":3,"country":"us","money":"USD","pay":"paypal","note":""}
    """

    @Test
    fun theServerDecidesWhatIsOffered() {
        val read = AddonPlans.parse(answer)
        // No price the listener can be shown: not offered.
        assertEquals(listOf("own", "full"), read.plans.map { it.tier })
        val (own, full) = read.plans
        assertEquals(listOf(1), own.periods)
        assertEquals(listOf(1, 3), full.periods)
        assertEquals(ShownPrice("$9.99", "$29.97", 16), full.prices[3])
        assertEquals("NEW" to PlanPay.PAYPAL, full.tag to read.pay)
        assertTrue(read.onSale(own, 1))
        assertTrue(read.onSale(full, 3))
        assertFalse(read.onSale(full, 1))
        // Nothing can be bought where there is no way to pay.
        assertFalse(read.copy(pay = PlanPay.NONE).onSale(own, 1))
    }

    /** The free days, when the server offers them: 0 months, and no way to pay is needed. */
    @Test
    fun theFreeDaysAreAPlanToo() {
        val read = AddonPlans.parse(
            """{"plans":[{"tier":"prelude","name":"3 free days","prices":{"0":0},
              "shown":{"0":{"price":"Free","total":"Free","percent_less":0}}}],"open_plans":["prelude:0"],"trial_days":3,"pay":""}""",
        )
        assertEquals(listOf(0), read.plans.single().periods)
        assertTrue(read.onSale(read.plans.single(), 0))
    }

    @Test
    fun theCopyInTheAppSellsNothing() {
        assertEquals(listOf("own", "full"), builtIn.plans.map { it.tier })
        assertTrue(builtIn.plans.none { plan -> plan.periods.any { builtIn.onSale(plan, it) } })
    }

    @Test
    fun theCopyInTheAppPromisesNoNumberOfSongs() {
        assertTrue(builtIn.plans.flatMap { it.features }.none { "limit" in it.lowercase() })
    }

    @Test
    fun theFasterServerIsNamedOnlyWhenBothAnswered() {
        assertEquals("in", com.music.bitchord.data.apple.nearer(20, 130))
        assertEquals("us", com.music.bitchord.data.apple.nearer(130, 20))
        assertEquals("in", com.music.bitchord.data.apple.nearer(40, 40))
        assertEquals(null, com.music.bitchord.data.apple.nearer(null, 20))
        assertEquals(null, com.music.bitchord.data.apple.nearer(20, null))
    }

    /** The list an older version kept has no written prices: the built-in copy is shown until the server answers. */
    @Test
    fun aListFromBeforeIsNotUsed() {
        assertTrue(runCatching { AddonPlans.parse("""{"plans":[{"tier":"pure","name":"Pure","prices":{"1":29}}]}""") }.isFailure)
    }

    @Test
    fun paypalAnswersAreUnderstood() {
        val given = listOf("open", "taking", "pending", "paid", "failed", "closed", "refunded", "something new")
        assertEquals(
            listOf(
                AddonPaypalStatus.WAITING, AddonPaypalStatus.WAITING, AddonPaypalStatus.CHECKING, AddonPaypalStatus.PAID,
                AddonPaypalStatus.FAILED, AddonPaypalStatus.CLOSED, AddonPaypalStatus.REFUNDED, AddonPaypalStatus.WAITING,
            ),
            given.map(AddonPaypalStatus::of),
        )
    }

    @Test
    fun anUnusableAnswerIsRefused() {
        listOf("", "<html>", "{}", """{"plans":[]}""").forEach {
            assertTrue(it, runCatching { AddonPlans.parse(it) }.isFailure)
        }
    }

    @Test
    fun aKeptDashboardCountsTheDaysDown() {
        val day = 86_400L
        val kept = AppleAddonDashboard.parseState(
            JSONObject("""{"active":true,"expiry":${100 * day},"days_left":30,"open_plans":["pristine:6"]}"""),
        )
        assertTrue(kept.plansOpen)
        assertEquals(3, kept.at(97 * day).daysLeft)
        assertEquals(1, kept.at(100 * day - 1).daysLeft)
        assertEquals(false to 0, kept.at(100 * day).let { it.active to it.daysLeft })
    }
}
