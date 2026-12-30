package com.music.bitchord.ui.audiophile

import android.app.Application
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.performScrollToNode
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.music.bitchord.playback.audio.drivers.OutputDriver
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w411dp-h1400dp-xhdpi")
class AudiophileLayoutTest {
    @get:Rule
    val compose = createComposeRule()

    private var settings by mutableStateOf(AudiophileAudioState())
    private var uiState by mutableStateOf(AudiophileAudioUiState())

    @Before
    fun resetState() {
        settings = AudiophileAudioState()
        uiState = AudiophileAudioUiState()
    }

    /** The rows ask it how lively the app is; whoever ran before may not have put it there. */
    @org.junit.Before
    fun platform() = com.music.bitchord.ui.player.PlayerPlatform.install(
        com.music.bitchord.ui.player.AndroidPlayerHost(org.robolectric.RuntimeEnvironment.getApplication()),
    )

    @Test
    fun `home lists pages under sound, output, playback and advanced`() {
        showScreen(AudiophileAudioPage.HOME)

        val titles = listOf(
            "Sound",
            "Equalizer",
            "Sound Character",
            "Output",
            "Audio Outputs",
            "Bit Perfect",
            "Volume Control (DVC)",
            "Resampler & Dither",
            "Playback",
            "Calls & Interruptions",
            "Info & advanced",
            "Audio Info",
            "Advanced Tweaks",
        )
        val tops = titles.map { title ->
            compose.onNodeWithText(title).assertExists().fetchSemanticsNode().boundsInRoot.top
        }
        assertEquals(tops.sorted(), tops)
        compose.onNodeWithText("Quality Options").assertDoesNotExist()

        compose.onNodeWithText("Audio Info").performClick()
        assertEquals(AudiophileAudioPage.AUDIO_INFO, uiState.page)
    }

    @Test
    fun `advanced tweaks no longer exposes engine or usb hardware controls`() {
        showScreen(AudiophileAudioPage.ADVANCED_TWEAKS)

        compose.onNodeWithText("Quality Options").assertDoesNotExist()
        compose.onNodeWithText("Reference Mode").assertDoesNotExist()
        compose.onNodeWithText("USB Volume Lock").assertDoesNotExist()
        // Volume Levels and Volume steps were two rows for one value.
        compose.onNodeWithText("Volume Levels").assertDoesNotExist()
        compose.onNodeWithText("Volume steps").assertExists()
    }

    @Test
    fun `navigation and value details stay below their titles`() {
        compose.setContent {
            MaterialTheme {
                Column {
                    AudiophileNavigationRow(
                        title = "Resampler & Dither",
                        subtitle = "Apply gain",
                        value = "Album",
                        onClick = {},
                    )
                    AudiophileValueRow(
                        label = "Driver",
                        value = "USB Exclusive / 48 kHz",
                    )
                }
            }
        }

        val navigationTitle = compose.onNodeWithText("Resampler & Dither", useUnmergedTree = true)
            .fetchSemanticsNode().boundsInRoot
        val navigationDetail = compose.onNodeWithText(
            "Album",
            substring = true,
            useUnmergedTree = true,
        ).fetchSemanticsNode().boundsInRoot
        assertTrue(navigationDetail.top > navigationTitle.top)
        assertEquals(navigationTitle.left, navigationDetail.left, 0.5f)

        val valueTitle = compose.onNodeWithText("Driver").fetchSemanticsNode().boundsInRoot
        val valueDetail = compose.onNodeWithText("USB Exclusive / 48 kHz")
            .fetchSemanticsNode().boundsInRoot
        assertTrue(valueDetail.top > valueTitle.top)
        assertEquals(valueTitle.left, valueDetail.left, 0.5f)
    }

    @Test
    fun `short equalizer choices use selectable pills`() {
        showScreen(AudiophileAudioPage.EQUALIZER)

        compose.onNodeWithText("Graphic").assertIsSelected()
        compose.onNodeWithText("Parametric").performClick()

        assertEquals(AudiophileEqualizerMode.PARAMETRIC, settings.equalizer.mode)
        compose.onNodeWithText("Parametric").assertIsSelected()
    }

    @Test
    fun `two state booleans are switches not enable disable pills`() {
        compose.setContent {
            MaterialTheme {
                AudiophileBooleanChoiceRow(
                    label = "64-bit Pipeline",
                    checked = settings.bitPerfect.pipeline64Enabled,
                    onCheckedChange = { enabled ->
                        settings = settings.copy(
                            bitPerfect = settings.bitPerfect.copy(pipeline64Enabled = enabled),
                        )
                    },
                )
            }
        }

        compose.onNodeWithText("Auto").assertDoesNotExist()
        compose.onNodeWithText("Enable").assertDoesNotExist()
        compose.onNodeWithText("Disable").assertDoesNotExist()
        compose.onNodeWithText("64-bit Pipeline").performClick()
        assertFalse(settings.bitPerfect.pipeline64Enabled)
        compose.onNodeWithText("64-bit Pipeline").performClick()
        assertTrue(settings.bitPerfect.pipeline64Enabled)
    }

