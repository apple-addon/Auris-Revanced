package com.music.bitchord.playback.reference

import android.content.Context
import android.util.Log
import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.data.settings.AudioEngineMode
import com.music.bitchord.data.settings.ReferenceEngineMode
import com.music.bitchord.playback.audio.drivers.OutputDriverTelemetry
import com.music.bitchord.playback.reference.paws.PawsHostRuntime
import com.music.bitchord.playback.reference.paws.PawsTrace
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.io.File
import java.lang.reflect.InvocationTargetException
import java.lang.reflect.Modifier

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
    val paws: NativeEngineStatus = NativeEngineStatus(NativeLoadState.BYPASSED, "UNIFIED MASTER · not loaded"),
    val hiby: NativeEngineStatus = NativeEngineStatus(NativeLoadState.BYPASSED, "UNIFIED MASTER · not loaded"),
    val pawsOutput: NativeStreamStatus = NativeStreamStatus(),
    val hibyOutput: NativeStreamStatus = NativeStreamStatus(),
    val driverTelemetry: OutputDriverTelemetry? = null,
) {
    val pawsOutputActive: Boolean
        get() = pawsOutput.state == NativeStreamState.ACTIVE && pawsOutput.producedFrames > 0
    val hibyOutputActive: Boolean
        get() = hibyOutput.state == NativeStreamState.ACTIVE && hibyOutput.producedFrames > 0
}

/** Ordered, fail-closed loader for the exact rebranded JNI host DEX archives. */
object ReferenceEngineLoader {
    private const val TAG = "ReferenceEngineLoader"

    private val lock = Any()
    private val mutableStatus = MutableStateFlow(ReferenceEngineSnapshot())
    val status: StateFlow<ReferenceEngineSnapshot> = mutableStatus.asStateFlow()

    private var appContext: Context? = null
    private var pawsRuntime: PawsHostRuntime? = null
    private var hibyRuntime: HibyHostRuntime? = null
    private var loadedMode: ReferenceEngineMode? = null

    val hibyHost: HibyHostRuntime?
        get() = hibyRuntime?.takeIf { mutableStatus.value.hiby.state == NativeLoadState.LOADED_ACTIVE }

    val pawsHost: PawsHostRuntime?
        get() = pawsRuntime?.takeIf { mutableStatus.value.paws.state == NativeLoadState.LOADED_ACTIVE }

    /**
     * Must run off the audio thread.
     *
     * The 2-mode schema decides this: PURE_BIT_PERFECT bypasses the native
     * graph, UNIFIED_MASTER loads whichever engines the graph asks for. There
     * is no separate Quality Options gate any more — a module switch that is
     * ON always gets its real engine loaded.
     */
    fun ensureLoaded(context: Context, mode: ReferenceEngineMode = AppSettings.referenceEngineMode.value) {
        synchronized(lock) {
            PawsTrace.event(
                "ENGINE",
                "ensureLoaded request mode=$mode loadedMode=$loadedMode " +
                    "paws=${mutableStatus.value.paws.state} hiby=${mutableStatus.value.hiby.state} " +
                    "engine=${AppSettings.audioEngineMode.value}",
            )
            appContext = context.applicationContext
            if (AppSettings.audioEngineMode.value == AudioEngineMode.PURE_BIT_PERFECT ||
                mode == ReferenceEngineMode.BIT_PERFECT
            ) {
                bypass(bitPerfect = true)
                return
            }
            val ready = when (mode) {
                ReferenceEngineMode.POWERAMP -> mutableStatus.value.paws.state == NativeLoadState.LOADED_ACTIVE
                ReferenceEngineMode.HIBY -> mutableStatus.value.hiby.state == NativeLoadState.LOADED_ACTIVE
                ReferenceEngineMode.HYBRID ->
                    mutableStatus.value.paws.state == NativeLoadState.LOADED_ACTIVE &&
                        mutableStatus.value.hiby.state == NativeLoadState.LOADED_ACTIVE
                ReferenceEngineMode.BIT_PERFECT -> false
            }
            if (loadedMode == mode && ready) {
                PawsTrace.event("ENGINE", "ensureLoaded already ready mode=$mode")
                return
            }
            PawsTrace.warn("ENGINE", "ensureLoaded reload mode=$mode (was $loadedMode, ready=$ready)")
            closeWriterOnly()
            runCatching { pawsRuntime?.close() }
            pawsRuntime = null
            hibyRuntime = null
            loadedMode = mode
            mutableStatus.value = ReferenceEngineSnapshot()
            if (mode == ReferenceEngineMode.POWERAMP || mode == ReferenceEngineMode.HYBRID) {
                loadPaws(context)
            }
            if (mode == ReferenceEngineMode.HIBY || mode == ReferenceEngineMode.HYBRID) {
                loadHiby(context)
            }
            PawsTrace.event(
                "ENGINE",
                "ensureLoaded done mode=$mode paws=${mutableStatus.value.paws.state} " +
                    "hiby=${mutableStatus.value.hiby.state}",
            )
        }
    }

