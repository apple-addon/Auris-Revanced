package com.music.bitchord.data.apple

import com.music.bitchord.ui.components.appLanguageTag
import com.music.bitchord.ui.components.LANGUAGE_HEADER
import android.content.Context
import com.music.bitchord.data.Http
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** One plan. [rupees] holds only the periods it is sold for, by months; 0 is the free trial. */
internal data class AddonPlan(
    val tier: String,
    val name: String,
    val headline: String,
    val chips: List<String>,
    val features: List<String>,
    val rupees: Map<Int, Int>,
    val best: Boolean = false,
    val tag: String = "",
) {
    /** What the same months cost bought one at a time. */
    fun fullPrice(months: Int): Int = (rupees[1] ?: 0) * months

    fun saving(months: Int): Int =
        rupees[months]?.let { (fullPrice(months) - it).coerceAtLeast(0) } ?: 0

    /** Rounded down, so the badge never promises more than the price gives. */
    fun percentOff(months: Int): Int =
        fullPrice(months).takeIf { it > 0 }?.let { saving(months) * 100 / it } ?: 0
}

/** The server's `/api/plans`: what is offered, and which of it can be bought now. */
internal data class PlanCatalogue(
    val plans: List<AddonPlan>,
    val open: Boolean = false,
    /** On sale while the rest is closed, as "tier:months". */
    val openPlans: Set<String> = emptySet(),
    val trialDays: Int = 3,
) {
    val periods: List<Int> get() = plans.flatMap { it.rupees.keys }.distinct().sorted()

    fun plansFor(months: Int): List<AddonPlan> = plans.filter { months in it.rupees }

    fun onSale(plan: AddonPlan, months: Int): Boolean = open || "${plan.tier}:$months" in openPlans
}

/**
 * The plans page's contents come from the server, so prices, texts and what is
 * on sale change without an app update. The last answer is kept on the phone
 * for a visit without internet; [BUILT_IN] is only for a phone that never had one.
 */
internal object AddonPlans {
    private val _catalogue = MutableStateFlow<PlanCatalogue?>(null)
    val catalogue: StateFlow<PlanCatalogue?> = _catalogue.asStateFlow()

    private fun file(context: Context) = File(context.filesDir, "addon-plans.json")

    /** What to show at once: the last answer, or the copy the app came with. */
    fun saved(context: Context): PlanCatalogue {
        _catalogue.value?.let { return it }
        val kept = runCatching { parse(file(context).readText()) }.getOrNull() ?: return BUILT_IN
        _catalogue.compareAndSet(null, kept)
        return _catalogue.value ?: kept
    }

    /** Asks the server; what was shown stays when it cannot answer. */
    suspend fun refresh(context: Context) {
        withContext(Dispatchers.IO) {
            try {
                val request = Request.Builder().url(AppleAddonDashboard.BASE_URL + "/api/plans")
                    .header(LANGUAGE_HEADER, appLanguageTag()).build()
                val body = Http.client.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) return@withContext
                    response.body?.string().orEmpty()
                }
                _catalogue.value = parse(body)
                val part = File(context.filesDir, "addon-plans.json.part")
                part.writeText(body)
                part.renameTo(file(context))
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // No internet, or an unreadable answer: the last good list stays.
            }
        }
    }

    /** Throws on anything that is not a usable list. */
    fun parse(body: String): PlanCatalogue {
        val json = JSONObject(body)
        val rows = json.getJSONArray("plans")
        val plans = List(rows.length()) { index ->
            val row = rows.getJSONObject(index)
            val prices = row.getJSONObject("prices")
            AddonPlan(
                tier = row.getString("tier"),
                name = row.getString("name"),
                headline = row.optString("headline"),
                chips = row.optJSONArray("chips").texts(),
                features = row.optJSONArray("features").texts(),
                rupees = prices.keys().asSequence().associate { it.toInt() to prices.getInt(it) },
                best = row.optBoolean("best"),
                tag = row.optString("tag"),
            )
        }
        require(plans.any { it.rupees.isNotEmpty() }) { "no plans" }
        return PlanCatalogue(
            plans = plans,
            open = json.optBoolean("open"),
            openPlans = json.optJSONArray("open_plans").texts().toSet(),
            trialDays = json.optInt("trial_days", 3),
        )
    }

    private fun JSONArray?.texts(): List<String> =
        if (this == null) emptyList() else List(length()) { getString(it) }

    /** Nothing is on sale here: only the server can say so. */
    val BUILT_IN = PlanCatalogue(
        plans = listOf(
            AddonPlan(
                tier = "prelude",
                name = "Prelude",
                headline = "Try everything first",
                chips = listOf("Hi-Res", "Dolby", "Radio", "Video"),
                features = listOf(
                    "Everything in Pinnacle",
                    "Your 3 days start when you play your first song",
                    "Once per Apple account",
                ),
                rupees = mapOf(0 to 0),
            ),
            AddonPlan(
                tier = "pure",
                name = "Pure",
                headline = "Lossless",
                chips = listOf("Lossless"),
                features = listOf(
                    "Lossless up to 24-bit/48 kHz",
                    "20 GB a month",
                    "After 20 GB, music keeps playing in AAC 256",
                ),
                rupees = mapOf(1 to 29, 3 to 79),
            ),
            AddonPlan(
                tier = "pristine",
                name = "Pristine",
                headline = "Hi-Res + Dolby",
                chips = listOf("Lossless", "Dolby", "Hi-Res"),
                features = listOf(
                    "Everything in Pure",
                    "Hi-Res Lossless up to 24-bit/192 kHz",
                    "Dolby Atmos",
                    "50 GB a month",
                    "After 50 GB, music keeps playing in Lossless up to 24-bit/48 kHz",
                ),
                rupees = mapOf(1 to 59, 3 to 159, 6 to 299),
            ),
            AddonPlan(
                tier = "pinnacle",
                name = "Pinnacle",
                headline = "Hi-Res + Video",
                chips = listOf("Lossless", "Dolby", "Hi-Res", "Radio", "Video", "TV+"),
                features = listOf(
                    "Everything in Pristine",
                    "No GB limit",
                    "Apple Radio",
                    "Video songs",
                    "Apple's series, documentaries and films",
                    "Apple TV+ included if you are on the Apple Music Student Plan",
                ),
                rupees = mapOf(1 to 79, 3 to 209, 6 to 399),
                best = true,
                tag = "BEST DEAL",
            ),
        ),
    )
}
