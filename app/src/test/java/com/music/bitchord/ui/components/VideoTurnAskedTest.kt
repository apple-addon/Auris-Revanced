package com.music.bitchord.ui.components

import android.app.Application
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.music.bitchord.data.account.PlayingDevice
import com.music.bitchord.data.account.Turn
import com.music.bitchord.data.account.TurnKeeper
import com.music.bitchord.data.account.TurnQuestion
import com.music.bitchord.auth.AuthStore
import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.ui.player.PlayerPlatform
import com.music.bitchord.ui.player.AndroidPlayerHost
import java.time.Duration
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowSystemClock

/** A video's own window lies over the app's, so the question about the other devices has to be asked in it. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w411dp-h891dp-xhdpi")
class VideoTurnAskedTest {
    @get:Rule
    val page = createComposeRule()

    private var again = 0
    private var closed = 0
    private var shown by mutableStateOf(true)

    @Before
    fun set() {
        val app = RuntimeEnvironment.getApplication()
        PlayerPlatform.install(AndroidPlayerHost(app))
        com.music.bitchord.ui.AppUi.install(com.music.bitchord.ui.AndroidAppUiHost)
        AppSettings.init(app, AuthStore(app))
        // The fade of the pause before counts as playing for a second, and the clock begins anew with each test.
        ShadowSystemClock.advanceBy(Duration.ofMinutes(++minutes))
    }

    private fun refusedWith(why: TurnQuestion) {
        page.setContent { MaterialTheme { if (shown) VideoTurnAsked(onAgain = { again++ }, onClose = { closed++ }) } }
        page.runOnIdle {
            Turn.playing(TurnKeeper.Source.VIDEO, on = true)
            Turn.refused(why, sure = true)
        }
        page.waitForIdle()
    }

    private companion object {
        var minutes = 0L
    }

    @After
    fun quiet() {
        Turn.playing(TurnKeeper.Source.VIDEO, on = false)
        Turn.putAway()
    }

    @Test
    fun `the fourth sees the three over its video, and stopping one loads the video again`() {
        refusedWith(TurnQuestion.Full(listOf(PlayingDevice("1", "Galaxy S24", "Appix"), PlayingDevice("2", "BitChord", "BitChord"), PlayingDevice("3", "POCO", "Appix"))))
        page.onNodeWithText("Three devices are playing on your network").assertExists()
        assertEquals("the page below leaves it to this window", 1, VideoWindows.open.value)
        page.onNodeWithText("Show devices").performClick()
        page.waitForIdle()
        page.onNodeWithText("Galaxy S24").performClick()
        page.waitForIdle()
        assertEquals(1, again); assertEquals("the window stays for the video", 0, closed)
        assertNull(Turn.question.value)
    }

    @Test
    fun `put away without a video the window closes`() {
        refusedWith(TurnQuestion.Full(listOf(PlayingDevice("1", "Galaxy S24", "Appix"))))
        page.onNodeWithText("Not now").performClick()
        page.waitForIdle()
        assertEquals(0, again); assertEquals(1, closed)
    }

    @Test
    fun `another network has its Switch here too`() {
        refusedWith(TurnQuestion.Elsewhere)
        page.onNodeWithText("Another device is playing").assertExists()
        page.onNodeWithText("Switch").performClick()
        page.waitForIdle()
        assertEquals(1, again); assertEquals(0, closed)
    }

    @Test
    fun `a stopped video says who plays, and the window gone the page asks again`() {
        refusedWith(TurnQuestion.Over("Galaxy S24"))
        page.onNodeWithText("Galaxy S24 is playing now").assertExists()
        page.runOnIdle { shown = false }
        page.waitForIdle()
        assertEquals(0, VideoWindows.open.value)
    }
}
