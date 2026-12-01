package com.music.bitchord.ui.audio

import android.content.Context
import android.system.ErrnoException
import android.system.Os
import android.system.OsConstants
import com.music.bitchord.data.TrackLog
import com.music.bitchord.playback.AudioOutputStatus
import com.music.bitchord.playback.reference.AurisAudioOutputProvider
import com.music.bitchord.playback.reference.HibyHostRuntime
import com.music.bitchord.playback.reference.HibyPluginSymlinker
import com.music.bitchord.playback.reference.NativeSettingState
import com.music.bitchord.playback.reference.ReferenceEngineLoader
import com.music.bitchord.playback.reference.ReferenceHostSpec
import com.music.bitchord.playback.reference.ReferenceNativeBridge
import com.music.bitchord.playback.reference.sha256Hex
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Collects the real diagnostic facts the UI can reach without a backend
 * change: JNI probes, installed .so SHA-256, the four plugin symlinks, HiBy
 * readbacks, DAC/endpoint telemetry and the process log tail.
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
            probes = probeEngines(context),
            pluginLinks = pluginLinks(context),
            arbiter = arbiter,
            dac = dacStreamDiagnostics(snapshot, telemetry),
            nativeStates = hibyReadbacks(),
            nativeLogLines = nativeLogLines(),
            collectedAtMs = System.currentTimeMillis(),
        )
    }

    /** One real [ReferenceNativeBridge.nativeProbe] per locked engine + installed SHA-256. */
    private fun probeEngines(context: Context): List<NativeProbeUi> =
        ReferenceHostSpec.entries.map { spec ->
            val installed = File(context.applicationInfo.nativeLibraryDir, spec.coreLibraryName)
            val actualSha = runCatching { sha256Hex(installed) }.getOrNull()
            val probe = runCatching {
                ReferenceNativeBridge.ensureLoaded()
                ReferenceNativeBridge.nativeProbe(spec.probeEngine)
            }.getOrElse { error ->
                "${error.javaClass.simpleName}: ${error.message ?: "native probe failed"}"
            }
            NativeProbeUi(
                engine = spec.probeEngine,
                probeResult = probe,
                expectedSha256 = spec.coreLibrarySha256,
                actualSha256 = actualSha,
                // The JNI_OnLoad virtual-address guard result is not exposed yet.
                vaStatus = null,
            )
        }

    /** The four locked FilesDir/Plugins entries, read from the live filesystem. */
    private fun pluginLinks(context: Context): List<PluginLinkUi> {
        val pluginDirectory = File(context.filesDir, "Plugins")
        val nativeDirectory = File(context.applicationInfo.nativeLibraryDir)
        return HibyPluginSymlinker.PLUGIN_MAPPINGS.map { mapping ->
            val link = File(pluginDirectory, mapping.linkName)
            val expected = File(nativeDirectory, mapping.targetName).absolutePath
            var state = PluginLinkState.ERROR
            var actual: String? = null
            try {
                val mode = Os.lstat(link.absolutePath).st_mode
                if (mode and OsConstants.S_IFMT != OsConstants.S_IFLNK) {
                    state = PluginLinkState.REGULAR_FILE
                } else {
                    actual = Os.readlink(link.absolutePath)
                    state = if (actual == expected) {
                        PluginLinkState.SYMLINK_OK
                    } else {
                        PluginLinkState.WRONG_TARGET
                    }
                }
            } catch (error: ErrnoException) {
                if (error.errno == OsConstants.ENOENT) {
                    state = PluginLinkState.MISSING
                } else {
                    state = PluginLinkState.ERROR
                    actual = "errno ${error.errno}"
                }
            } catch (error: Throwable) {
                state = PluginLinkState.ERROR
                actual = error.message ?: error.javaClass.simpleName
            }
            PluginLinkUi(
                linkName = mapping.linkName,
                targetName = mapping.targetName,
                actualTarget = actual,
                state = state,
            )
        }
    }

    /** Real HiBy readbacks: the PEQ response plus every output-rule key. */
    private fun hibyReadbacks(): Map<String, NativeSettingState<*>> {
        val host = ReferenceEngineLoader.hibyHost ?: return emptyMap()
        val states = linkedMapOf<String, NativeSettingState<*>>()
        runCatching { host.readPeqResponse() }.getOrNull()?.let { states[it.key] = it }
        HibyHostRuntime.OUTPUT_RULE_KEYS.forEach { key ->
            runCatching { host.outputRule(key) }.getOrNull()?.let { states[key] = it }
        }
        return states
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
