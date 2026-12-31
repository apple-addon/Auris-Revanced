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

/** A price in the listener's own money, written by the server; the app never works one out. */
internal data class ShownPrice(
    /** For one month of the period. */
    val price: String,
    /** For the whole period: what is paid. */
    val total: String,
    /** Against paying month by month; 0 says nothing. */
    val percentLess: Int = 0,
    /** While there is an offer: the price without it, crossed out beside [price]. Empty with none. */
    val usual: String = "",
    val usualTotal: String = "",
    val usualPercentLess: Int = 0,
) {
    /** What it costs once the offer is over. */
    fun afterOffer(): ShownPrice = if (usual.isBlank()) this else ShownPrice(usual, usualTotal.ifBlank { usual }, usualPercentLess)
}

/** Paying by itself every time the days are over, in the server's words, and the [ways] it can be paid by here. */
internal data class PlanAutopay(
    val title: String,
    val text: String,
    val ways: List<String>,
    /** The words speak of the offer's price: they are over when the offer is. */
    val ofOffer: Boolean = false,
)

/** One plan, with its price by the number of months it is sold for. */
internal data class AddonPlan(
    val tier: String,
    val name: String,
    val headline: String,
    val chips: List<String>,
    val features: List<String>,
    val prices: Map<Int, ShownPrice>,
    val best: Boolean = false,
    val tag: String = "",
    /** Null where it cannot be chosen. */
    val autopay: PlanAutopay? = null,
) {
    val periods: List<Int> get() = prices.keys.sorted()
}

/** How a plan is paid for in the listener's country. */
internal enum class PlanPay { UPI, PAYPAL, NONE }

