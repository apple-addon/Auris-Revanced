package com.music.bitchord.ui.components

import android.app.Application
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** A field that starts as its own picture must not show it: the hint stands where it will stay. */
@RunWith(AndroidJUnit4::class)
@Config(application = Application::class, sdk = [34], qualifiers = "w400dp-h800dp-xhdpi")
class SearchFieldHintTest {
    @get:Rule
    val compose = createComposeRule()

    /** How far the hint's middle is from the field's, in dp. */
    private fun off(): Float {
        val field = compose.onNodeWithTag("field").getUnclippedBoundsInRoot()
        val hint = compose.onNodeWithText("Search settings").getUnclippedBoundsInRoot()
        return ((hint.top + hint.bottom) / 2 - (field.top + field.bottom) / 2).value
    }

    @Test
    fun `the hint is in the middle before and after the field takes text`() {
        compose.mainClock.autoAdvance = false
        compose.setContent {
            MaterialTheme {
                SearchField(
                    query = "", onQueryChange = {}, onSubmit = {}, placeholder = "Search settings",
                    modifier = Modifier.testTag("field"), startsAsPicture = true,
                )
            }
        }
        compose.mainClock.advanceTimeBy(100)
        assertEquals("as a picture", 0f, off(), 1f)
        compose.mainClock.advanceTimeBy(1_500)
        assertEquals("as a field", 0f, off(), 1f)
    }
}
