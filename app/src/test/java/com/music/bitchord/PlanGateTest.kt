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
        "access":{"dolby":false,"hires":false,"radio":false,"video":false}}}""",
    )

    @After fun reset() = PlanGate.show(null)

    @Test fun `a limited plan leaves out dolby and videos`() {
        PlanGate.show(pure)
        assertFalse(PlanGate.radio)
        assertFalse(AudioQuality.DOLBY in offeredAudioQualities)
        assertEquals(AudioQuality.LOSSLESS, AudioQuality.DOLBY.withinPlan())
        assertEquals(AudioQuality.LOW, AudioQuality.LOW.withinPlan())
        listOf("music-video", "music-videos", "uploaded-video", "video-extras", "movie", "tv-show", "tv-shows")
            .forEach { assertTrue(it, PlanGate.hides(it)) }
        listOf("song", "songs", "album", "playlist", "artist", "station", "curator")
            .forEach { assertFalse(it, PlanGate.hides(it)) }
        assertNull(AppleItem(id = "1", type = "music-video", title = "Clip").shelfItem("c"))
        assertNotNull(AppleItem(id = "1", type = "album", title = "Record").shelfItem("c"))
    }

    @Test fun `the plan is known by its name and its kind`() {
        assertEquals("Pure" to "pure", PlanGate.read(pure).let { it.plan to it.tier })
    }

    @Test fun `everything stays without a known limit`() {
        listOf("{}", """{"addon_plan":{"tier":"","name":""}}""").forEach {
            assertEquals(PlanAccess(), PlanGate.read(JSONObject(it)))
        }
        PlanGate.show(pure)
        PlanGate.show(null)
        assertTrue(PlanGate.video && AudioQuality.DOLBY in offeredAudioQualities)
    }

    @Test fun `the plan somebody waits for is known with and without a plan of their own`() {
        assertEquals("own:1", PlanGate.read(JSONObject("""{"wish":"own:1"}""")).wish)
        assertEquals("full:3", PlanGate.read(JSONObject("""{"wish":"full:3","addon_plan":{"trial_available":true}}""")).wish)
        assertEquals("full:3", PlanGate.read(JSONObject("""{"wish":"full:3","addon_plan":{"name":"Own","access":{}}}""")).wish)
        PlanGate.wished("own:1")
        assertEquals("own:1", PlanGate.access.value.wish)
    }
}