    private fun loadPaws(context: Context) {
        mutableStatus.value = mutableStatus.value.copy(
            paws = NativeEngineStatus(NativeLoadState.BYPASSED, "Loading libauriscore.so"),
        )
        var postLoadValidation = false
        try {
            ReferenceNativeBridge.ensureLoaded()
            val apk = HostApkStager(context).stagePaws()
            val host = EngineClassLoaderHolder.load(context, ReferenceHostSpec.PAWS, apk)
            postLoadValidation = true
            val core = verifyCoreLibrary(context, ReferenceHostSpec.PAWS)
            requireProbeOk(
                ReferenceNativeBridge.nativeProbeLibrary(
                    ReferenceHostSpec.PAWS.probeEngine,
                    core.absolutePath,
                ),
                ReferenceHostSpec.PAWS.coreLibraryName,
            )
            validatePawsDeclaredMethods(host)
            val runtime = PawsHostRuntime(
                host.classLoader,
                checkNotNull(host.application) { "PAWS host Application was not prepared before native load" },
            ) { host.applicationBootstrap?.clearActiveContext() }
            pawsRuntime = runtime
            runtime.initialize(context)
            mutableStatus.value = mutableStatus.value.copy(
                paws = NativeEngineStatus(
                    NativeLoadState.LOADED_ACTIVE,
                    "libauriscore.so identity/probe and exact com.auris JNI hosts verified",
                    setOf("Pipeline2", "DSPI", "Reverb", "Resampler", "native output plugin"),
                ),
            )
            Log.i(TAG, "PAWS native core loaded; PCM transform requires a live Pipeline2 graph")
            PawsTrace.event("ENGINE", "PAWS load success")
        } catch (error: Throwable) {
            val reason = rootCause(error)
            PawsTrace.error("ENGINE", "PAWS load failed postValidation=$postLoadValidation: $reason", error)
            runCatching { pawsRuntime?.close() }
            pawsRuntime = null
            val state = if (postLoadValidation) NativeLoadState.LOADED_DEGRADED else NativeLoadState.FAILED
            mutableStatus.update {
                it.copy(paws = NativeEngineStatus(state, reason))
            }
            Log.e(TAG, "PAWS ${if (postLoadValidation) "POST-LOAD DEGRADED" else "INIT FAILED"}: $reason", error)
        }
    }