/** The server's `/api/plans`: what is offered, and which of it can be bought now. */
internal data class PlanCatalogue(
    val plans: List<AddonPlan>,
    /** On sale now, as "tier:months". */
    val openPlans: Set<String> = emptySet(),
    val pay: PlanPay = PlanPay.NONE,
    /** What to say in place of a price that cannot be paid from here; mostly empty. */
    val note: String = "",
    /** How long the free plan lasts. */
    val trialDays: Int = 3,
    /** The offer's last second; null with no offer. */
    val offerEnds: Long? = null,
    /** What can be paid once on the page for rupees (card or UPI), as "tier:months"; the QR code stays beside it. */
    val cards: Set<String> = emptySet(),
) {
    /** The list as it is at [seconds]: past its end the offer is gone, also on a phone without internet. */
    fun at(seconds: Long): PlanCatalogue = if (offerEnds == null || seconds < offerEnds) this
    else copy(offerEnds = null, plans = plans.map { plan -> plan.copy(
            prices = plan.prices.mapValues { it.value.afterOffer() },
            autopay = plan.autopay?.let { if (it.ofOffer) it.copy(text = "", ofOffer = false) else it },
        )
    })

    /** The free days, which are sold for 0 months, need no way to pay. */
    fun onSale(plan: AddonPlan, months: Int): Boolean =
        (pay != PlanPay.NONE || months == 0) && "${plan.tier}:$months" in openPlans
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
                // Signed in, a member keeps the money and the way they paid with before.
                val token = com.music.bitchord.auth.AppAuth.session.value?.sessionToken.orEmpty()
                val request = Request.Builder().url(AppleAddonDashboard.base + "/api/plans")
                    .header(LANGUAGE_HEADER, appLanguageTag())
                    .apply { if (token.isNotBlank()) header("Authorization", "Bearer $token") }
                    .build()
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
        val byItself = json.optJSONArray("ways").let { ways ->
            if (ways == null) emptyList() else List(ways.length()) { ways.optJSONObject(it) }.filter { it?.optBoolean("autopay") == true }.map { it!!.optString("way") }
        }.filter { it.isNotBlank() }
        val plans = List(rows.length()) { index ->
            val row = rows.getJSONObject(index)
            AddonPlan(
                tier = row.getString("tier"),
                name = row.getString("name"),
                headline = row.optString("headline"),
                chips = row.optJSONArray("chips").texts(),
                features = row.optJSONArray("features").texts(),
                prices = shownPrices(row),
                best = row.optBoolean("best"),
                tag = row.optString("tag"),
                autopay = autopay(row.optJSONObject("autopay"), byItself),
            )
        }.filter { it.prices.isNotEmpty() }
        require(plans.isNotEmpty()) { "no plans" }
        return PlanCatalogue(
            plans = plans,
            openPlans = json.optJSONArray("open_plans").texts().toSet(),
            pay = when (json.optString("pay")) {
                "upi" -> PlanPay.UPI
                "paypal" -> PlanPay.PAYPAL
                else -> PlanPay.NONE
            },
            note = json.optString("note"),
            trialDays = json.optInt("trial_days", 3),
            offerEnds = json.optLong("offer_ends").takeIf { it > 0 },
            cards = json.optJSONArray("cards").texts().toSet(),
        )
    }

    /** Only where the plan allows it and one of the [ways] can do it. */
    private fun autopay(row: JSONObject?, ways: List<String>): PlanAutopay? {
        val words = row?.optJSONObject("words") ?: return null
        val title = words.optString("title")
        if (!row.optBoolean("allowed") || ways.isEmpty() || title.isBlank()) return null
        return PlanAutopay(title, words.optString("text"), ways, ofOffer = row.optString("locks") == "offer")
    }

    private fun shownPrices(row: JSONObject): Map<Int, ShownPrice> {
        val shown = row.optJSONObject("shown") ?: return emptyMap()
        return shown.keys().asSequence().associate { months ->
            val price = shown.getJSONObject(months)
            months.toInt() to ShownPrice(
                price = price.getString("price"),
                total = price.getString("total"),
                percentLess = price.optInt("percent_less"),
                usual = price.optString("usual"),
                usualTotal = price.optString("usual_total"),
                usualPercentLess = price.optInt("usual_percent_less"),
            )
        }
    }

    private fun JSONArray?.texts(): List<String> =
        if (this == null) emptyList() else List(length()) { getString(it) }

    /** Said wherever the addon is sold (the owner, 2026-12-26); the server says it in the same words. */
    private const val ANY_PLAYER = "Works in any player that supports addons; Appix, our own app, is built around it"

    /** Nothing is on sale here: only the server can say so. Its own words, and the usual prices of 2026-12-31: an offer is never built in. */
    val BUILT_IN = PlanCatalogue(
        plans = listOf(
            AddonPlan(
                tier = "own",
                name = "Your Apple Music",
                headline = "If you already have Apple Music",
                chips = listOf("Lossless", "Dolby", "Hi-Res", "Radio", "Video", "TV+"),
                features = listOf(
                    "Sign in with your own Apple Music subscription",
                    ANY_PLAYER,
                    "Hi-Res Lossless up to 24-bit/192 kHz",
                    "Dolby Atmos",
                    "Songs start in a moment",
                    "Apple Radio, music videos, films and shows",
                    "Apple TV+ included if you are on the Apple Music Student Plan",
                ),
                prices = mapOf(1 to ShownPrice("₹49", "₹49")),
            ),
            AddonPlan(
                tier = "full",
                name = "Everything included",
                headline = "Our own dedicated account, ready to play",
                chips = listOf("Lossless", "Dolby", "Hi-Res", "Radio", "Video"),
                features = listOf(
                    "Our own dedicated account: no Apple ID or password needed",
                    ANY_PLAYER,
                    "Hi-Res Lossless up to 24-bit/192 kHz",
                    "Dolby Atmos",
                    "Songs start in a moment",
                    "Apple Radio, music videos, films and shows",
                    "Your own library, likes and playlists",
                ),
                prices = mapOf(1 to ShownPrice("₹139", "₹139"), 3 to ShownPrice("₹119", "₹357", 14)),
            ),
        ),
    )
}
