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
    private var account = 0
    private lateinit var page: View

    private fun answer(name: String): String = javaClass.getResource("/plans/$name.json")!!.readText()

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
                if (path != "/upi/status" && !path.startsWith("/account/api/paypal/status")) asked += (request.method + " " + path + " " + sent).trim()
                if (path != "/api/plans" && request.getHeader("Authorization") != "Bearer test") return MockResponse().setResponseCode(401)
                val body = when (path.substringBefore('?')) {
                    "/api/plans" -> answer("offer_$offer")
                    "/account/api/me" -> answer(member)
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
        PlanGate.show(JSONObject(answer(member)))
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
        assertTrue("""POST /account/api/paypal/start {"tier":"own","months":1,"app":true}""" in asked)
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
}
