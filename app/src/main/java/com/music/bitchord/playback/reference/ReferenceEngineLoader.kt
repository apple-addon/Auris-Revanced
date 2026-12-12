package com.music.bitchord.playback.reference

import android.content.Context
import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.data.settings.AudioEngineMode
import com.music.bitchord.playback.audio.drivers.OutputDriverTelemetry
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/** Exact live state of one native engine, including the real failure cause. */
enum class NativeLoadState { LOADED_ACTIVE, LOADED_DEGRADED, FAILED, BYPASSED }

data class NativeEngineStatus(
    val state: NativeLoadState,
    val detail: String,
    val capabilities: Set<String> = emptySet(),
)

enum class NativeStreamState { CLOSED, OPEN, ACTIVE, FAILED }

/** Live PCM evidence for one native endpoint. OPEN alone never means ACTIVE. */
data class NativeStreamStatus(
    val state: NativeStreamState = NativeStreamState.CLOSED,
    val detail: String? = null,
    val producedFrames: Long = 0,
)

data class ReferenceEngineSnapshot(
    val paws: NativeEngineStatus = NativeEngineStatus(NativeLoadState.BYPASSED, "App DSP"),
    val hiby: NativeEngineStatus = NativeEngineStatus(NativeLoadState.BYPASSED, "App DSP"),
    val pawsOutput: NativeStreamStatus = NativeStreamStatus(),
    val hibyOutput: NativeStreamStatus = NativeStreamStatus(),
    val driverTelemetry: OutputDriverTelemetry? = null,
) {
    val pawsOutputActive: Boolean
        get() = pawsOutput.state == NativeStreamState.ACTIVE && pawsOutput.producedFrames > 0
    val hibyOutputActive: Boolean
        get() = hibyOutput.state == NativeStreamState.ACTIVE && hibyOutput.producedFrames > 0
}

fun NativeLoadState.isNativeLoadFailure(): Boolean =
    this == NativeLoadState.FAILED || this == NativeLoadState.LOADED_DEGRADED

/**
 * Live output status for the app's one engine.
 *
 * The app's own DSP is the only engine since 2026-12-12; no external engine is
 * ever loaded. This object keeps the output driver telemetry the screens read
 * and reports the old engine slots as bypassed, which every reader already
 * treats as "not in the path".
 */
object ReferenceEngineLoader {
    private val lock = Any()
    private val mutableStatus = MutableStateFlow(ReferenceEngineSnapshot())
    val status: StateFlow<ReferenceEngineSnapshot> = mutableStatus.asStateFlow()

    /** Publishes the bypass state for the current mode. Nothing is loaded. */
    fun ensureLoaded(context: Context, bitPerfect: Boolean = false) {
        bypass(
            bitPerfect = AppSettings.audioEngineMode.value == AudioEngineMode.PURE_BIT_PERFECT || bitPerfect,
        )
    }

    fun markDriver(telemetry: OutputDriverTelemetry) {
        mutableStatus.update { it.copy(driverTelemetry = telemetry) }
    }

    fun bypass(bitPerfect: Boolean = false) {
        synchronized(lock) {
            val detail = if (bitPerfect) "Bit Perfect · DSP bypassed" else "App DSP"
            mutableStatus.update {
                it.copy(
                    paws = NativeEngineStatus(NativeLoadState.BYPASSED, detail),
                    hiby = NativeEngineStatus(NativeLoadState.BYPASSED, detail),
                    pawsOutput = NativeStreamStatus(),
                    hibyOutput = NativeStreamStatus(),
                )
            }
        }
    }

    /** One line for the playback log: the driver actually carrying audio. */
    fun telemetrySummary(): String {
        val driver = mutableStatus.value.driverTelemetry
        val mode = if (AppSettings.audioEngineMode.value == AudioEngineMode.PURE_BIT_PERFECT) {
            "BIT PERFECT"
        } else {
            "APP DSP"
        }
        return if (driver == null) mode else "$mode · ${driver.driver} ${driver.sharing}" +
            (driver.detail?.let { " · $it" } ?: "")
    }
}
