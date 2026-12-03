package com.music.bitchord.ui.audiophile

import android.app.Application
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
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

    @Test
    fun `home uses reference order without section headings or quality control`() {
        showScreen(AudiophileAudioPage.HOME)

        val titles = listOf(
            "Audio Info",
            "Crossfade, Fade, and Gapless",
            "Replay Gain (RG)",
            "Audio Focus",
            "Equalizer",
            "Resampler & Dither",
            "Direct Volume Control (DVC)",
            "Audio Outputs",
            "Bit Perfect",
            "Advanced Tweaks",
        )
        val tops = titles.map { title ->
            compose.onNodeWithText(title).assertExists().fetchSemanticsNode().boundsInRoot.top
        }
        assertEquals(tops.sorted(), tops)
        compose.onNodeWithText("Quality Options").assertDoesNotExist()
        listOf("Audiophile", "Playback", "Processing", "Output & device").forEach { heading ->
            compose.onNodeWithText(heading).assertDoesNotExist()
        }

        compose.onNodeWithText("Audio Info").performClick()
        assertEquals(AudiophileAudioPage.AUDIO_INFO, uiState.page)
    }

    @Test
    fun `quality options remains functional in advanced tweaks`() {
        showScreen(AudiophileAudioPage.ADVANCED_TWEAKS)

        compose.onNodeWithText("Quality Options").assertIsDisplayed().performClick()

        assertTrue(settings.qualityOptionsEnabled)
        assertFalse(settings.advancedTweaks.referenceModeEnabled)
    }

    @Test
    fun `navigation and value details stay below their titles`() {
        compose.setContent {
            MaterialTheme {
                Column {
                    AudiophileNavigationRow(
                        title = "Replay Gain",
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

        val navigationTitle = compose.onNodeWithText("Replay Gain", useUnmergedTree = true)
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
        assertTrue(settings.bitPerfect.pipeline64Enabled)
        compose.onNodeWithText("64-bit Pipeline").performClick()
        assertFalse(settings.bitPerfect.pipeline64Enabled)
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

        compose.onNodeWithText("32-bit PCM").performClick()
        compose.onNodeWithText("Large").performClick()

        val speaker = settings.outputs.first { it.id == AudioOutputRouteId.HI_RES }
            .profiles.first { it.id == "speaker" }
        assertEquals(OutputSampleFormat.PCM_32, speaker.sampleFormat)
        assertEquals(OutputBufferPreset.LARGE, speaker.bufferPreset)
        assertTrue(speaker.noDvc)
        assertEquals(OutputDriver.AUDIO_TRACK, settings.outputDriver)
    }

    @Test
    fun `output selection stays one hot and cast stays independent`() {
        settings = AudiophileAudioState(
            outputs = AudiophileAudioDefaults.outputRoutes.map { route ->
                if (route.id == AudioOutputRouteId.CHROMECAST) route.copy(enabled = true) else route
            },
        )
        showScreen(AudiophileAudioPage.OUTPUTS)

        compose.onNodeWithText("Use Hi-Res Output").performClick()

        assertEquals(OutputDriver.HI_RES, settings.outputDriver)
        assertEquals(
            listOf(AudioOutputRouteId.HI_RES),
            settings.outputs.filter { it.enabled && it.id != AudioOutputRouteId.CHROMECAST }.map { it.id },
        )
        assertTrue(settings.outputs.first { it.id == AudioOutputRouteId.CHROMECAST }.enabled)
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
        compose.onNodeWithText("No DVC").assertDoesNotExist()
        compose.onNodeWithText("64-bit Pipeline").assertDoesNotExist()
        compose.onNodeWithText("DSD Remastering").assertDoesNotExist()
        compose.onNodeWithText("Output Device").assertExists()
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
