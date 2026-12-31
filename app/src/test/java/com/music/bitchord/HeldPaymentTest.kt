package com.music.bitchord

import com.music.bitchord.data.apple.AddonPaypalOrder
import com.music.bitchord.data.apple.AddonUpiReservation
import com.music.bitchord.data.apple.HeldPayment
import com.music.bitchord.ui.keptTogether
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class HeldPaymentTest {
    private val context get() = RuntimeEnvironment.getApplication()
    private val upi = HeldPayment(
        "me", "full", "Everything included", 3,
        AddonUpiReservation("357.02", 600, "shop@bank", "upi://pay?pa=shop@bank&am=357.02", renewal = true, starts = 5L), null,
        endsAt = 1_000_000,
    )

    @Test
    fun `a waiting payment is there again after the app was closed`() {
        HeldPayment.keep(context, upi)
        assertEquals(upi, HeldPayment.read(context, "me", now = 999_000))
        val paypal = upi.copy(upi = null, paypal = AddonPaypalOrder("7", "https://www.paypal.com/x", "$29.97"))
        HeldPayment.keep(context, paypal)
        assertEquals(paypal, HeldPayment.read(context, "me", now = 999_000))
        HeldPayment.keep(context, null)
        assertNull(HeldPayment.read(context, "me", now = 999_000))
    }

    @Test
    fun `it is asked about a while after its time, then forgotten`() {
        HeldPayment.keep(context, upi)
        assertEquals(upi, HeldPayment.read(context, "me", now = upi.endsAt + HeldPayment.LATE_MS - 1))
        assertNull(HeldPayment.read(context, "me", now = upi.endsAt + HeldPayment.LATE_MS))
        assertNull(HeldPayment.read(context, "me", now = 0))
    }

    @Test
    fun `another account never sees it`() {
        HeldPayment.keep(context, upi)
        assertNull(HeldPayment.read(context, "somebody else", now = 999_000))
        assertNull(HeldPayment.read(context, null, now = 999_000))
    }

    @Test
    fun `numbers keep their unit in a line from right to left`() {
        assertEquals("\u2066300+ MB/hr\u2069", "300+ MB/hr".keptTogether())
        assertEquals("10 \u0633\u06cc\u06a9\u0646\u0688", "10 \u0633\u06cc\u06a9\u0646\u0688".keptTogether())
        assertEquals("", "".keptTogether())
    }

    @Test
    fun `an autopay that waited when the app was closed is still one afterwards`() {
        val kept = HeldPayment("google:1", "full", "Everything included", 3, null, AddonPaypalOrder("9", "https://www.paypal.com/x", "$29.97", "autopay"), 5_000)
        assertEquals(kept, HeldPayment.parse(kept.json()))
        // Kept by the app before this one.
        assertEquals("paypal", HeldPayment.parse("""{"account":"a","tier":"full","name":"x","months":1,"endsAt":5,"paypal":{"id":"7","url":"u","total":"t"}}""").paypal!!.door)
    }
}