    @Test
    fun `output profile pills keep device options and canonical driver independent`() {
        settings = AudiophileAudioState(
            outputs = AudiophileAudioDefaults.outputRoutes.map { route ->
                if (route.id == AudioOutputRouteId.HI_RES) {
                    route.copy(
                        profiles = route.profiles.map { profile ->
                            if (profile.id == "speaker") profile.copy(noDvc = true) else profile
                        },
                    )
                } else {
                    route
                }
            },
        )
        uiState = uiState.copy(
            selectedRouteId = AudioOutputRouteId.HI_RES,
            selectedProfileId = "speaker",
        )
        showScreen(AudiophileAudioPage.OUTPUT_PROFILE)

        // No format choice exists: every output plays the song at its own depth.
        compose.onNodeWithText("Float32 Sample Format").assertDoesNotExist()

        val speaker = settings.outputs.first { it.id == AudioOutputRouteId.HI_RES }
            .profiles.first { it.id == "speaker" }
        assertEquals(OutputSampleFormat.AUTO, speaker.sampleFormat)
        assertTrue(speaker.noDvc)
        assertEquals(OutputDriver.AUDIO_TRACK, settings.outputDriver)
    }

    @Test
    fun `outputs hub has no global driver rows`() {
        showScreen(AudiophileAudioPage.OUTPUTS)

        compose.onNodeWithText("Output Drivers").assertDoesNotExist()
        compose.onNodeWithText("Use Hi-Res Output").assertDoesNotExist()
        compose.onNodeWithText("Use USB Exclusive Output").assertDoesNotExist()
        compose.onNodeWithText("USB DAC").assertExists()
        compose.onNodeWithText("Chromecast").assertExists()
    }

    @Test
    fun `speaker page never offers usb or dsd controls`() {
        uiState = uiState.copy(
            page = AudiophileAudioPage.OUTPUT_PROFILE,
            selectedRouteId = AudioOutputRouteId.AUDIO_TRACK,
            selectedProfileId = "speaker",
        )
        showScreen(AudiophileAudioPage.OUTPUT_PROFILE)

        compose.onNodeWithText("USB Exclusive").assertDoesNotExist()
        compose.onNodeWithText("DSD Remastering").assertDoesNotExist()
        compose.onNodeWithText("Perfect Bit Perfect").assertDoesNotExist()
        compose.onNodeWithText("Float32 Sample Format").assertDoesNotExist()
    }

    @Test
    fun `usb dac page exposes full driver and bit perfect suite`() {
        uiState = uiState.copy(
            page = AudiophileAudioPage.OUTPUT_PROFILE,
            selectedRouteId = AudioOutputRouteId.USB_EXCLUSIVE,
            selectedProfileId = "usb_dac",
        )
        showScreen(AudiophileAudioPage.OUTPUT_PROFILE)

        compose.onNodeWithText("USB Exclusive").assertExists()
    }

    @Test
    fun `hiby mseb is reachable from the unified audio screen`() {
        var opened = false
        compose.setContent {
            MaterialTheme {
                AudiophileAudioSettingsScreen(
                    settings = settings,
                    audioInfo = AudioInfoState(),
                    uiState = AudiophileAudioUiState(page = AudiophileAudioPage.HOME),
                    onSettingsChange = { settings = it },
                    onUiStateChange = { uiState = it },
                    onExit = {},
                    onResetEqualizerPresets = {},
                    onResetReverbPresets = {},
                    onOpenHibyMseb = { opened = true },
                )
            }
        }
        compose.onNodeWithText("Sound Character").performClick()
        assertTrue(opened)
    }

    @Test
    fun `inactive output route still opens its editable page`() {
        settings = settings.copy(
            outputs = settings.outputs.map { route ->
                if (route.id == AudioOutputRouteId.USB_EXCLUSIVE) {
                    route.copy(
                        available = false,
                        status = OutputConnectionStatus.DISCONNECTED,
                    )
                } else {
                    route
                }
            },
        )
        uiState = uiState.copy(
            page = AudiophileAudioPage.OUTPUT_ROUTE,
            selectedRouteId = AudioOutputRouteId.USB_EXCLUSIVE,
        )
        showScreen(AudiophileAudioPage.OUTPUT_ROUTE)

        compose.onNodeWithText("Output unavailable").assertDoesNotExist()
        compose.onNodeWithText("USB Exclusive Output").assertExists()
    }

    @Test
    fun `chromecast profile exposes no local dac dsd or dvc controls`() {
        uiState = uiState.copy(
            page = AudiophileAudioPage.OUTPUT_PROFILE,
            selectedRouteId = AudioOutputRouteId.CHROMECAST,
            selectedProfileId = "chromecast",
        )
        showScreen(AudiophileAudioPage.OUTPUT_PROFILE)

        compose.onNodeWithText("Output unavailable").assertDoesNotExist()
        compose.onNode(hasScrollToNodeAction())
            .performScrollToNode(hasText("DVC not supported", substring = true))
        compose.onNodeWithText("DVC not supported", substring = true).assertExists()
        compose.onNodeWithText("DSD Remastering").assertDoesNotExist()
        compose.onNodeWithText("Perfect Bit Perfect").assertDoesNotExist()
    }

    private fun showScreen(page: AudiophileAudioPage) {
        uiState = uiState.copy(page = page)
        compose.setContent {
            MaterialTheme {
                AudiophileAudioSettingsScreen(
                    settings = settings,
                    audioInfo = AudioInfoState(),
                    uiState = uiState,
                    onSettingsChange = { settings = it },
                    onUiStateChange = { uiState = it },
                    onExit = {},
                    onResetEqualizerPresets = {},
                    onResetReverbPresets = {},
                )
            }
        }
    }
}
