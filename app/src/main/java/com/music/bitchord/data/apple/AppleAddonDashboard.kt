package com.music.bitchord.data.apple

import com.music.bitchord.ui.appText
import com.music.bitchord.ui.components.appLanguageTag
import com.music.bitchord.ui.components.LANGUAGE_HEADER
import com.music.bitchord.R
import com.music.bitchord.auth.AppAuth
import com.music.bitchord.data.Http
import com.music.bitchord.data.sources.module.AurisModuleIdentity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject

/** A single reservation slot as shown on the web `/account` dashboard. */
data class AddonSlot(
    val index: Int,
    val label: String,
    val port: Int,
    val state: String,
    val active: Int,
)

/** Everything `/account/api/me` returns that the dashboard renders. */
data class AddonDashboardState(
    val provider: String = "",
    val name: String = "",
    val displayName: String = "",
    val email: String = "",
    val discordId: String = "",
    val discordUsername: String = "",
    val googleLinked: Boolean = false,
    val discordLinked: Boolean = false,
    val linkGoogleAvailable: Boolean = false,
    val linkDiscordAvailable: Boolean = false,
    val active: Boolean = false,
    val expiry: Long = 0L,
    val expiryText: String = "",
    val daysLeft: Int = 0,
    /** Something can be bought: everything, or only some plans. */
    val plansOpen: Boolean = false,
    /** The Renew button as the server wants it drawn; it also refuses an order made too early. */
    val renewOpen: Boolean = true,
    val renewText: String = "",
    val renewNote: String = "",
    val planDays: Int = 30,
    val plan: String = "",
    /** `own`, `full`, `prelude` (the free days) or, without a plan, blank. */
    val tier: String = "",
    /** Another plan that is paid and waits for its turn, and when that is (seconds). */
    val nextName: String = "",
    val nextStart: Long = 0L,
    /** The free days count from the first song. */
    val trialWaiting: Boolean = false,
    /** Why the owner has stopped this place, in the server's words; mostly empty. */
    val stopped: String = "",
    val configToken: String = "",
    val manifestUrl: String = "",
    val portalUrl: String = "",
    val appleLinked: Boolean = false,
    val storefront: String = "",
    val reauthRequired: Boolean = false,
    /** When Apple said the member's own Apple Music had ended (seconds), 0 while it runs. */
    val appleEndedAt: Long = 0L,
    val slot: AddonSlot? = null,
    /** The plan pays for itself; null when it does not. */
    val autopay: RunningAutopay? = null,
) {
    /** A kept answer read at [now]: the days run on while the phone is offline. */
    fun at(now: Long): AddonDashboardState {
        val running = active && expiry > now
        return copy(active = running, daysLeft = if (running) ((expiry - now + 86_399) / 86_400).toInt() else 0)
    }

    /** The days of the plan that runs now: [daysLeft] has those of the one behind it as well. */
    fun daysNow(now: Long): Int = if (nextName.isBlank() || nextStart <= now) daysLeft else ((nextStart - now + 86_399) / 86_400).toInt()

    val isGoogleLogin: Boolean get() = provider == "google"
    val loginLabel: String get() = if (isGoogleLogin) "Google" else "Discord"
    val googleLabel: Int
        get() = when {
            googleLinked -> R.string.addon_linked
            isGoogleLogin -> R.string.addon_signed_in
            else -> R.string.addon_not_linked
        }
}

data class AddonUpiReservation(
    val amount: String,
    val expiresIn: Long,
    val upiId: String,
    /** Opens a UPI app with the exact amount filled in; also what the QR holds. */
    val upiLink: String,
    /** Bought by a member: the new days wait for [starts] when that is later. */
    val renewal: Boolean,
    val starts: Long,
)

/** A payment on a page in the browser: PayPal's once, or, with [auto] naming the way, the start of an autopay. */
data class AddonPaypalOrder(val id: String, val url: String, val total: String, val auto: String = "")

enum class AddonPaypalStatus {
    /** Not paid yet, or being taken right now. */
    WAITING,

    /** PayPal looks at the payment itself; the plan comes later without the listener doing anything. */
    CHECKING,
    PAID,
    REFUNDED,

    /** Refused: nothing was taken. */
    FAILED,

    /** Cancelled or run out: nothing was paid. */
    CLOSED;

    companion object {
        fun of(status: String): AddonPaypalStatus = when (status) {
            "paid" -> PAID
            "pending" -> CHECKING
            "refunded" -> REFUNDED
            "failed" -> FAILED
            "closed" -> CLOSED
            else -> WAITING
        }
    }
}

data class AddonPortalStatus(
    val phase: String,
    val message: String,
    val manifestUrl: String,
)

/** [text] is the app's own wording, for an error that did not come from the server. */
class AddonDashboardException(message: String, val code: Int = 0, val text: Int? = null) : Exception(message)

