package com.music.bitchord

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import androidx.compose.ui.platform.LocalView
import com.google.zxing.qrcode.QRCodeReader
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.DecodeHintType
import com.google.zxing.BinaryBitmap
import org.robolectric.annotation.GraphicsMode
import android.app.Application
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.music.bitchord.auth.AppAuth
import com.music.bitchord.auth.AppLoginSession
import com.music.bitchord.data.apple.AddonPlans
import com.music.bitchord.data.apple.AppleAddonDashboard
import com.music.bitchord.data.apple.HeldPayment
import com.music.bitchord.data.apple.PlanCatalogue
import com.music.bitchord.data.apple.PlanGate
import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.ui.screens.AddonPlansScreen
import com.music.bitchord.ui.screens.PlanPayment
import kotlinx.coroutines.flow.MutableStateFlow
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.util.concurrent.CopyOnWriteArrayList

/**
 * The pages themselves, tapped from the choice of a plan to the plan, against a small server that answers as the
 * website does. No money and no real server is involved.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "w411dp-h1800dp-xhdpi")
class PayFlowTest {
    @get:Rule
    val compose = createComposeRule()

    private val server = MockWebServer()
    private val asked = CopyOnWriteArrayList<String>()

    @Volatile private var offer = "in"
    @Volatile private var member = "me_new"
    @Volatile private var paid = false
    @Volatile private var paypal = "open"
    @Volatile private var autopay = false
    @Volatile private var runs = false
    @Volatile private var cards = false
    private var account = 0
    private lateinit var page: View

    private fun answer(name: String): String = javaClass.getResource("/plans/$name.json")!!.readText()

    private fun me() = JSONObject(answer(member)).apply {
        put("autopay", if (runs) JSONObject("""{"on":true,"tier":"full","months":3,"price":"$9.99","total":"$29.97","way":"paypal","next":1804558608}""") else JSONObject.NULL)
    }.toString()

    private fun withAutopay(body: String, allowed: Boolean = true, way: Boolean = true) = JSONObject(body).apply {
        put("ways", org.json.JSONArray("""[{"way":"paypal","open":"x","autopay":$way},{"way":"card","open":"x","autopay":$way}]"""))
        getJSONArray("plans").let { rows ->
            for (i in 0 until rows.length()) rows.getJSONObject(i)
                .put("autopay", JSONObject("""{"allowed":$allowed,"locks":"offer","words":{"title":"Autopay","text":"Your price stays the same."}}"""))
        }
    }.toString()

    private fun <T> set(owner: Any, field: String, value: T) {
        @Suppress("UNCHECKED_CAST")
        (owner.javaClass.getDeclaredField(field).apply { isAccessible = true }.get(owner) as MutableStateFlow<T>).value = value
    }

    @Before
    fun start() {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty()
                val sent = request.body.readUtf8()
                if (path != "/upi/status" && !path.startsWith("/account/api/paypal/status") && !path.startsWith("/account/api/autopay/status") && !path.startsWith("/account/api/razorpay/status")) asked += (request.method + " " + path + " " + sent).trim()
                if (path != "/api/plans" && request.getHeader("Authorization") != "Bearer test") return MockResponse().setResponseCode(401)
                val body = when (path.substringBefore('?')) {
                    "/api/plans" -> answer("offer_$offer").let { if (autopay) withAutopay(it) else it }.let { if (cards) JSONObject(it).put("cards", org.json.JSONArray(listOf("full:3"))).toString() else it }
                    "/account/api/me" -> me()
                    "/account/api/autopay/start" -> """{"id":"9","url":"https://www.paypal.com/agree","total":"$29.97"}"""
                    "/account/api/razorpay/start" -> """{"id":"3","url":"https://pages.razorpay.com/x","total":"₹299"}"""
                    "/account/api/razorpay/status" -> """{"status":"$paypal","active":false}"""
                    "/account/api/autopay/status" -> """{"status":"$paypal","active":false}"""
                    "/account/api/autopay/stop" -> {
                        runs = false
                        """{"ok":true,"text":"Autopay is stopped."}"""
                    }
                    "/upi/reserve" -> """{"amount":"299.07","amount_paise":29907,"expires_in":300,"upi_id":"shop@bank","upi_link":"upi://pay?pa=shop@bank&am=299.07","renewal":false,"starts":0}"""
                    "/upi/status" -> """{"active":$paid,"renewal":false}"""
                    "/upi/cancel" -> "{}"
                    "/account/api/paypal/start" -> """{"id":"7","url":"https://www.paypal.com/x","total":"$3.99"}"""
                    "/account/api/paypal/status" -> """{"status":"$paypal"}"""
                    "/account/api/tell-me" -> """{"wish":"full:3"}"""
                    else -> return MockResponse().setResponseCode(404)
                }
                return MockResponse().setHeader("Content-Type", "application/json").setBody(body)
            }
        }
        server.start()
        AppleAddonDashboard.base = server.url("/").toString().trimEnd('/')
        set(AppAuth, "_session", AppLoginSession("google", "1", "A Listener", "listener@example.org", sessionToken = "test") as AppLoginSession?)
        AppSettings.meteredConnection.value = false
        set(AddonPlans, "_catalogue", null as PlanCatalogue?)
        PlanGate.show(null)
        HeldPayment.keep(RuntimeEnvironment.getApplication(), null)
        val app = RuntimeEnvironment.getApplication()
        AppAuth.javaClass.getDeclaredField("appContext").apply { isAccessible = true }.set(AppAuth, app)
        AppAuth.javaClass.getDeclaredField("store").apply { isAccessible = true }.set(AppAuth, com.music.bitchord.auth.AuthStore(app))
    }

    @After
    fun stop() {
        AppleAddonDashboard.base = AppleAddonDashboard.BASE_URL
        set(AppAuth, "_session", null as AppLoginSession?)
        PlanGate.show(null)
        server.shutdown()
    }

    private fun open() {
        PlanGate.show(JSONObject(me()))
        compose.setContent {
            page = LocalView.current
            MaterialTheme { AddonPlansScreen(PaddingValues(), onOpenAccount = { account++ }) }
        }
        waitFor("How you pay")
    }

    private fun waitFor(text: String) = compose.waitUntil(8_000) { compose.onAllNodes(hasText(text, substring = true)).fetchSemanticsNodes().isNotEmpty() }

    /** `text#1` is the second one on the page. */
    private fun tap(text: String) = compose.onAllNodesWithText(text.substringBefore('#'))[text.substringAfter('#', "0").toInt()].performScrollTo().performClick()

    /** What a bank's app reads off the page. */
    private fun code(): String? {
        val picture = compose.runOnUiThread { Bitmap.createBitmap(page.width, page.height, Bitmap.Config.ARGB_8888).also { page.draw(Canvas(it)) } }
        val dots = IntArray(picture.width * picture.height).also { picture.getPixels(it, 0, picture.width, 0, 0, picture.width, picture.height) }
        val seen = BinaryBitmap(HybridBinarizer(RGBLuminanceSource(picture.width, picture.height, dots)))
        return runCatching { QRCodeReader().decode(seen, mapOf(DecodeHintType.TRY_HARDER to true)).text }.getOrNull()
    }

    @Test
    fun `in India the plan comes by UPI`() {
        open()
        compose.onAllNodesWithText("India", substring = true).assertCountEquals(0)
        tap("Choose this plan#0")
        waitFor("Pay ₹299 by UPI")
        compose.onNodeWithText("Nothing renews by itself.").assertIsDisplayed()
        tap("Pay ₹299 by UPI")
        waitFor("₹299.07")
        compose.onNodeWithText("Pay exactly this amount, with the paise. It is held for you for 5 minutes.").assertExists()
        assertTrue("""POST /upi/reserve {"tier":"full","months":3}""" in asked)
        // Drawing the page and reading the code off it takes seconds on a busy computer.
        compose.waitUntil(30_000) { code() == "upi://pay?pa=shop@bank&am=299.07" }
        // Leaving asks first, and the amount stays held when they stay.
        compose.runOnIdle { PlanPayment.back { account = -100 } }
        waitFor("Cancel this payment?")
        assertFalse(asked.any { "/upi/cancel" in it })
        compose.onNodeWithText("Keep waiting").performClick()
        member = "me_full"
        paid = true
        waitFor("Thank you")
        waitFor("Your payment arrived. Everything included runs until March 9, 2027.")
        tap("Done")
        compose.waitForIdle()
        assertEquals(1, account)
    }

    @Test
    fun `one month is asked for when one month is chosen`() {
        open()
        tap("1 month")
        tap("Choose this plan#0")
        waitFor("Pay ₹119 by UPI")
        tap("Pay ₹119 by UPI")
        waitFor("₹299.07")
        assertTrue("""POST /upi/reserve {"tier":"full","months":1}""" in asked)
        compose.runOnIdle { PlanPayment.leaving { account = 5 } }
        waitFor("Cancel this payment?")
        compose.onAllNodesWithText("Cancel payment").fetchSemanticsNodes().let { assertEquals(2, it.size) }
        compose.onAllNodesWithText("Cancel payment")[1].performClick()
        compose.waitUntil(8_000) { account == 5 }
        assertTrue(asked.any { "/upi/cancel" in it })
    }

    @Test
    fun `abroad the plan comes with PayPal`() {
        offer = "us"
        open()
        assertTrue(compose.onAllNodes(hasText("UPI", substring = true)).fetchSemanticsNodes().isEmpty())
        tap("Choose this plan#1")
        waitFor("Pay $3.99 with PayPal")
        tap("Pay $3.99 with PayPal")
        waitFor("Open PayPal again")
        assertTrue("""POST /account/api/paypal/start {"tier":"own","months":1,"app":true,"link":true}""" in asked)
        assertEquals("https://www.paypal.com/x", org.robolectric.Shadows.shadowOf(RuntimeEnvironment.getApplication()).nextStartedActivity?.dataString)
        paypal = "pending"
        waitFor("PayPal is checking your payment")
        paypal = "paid"
        member = "me_unlinked"
        compose.waitUntil(60_000) { compose.onAllNodesWithText("Connect Apple Music").fetchSemanticsNodes().isNotEmpty() }
        waitFor("One step is left")
    }

    @Test
    fun `a payment refused by PayPal costs nothing and can be tried again`() {
        offer = "us"
        paypal = "failed"
        open()
        tap("Choose this plan#1")
        waitFor("Pay $3.99 with PayPal")
        tap("Pay $3.99 with PayPal")
        waitFor("That did not work")
        compose.onNodeWithText("No money was taken. Please try again.").assertIsDisplayed()
        tap("Retry")
        waitFor("Pay $3.99 with PayPal")
    }

    @Test
    fun `where nothing can be paid nothing is sold`() {
        offer = "pk"
        PlanGate.show(JSONObject(answer(member)))
        compose.setContent { MaterialTheme { AddonPlansScreen(PaddingValues()) } }
        waitFor("We can't take payments from your country yet.")
        assertEquals(2, compose.onAllNodesWithText("Tell me when it opens").fetchSemanticsNodes().size)
        assertTrue(compose.onAllNodes(hasText("Choose this plan")).fetchSemanticsNodes().isEmpty())
        assertTrue(compose.onAllNodesWithText("How you pay").fetchSemanticsNodes().isEmpty())
    }

    @Test
    fun `a member sees what buying does to the days`() {
        member = "me_own"
        open()
        waitFor("You can renew from 11 January 2027, 5 days before your plan ends.")
        compose.onNodeWithText("Your plan").assertExists()
        tap("Change to Everything included")
        waitFor("It starts at once. The days you have left count towards it.")
    }

    @Test
    fun `autopay is chosen on purpose, by PayPal or by card`() {
        offer = "us"
        autopay = true
        open()
        compose.onNodeWithText("Nothing renews by itself unless you choose it.").assertExists()
        tap("Choose this plan#0")
        waitFor("Your price stays the same.")
        // Paying once is what is chosen at first.
        compose.onNodeWithText("Nothing renews by itself.").assertExists()
        compose.onNodeWithText("Pay $29.97 with PayPal").assertExists()
        compose.onAllNodesWithText("Pay $29.97 by card").assertCountEquals(0)
        tap("Autopay")
        waitFor("Pay $29.97 by card")
        tap("Pay $29.97 by card")
        waitFor("Open the payment page again")
        assertTrue(asked.any { it.startsWith("POST /account/api/autopay/start") && """"way":"card"""" in it && """"link":true""" in it && """"months":3""" in it })
        assertFalse(asked.any { "/paypal/start" in it })
        assertEquals("https://www.paypal.com/agree", org.robolectric.Shadows.shadowOf(RuntimeEnvironment.getApplication()).nextStartedActivity?.dataString)
        member = "me_full"
        runs = true
        paypal = "paid"
        waitFor("Thank you")
        assertEquals("$29.97", PlanGate.access.value.autopay?.total)
    }

    @Test
    fun `autopay needs the plan's word and a way that can do it`() {
        val body = answer("offer_us")
        assertTrue(AddonPlans.parse(body).plans.all { it.autopay == null })
        assertTrue(AddonPlans.parse(withAutopay(body, allowed = false)).plans.all { it.autopay == null })
        assertTrue(AddonPlans.parse(withAutopay(body, way = false)).plans.all { it.autopay == null })
        val open = AddonPlans.parse(withAutopay(body))
        assertEquals(listOf("paypal", "card"), open.plans.first().autopay!!.ways)
        // The words about the offer's price are gone with the offer.
        assertEquals("", open.copy(offerEnds = 100).at(100).plans.first().autopay!!.text)
        assertEquals("Your price stays the same.", open.copy(offerEnds = 100).at(99).plans.first().autopay!!.text)
    }

    @Test
    fun `an autopay that runs is shown, nothing is paid beside it, and it can be stopped`() {
        offer = "us"
        member = "me_renew"
        runs = true
        open()
        waitFor("Next payment: $29.97 on March 9, 2027.")
        compose.onNodeWithText("To change your plan, stop autopay first.").assertExists()
        tap("Renew")
        compose.waitForIdle()
        compose.onAllNodesWithText("Payment").assertCountEquals(0)
        tap("Stop autopay")
        waitFor("Stop autopay?")
        assertFalse(asked.any { "/autopay/stop" in it })
        compose.onAllNodesWithText("Stop autopay")[1].performClick()
        compose.waitUntil(8_000) { PlanGate.access.value.autopay == null }
        compose.waitUntil(8_000) { compose.onAllNodesWithText("Stop autopay?").fetchSemanticsNodes().isEmpty() }
        compose.onAllNodes(hasText("Next payment", substring = true)).assertCountEquals(0)
    }

    @Test
    fun `the payment's last page leads back to the plans`() {
        assertEquals(com.music.bitchord.playback.LinkRequest.Paid, com.music.bitchord.playback.MusicLink.parse(android.net.Uri.parse("appix://paid")))
        assertEquals(null, com.music.bitchord.playback.MusicLink.parse(android.net.Uri.parse("appix://other")))
    }

    @Test
    fun `in India a card or any UPI app can pay on a page over the app, the QR code stays`() {
        autopay = false
        cards = true
        open()
        tap("Choose this plan#0")
        waitFor("Pay ₹299 by UPI")
        compose.onNodeWithText("Pay ₹299").performScrollTo().performClick()
        waitFor("Open the payment page again")
        assertTrue(asked.any { it.startsWith("POST /account/api/razorpay/start") && """"link":true""" in it })
    }

    @Test
    fun `the page to pay on opens over the app in their own browser when it can`() {
        val app = RuntimeEnvironment.getApplication()
        val packages = org.robolectric.Shadows.shadowOf(app.packageManager)
        fun browser(name: String, tabs: Boolean) {
            val page = android.content.pm.ResolveInfo().apply {
                activityInfo = android.content.pm.ActivityInfo().apply { packageName = name; this.name = "Main"; applicationInfo = android.content.pm.ApplicationInfo().apply { packageName = name } }
            }
            packages.addResolveInfoForIntent(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse("https://alac.in")).addCategory(android.content.Intent.CATEGORY_BROWSABLE), page)
            if (tabs) packages.addResolveInfoForIntent(
                android.content.Intent("android.support.customtabs.action.CustomTabsService"),
                android.content.pm.ResolveInfo().apply { serviceInfo = android.content.pm.ServiceInfo().apply { packageName = name; this.name = "Tabs"; applicationInfo = android.content.pm.ApplicationInfo().apply { packageName = name } } },
            )
        }
        assertEquals(null, AppAuth.tabBrowser(app))
        browser("their.browser", tabs = false)
        assertEquals(null, AppAuth.tabBrowser(app))
        browser("com.android.chrome", tabs = true)
        assertEquals("com.android.chrome", AppAuth.tabBrowser(app))
    }
}
