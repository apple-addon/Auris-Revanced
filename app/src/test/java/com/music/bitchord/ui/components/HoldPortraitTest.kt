package com.music.bitchord.ui.components

import android.app.Application
import android.content.pm.ActivityInfo
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.time.Duration
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Upright while a story is open, and the phone's own setting afterwards. */
@RunWith(AndroidJUnit4::class)
@Config(application = Application::class, sdk = [34], qualifiers = "w800dp-h360dp-land-xhdpi")
class HoldPortraitTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private var copy by mutableIntStateOf(0)
    private val turned get() = compose.activity.requestedOrientation
    private fun pass() { compose.waitForIdle(); shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(600)) }

    @Test
    fun `a phone stands upright until the story closes`() {
        compose.setContent { if (copy >= 0) key(copy) { HoldPortrait() } }
        pass()
        assertEquals(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT, turned)
        // Built again by the turn itself: the old copy's leaving changes nothing.
        copy = 1
        pass()
        assertEquals(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT, turned)
        copy = -1
        pass()
        assertEquals(ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED, turned)
    }

    @Test
    @Config(qualifiers = "w1200dp-h800dp-land-xhdpi")
    fun `a tablet is left alone`() {
        compose.setContent { HoldPortrait() }
        pass()
        assertEquals(ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED, turned)
    }
}
