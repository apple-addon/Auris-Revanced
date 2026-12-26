package com.music.bitchord.ui.components

import android.app.Application
import android.view.KeyEvent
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

/** What the button on the headphones does to a video, with a real player. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class VideoButtonsTest {
    private val player = ExoPlayer.Builder(RuntimeEnvironment.getApplication()).build()
    private val screen = object : LifecycleOwner {
        val registry = LifecycleRegistry(this)
        override val lifecycle: Lifecycle get() = registry
    }
    private val buttons = VideoButtons(player, screen.registry.apply { currentState = Lifecycle.State.RESUMED })

    @After
    fun end() {
        buttons.release()
        player.release()
    }

    @Test
    fun `the button stops and starts the video that is on screen`() {
        player.playWhenReady = true
        assertTrue(buttons.pressed(KeyEvent.KEYCODE_MEDIA_PAUSE)); assertFalse(player.playWhenReady)
        assertTrue(buttons.pressed(KeyEvent.KEYCODE_MEDIA_PLAY)); assertTrue(player.playWhenReady)
        assertTrue("one button for both", buttons.pressed(KeyEvent.KEYCODE_HEADSETHOOK)); assertFalse(player.playWhenReady)
        assertTrue(buttons.pressed(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)); assertTrue(player.playWhenReady)
    }

    @Test
    fun `next is kept from the music, and other keys are left to whom they belong`() {
        player.playWhenReady = true
        assertTrue(buttons.pressed(KeyEvent.KEYCODE_MEDIA_NEXT)); assertTrue(player.playWhenReady)
        assertFalse(buttons.pressed(KeyEvent.KEYCODE_VOLUME_UP))
    }

    @Test
    fun `leaving the app pauses it in every size, and it is not started behind another one`() {
        player.playWhenReady = true
        screen.registry.currentState = Lifecycle.State.CREATED
        assertFalse(player.playWhenReady)
        buttons.pressed(KeyEvent.KEYCODE_MEDIA_PLAY)
        assertFalse(player.playWhenReady)
        screen.registry.currentState = Lifecycle.State.RESUMED
        assertFalse("coming back does not start it either", player.playWhenReady)
        buttons.pressed(KeyEvent.KEYCODE_MEDIA_PLAY)
        assertTrue(player.playWhenReady)
    }

    @Test
    fun `let go, nothing listens any more`() {
        buttons.release()
        assertEquals(0, screen.registry.observerCount)
    }
}
