package com.music.bitchord.ui.components

import android.app.Application
import android.view.View
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(application = Application::class, sdk = [34])
class KeepScreenOnTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun `the screen is held while the video runs and let go when it is paused or closed`() {
        var running by mutableStateOf(true)
        var shown by mutableStateOf(true)
        lateinit var view: View
        compose.setContent {
            view = LocalView.current
            if (shown) KeepScreenOn(running)
        }
        fun held(): Boolean { compose.waitForIdle(); return view.keepScreenOn }
        assertEquals(true, held())
        running = false
        assertEquals(false, held())
        running = true
        assertEquals(true, held())
        shown = false
        assertEquals(false, held())
    }
}
