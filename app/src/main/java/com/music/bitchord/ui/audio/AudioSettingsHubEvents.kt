package com.music.bitchord.ui.audio

import com.music.bitchord.playback.AudioOutputStatus
import com.music.bitchord.playback.reference.NativeSettingState

/**
 * One intent from the audio hub. [AudioSettingsUiState] is frozen: every
 * transition in [reduce] returns a copy, nothing mutates in place.
 */
sealed interface AudioSettingsHubEvent {
    /** The listener picked an engine mode in the hub. */
    data class SelectMode(val mode: AudioEngineMode) : AudioSettingsHubEvent

    /** The Volume Warning was accepted; the pending mode applies. */
    data object AcknowledgeVolumeWarning : AudioSettingsHubEvent

    /** The mode-switch confirmation was accepted; the pending mode applies. */
    data object ConfirmModeSwitch : AudioSettingsHubEvent

    /** The open dialog was dismissed without applying anything. */
    data object CancelDialog : AudioSettingsHubEvent

    /** A hub page was opened. Editors themselves launch full-screen. */
    data class OpenPage(val page: AudioSettingsPage) : AudioSettingsHubEvent

    /** A hub-owned dialog (pipeline, diagnostics) was opened. */
    data class OpenDialog(val dialog: AudioSettingsDialog) : AudioSettingsHubEvent

    /** The live signal-path readout moved. */
    data class SignalPathUpdated(val stages: AudioOutputStatus.Stages) : AudioSettingsHubEvent

    /** Native control readbacks changed. */
    data class NativeStatesUpdated(val states: Map<String, NativeSettingState<*>>) : AudioSettingsHubEvent
}

/** Pure transition: frozen state in, frozen state out. */
fun AudioSettingsUiState.reduce(event: AudioSettingsHubEvent): AudioSettingsUiState = when (event) {
    is AudioSettingsHubEvent.SelectMode -> selectMode(event.mode)
    is AudioSettingsHubEvent.AcknowledgeVolumeWarning -> acknowledgeVolumeWarning()
    is AudioSettingsHubEvent.ConfirmModeSwitch -> confirmModeSwitch()
    is AudioSettingsHubEvent.CancelDialog -> copy(activeDialog = null)
    is AudioSettingsHubEvent.OpenPage -> copy(page = event.page, activeDialog = null)
    is AudioSettingsHubEvent.OpenDialog -> copy(activeDialog = event.dialog)
    is AudioSettingsHubEvent.SignalPathUpdated -> copy(signalPath = event.stages)
    is AudioSettingsHubEvent.NativeStatesUpdated -> copy(nativeStates = event.states)
}

/**
 * Mode 1 (PURE_BIT_PERFECT) moves volume out of the app's hands, so the first
 * switch to it asks through the Volume Warning; once acknowledged, only the
 * plain confirmation remains. Mode 2 (UNIFIED_MASTER) confirms directly.
 */
private fun AudioSettingsUiState.selectMode(target: AudioEngineMode): AudioSettingsUiState {
    if (target == mode) return this
    val volumeWarningFirst = target == AudioEngineMode.PURE_BIT_PERFECT && !volumeWarningAcknowledged
    return copy(
        activeDialog = if (volumeWarningFirst) {
            AudioSettingsDialog.VolumeWarning(target)
        } else {
            AudioSettingsDialog.ConfirmModeSwitch(from = mode, to = target)
        },
    )
}

private fun AudioSettingsUiState.acknowledgeVolumeWarning(): AudioSettingsUiState {
    val dialog = activeDialog as? AudioSettingsDialog.VolumeWarning ?: return this
    return copy(
        mode = dialog.mode,
        volumeWarningAcknowledged = true,
        activeDialog = null,
    )
}

private fun AudioSettingsUiState.confirmModeSwitch(): AudioSettingsUiState {
    val dialog = activeDialog as? AudioSettingsDialog.ConfirmModeSwitch ?: return this
    return copy(mode = dialog.to, activeDialog = null)
}
