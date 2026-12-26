package com.music.bitchord.ui.components

import android.app.Application
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.media3.exoplayer.ExoPlayer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** What the button on the headphones does to a video, with a real player and a real session. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class VideoButtonsTest {
    private val app = RuntimeEnvironment.getApplication()
    private val player = ExoPlayer.Builder(app).build()
    private val screen = object : LifecycleOwner {
        val registry = LifecycleRegistry(this)
        override val lifecycle: Lifecycle get() = registry
    }
    private val buttons = VideoButtons(app, player, screen.registry.apply { currentState = Lifecycle.State.RESUMED })

    @After
    fun end() {
        buttons.release()
        player.release()
    }

    @Test
    fun `the button stops and starts the video that is on screen`() {
        player.playWhenReady = true
        buttons.reached.pause()
        assertFalse(player.playWhenReady)
        buttons.reached.play()
        assertTrue(player.playWhenReady)
    }

    @Test
    fun `leaving the app pauses it in every size, and it is not started behind another one`() {
        player.playWhenReady = true
        screen.registry.currentState = Lifecycle.State.CREATED
        assertFalse(player.playWhenReady)
        buttons.reached.play()
        assertFalse(player.playWhenReady)
        screen.registry.currentState = Lifecycle.State.RESUMED
        assertFalse("coming back does not start it either", player.playWhenReady)
        buttons.reached.play()
        assertTrue(player.playWhenReady)
    }

    @Test
    fun `a second video after the first one is let go`() {
        buttons.release()
        val next = VideoButtons(app, player, screen.registry)
        next.release()
        assertEquals("nothing listens any more", 0, screen.registry.observerCount)
    }
}