    private fun loadHiby(context: Context) {
        mutableStatus.value = mutableStatus.value.copy(
            hiby = NativeEngineStatus(NativeLoadState.BYPASSED, "Loading libhibyservice.so"),
        )
        var postLoadValidation = false
        try {
            ReferenceNativeBridge.ensureLoaded()
            val pluginLinks = HibyPluginSymlinker(context).linkPlugins()
            val apk = HostApkStager(context).stageHiby()
            val host = EngineClassLoaderHolder.load(context, ReferenceHostSpec.HIBY, apk)
            postLoadValidation = true
            val core = verifyCoreLibrary(context, ReferenceHostSpec.HIBY)
            requireProbeOk(
                ReferenceNativeBridge.nativeProbeLibrary(
                    ReferenceHostSpec.HIBY.probeEngine,
                    core.absolutePath,
                ),
                ReferenceHostSpec.HIBY.coreLibraryName,
            )
            validateHibyDeclaredMethods(host)
            // Static P-SCAN evidence only permits this candidate. ACTIVE requires
            // all four actual link paths to dlopen/close in the runtime probe.
            requireProbeOk(
                ReferenceNativeBridge.nativeProbeHibyPlugins(
                    pluginLinks.map { it.absolutePath }.toTypedArray(),
                ),
                "HiBy plugin symlinks",
            )
            val runtime = HibyHostRuntime(host.classLoader)
            hibyRuntime = runtime
            runtime.initialize(context)
            // Output rules belong to the HiBy native USB sink. Hybrid/CASCADE
            // uses the Auris usbdevfs sink, where applying HiBy's
            // set_digital_vol rule and reading it back produces a false
            // INIT FAILED even though the HiBy graph is not rendering PCM.
            // HiBy PEQ is not part of this build's UI: Poweramp's parametric
            // editor is the single PEQ. Explicitly disable the native PEQ so a
            // vendor default or a legacy saved state cannot double-filter.
            runCatching { runtime.setPeq(false, 0f, emptyArray()) }
                .onFailure { PawsTrace.warn("HIBY", "PEQ disable failed: ${it.message}") }
            // MSEB is now the app-side exact cascade on every route. Disable
            // the vendor module explicitly so no persisted native state can
            // double-process the same ten axes.
            runCatching { runtime.setMseb(false, IntArray(10), 0f) }
                .onFailure { PawsTrace.warn("HIBY", "MSEB disable failed: ${it.message}") }
            mutableStatus.value = mutableStatus.value.copy(
                hiby = NativeEngineStatus(
                    NativeLoadState.LOADED_ACTIVE,
                    "libhibyservice.so, exact JNI hosts and four plugin links verified",
                    setOf("MSEB", "OtHiByTrackUtils", "DSD", "USB"),
                ),
            )
            Log.i(TAG, "HIBY native core and live DSP host loaded")
            PawsTrace.event("ENGINE", "HIBY load success")
        } catch (error: Throwable) {
            val reason = rootCause(error)
            PawsTrace.error("ENGINE", "HIBY load failed postValidation=$postLoadValidation: $reason", error)
            hibyRuntime = null
            val state = if (postLoadValidation) NativeLoadState.LOADED_DEGRADED else NativeLoadState.FAILED
            mutableStatus.value = mutableStatus.value.copy(
                hiby = NativeEngineStatus(state, reason),
            )
            Log.e(TAG, "HIBY ${if (postLoadValidation) "POST-LOAD DEGRADED" else "INIT FAILED"}: $reason", error)
        }
    }

    private fun verifyCoreLibrary(context: Context, spec: ReferenceHostSpec): File {
        val core = File(context.applicationInfo.nativeLibraryDir, spec.coreLibraryName).absoluteFile
        val actualSha256 = sha256Hex(core)
        check(actualSha256 == spec.coreLibrarySha256) {
            "${core.absolutePath} SHA-256 mismatch: expected=${spec.coreLibrarySha256} actual=$actualSha256"
        }
        return core
    }

    private fun requireProbeOk(result: String, label: String) {
        check(result == "OK" || result.startsWith("OK|")) { "$label probe failed: $result" }
    }

    private fun validatePawsDeclaredMethods(host: LoadedHost) {
        requireDeclaredNativeMethod(
            host,
            "com.auris.audioplayer.processing.Pipeline2",
            "native_create",
            emptyArray(),
            java.lang.Long.TYPE,
        )
        requireDeclaredNativeMethod(
            host,
            "com.auris.equalizer.eq.PeqNativeUtils",
            "setParameter",
            arrayOf(Any::class.java, ByteArray::class.java),
            Integer.TYPE,
        )
    }

