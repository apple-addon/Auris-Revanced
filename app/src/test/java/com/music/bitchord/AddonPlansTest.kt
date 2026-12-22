package com.music.bitchord

import com.music.bitchord.data.apple.AddonPlans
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

    private fun row(name: String) = builtIn.plans.first { it.name == name }.let { plan ->
        listOf(1, 3, 6).map { Triple(plan.rupees[it], plan.saving(it), plan.percentOff(it)) }
    }

    @Test
    fun pricesAndSavings() {
        assertEquals(listOf(Triple(29, 0, 0), Triple(79, 8, 9), Triple(null, 0, 0)), row("Pure"))
        assertEquals(listOf(Triple(59, 0, 0), Triple(159, 18, 10), Triple(299, 55, 15)), row("Pristine"))
        assertEquals(listOf(Triple(79, 0, 0), Triple(209, 28, 11), Triple(399, 75, 15)), row("Pinnacle"))
    }

    @Test
    fun eachPeriodShowsOnlyWhatItSells() {
        assertEquals(listOf(0, 1, 3, 6), builtIn.periods)
        assertEquals(listOf("Prelude"), builtIn.plansFor(0).map { it.name })
        assertEquals(listOf("Pure", "Pristine", "Pinnacle"), builtIn.plansFor(3).map { it.name })
        assertEquals(listOf("Pristine", "Pinnacle"), builtIn.plansFor(6).map { it.name })
    }

    /** The answer of `/api/plans` on 2026-12-20, shortened, with a plan and a period the app has never heard of. */
    private val answer = """
        {"plans":[
          {"tier":"pristine","name":"Pristine","headline":"Hi-Res + Dolby","chips":["Dolby"],
           "features":["50 GB a month"],"best":false,"tag":"","prices":{"1":59,"6":299}},
          {"tier":"family","name":"Family","headline":"For five","chips":[],"features":[],
           "best":true,"tag":"NEW","prices":{"12":999}}],
         "open":false,"open_plans":["pristine:6"],"trial_days":5}
    """

    @Test
    fun theServerDecidesWhatIsOffered() {
        val read = AddonPlans.parse(answer)
        val (pristine, family) = read.plans
        assertEquals(listOf(1, 6, 12), read.periods)
        assertTrue(read.onSale(pristine, 6))
        assertFalse(read.onSale(pristine, 1))
        assertFalse(read.onSale(family, 12))
        assertTrue(read.copy(open = true).onSale(family, 12))
        assertEquals("NEW" to 5, family.tag to read.trialDays)
        // No monthly price: no saving to claim.
        assertEquals(0, family.percentOff(12))
        assertTrue(builtIn.plans.none { plan -> builtIn.periods.any { builtIn.onSale(plan, it) } })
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
