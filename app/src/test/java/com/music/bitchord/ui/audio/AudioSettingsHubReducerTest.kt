package com.music.bitchord.ui.audio

import com.music.bitchord.playback.AudioOutputStatus
import com.music.bitchord.playback.reference.NativeSettingState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class AudioSettingsHubReducerTest {

    @Test
    fun `first switch to pure bit perfect asks the volume warning and keeps the mode`() {
        val state = AudioSettingsUiState()
        val next = state.reduce(AudioSettingsHubEvent.SelectMode(AudioEngineMode.PURE_BIT_PERFECT))

        assertEquals(AudioEngineMode.UNIFIED_MASTER, next.mode)
        assertEquals(AudioSettingsDialog.VolumeWarning(AudioEngineMode.PURE_BIT_PERFECT), next.activeDialog)
        assertFalse(next.volumeWarningAcknowledged)
        // Frozen contract: the original state is untouched.
        assertEquals(AudioEngineMode.UNIFIED_MASTER, state.mode)
        assertNull(state.activeDialog)
    }

    @Test
    fun `acknowledging the volume warning applies the pending mode exactly once`() {
        val warned = AudioSettingsUiState()
            .reduce(AudioSettingsHubEvent.SelectMode(AudioEngineMode.PURE_BIT_PERFECT))
        val applied = warned.reduce(AudioSettingsHubEvent.AcknowledgeVolumeWarning)

        assertEquals(AudioEngineMode.PURE_BIT_PERFECT, applied.mode)
        assertTrue(applied.volumeWarningAcknowledged)
        assertNull(applied.activeDialog)
    }

    @Test
    fun `after the warning is acknowledged pure bit perfect only asks for confirmation`() {
        val state = AudioSettingsUiState(
            mode = AudioEngineMode.PURE_BIT_PERFECT,
            volumeWarningAcknowledged = true,
        )
        val next = state.reduce(AudioSettingsHubEvent.SelectMode(AudioEngineMode.UNIFIED_MASTER))

        assertEquals(
            AudioSettingsDialog.ConfirmModeSwitch(AudioEngineMode.PURE_BIT_PERFECT, AudioEngineMode.UNIFIED_MASTER),
            next.activeDialog,
        )
        assertEquals(AudioEngineMode.PURE_BIT_PERFECT, next.mode)
        assertEquals(AudioEngineMode.UNIFIED_MASTER, next.reduce(AudioSettingsHubEvent.ConfirmModeSwitch).mode)
    }

    @Test
    fun `switching to unified master never needs the volume warning`() {
        val state = AudioSettingsUiState(mode = AudioEngineMode.PURE_BIT_PERFECT)
        val next = state.reduce(AudioSettingsHubEvent.SelectMode(AudioEngineMode.UNIFIED_MASTER))

        assertEquals(
            AudioSettingsDialog.ConfirmModeSwitch(AudioEngineMode.PURE_BIT_PERFECT, AudioEngineMode.UNIFIED_MASTER),
            next.activeDialog,
        )
    }

    @Test
    fun `selecting the current mode is a no-op`() {
        val state = AudioSettingsUiState()
        assertSame(state, state.reduce(AudioSettingsHubEvent.SelectMode(AudioEngineMode.UNIFIED_MASTER)))
    }

    @Test
    fun `cancel keeps the mode and clears the dialog`() {
        val warned = AudioSettingsUiState()
            .reduce(AudioSettingsHubEvent.SelectMode(AudioEngineMode.PURE_BIT_PERFECT))
        val cancelled = warned.reduce(AudioSettingsHubEvent.CancelDialog)

        assertEquals(AudioEngineMode.UNIFIED_MASTER, cancelled.mode)
        assertNull(cancelled.activeDialog)
        assertFalse(cancelled.volumeWarningAcknowledged)
    }

    @Test
    fun `acknowledge and confirm without their dialog are no-ops`() {
        val state = AudioSettingsUiState()
        assertSame(state, state.reduce(AudioSettingsHubEvent.AcknowledgeVolumeWarning))
        assertSame(state, state.reduce(AudioSettingsHubEvent.ConfirmModeSwitch))
    }

    @Test
    fun `signal path and native states update by copy`() {
        val state = AudioSettingsUiState()
        val stages = AudioOutputStatus.Stages(
            engine = AudioOutputStatus.Stage("Native engine", AudioOutputStatus.StageStatus.ACTIVE),
        )
        val withStages = state.reduce(AudioSettingsHubEvent.SignalPathUpdated(stages))
        assertEquals(AudioOutputStatus.StageStatus.ACTIVE, withStages.signalPath.engine.status)
        assertEquals(AudioOutputStatus.StageStatus.UNKNOWN, state.signalPath.engine.status)

        val native = mapOf("peq_global_param_peq" to NativeSettingState.Verified("peq_global_param_peq", 1f, 1f))
        assertEquals(native, state.reduce(AudioSettingsHubEvent.NativeStatesUpdated(native)).nativeStates)
        assertTrue(state.nativeStates.isEmpty())
    }

    @Test
    fun `open page sets the page and clears any dialog`() {
        val warned = AudioSettingsUiState()
            .reduce(AudioSettingsHubEvent.SelectMode(AudioEngineMode.PURE_BIT_PERFECT))
        val next = warned.reduce(AudioSettingsHubEvent.OpenPage(AudioSettingsPage.DIAGNOSTICS))

        assertEquals(AudioSettingsPage.DIAGNOSTICS, next.page)
        assertNull(next.activeDialog)
        assertEquals(AudioEngineMode.UNIFIED_MASTER, next.mode)
    }

    @Test
    fun `open dialog sets exactly that dialog`() {
        val state = AudioSettingsUiState()
        val next = state.reduce(AudioSettingsHubEvent.OpenDialog(AudioSettingsDialog.Diagnostics))
        assertEquals(AudioSettingsDialog.Diagnostics, next.activeDialog)
    }

    @Test
    fun `diagnostics update carries readbacks and leaves the frozen mode alone`() {
        val native = mapOf("peq_global_param_peq" to NativeSettingState.Verified("peq_global_param_peq", 0f, 0f))
        val diagnostics = AudioDiagnosticsUiState(
            nativeStates = native,
            nativeLogLines = listOf("line"),
            collectedAtMs = 1L,
        )
        val state = AudioSettingsUiState(mode = AudioEngineMode.PURE_BIT_PERFECT)
        val next = state.reduce(AudioSettingsHubEvent.DiagnosticsUpdated(diagnostics))

        assertEquals(diagnostics, next.diagnostics)
        assertEquals(native, next.nativeStates)
        assertEquals(AudioEngineMode.PURE_BIT_PERFECT, next.mode)
    }

    @Test
    fun `ui mode maps to and from the authoritative persisted schema`() {
        assertEquals(
            com.music.bitchord.data.settings.AudioEngineMode.PURE_BIT_PERFECT,
            AudioEngineMode.PURE_BIT_PERFECT.toSettingsMode(),
        )
        assertEquals(
            com.music.bitchord.data.settings.AudioEngineMode.UNIFIED_MASTER,
            AudioEngineMode.UNIFIED_MASTER.toSettingsMode(),
        )
        assertEquals(
            AudioEngineMode.PURE_BIT_PERFECT,
            com.music.bitchord.data.settings.AudioEngineMode.PURE_BIT_PERFECT.toUiMode(),
        )
        assertEquals(
            AudioEngineMode.UNIFIED_MASTER,
            com.music.bitchord.data.settings.AudioEngineMode.UNIFIED_MASTER.toUiMode(),
        )
    }
}