    private fun validateHibyDeclaredMethods(host: LoadedHost) {
        requireDeclaredNativeMethod(
            host,
            "com.hiby.music.sdk.SmartAv",
            "native_setObjectAttr",
            arrayOf(String::class.java, Any::class.java),
            Void.TYPE,
        )
        requireDeclaredNativeMethod(
            host,
            "com.hiby.music.sdk.util.OtHiByTrackUtils",
            "createTrack",
            arrayOf(Integer.TYPE, Integer.TYPE, Integer.TYPE, Integer.TYPE),
            Integer.TYPE,
        )
    }

    private fun requireDeclaredNativeMethod(
        host: LoadedHost,
        className: String,
        methodName: String,
        parameterTypes: Array<Class<*>>,
        returnType: Class<*>,
    ) {
        val method = host.classLoader.loadClass(className)
            .getDeclaredMethod(methodName, *parameterTypes)
        check(method.returnType == returnType) {
            "$className.$methodName return type ${method.returnType.name}, expected ${returnType.name}"
        }
        check(Modifier.isNative(method.modifiers)) { "$className.$methodName is not native" }
    }

    fun markHibyOutput(
        state: NativeStreamState,
        detail: String? = null,
        producedFrames: Long = mutableStatus.value.hibyOutput.producedFrames,
    ) {
        require(state != NativeStreamState.ACTIVE || producedFrames > 0) {
            "HiBy ACTIVE requires positive PCM frame evidence"
        }
        mutableStatus.update {
            it.copy(hibyOutput = NativeStreamStatus(state, detail, producedFrames.coerceAtLeast(0)))
        }
    }

    fun markPawsOutput(
        state: NativeStreamState,
        detail: String? = null,
        producedFrames: Long = mutableStatus.value.pawsOutput.producedFrames,
    ) {
        require(state != NativeStreamState.ACTIVE || producedFrames > 0) {
            "PAWS ACTIVE requires positive PCM frame evidence"
        }
        mutableStatus.update {
            it.copy(pawsOutput = NativeStreamStatus(state, detail, producedFrames.coerceAtLeast(0)))
        }
    }

    fun markDriver(telemetry: OutputDriverTelemetry) {
        mutableStatus.update { it.copy(driverTelemetry = telemetry) }
    }

    fun bypass(bitPerfect: Boolean = false) {
        synchronized(lock) {
            closeWriterOnly()
            loadedMode = null
            runCatching { pawsRuntime?.close() }
            pawsRuntime = null
            hibyRuntime = null
            val detail = if (bitPerfect) "PURE BIT-PERFECT · DSP BYPASSED" else "UNIFIED MASTER · native graph off"
            mutableStatus.value = ReferenceEngineSnapshot(
                paws = NativeEngineStatus(NativeLoadState.BYPASSED, detail),
                hiby = NativeEngineStatus(NativeLoadState.BYPASSED, detail),
            )
        }
    }

    private fun closeWriterOnly() {
        runCatching { HibyNativeTrackWriter.close() }
        runCatching { pawsRuntime?.closePcm() }
        mutableStatus.update {
            it.copy(pawsOutput = NativeStreamStatus(), hibyOutput = NativeStreamStatus())
        }
    }

    fun telemetrySummary(): String = referenceTelemetrySummary(
        // The legacy gate argument is ignored: the 2-mode schema decides.
        true,
        AppSettings.referenceEngineMode.value,
        mutableStatus.value,
    )

    private fun rootCause(error: Throwable): String {
        val cause = generateSequence(error) { current ->
            when (current) {
                is InvocationTargetException -> current.targetException
                else -> current.cause
            }
        }.last()
        return "${cause.javaClass.simpleName}: ${cause.message ?: "no message"}"
    }
}