/**
 * Client for the website's `/account` dashboard APIs.
 *
 * The website authenticates those routes with its cookie session. The app
 * sends the signed session token issued by `/portal/auth/exchange` as a
 * Bearer token instead; the server's app-auth bridge resolves it to the same
 * account. Portal setup/relink calls already take the paid config token as a
 * Bearer token, like the web dashboard's own JavaScript.
 */
object AppleAddonDashboard {
    const val BASE_URL = AurisModuleIdentity.SITE

    /** Another one only in tests. */
    @Volatile
    internal var base: String = BASE_URL
    private val JSON = "application/json".toMediaType()

    suspend fun fetchState(sessionToken: String): AddonDashboardState {
        if (sessionToken.isBlank()) throw AddonDashboardException("Sign in again to open the dashboard.", text = R.string.addon_sign_in_again)
        val json = call("/account/api/me", sessionToken)
        // Different in every answer, and nothing reads it: without it an unchanged account is not saved again.
        json.remove("server_time")
        if (AppAuth.keepDashboard(sessionToken, json.toString())) PlanGate.show(json)
        PlanReminder.offer(json)
        return parseState(json).also { AppAuth.accountSeen(it.manifestUrl, it.active) }
    }

    /** The last answer for this sign-in, also after a restart; null before the first. */
    fun lastState(): AddonDashboardState? =
        AppAuth.keptDashboard()?.let { body ->
            runCatching { parseState(JSONObject(body)).at(System.currentTimeMillis() / 1000L) }.getOrNull()
        }

    /** "Write to me when this plan opens"; a null [tier] takes it back. */
    suspend fun tellMe(sessionToken: String, tier: String?, months: Int) {
        val wish = JSONObject().apply { if (tier != null) put("tier", tier).put("months", months) }
        PlanGate.wished(call("/account/api/tell-me", sessionToken, method = "POST", body = wish).optString("wish"))
    }

    suspend fun rotateManifest(sessionToken: String) {
        call("/account/api/manifest/rotate", sessionToken, method = "POST", body = JSONObject())
    }

    /** Holds an amount nobody else is asked for, for this plan. */
    suspend fun reserveUpi(sessionToken: String, tier: String, months: Int): AddonUpiReservation =
        reserve(sessionToken, JSONObject().put("tier", tier).put("months", months))

    private suspend fun reserve(sessionToken: String, body: JSONObject): AddonUpiReservation {
        val json = call("/upi/reserve", sessionToken, method = "POST", body = body)
        return AddonUpiReservation(
            amount = json.getString("amount"),
            expiresIn = json.getLong("expires_in"),
            upiId = json.optString("upi_id"),
            upiLink = json.optString("upi_link"),
            renewal = json.optBoolean("renewal", false),
            starts = json.optLong("starts"),
        )
    }

    /** True once the payment made for [reservation] has arrived. */
    suspend fun upiPaid(sessionToken: String, reservation: AddonUpiReservation): Boolean {
        val json = call("/upi/status", sessionToken)
        // A member is active already: only the order itself says whether it was paid.
        return json.optBoolean("active", false) && json.optBoolean("renewal", false) == reservation.renewal
    }

    suspend fun cancelUpi(sessionToken: String) {
        call("/upi/cancel", sessionToken, method = "POST", body = JSONObject())
    }

    /** Opens a PayPal order for this plan; [AddonPaypalOrder.url] is the page to pay on. */
    suspend fun startPaypal(sessionToken: String, tier: String, months: Int): AddonPaypalOrder {
        val near = if (tier == "full") NearServer.name() else null
        val json = call(
            "/account/api/paypal/start",
            sessionToken,
            method = "POST",
            // Without a value the name is left out.
            body = JSONObject().put("tier", tier).put("months", months).put("app", true).putOpt("near", near),
        )
        return AddonPaypalOrder(id = json.getString("id"), url = json.getString("url"), total = json.optString("total"))
    }

    /** Where the PayPal order stands. */
    suspend fun paypalStatus(sessionToken: String, id: String): AddonPaypalStatus =
        AddonPaypalStatus.of(
            call("/account/api/paypal/status?id=" + java.net.URLEncoder.encode(id, "UTF-8"), sessionToken).optString("status"),
        )

    /** Opens the page where an autopay for this plan is agreed to and its first payment made. */
    suspend fun startAutopay(sessionToken: String, tier: String, months: Int, way: String): AddonPaypalOrder {
        val near = if (tier == "full") NearServer.name() else null
        val json = call(
            "/account/api/autopay/start",
            sessionToken,
            method = "POST",
            // `link`: its last page has a button that leads back here.
            body = JSONObject().put("tier", tier).put("months", months).put("way", way).put("app", true).put("link", true).putOpt("near", near),
        )
        return AddonPaypalOrder(id = json.getString("id"), url = json.getString("url"), total = json.optString("total"), auto = way)
    }

    suspend fun autopayStatus(sessionToken: String, id: String): AddonPaypalStatus =
        AddonPaypalStatus.of(
            call("/account/api/autopay/status?id=" + java.net.URLEncoder.encode(id, "UTF-8"), sessionToken).optString("status"),
        )

