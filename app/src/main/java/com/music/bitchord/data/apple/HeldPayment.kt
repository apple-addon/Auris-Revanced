package com.music.bitchord.data.apple

import android.content.Context
import org.json.JSONObject
import java.io.File

/**
 * A payment that was waiting when the app was closed. Paying means going to
 * the bank's app, and that is when a phone short of memory ends this one: back
 * here the same amount and the same PayPal page have to be waiting again, not
 * a plans page that knows of nothing.
 *
 * [endsAt] is a time of the clock on the wall, as the phone may have been
 * restarted; [account] is who asked for it.
 */
internal data class HeldPayment(
    val account: String,
    val tier: String,
    val name: String,
    val months: Int,
    val upi: AddonUpiReservation?,
    val paypal: AddonPaypalOrder?,
    val endsAt: Long,
) {
    fun json(): String = JSONObject()
        .put("account", account).put("tier", tier).put("name", name).put("months", months).put("endsAt", endsAt)
        .apply {
            upi?.let {
                put(
                    "upi",
                    JSONObject().put("amount", it.amount).put("expiresIn", it.expiresIn).put("upiId", it.upiId)
                        .put("upiLink", it.upiLink).put("renewal", it.renewal).put("starts", it.starts),
                )
            }
            paypal?.let { put("paypal", JSONObject().put("id", it.id).put("url", it.url).put("total", it.total).put("door", it.door)) }
        }
        .toString()

    companion object {
        /** The bank's word can come this long after the time was over. */
        const val LATE_MS = 10 * 60 * 1_000L

        fun parse(text: String): HeldPayment {
            val row = JSONObject(text)
            return HeldPayment(
                account = row.getString("account"),
                tier = row.getString("tier"),
                name = row.getString("name"),
                months = row.getInt("months"),
                upi = row.optJSONObject("upi")?.let {
                    AddonUpiReservation(
                        amount = it.getString("amount"), expiresIn = it.getLong("expiresIn"), upiId = it.getString("upiId"),
                        upiLink = it.getString("upiLink"), renewal = it.getBoolean("renewal"), starts = it.getLong("starts"),
                    )
                },
                paypal = row.optJSONObject("paypal")?.let { AddonPaypalOrder(it.getString("id"), it.getString("url"), it.getString("total"), it.optString("door", PayDoor.PAYPAL)) },
                endsAt = row.getLong("endsAt"),
            )
        }

        private fun file(context: Context) = File(context.filesDir, "held-payment.json")

        /** What still waits for [account], or may yet be reported as paid; null when there is nothing. */
        fun read(context: Context, account: String?, now: Long = System.currentTimeMillis()): HeldPayment? {
            val file = file(context)
            // Not known yet who is signed in: no reason to forget anything.
            if (account == null || !file.exists()) return null
            val held = runCatching { parse(file.readText()) }.getOrNull()
                ?.takeIf { it.account == account && (it.upi != null || it.paypal != null) && now < it.endsAt + LATE_MS }
            if (held == null) file.delete()
            return held
        }

        fun keep(context: Context, held: HeldPayment?) {
            runCatching { if (held == null) file(context).delete() else file(context).writeText(held.json()) }
        }
    }
}
