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
        assertNull("the plan has ended", Refusal.inBody("""{"account":true,"error":"Your plan has ended"}"""))
        assertNull(Refusal.inBody("""{"code":"something new"}"""))
        assertNull(Refusal.inBody("<html>"))
    }

    @Test
    fun `the wait is shown in minutes and seconds`() {
        assertEquals("4:39", com.music.bitchord.ui.components.countdown(279))
        assertEquals("1:00", com.music.bitchord.ui.components.countdown(60))
        assertEquals("0:07", com.music.bitchord.ui.components.countdown(7))
    }
}
