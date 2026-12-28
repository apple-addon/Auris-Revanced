package com.music.bitchord

import com.music.bitchord.data.account.Refusal
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class RefusalTest {
    @Test
    fun `a refusal of place or device is not an ended plan`() {
        assertEquals(Refusal.OTHER_PLACE, Refusal.inBody("""{"account":true,"code":"other_place","error":"words"}"""))
        assertEquals(Refusal.TOO_MANY_DEVICES, Refusal.inBody("""{"account": true, "code": "too_many_devices"}"""))
        assertEquals(Refusal.DEVICE_REMOVED, Refusal.inBody("""{"code":"device_removed"}"""))
        assertEquals(Refusal.STOPPED, Refusal.inBody("""{"account":true,"code":"stopped"}"""))
        assertEquals(Refusal.INDIA_ONLY, Refusal.inBody("""{"account":true,"code":"india_only","error":"words"}"""))
        assertEquals(Refusal.APPLE_ENDED, Refusal.inBody("""{"account":true,"code":"apple_ended"}"""))
        assertNull("the plan has ended", Refusal.inBody("""{"account":true,"error":"Your plan has ended"}"""))
        assertNull(Refusal.inBody("""{"code":"something new"}"""))
        assertNull(Refusal.inBody("<html>"))
    }
}
