package com.music.bitchord.playback.reference

import kotlinx.coroutines.flow.MutableStateFlow

/**
 * Debug-build measurement gate. The PAWS self-test receiver holds this on so
 * the live playback service cannot overwrite the scenario's controls while a
 * deterministic signal is measured. Release builds never set it.
 */
object ReferenceDiagnostics {
    val selfTestActive = MutableStateFlow(false)
}
