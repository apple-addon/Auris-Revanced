package com.music.bitchord.ui.audio

import com.music.bitchord.playback.AudioOutputStatus
import com.music.bitchord.playback.reference.NativeSettingState

/**
 * Frozen UI contract for the unified 2-mode audio hub.
 *
 * Mode 1 is PURE_BIT_PERFECT; Mode 2 is UNIFIED_MASTER with real PAWS and/or
 * HiBy modules. This state is immutable; every editor/dialog transition copies
 * it. Native readbacks are carried as [NativeSettingState], never as booleans
 * that pretend a saved value was applied.
 */
enum class AudioEngineMode {
    PURE_BIT_PERFECT,
    UNIFIED_MASTER,
}

enum class AudioSettingsPage {
    HOME,
    AUDIO_INFO,
    ENGINE_MODE,
    OUTPUTS,
    OUTPUT_ROUTE,
    EQUALIZER,
    MSEB,
    PEQ,
    REVERB,
    BALANCE_TEMPO,
    RESAMPLER,
    DVC,
    CROSSFADE,
    REPLAY_GAIN,
    AUDIO_FOCUS,
    ADVANCED,
    DIAGNOSTICS,
}

sealed interface AudioSettingsDialog {
    data class VolumeWarning(val mode: AudioEngineMode) : AudioSettingsDialog
    data class ConfirmModeSwitch(val from: AudioEngineMode, val to: AudioEngineMode) : AudioSettingsDialog
    data object EqualizerHub : AudioSettingsDialog
    data object HibyMseb : AudioSettingsDialog
    data object HibyPeq : AudioSettingsDialog
    data object Reverb : AudioSettingsDialog
    data object AudioPipeline : AudioSettingsDialog
    data object Diagnostics : AudioSettingsDialog
}

data class AudioSettingsUiState(
    val mode: AudioEngineMode = AudioEngineMode.UNIFIED_MASTER,
    val page: AudioSettingsPage = AudioSettingsPage.HOME,
    val activeDialog: AudioSettingsDialog? = null,
    val selectedRouteId: String? = null,
    val volumeWarningAcknowledged: Boolean = false,
    val nativeStates: Map<String, NativeSettingState<*>> = emptyMap(),
    val signalPath: AudioOutputStatus.Stages = AudioOutputStatus.Stages(),
    /** Runtime diagnostics; missing backend fields stay null, never invented. */
    val diagnostics: AudioDiagnosticsUiState = AudioDiagnosticsUiState(),
)
