package com.music.bitchord.data.apple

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
    val purchasesOpen: Boolean = false,
    val renewalDue: Boolean = false,
    val renewalAmountPaise: Int = 0,
    val renewalUpiLink: String = "",
    val planDays: Int = 30,
    val plan: String = "",
    val configToken: String = "",
    val manifestUrl: String = "",
    val portalUrl: String = "",
    val appleLinked: Boolean = false,
    val storefront: String = "",
    val reauthRequired: Boolean = false,
    val slot: AddonSlot? = null,
    val serverTime: Long = 0L,
) {
    val isGoogleLogin: Boolean get() = provider == "google"
    val loginLabel: String get() = if (isGoogleLogin) "Google" else "Discord"
    val googleLabel: String
        get() = when {
            googleLinked -> "linked"
            isGoogleLogin -> "signed in"
            else -> "not linked"
        }
}

data class AddonUpiReservation(
    val slot: Int,
    val amountPaise: Long,
    val amount: String,
    val expiresAt: Long,
    val upiId: String,
    val upiLink: String,
    val configured: Boolean,
)

data class AddonUpiStatus(
    val status: String,
    val active: Boolean,
    val reservation: AddonUpiReservation?,
)

data class AddonBinanceInvoice(
    val slotId: Int,
    val exactAmount: String,
    val expiresIn: Int,
)

data class AddonPortalStatus(
    val phase: String,
    val message: String,
    val manifestUrl: String,
)

class AddonDashboardException(message: String, val code: Int = 0) : Exception(message)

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
    const val BASE_URL = AurisModuleIdentity.WEBSITE
    private const val BASE = BASE_URL
    private val JSON = "application/json".toMediaType()

    suspend fun fetchState(sessionToken: String): AddonDashboardState {
        if (sessionToken.isBlank()) throw AddonDashboardException("Sign in again to open the dashboard.")
        return parseState(call("/account/api/me", sessionToken))
    }

    suspend fun rotateManifest(sessionToken: String) {
        call("/account/api/manifest/rotate", sessionToken, method = "POST", body = JSONObject())
    }

    suspend fun reserveUpi(sessionToken: String): AddonUpiReservation {
        val json = call("/upi/reserve", sessionToken, method = "POST", body = JSONObject())
        return parseUpi(json) ?: throw AddonDashboardException("UPI reservation did not return a slot.")
    }

    suspend fun upiStatus(sessionToken: String): AddonUpiStatus {
        val json = call("/upi/status", sessionToken)
        return AddonUpiStatus(
            status = json.optString("status"),
            active = json.optBoolean("active", false),
            reservation = parseUpi(json),
        )
    }

    suspend fun cancelUpi(sessionToken: String) {
        call("/upi/cancel", sessionToken, method = "POST", body = JSONObject())
    }

    suspend fun activeBinanceInvoice(sessionToken: String): AddonBinanceInvoice? {
        val json = call("/account/api/binance/active", sessionToken)
        if (!json.optBoolean("active", false)) return null
        return parseBinance(json)
    }

    suspend fun createBinanceInvoice(sessionToken: String): AddonBinanceInvoice {
        val json = call("/account/api/binance/invoice", sessionToken, method = "POST", body = JSONObject())
        return parseBinance(json) ?: throw AddonDashboardException("Binance invoice did not return an amount.")
    }

    suspend fun checkBinance(sessionToken: String, slotId: Int, expectedAmount: String): JSONObject =
        call(
            "/account/api/binance/check?slotId=$slotId&expectedAmount=${encode(expectedAmount)}",
            sessionToken,
        )

    suspend fun cancelBinance(sessionToken: String, slotId: Int) {
        call(
            "/account/api/binance/cancel",
            sessionToken,
            method = "POST",
            body = JSONObject().put("slotId", slotId),
        )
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
            .url(BASE + path)
            .header("Authorization", "Bearer $token")
            .header("Accept", "application/json")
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
                    detail ?: "Request failed (HTTP ${response.code})",
                    response.code,
                )
            }
            json ?: throw AddonDashboardException("The server returned an unreadable answer.")
        }
    }

    private fun parseUpi(json: JSONObject): AddonUpiReservation? {
        if (!json.has("slot")) return null
        return AddonUpiReservation(
            slot = json.optInt("slot"),
            amountPaise = json.optLong("amount_paise"),
            amount = json.optString("amount"),
            expiresAt = json.optLong("expires_at"),
            upiId = json.optString("upi_id"),
            upiLink = json.optString("upi_link"),
            configured = json.optBoolean("configured", false),
        )
    }

    private fun parseBinance(json: JSONObject): AddonBinanceInvoice? {
        val amount = json.optString("exactAmount")
        if (!json.has("slotId") || amount.isBlank()) return null
        return AddonBinanceInvoice(
            slotId = json.optInt("slotId"),
            exactAmount = amount,
            expiresIn = json.optInt("expiresIn", 300).coerceAtLeast(1),
        )
    }

    private fun parseState(json: JSONObject): AddonDashboardState {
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
            purchasesOpen = json.optBoolean("purchases_open", false),
            renewalDue = json.optBoolean("renewal_due", false),
            renewalAmountPaise = json.optInt("renewal_amount_paise"),
            renewalUpiLink = json.optString("renewal_upi_link"),
            planDays = json.optInt("plan_days", 30).coerceAtLeast(1),
            plan = json.optString("plan"),
            configToken = json.optString("config_token"),
            manifestUrl = json.optString("manifest_url"),
            portalUrl = json.optString("portal_url"),
            appleLinked = json.optBoolean("apple_linked", false),
            storefront = json.optString("storefront"),
            reauthRequired = json.optBoolean("reauth_required", false),
            slot = slot,
            serverTime = json.optLong("server_time"),
        )
    }

    fun maskManifest(url: String): String =
        url.replace(Regex("(/a/)[^/]+(/manifest\\.json)"), "$1••••••$2")

    private fun encode(value: String): String =
        java.net.URLEncoder.encode(value, "UTF-8")
}
