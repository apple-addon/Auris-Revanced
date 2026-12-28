/*
 * What a finger reaches while a page is closing or opening. Named to match the exclusion for
 * hosts without Robolectric in `app/build.gradle.kts`, see ThinSliderInteractionTest.
 */

package com.music.bitchord.ui.apple

import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.foundation.layout.offset
import android.app.Application
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.music.bitchord.ui.motion.PageTier
import com.music.bitchord.ui.motion.ignoresEarlyTaps
import com.music.bitchord.ui.motion.pageZoom
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(
    sdk = [34],
    application = Application::class,
    qualifiers = "w411dp-h891dp-xhdpi",
)
class TouchThroughInteractionTest {
    @get:Rule
    val compose = createComposeRule()

    private var place by mutableFloatStateOf(0f)
    private var leaving by mutableStateOf(false)
    private var pulled by mutableFloatStateOf(0f)
    private var behind = 0
    private var front = 0

    private fun twoPages() = compose.setContent {
        Box(Modifier.size(300.dp).testTag("both")) {
            Box(Modifier.fillMaxSize().clickable { behind++ })
            Box(
                Modifier
                    .fillMaxSize()
                    .pageZoom(PageTier.FLAGSHIP, pull = { pulled }, leaving = { leaving }) { place }
                    .ignoresEarlyTaps { place },
            ) { Box(Modifier.fillMaxSize().testTag("page").clickable { front++ }) }
        }
    }

    private fun tap() {
        compose.onNodeWithTag("both").performTouchInput { click(Offset(width * 0.4f, height * 0.6f)) }
        compose.waitForIdle()
    }

    @Test
    fun whereSomethingWillStandIsKnownWhileItsPageOpens() {
        val rest = com.music.bitchord.ui.motion.PageRest()
        var found: androidx.compose.ui.layout.LayoutCoordinates? = null
        rest.scale = { com.music.bitchord.ui.motion.PageZoom.scale(place, PageTier.FLAGSHIP) }
        compose.setContent {
            Box(Modifier.size(300.dp).onGloballyPositioned { rest.box = it }.pageZoom(PageTier.FLAGSHIP) { place }) {
                Box(Modifier.offset(40.dp, 20.dp).size(50.dp).onGloballyPositioned { found = it })
            }
        }
        compose.waitForIdle()
        val there = rest.inWindow(found!!)
        for (at in listOf(0.95f, 0.6f, 0.36f, 0.3f, 0.05f)) {
            place = at
            compose.waitForIdle()
            val now = rest.inWindow(found!!)
            // It was 1424 pixels to the right while the page was still out of reach (Tab S9, 2026-12-29).
            assertEquals("at $at", there.left, now.left, 0.6f)
            assertEquals("at $at", there.top, now.top, 0.6f)
        }
    }

    @Test
    fun aPageThatClosesStaysInTheMiddle() {
        // Swiped back, it went off to the right and into the wall there (user, 2026-12-29).
        twoPages()
        for (pull in listOf(0f, 0.5f, 1f)) for (at in listOf(0f, 0.1f, 0.3f)) {
            pulled = pull
            place = at
            compose.waitForIdle()
            val whole = compose.onNodeWithTag("both").fetchSemanticsNode().boundsInRoot
            val page = compose.onNodeWithTag("page").fetchSemanticsNode().boundsInRoot
            assertEquals("pulled $pull at $at", whole.center.x, page.center.x, 0.6f)
            assertEquals("pulled $pull at $at", whole.center.y, page.center.y, 0.6f)
        }
    }

    @Test
    fun aTapOnAClosingPageReachesThePageBehindIt() {
        twoPages()
        tap()
        assertEquals("open" to 1, "open" to front)
        for (at in listOf(0f, 0.3f, 0.9f, 0.995f)) {
            leaving = true
            place = at
            compose.waitForIdle()
            val before = behind
            tap()
            assertEquals("behind at $at", before + 1, behind)
        }
        assertEquals("the closing page got none of them", 1, front)
    }

    @Test
    fun aPageOpenedAgainTakesTapsAsBefore() {
        twoPages()
        leaving = true
        place = 0.5f
        compose.waitForIdle()
        tap()
        leaving = false
        place = 0f
        compose.waitForIdle()
        tap()
        assertEquals(1 to 1, behind to front)
    }

    @Test
    fun theSecondTapOfADoubleTapDoesNotPlayTheSongThatJustAppeared() {
        twoPages()
        place = 0.2f
        compose.waitForIdle()
        tap()
        assertEquals(0 to 0, behind to front)
        place = 0f
        compose.waitForIdle()
        tap()
        assertEquals(0 to 1, behind to front)
    }
}
