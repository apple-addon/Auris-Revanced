package com.music.bitchord.ui.components

import android.app.Application
import androidx.compose.foundation.clickable
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusManager
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.SoftwareKeyboardController
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** A search result opens its list with the search box let go and the keyboard gone. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], application = Application::class)
class KeyboardAwayTest {

    @get:Rule
    val compose = createComposeRule()

    @Test
    fun `the box lets go and the keyboard goes before the list opens`() {
        val done = mutableListOf<String>()
        val focus = object : FocusManager {
            override fun clearFocus(force: Boolean) { done += "box let go, force $force" }
            override fun moveFocus(focusDirection: FocusDirection) = false
        }
        val keyboard = object : SoftwareKeyboardController {
            override fun show() { done += "keyboard shown" }
            override fun hide() { done += "keyboard gone" }
        }
        compose.setContent {
            CompositionLocalProvider(LocalFocusManager provides focus, LocalSoftwareKeyboardController provides keyboard) {
                Text("App language", Modifier.clickable(onClick = keyboardAway { done += "list open" }))
            }
        }
        compose.onNodeWithText("App language").performClick()
        compose.runOnIdle {
            assertEquals(listOf("box let go, force true", "keyboard gone", "list open"), done)
        }
    }
}
