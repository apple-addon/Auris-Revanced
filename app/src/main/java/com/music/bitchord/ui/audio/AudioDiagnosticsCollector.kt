package com.music.bitchord.ui.audio

import android.content.Context
import android.system.Os
import com.music.bitchord.data.TrackLog
import com.music.bitchord.playback.AudioOutputStatus
import com.music.bitchord.playback.reference.AurisAudioOutputProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Collects the real diagnostic facts the UI can reach without a backend
 * change: DAC/endpoint telemetry and the process log tail.
 *
 * Fields the backend does not expose yet (arbiter snapshot, JNI_OnLoad VA
 * guard, DAC clock ID, SET_CUR/GET_CUR verification) stay null here and are
 * rendered as "not reported" by the dialog.
 */
object AudioDiagnosticsCollector {
    const val NATIVE_LOG_LINES = 200

    suspend fun collect(
        context: Context,
        arbiter: UsbArbiterUi? = null,
    ): AudioDiagnosticsUiState = withContext(Dispatchers.IO) {
        val snapshot = AudioOutputStatus.current.value
        val telemetry = AurisAudioOutputProvider.nativeOutputTelemetry.value
        AudioDiagnosticsUiState(
            // One engine: the app's own DSP. There are no external engine
            // probes, plugin links or engine readbacks to collect.
            probes = emptyList(),
            pluginLinks = emptyList(),
            arbiter = arbiter,
            dac = dacStreamDiagnostics(snapshot, telemetry),
            nativeStates = emptyMap(),
            nativeLogLines = nativeLogLines(),
            collectedAtMs = System.currentTimeMillis(),
        )
    }

    /**
     * Last 200 lines of this process's log, which is where the native bridge's
     * `__android_log_print` output lands. Falls back to the app's own ring
     * buffer where logcat cannot be read.
     */
    private fun nativeLogLines(): List<String> {
        val pid = android.os.Process.myPid()
        val command = listOf(
            "logcat", "-d", "-t", NATIVE_LOG_LINES.toString(),
            "-v", "threadtime", "--pid", pid.toString(),
        )
        val fromLogcat = runCatching {
            val process = ProcessBuilder(command).redirectErrorStream(true).start()
            val text = process.inputStream.bufferedReader().use { it.readText() }
            process.waitFor()
            text.lineSequence().filter { it.isNotBlank() }.toList().takeLast(NATIVE_LOG_LINES)
        }.getOrDefault(emptyList())
        if (fromLogcat.isNotEmpty()) return fromLogcat
        return runCatching { TrackLog.recentLines(NATIVE_LOG_LINES) }.getOrDefault(emptyList())
    }
}
