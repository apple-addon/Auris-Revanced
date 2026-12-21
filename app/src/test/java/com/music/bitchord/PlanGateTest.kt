package com.music.bitchord

import com.music.bitchord.data.apple.AppleItem
import com.music.bitchord.data.apple.PlanAccess
import com.music.bitchord.data.apple.PlanGate
import com.music.bitchord.data.apple.shelfItem
import com.music.bitchord.data.settings.AudioQuality
import com.music.bitchord.data.settings.offeredAudioQualities
import com.music.bitchord.data.settings.withinPlan
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class PlanGateTest {
    private val pure = JSONObject(
        """{"addon_plan":{"tier":"pure","name":"Pure",
        "access":{"dolby":false,"hires":false,"radio":false,"video":false},
        "upgrade_title":"Upgrade your plan","upgrade_text":"Pay the difference.",
        "upgrades":[{"pitch":"Hear Dolby Atmos.","tier":"pristine","name":"Pristine","days":90,"until":1,"rupees":80,"on_sale":true,
          "access":{"dolby":true,"hires":true,"radio":false,"video":false}},
         {"tier":"pinnacle","name":"Pinnacle","days":90,"until":1,"rupees":130,"on_sale":false,
          "access":{"dolby":true,"hires":true,"radio":true,"video":true}}]}}""",
    )

    @After fun reset() = PlanGate.show(null)

    @Test fun `a limited plan leaves out dolby and videos`() {
        PlanGate.show(pure)
        assertFalse(PlanGate.radio)
        assertFalse(AudioQuality.DOLBY in offeredAudioQualities)
        assertEquals(AudioQuality.LOSSLESS, AudioQuality.DOLBY.withinPlan())
        assertEquals(AudioQuality.HIGH, AudioQuality.HIGH.withinPlan())
        listOf("music-video", "music-videos", "uploaded-video", "video-extras", "movie", "tv-show", "tv-shows")
            .forEach { assertTrue(it, PlanGate.hides(it)) }
        listOf("song", "songs", "album", "playlist", "artist", "station", "curator")
            .forEach { assertFalse(it, PlanGate.hides(it)) }
        assertNull(AppleItem(id = "1", type = "music-video", title = "Clip").shelfItem("c"))
        assertNotNull(AppleItem(id = "1", type = "album", title = "Record").shelfItem("c"))
    }

    @Test fun `offers carry their price and what they still leave out`() {
        val (pristine, pinnacle) = PlanGate.read(pure).upgrades
        assertEquals(80, pristine.rupees)
        assertEquals("Hear Dolby Atmos.", pristine.pitch)
        assertEquals("Upgrade your plan", PlanGate.read(pure).title)
        assertTrue(pristine.onSale)
        assertFalse(pristine.radio)
        assertTrue(pinnacle.radio && pinnacle.video)
        assertFalse(pinnacle.onSale)
    }

    @Test fun `everything stays without a known limit`() {
        listOf("{}", """{"addon_plan":{"tier":"","name":""}}""").forEach {
            assertEquals(PlanAccess(), PlanGate.read(JSONObject(it)))
        }
        PlanGate.show(pure)
        PlanGate.show(null)
        assertTrue(PlanGate.video && AudioQuality.DOLBY in offeredAudioQualities)
    }
}
