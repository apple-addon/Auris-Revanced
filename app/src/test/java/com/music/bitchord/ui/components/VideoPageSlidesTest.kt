package com.music.bitchord.ui.components

import android.app.Application
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.media3.exoplayer.ExoPlayer
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.music.bitchord.auth.AuthStore
import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.ui.player.AndroidPlayerHost
import com.music.bitchord.ui.player.PlayerPlatform
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** The real page of a video, frame by frame: out of the bar and back into it (2026-12-28, user: "still jitter"). */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w411dp-h891dp-xhdpi")
class VideoPageSlidesTest {
    @get:Rule
    val page = createComposeRule()

    @Before
    fun set() {
        val app = RuntimeEnvironment.getApplication()
        PlayerPlatform.install(AndroidPlayerHost(app))
        com.music.bitchord.ui.AppUi.install(com.music.bitchord.ui.AndroidAppUiHost)
        AppSettings.init(app, AuthStore(app))
        VideoSession.obtain("k", "A Video", "Somebody", null, 60_000L) { ExoPlayer.Builder(app).build() }
    }

    @After
    fun end() = VideoSession.close()

    private fun top() = page.onNodeWithText("A Video").getUnclippedBoundsInRoot().top.value

    @Test
    fun `it comes up out of the bar and a step back takes it down again`() {
        VideoSession.toMini()
        page.mainClock.autoAdvance = false
        page.setContent { MaterialTheme { VideoSessionPlayer() } }
        VideoSession.toPlayer()
        page.mainClock.advanceTimeByFrame()
        page.mainClock.advanceTimeByFrame()
        var at = top()
        assertTrue("it begins below the screen: $at", at > 891f)
        repeat(90) {
            page.mainClock.advanceTimeByFrame()
            val now = top()
            assertTrue("only up: $at then $now", now <= at)
            assertTrue("and without a leap: $at then $now", at - now < 120f)
            at = now
        }
        assertEquals("its own place", 891f * 0.585f, at, 2f)
        assertEquals(VideoSession.Stage.PLAYER, VideoSession.stage.value)

        page.runOnUiThread { (org.robolectric.shadows.ShadowDialog.getLatestDialog() as androidx.activity.ComponentDialog).onBackPressedDispatcher.onBackPressed() }
        page.mainClock.advanceTimeByFrame()
        assertEquals("it is still going down", VideoSession.Stage.PLAYER, VideoSession.stage.value)
        repeat(12) { page.mainClock.advanceTimeByFrame() }
        assertTrue("on its way: ${top()}", top() > at + 50f)
        page.mainClock.advanceTimeBy(1500)
        assertEquals(VideoSession.Stage.MINI, VideoSession.stage.value)
    }

    @Test
    fun `out of full screen it is in its place at once`() {
        page.mainClock.autoAdvance = false
        page.setContent { MaterialTheme { VideoSessionPlayer() } }
        VideoSession.toPlayer()
        page.mainClock.advanceTimeByFrame()
        page.mainClock.advanceTimeByFrame()
        assertEquals(891f * 0.585f, top(), 2f)
    }
}