    /** Nothing more is taken; the days paid for stay. Answers what the server says about it. */
    suspend fun stopAutopay(sessionToken: String): String =
        call("/account/api/autopay/stop", sessionToken, method = "POST", body = JSONObject()).optString("text")

    suspend fun startTrial(sessionToken: String) {
        call("/account/api/trial", sessionToken, method = "POST", body = JSONObject())
    }

    suspend fun portalStatus(configToken: String): AddonPortalStatus {
        val json = call("/portal/api/status", configToken)
        return AddonPortalStatus(
            phase = json.optString("phase").ifBlank { "idle" },
            message = json.optString("message"),
            manifestUrl = json.optString("manifest_url"),
        )
    }

    suspend fun portalStartApple(configToken: String, appleId: String, password: String) {
        call(
            "/portal/api/start",
            configToken,
            method = "POST",
            body = JSONObject().put("apple_id", appleId).put("password", password),
        )
    }

    suspend fun portalSubmit2fa(configToken: String, code: String) {
        call(
            "/portal/api/2fa",
            configToken,
            method = "POST",
            body = JSONObject().put("code", code),
        )
    }

    suspend fun portalGenerate(configToken: String): String {
        val json = call("/portal/api/generate", configToken, method = "POST", body = JSONObject())
        return json.optString("manifest_url")
    }

    private suspend fun call(
        path: String,
        token: String,
        method: String = "GET",
        body: JSONObject? = null,
    ): JSONObject = withContext(Dispatchers.IO) {
        val builder = Request.Builder()
            .url(base + path)
            .header("Authorization", "Bearer $token")
            .header("Accept", "application/json")
            .header(LANGUAGE_HEADER, appLanguageTag())
        if (method == "POST") {
            builder.post((body ?: JSONObject()).toString().toRequestBody(JSON))
        } else {
            builder.get()
        }
        Http.client.newCall(builder.build()).execute().use { response ->
            val text = response.body?.string().orEmpty()
            val json = runCatching { JSONObject(text) }.getOrNull()
            if (!response.isSuccessful) {
                val detail = json?.optString("detail")?.takeIf { it.isNotBlank() }
                throw AddonDashboardException(
                    detail ?: appText("No answer from the server (HTTP %1\$s)", response.code),
                    response.code,
                )
            }
            json ?: throw AddonDashboardException("The server returned an unreadable answer.", text = R.string.addon_bad_answer)
        }
    }

    internal fun parseState(json: JSONObject): AddonDashboardState {
        val slotJson = json.optJSONObject("slot")
        val slot = slotJson?.let {
            AddonSlot(
                index = it.optInt("index"),
                label = it.optString("label"),
                port = it.optInt("port"),
                state = it.optString("state"),
                active = it.optInt("active"),
            )
        }
        val running = json.optJSONObject("addon_plan")
        val renew = running?.optJSONObject("renew")
        return AddonDashboardState(
            provider = json.optString("provider"),
            name = json.optString("name"),
            displayName = json.optString("display_name").ifBlank { json.optString("name") },
            email = json.optString("email"),
            discordId = json.optString("discord_id"),
            discordUsername = json.optString("discord_username"),
            googleLinked = json.optBoolean("google_linked", false),
            discordLinked = json.optBoolean("discord_linked", false),
            linkGoogleAvailable = json.optBoolean("link_google_available", false),
            linkDiscordAvailable = json.optBoolean("link_discord_available", false),
            active = json.optBoolean("active", false),
            expiry = json.optLong("expiry"),
            expiryText = json.optString("expiry_text"),
            daysLeft = json.optInt("days_left"),
            plansOpen = json.optBoolean("purchases_open", false) ||
                (json.optJSONArray("open_plans")?.length() ?: 0) > 0,
            renewOpen = renew?.optBoolean("open", true) ?: true,
            renewText = renew?.optString("text").orEmpty(),
            renewNote = renew?.optString("note").orEmpty(),
            planDays = json.optInt("plan_days", 30).coerceAtLeast(1),
            plan = running?.optString("name").orEmpty().ifBlank { json.optString("plan") },
            tier = running?.optString("tier").orEmpty(),
            nextName = running?.optString("next_name").orEmpty(),
            nextStart = running?.optLong("next_start") ?: 0L,
            trialWaiting = running?.optBoolean("trial_waiting") ?: false,
            stopped = json.optString("stopped"),
            configToken = json.optString("config_token"),
            manifestUrl = json.optString("manifest_url"),
            portalUrl = json.optString("portal_url"),
            appleLinked = json.optBoolean("apple_linked", false),
            storefront = json.optString("storefront"),
            reauthRequired = json.optBoolean("reauth_required", false),
            appleEndedAt = json.optLong("apple_ended_at", 0L),
            slot = slot,
            autopay = RunningAutopay.read(json),
        )
    }

    fun maskManifest(url: String): String =
        url.replace(Regex("(/a/)[^/]+(/manifest\\.json)"), "$1••••••$2")
}
