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
    fun `the device that plays is named when the server knows it`() {
        val named = """{"code":"other_place","account":true,"on":"POCO X6 Pro 5G"}"""
        assertEquals("POCO X6 Pro 5G", Refusal.playingOn(named))
        assertEquals("Your account is playing on POCO X6 Pro 5G, in another place.", Refusal.wordsIn(named))
        assertEquals("Anjali's S24", Refusal.playingOn("""{"code":"other_place","on":"Anjali\u0027s S24"}"""))
        assertEquals("", Refusal.playingOn("""{"code":"other_place"}"""))
        assertEquals("Your account is playing in another place.", Refusal.wordsIn("""{"code":"other_place"}"""))
        assertEquals("", Refusal.playingOn("""{"code":"other_place","on":null}"""))
        assertEquals("", Refusal.playingOn("<html>"))
        assertNull(Refusal.wordsIn("""{"account":true,"error":"Your plan has ended"}"""))
    }

    @Test
    fun `the wait is shown in minutes and seconds`() {
        assertEquals("4:39", com.music.bitchord.ui.components.countdown(279))
        assertEquals("1:00", com.music.bitchord.ui.components.countdown(60))
        assertEquals("0:07", com.music.bitchord.ui.components.countdown(7))
    }
}
