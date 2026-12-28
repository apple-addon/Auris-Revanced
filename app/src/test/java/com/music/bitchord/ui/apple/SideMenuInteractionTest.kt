/*
 * The menu of a big screen under a finger. Named to match the exclusion for hosts without Robolectric in
 * `app/build.gradle.kts`, see ThinSliderInteractionTest.
 */

package com.music.bitchord.ui.apple

import android.app.Application
import androidx.activity.OnBackPressedDispatcher
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.music.bitchord.auth.AuthStore
import com.music.bitchord.data.model.UserPlaylist
import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.ui.bigscreen.BigScreen
import com.music.bitchord.ui.bigscreen.SideMenuButton
import com.music.bitchord.ui.bigscreen.SideMenuHost
import com.music.bitchord.ui.bigscreen.SideMenuRows
import com.music.bitchord.ui.bigscreen.rememberBigScreen
import com.music.bitchord.ui.player.AndroidPlayerHost
import com.music.bitchord.ui.player.PlayerPlatform
import org.junit.Assert.assertEquals

import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w1204dp-h753dp-land-xhdpi")
class SideMenuInteractionTest {
    @get:Rule
    val compose = createComposeRule()

    private lateinit var big: BigScreen
    private lateinit var back: OnBackPressedDispatcher

    @Before
    fun settings() {
        val app = RuntimeEnvironment.getApplication()
        PlayerPlatform.install(AndroidPlayerHost(app))
        com.music.bitchord.ui.AppUi.install(com.music.bitchord.ui.AndroidAppUiHost)
        AppSettings.init(app, AuthStore(app))
        AppSettings.setSideMenu(true)
        AppSettings.setSideMenuPlaylists(true)
    }

    private fun menu(direction: LayoutDirection = LayoutDirection.Ltr) {
        compose.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides direction) {
                big = rememberBigScreen(1204.dp, 753.dp)
                Box(Modifier.fillMaxSize().testTag("window")) {
                    SideMenuHost(
                        big, { null }, SideMenuRows(emptyList(), listOf(UserPlaylist("p1", "Road trip", "", null)), ""),
                        {}, {}, covered = false,
                    ) {}
                    SideMenuButton(big, null, { false }, covered = false)
                    back = LocalOnBackPressedDispatcherOwner.current!!.onBackPressedDispatcher
                }
            }
        }
        compose.waitForIdle()
    }

    /** A finger's way across the menu, in dp from the window's left, taking [ms]. */
    private fun pull(from: Int, to: Int, ms: Long) {
        compose.onNodeWithTag("window").performTouchInput {
            swipe(Offset(from.dp.toPx(), 380.dp.toPx()), Offset(to.dp.toPx(), 380.dp.toPx()), ms)
        }
        compose.waitForIdle()
    }

    @Test
    fun pushedToItsWallItGoes() {
        menu()
        assertEquals(true, big.open)
        pull(from = 200, to = 20, ms = 300)
        assertEquals(false, big.open)
        assertEquals(false, AppSettings.sideMenu.value)
        assertEquals(0f, big.part, 0.001f)
        assertEquals("ready for the next time", 0f, big.away.value, 0.001f)
    }

    @Test
    fun aLittleSlowPullLetsItComeBack() {
        menu()
        pull(from = 200, to = 160, ms = 900)
        assertEquals(true, big.open)
        assertEquals(1f, big.part, 0.001f)
    }

    @Test
    fun pulledTheOtherWayItStays() {
        menu()
        pull(from = 60, to = 240, ms = 200)
        assertEquals(true, big.open)
        assertEquals(1f, big.part, 0.001f)
    }

    @Test
    fun inUrduItGoesToTheRight() {
        menu(LayoutDirection.Rtl)
        pull(from = 1000, to = 1190, ms = 300)
        assertEquals(false, big.open)
    }

    @Test
    fun aGroupFoldsAndOpens() {
        menu()
        compose.onNodeWithText("Road trip").assertIsDisplayed()
        compose.onNodeWithText("Playlists").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Road trip").assertDoesNotExist()
        assertEquals(false, AppSettings.sideMenuPlaylists.value)
        compose.onNodeWithText("Playlists").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Road trip").assertIsDisplayed()
    }

    @Test
    fun oneButtonInOnePlaceOpensAndHidesIt() {
        menu()
        val open = compose.onNodeWithContentDescription("Hide menu").getBoundsInRoot()
        compose.onNodeWithContentDescription("Hide menu").performClick()
        compose.waitForIdle()
        assertEquals(false, big.open)
        assertEquals(open, compose.onNodeWithContentDescription("Show menu").getBoundsInRoot())
        compose.onNodeWithContentDescription("Show menu").performClick()
        compose.waitForIdle()
        assertEquals(true, big.open)
    }

    @Test
    fun backHidesTheMenuThatWasJustOpened() {
        AppSettings.setSideMenu(false)
        menu()
        compose.onNodeWithContentDescription("Show menu").performClick()
        compose.waitForIdle()
        assertEquals(true, back.hasEnabledCallbacks())
        compose.runOnIdle { back.onBackPressed() }
        compose.waitForIdle()
        assertEquals(false, big.open)
        assertEquals("the next one is the page's", false, back.hasEnabledCallbacks())
    }

    @Test
    fun backBelongsToThePageOpenedSince() {
        AppSettings.setSideMenu(false)
        menu()
        compose.onNodeWithContentDescription("Show menu").performClick()
        compose.waitForIdle()
        compose.runOnIdle { big.fresh = false }
        compose.waitForIdle()
        assertEquals(false, back.hasEnabledCallbacks())
    }
}
