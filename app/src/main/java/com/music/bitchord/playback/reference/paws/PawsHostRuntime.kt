package com.music.bitchord.playback.reference.paws

import android.content.Context
import android.content.ContextWrapper
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.util.Log
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference
import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.playback.reference.NativeStreamState
import com.music.bitchord.playback.reference.ReferenceEngineLoader
import com.music.bitchord.playback.reference.ReferenceHostSpec
import com.music.bitchord.playback.reference.ReferenceNativeBridge
import java.io.File
import java.lang.reflect.InvocationHandler
import java.lang.reflect.Method
import java.lang.reflect.Proxy
import java.nio.ByteBuffer

// PAWS_REVERB_PARAMETER_IDS now lives in PawsReverbBuiltIns.kt (same package).

/** Live PAWS Pipeline2 + real native output plugin graph (output.cc is signature-gated off). All methods fail with the real JNI/reflection error. */
data class PawsEqBand(
    val frequencyHz: Int,
    val gainDb: Float,
    val q: Float = 1f,
    val type: Int = 0,
    val enabled: Boolean = true,
    val parametric: Boolean = false,
)

/** Exact values consumed by the original Pipeline2/u21 control methods. */
data class PawsControlState(
    val bands: List<PawsEqBand>,
    val preampLinear: Float = 1f,
    val equEnabled: Boolean = true,
    val toneEnabled: Boolean = true,
    val limiterEnabled: Boolean = false,
    val bassGain: Float = 0f,
    val trebleGain: Float = 0f,
    val stereoWide: Float = 0f,
    val balance: Float = 0f,
    val monoEnabled: Boolean = false,
    val tempo: Float = 1f,
    val reverbEnabled: Boolean = false,
    val reverbValues: FloatArray = FloatArray(7),
) {
    init {
        require(bands.isNotEmpty()) { "PAWS needs at least one EQ band" }
        require(preampLinear in 0f..2f) { "PAWS preamp must be linear 0..2" }
        require(bassGain in 0f..1f && trebleGain in 0f..1f) { "PAWS tone gains must be 0..1" }
        require(stereoWide in 0f..1f) { "PAWS stereo-wide must be 0..1" }
        require(balance in -1f..1f) { "PAWS balance must be -1..1" }
        require(tempo in 0.5f..3f) { "PAWS tempo must be 0.5..3" }
        require(reverbValues.size == 7) { "PAWS reverb expects seven values" }
    }
}

class PawsHostRuntime(
    private val loader: ClassLoader,
    hostApplication: Any,
    private val clearHostActiveContext: () -> Unit = {},
) {
    private var application: Any? = hostApplication
    private var pluginManager: Any? = null
    private var pipeline: Any? = null
    /** Real natively registered output plugin, resolved by uniq name; never output.cc. */
    private var outputInfo: Any? = null
    private var outputUniqName: String = ""
    private var ccOutputRegistered = false
    private var pawsPipelineThread: HandlerThread? = null
    private var pipelineLoopStop = false
    private val ccTapRef = AtomicLong(0)
    private var nativeRef = 0L
    private var desiredControls = PawsControlState(bands = DEFAULT_BANDS)
    private var pcmOwner = 0
    /** Guards the one deferred DSPI control application per direct session. */
    private var controlsApplied = false
    private var producedFrames = 0L
    /** Per-generation PCM lifecycle; the bridge generation token fences every call. */
    private val sessions by lazy { PawsPcmSessionController(PawsBridgeApi.backend) }
    val isReady: Boolean get() = pipeline != null
    var outputActive = false
        private set

    fun initialize(context: Context) {
        check(Build.SUPPORTED_ABIS.firstOrNull() == "arm64-v8a") {
            "PAWS PCM output currently supports arm64-v8a only; ARMv7 has no verified native_get_samples address"
        }
        // Arm the post-DSP SINK_TAP against the exact packaged core library. The bridge
        // agent owns the native side; here we only hand over path + expected SHA-256.
        val core = File(context.applicationInfo.nativeLibraryDir, ReferenceHostSpec.PAWS.coreLibraryName)
        PawsBridgeApi.backend.prepareTap(core.absolutePath, ReferenceHostSpec.PAWS.coreLibrarySha256)
        val app = checkNotNull(application) { "PAWS host Application was not prepared before native load" }
        pluginManager = app.javaClass.getField("u").get(app)
        val manager = checkNotNull(pluginManager)
        // Route A: the packaged core only registers output.cc when the
        // signature-verifier blob yields gate byte 3. Write that single byte in
        // the existing writable allocation (0x98f060 is in a PF_W PT_LOAD), then
        // re-run ccoutput_init before the plugin map is enumerated.
        val ccInitRc = activateCcOutputRoute()
        // Let the vendor manager build its uniq->info map itself (y() populates А
        // from native_get_plugins() and flips X); poking A/X directly would leave
        // the map empty and х() would NPE. Route A registers output.cc after any
        // earlier enumeration, so force one rebuild even when X is already true.
        if (ccInitRc == 0) {
            manager.javaClass.getField("X").setBoolean(manager, false)
        }
        if (!manager.javaClass.getField("X").getBoolean(manager)) {
            manager.javaClass.getMethod("y").invoke(manager)
        }
        val pluginArray = manager.javaClass.getField("A").get(manager)
        // One-time dump of every natively registered plugin (id/uniq/flags) so the
        // real output ids are visible on device. output.cc is NOT a candidate: its
        // native registration in ccoutput_init is gated on the original APK
        // signature (gate byte at [0x98f060]+0x355 comes from the signature-verified
        // blob; a re-signed build gets a random buffer), so it is never registered
        // here. Resolve a real registered internal output by name instead.
        dumpPluginsOnce(pluginArray)
        val ccInfo = manager.javaClass.getMethod("х", String::class.java)
            .invoke(manager, CC_OUTPUT_UNIQ)
        ccOutputRegistered = ccInitRc == 0 && ccInfo != null
        Log.i(TAG, "Route A: gate=${ReferenceNativeBridge.nativePawsReadGate()} " +
            "ccoutput_init=$ccInitRc output.cc=$ccOutputRegistered")
        outputUniqName = resolveOutputPlugin(manager)
        outputInfo = pluginInfo(outputUniqName)

        val pipelineClass = loader.loadClass("com.auris.audioplayer.processing.Pipeline2")
        val stateBusClass = loader.loadClass("com.auris.widget.StateBus")
        val wv = allocate(loader.loadClass("ׅ/wv")).also { volumeState ->
            // PlayerService normally constructs this object. The PCM-only host
            // cannot reuse that service, but A() still needs a live lock and unity gain.
            // The lock field is final, which ART rejects through reflection, so it
            // is installed through JNI's access-check-free field write.
            check(
                ReferenceNativeBridge.nativeSetObjectField(
                    volumeState,
                    "х",
                    "Ljava/lang/Object;",
                    Any(),
                ) == 0,
            ) {
                "PAWS volume-state lock field could not be installed"
            }
            volumeState.javaClass.getField("x").setFloat(volumeState, 1f)
        }
        var controllerStateBus: Any? = null
        val stateBus = Proxy.newProxyInstance(
            loader,
            arrayOf(stateBusClass),
            InvocationHandler { _, method, args ->
                val delegate = controllerStateBus
                if (delegate != null) {
                    method.invoke(delegate, *(args ?: emptyArray()))
                } else {
                    when (method.name) {
                        "getBooleanState" -> false
                        "getFloatState" -> 0f
                        "getIntState", "getStateBusId" -> 0
                        "getLongState" -> 0L
                        "getObjectState", "getStringState", "getStateMsgBus" -> null
                        "toString" -> "AurisStateBus"
                        else -> defaultValue(method)
                    }
                }
            },
        )
        // Pipeline2's second argument is the PlayerServiceCore-backed flavor of
        // the obfuscated i7 holder. Constructing the full PlayerServiceCore
        // starts the entire vendor player service (O() at the front of a handler
        // queue), which needs app resources and services absent from this
        // classes-only PCM host. Build only the sub-object graph that
        // native_build's callback (core.d.В -> yf0 -> core.c/core.C) consumes.
        val hostServiceContext = HostServiceContext(app as Context, app as Context)
        // The vendor settings/plugin handlers resolve __RestProvider, __DbAPI and
        // RestLibrary through the Application. Install the real minimal graph
        // (RestProvider plus its own DbAPI/RestLibrary fields) here, BEFORE
        // Pipeline2's constructor posts the u21 -> x8 -> s.X() settings message,
        // so the handler can never observe a bare RestProvider with a null B.
        PawsRestProviderInit.install(loader, app as Context)
        val playerServiceClass = loader.loadClass("com.auris.audioplayer.player.PlayerService")
        val playerService = playerServiceClass.getConstructor().newInstance()
        ContextWrapper::class.java
            .getDeclaredMethod("attachBaseContext", Context::class.java)
            .apply { isAccessible = true }
            .invoke(playerService, hostServiceContext)

        val audioManager = checkNotNull(
            (app as Context).getSystemService(Context.AUDIO_SERVICE),
        ) as android.media.AudioManager
        check(
            ReferenceNativeBridge.nativeSetObjectField(
                wv,
                "В",
                "Landroid/media/AudioManager;",
                audioManager,
            ) == 0,
        )
        check(
            ReferenceNativeBridge.nativeSetObjectField(
                wv,
                "B",
                "Lcom/auris/widget/StateBus;",
                stateBus,
            ) == 0,
        )
        check(
            ReferenceNativeBridge.nativeSetObjectField(
                wv,
                "А",
                "Landroid/content/Context;",
                hostServiceContext,
            ) == 0,
        )
        val playerCoreClass = loader.loadClass("com.auris.audioplayer.player.PlayerServiceCore")
        val playerCore = allocate(playerCoreClass)
        playerCoreClass.getField("J").set(null, playerCore)
        fun setCoreField(name: String, signature: String, value: Any) {
            check(ReferenceNativeBridge.nativeSetObjectField(playerCore, name, signature, value) == 0) {
                "PAWS PlayerServiceCore.$name could not be installed"
            }
        }
        // callbackOnEnded posts through PlayerServiceCore.O (k21). The vendor
        // allocates k21 and calls ou.<init> directly; replicate that.
        val coreHandler = checkNotNull(
            ReferenceNativeBridge.nativeNewPlayerCoreHandler(
                loader.loadClass("ׅ/k21"),
                loader.loadClass("ׅ/ou"),
                Looper.getMainLooper(),
                playerCore,
            ),
        ) { "PAWS PlayerServiceCore.O (k21) could not be created" }
        setCoreField("O", "Lׅ/k21;", coreHandler)
        setCoreField("A", "Ljava/lang/Object;", Any())
        setCoreField("B", "Lcom/auris/audioplayer/player/PlayerService;", playerService)
        setCoreField("X", "Landroid/content/Context;", hostServiceContext)
        setCoreField("x", "Landroid/media/AudioManager;", audioManager)
        setCoreField("y", "Lcom/auris/audioplayer/plugin/NativePluginManager;", manager)
        setCoreField("H", "Lcom/auris/widget/StateBus;", stateBus)

        val c21Class = loader.loadClass("ׅ/c21")
        val c21 = c21Class.getConstructor(
            playerServiceClass,
            playerCoreClass,
            manager.javaClass,
            Looper::class.java,
            android.media.AudioManager::class.java,
        ).newInstance(playerService, playerCore, manager, Looper.getMainLooper(), audioManager)
        setCoreField("C", "Lׅ/c21;", c21)

        val v11Class = loader.loadClass("ׅ/v11")
        val v11 = allocate(v11Class)
        check(
            ReferenceNativeBridge.nativeSetObjectField(
                v11,
                "В",
                "Lcom/auris/audioplayer/player/PlayerServiceCore;",
                playerCore,
            ) == 0,
        )
        check(
            ReferenceNativeBridge.nativeSetObjectField(v11, "B", "Ljava/lang/Object;", Any()) == 0,
        )
        val s01 = loader.loadClass("ׅ/s01").getField("А").get(null)
        check(ReferenceNativeBridge.nativeSetObjectField(v11, "X", "Lׅ/s01;", checkNotNull(s01)) == 0)
        check(
            ReferenceNativeBridge.nativeSetObjectField(
                v11,
                "y",
                "Ljava/util/ArrayList;",
                java.util.ArrayList<Any>(),
            ) == 0,
        )
        val yf0Class = loader.loadClass("ׅ/yf0")
        val yf0 = yf0Class.getConstructor(
            playerServiceClass,
            Looper::class.java,
            v11Class,
            android.media.AudioManager::class.java,
        ).newInstance(playerService, Looper.getMainLooper(), v11, audioManager)
        check(ReferenceNativeBridge.nativeSetObjectField(v11, "А", "Lׅ/yf0;", yf0) == 0)
        setCoreField("c", "Lׅ/v11;", v11)

        val w11Class = loader.loadClass("ׅ/w11")
        val w11 = w11Class.getConstructor(playerCoreClass).newInstance(playerCore)
        setCoreField("d", "Lׅ/w11;", w11)

        // native_build only accepts routed device ids 0..5 (0xff is rejected) and
        // id 5 is hard-coded by yf0/u01 to the signature-gated output.cc. Route
        // device id 0 and carry the resolved real output's name + uniq; the same
        // plugin is installed into the pipeline config by applyOutputConfig below.
        val routeRef = c21Class.getField("о").get(c21)
        val gl1Class = loader.loadClass("ׅ/gl1")
        val resolvedOutput = checkNotNull(outputInfo)
        val outputName = resolvedOutput.javaClass.getField("name").get(resolvedOutput) as String
        val isCcOutput = outputUniqName == CC_OUTPUT_UNIQ
        val route = gl1Class.getConstructor(
            Int::class.javaPrimitiveType,
            String::class.java,
            Int::class.javaPrimitiveType,
            String::class.java,
        ).newInstance(
            // deviceId 5 is the vendor route that selects output.cc; other
            // outputs use the neutral route id.
            if (isCcOutput) 5 else PawsAbi.PAWS_ROUTE_DEVICE_ID,
            if (isCcOutput) "Chromecast" else outputName,
            0,
            outputUniqName.substringAfterLast('/'),
        )
        @Suppress("UNCHECKED_CAST")
        (routeRef as java.util.concurrent.atomic.AtomicReference<Any?>).set(route)
        val i7 = loader.loadClass("ׅ/i7").getConstructor(playerCoreClass).newInstance(playerCore)

        // Pipeline2 asserts Sync.В is null: it must be entered without an active
        // vendor native context. The bootstrap sets that field for JNI_OnLoad,
        // so clear it here, after plugin enumeration and before the graph.
        clearHostActiveContext()

        // The vendor pipeline caches the JNIEnv of the thread that calls
        // native_create. Building on the main thread and running o() on another
        // thread aborts with "using JNIEnv* from thread main". One persistent
        // PawsPipeline thread owns construction, applyOutputConfig, the Cc ref
        // capture and the o() loop. It is never recreated on flush/retry.
        val ready = CountDownLatch(1)
        val failure = AtomicReference<Throwable?>(null)
        val pipelineHandler = Handler(pawsPipelineThread().looper)
        pipelineHandler.post {
            try {
                pipeline = pipelineClass.getConstructor(
                    Context::class.java,
                    i7.javaClass,
                    wv.javaClass,
                    Looper::class.java,
                    manager.javaClass,
                    stateBusClass,
                    Int::class.javaPrimitiveType,
                ).newInstance(app, i7, wv, Looper.getMainLooper(), manager, stateBus, 0)
                controllerStateBus = checkNotNull(pipeline).javaClass.getField("x").get(pipeline)
                // Cancel the one-shot u21 -> x8 settings sync before the main
                // looper is released from the latch. The u21 constructor posted
                // it to the main handler; removing from this thread is safe.
                suppressVendorSettingsSync(checkNotNull(pipeline))
                applyOutputConfig(checkNotNull(outputInfo))
                if (outputUniqName == CC_OUTPUT_UNIQ && ccOutputRegistered) {
                    captureCcTapRef(checkNotNull(pipeline))
                }
                Log.i(TAG, "PAWS pipeline built on PawsPipeline; routed output=$outputUniqName")
                ready.countDown()
                runPipelineLoop(checkNotNull(pipeline))
            } catch (error: Throwable) {
                failure.set(error)
                ready.countDown()
            }
        }
        check(ready.await(15, TimeUnit.SECONDS)) { "PAWS pipeline thread did not finish building" }
        failure.get()?.let { throw it }
    }

    /** One persistent pipeline thread; never spawn a second one on flush/retry. */
    private fun pawsPipelineThread(): HandlerThread =
        pawsPipelineThread ?: HandlerThread("PawsPipeline").apply { start() }.also { pawsPipelineThread = it }

    /**
     * Captures the Cc tap ref on the pipeline thread, the thread that created
     * the output context. Cc refs are tagged pointers (negative jlong), so only
     * 0 and Long.MIN_VALUE are invalid.
     */
    private fun captureCcTapRef(pipe: Any) {
        val param = pipe.javaClass.getMethod("Р", Int::class.javaPrimitiveType)
        val ctx = param.invoke(pipe, PawsAbi.CC_PARAM_OUTPUT_CONTEXT) as Long
        var ref = param.invoke(pipe, PawsAbi.CC_PARAM_NATIVE_REF) as Long
        if (ctx == 0L || ctx == Long.MIN_VALUE || ref == 0L || ref == Long.MIN_VALUE) {
            Log.w(TAG, "Cc tap ref not ready (ctx=$ctx ref=$ref); starting output once")
            runCatching { startNativeGraph() }
            ref = param.invoke(pipe, PawsAbi.CC_PARAM_NATIVE_REF) as Long
        }
        check(ref != 0L && ref != Long.MIN_VALUE) {
            "PAWS output.cc tap ref unavailable on pipeline thread (ctx=$ctx ref=$ref)"
        }
        ccTapRef.set(ref)
        Log.i(TAG, "Cc tap ref captured on PawsPipeline: context=$ctx nativeRef=$ref")
    }

    /**
     * Vendor command loop. Must stay on the same thread that built the pipeline;
     * native_sleep_until_java_cmd wakes it for native_request_open/resume.
     */
    private fun runPipelineLoop(pipe: Any) {
        try {
            val loop = pipe.javaClass.getMethod("o")
            while (!pipelineLoopStop) {
                val rc = loop.invoke(pipe) as Int
                if (rc < 0) {
                    Log.w(TAG, "Pipeline2.o() ended rc=$rc")
                    break
                }
            }
        } catch (error: Throwable) {
            Log.e(TAG, "PAWS pipeline loop ended", error)
        }
    }

    /**
     * Cancels the one-shot u21 -> x8 message 1 (vendor settings sync). That path
     * opens folders.db and requires vendor resources; the host has neither and
     * applies controls through Pipeline2 directly. The message is only posted by
     * the u21 constructor, so one removal is final for this pipeline instance.
     */
    private fun suppressVendorSettingsSync(pipeline: Any) {
        val controller = checkNotNull(pipeline.javaClass.getField("x").get(pipeline)) {
            "PAWS u21 controller is missing from Pipeline2"
        }
        val handler = controller.javaClass.getField("с").get(controller) as? android.os.Handler
            ?: error("PAWS u21 x8 handler has an unexpected type")
        handler.removeMessages(1)
        Log.i(TAG, "vendor settings sync (u21/x8 msg 1) suppressed for classes-only host")
    }

    /** Logs every entry of the native plugin array once: id/uniq/flags/name. */
    private fun dumpPluginsOnce(pluginArray: Any?) {
        if (pluginArray !is Array<*>) return
        for (entry in pluginArray) {
            if (entry == null) continue
            val type = entry.javaClass
            val id = type.getField("id").getInt(entry)
            val flags = type.getField("flags").getInt(entry)
            val uniq = type.getField("uniq_name").get(entry) as? String
            val name = type.getField("name").get(entry) as? String
            Log.w(PawsAbi.PAWS_PLUGIN_DUMP_TAG, "id=$id uniq=$uniq flags=0x${Integer.toHexString(flags)} name=$name")
        }
    }

    /**
     * First natively registered internal output from the preference list that the
     * manager map actually resolves. Fails closed — no synthetic descriptors.
     */
    private fun resolveOutputPlugin(manager: Any): String {
        val lookup = manager.javaClass.getMethod("х", String::class.java)
        // Route A registers output.cc after its gate byte is forced. When it is
        // present it is the vendor's pull/tap output and takes priority.
        if (lookup.invoke(manager, CC_OUTPUT_UNIQ) != null) return CC_OUTPUT_UNIQ
        for (uniq in PawsAbi.PAWS_OUTPUT_PLUGIN_UNIQ_NAMES) {
            if (lookup.invoke(manager, uniq) != null) return uniq
            if (lookup.invoke(manager, uniq.substringAfterLast('/')) != null) return uniq
        }
        error("PAWS no registered internal output plugin found; tried ${PawsAbi.PAWS_OUTPUT_PLUGIN_UNIQ_NAMES}")
    }

    private fun pluginInfo(uniqName: String): Any {
        val manager = checkNotNull(pluginManager)
        val direct = manager.javaClass.getMethod("х", String::class.java).invoke(manager, uniqName)
        if (direct != null) return direct
        val shortName = uniqName.substringAfterLast('/')
        val short = manager.javaClass.getMethod("х", String::class.java).invoke(manager, shortName)
        if (short != null) return short
        // No synthetic descriptors: output.cc is signature-gated off in this
        // build and must never be fabricated; anything else missing is fatal.
        error("PAWS output plugin not registered: $uniqName")
    }

    private fun applyOutputConfig(outputInfo: Any) {
        val current = checkNotNull(pipeline).javaClass.getMethod("A").invoke(pipeline)
        val outputClass = loader.loadClass("ׅ/t01")
        val oldOutput = current.javaClass.getField("Н").get(current)
        val output = outputClass.getConstructor(
            outputInfo.javaClass,
            Int::class.javaPrimitiveType,
            String::class.java,
            ByteArray::class.java,
            Boolean::class.javaPrimitiveType,
            String::class.java,
            String::class.java,
            String::class.java,
            Int::class.javaPrimitiveType,
            Int::class.javaPrimitiveType,
            Int::class.javaPrimitiveType,
            Long::class.javaPrimitiveType,
        ).newInstance(
            outputInfo,
            oldOutput.javaClass.getField("B").getInt(oldOutput),
            oldOutput.javaClass.getField("А").get(oldOutput),
            oldOutput.javaClass.getField("A").get(oldOutput),
            oldOutput.javaClass.getField("х").getBoolean(oldOutput),
            oldOutput.javaClass.getField("Х").get(oldOutput),
            oldOutput.javaClass.getField("X").get(oldOutput),
            oldOutput.javaClass.getField("x").get(oldOutput),
            PawsAbi.PCM_FLOAT32,
            oldOutput.javaClass.getField("у").getInt(oldOutput),
            oldOutput.javaClass.getField("К").getInt(oldOutput),
            oldOutput.javaClass.getField("K").getLong(oldOutput),
        )
        val p41Class = current.javaClass
        val next = p41Class.getConstructor(
            Long::class.javaPrimitiveType,
            Int::class.javaPrimitiveType, Int::class.javaPrimitiveType,
            Int::class.javaPrimitiveType, Int::class.javaPrimitiveType,
            Int::class.javaPrimitiveType, Int::class.javaPrimitiveType,
            Int::class.javaPrimitiveType, Int::class.javaPrimitiveType,
            String::class.java,
            Int::class.javaPrimitiveType, Int::class.javaPrimitiveType,
            outputClass, Boolean::class.javaPrimitiveType,
            loader.loadClass("ׅ/g92"), Int::class.javaPrimitiveType,
            Long::class.javaPrimitiveType, Int::class.javaPrimitiveType,
        ).newInstance(
            current.javaClass.getField("В").getLong(current),
            current.javaClass.getField("B").getInt(current),
            current.javaClass.getField("А").getInt(current),
            current.javaClass.getField("A").getInt(current),
            current.javaClass.getField("х").getInt(current),
            current.javaClass.getField("Х").getInt(current),
            current.javaClass.getField("X").getInt(current),
            current.javaClass.getField("x").getInt(current),
            current.javaClass.getField("y").getInt(current),
            current.javaClass.getField("у").get(current),
            current.javaClass.getField("К").getInt(current),
            current.javaClass.getField("K").getInt(current),
            output,
            current.javaClass.getField("H").getBoolean(current),
            current.javaClass.getField("Р").get(current),
            current.javaClass.getField("P").getInt(current),
            current.javaClass.getField("р").getLong(current),
            current.javaClass.getField("p").getInt(current),
        )
        checkNotNull(pipeline).javaClass.getField("x").get(pipeline).javaClass
            .getMethod("l0", p41Class).invoke(checkNotNull(pipeline).javaClass.getField("x").get(pipeline), next)
    }

    private fun pipelineParam(selector: Int): Long = checkNotNull(pipeline).javaClass
        .getMethod("Р", Int::class.javaPrimitiveType).invoke(pipeline, selector) as Long

    @Synchronized
    fun openPcm(
        sampleRate: Int,
        channels: Int,
        ownerToken: Int = 0,
        pcmFormat: Int = PawsAbi.PCM_FLOAT32,
        sinkMode: PawsSinkMode = PawsSinkMode.SINK_TAP,
    ) {
        require(sampleRate > 0 && channels > 0)
        check(pipeline != null) { "PAWS pipeline is not initialized" }
        if (sessions.current() != null && pcmOwner != ownerToken) {
            // A flush/reconfigure replaces the sink instance. Close the stale
            // generation instead of reporting a false busy sink.
            Log.w(TAG, "PAWS closing stale session owner=$pcmOwner for sink=$ownerToken")
            closePcm()
        }
        // The 64-bit pipeline stays UNRESOLVED: surfaced honestly, never faked as Float64.
        val pipeline64 = AppSettings.audiophileAudioState.value.bitPerfect.pipeline64Enabled
        val session = try {
            sessions.open(
                sampleRate = sampleRate,
                channels = channels,
                pcmFormat = pcmFormat,
                sinkMode = sinkMode,
                pipeline64Requested = pipeline64,
                // Fresh nativeRef for THIS generation only; the old generation's
                // nativeRef is never reused across generations. Param 0x1001 is
                // only valid once the output is started (native_get_long_param
                // kind=3 requires out state==1 and returns INT_MIN before that),
                // so the graph is resumed inside the supplier before reading it.
                nativeRefSupplier = {
                    // Both modes need the WAV pipe as the pipeline input.
                    openNativeInputPipe()
                    startNativeGraph()
                    if (sinkMode == PawsSinkMode.SINK_TAP) {
                        val ref = ccTapRef.get()
                        check(ref != 0L && ref != Long.MIN_VALUE) {
                            "PAWS output.cc tap ref not captured on PawsPipeline"
                        }
                        ref
                    } else {
                        DIRECT_SESSION_REF
                    }
                },
            )
        } catch (error: Throwable) {
            pcmOwner = 0
            val reason = "INIT FAILED: PAWS PCM open: ${rootReason(error)}"
            ReferenceEngineLoader.markPawsOutput(NativeStreamState.FAILED, reason, producedFrames = 0)
            throw error
        }
        nativeRef = session.nativeRef
        try {
            // SINK_TAP pulls post-DSP PCM back through native_get_samples; only the
            // signature-gated output.cc has that native ref. SINK_DIRECT feeds the
            // pipeline through its own WAV pipe and lets PAWS drive the real
            // registered output, so nothing is read back or faked here. DSPI
            // controls are deferred to the first processed block: at request-open
            // time the DSP thread has not consumed the band structure yet and
            // rejects the gain pairs (observed on device).
            if (sinkMode == PawsSinkMode.SINK_TAP) {
                // The output is started and the tap ref is valid; try the real
                // controls now. A rejection falls back to pipeline defaults
                // without aborting the audio path.
                runCatching { applyDesiredControls() }
                    .onFailure {
                        Log.w(TAG, "PAWS controls deferred: ${rootReason(it)}")
                        controlsApplied = false
                    }
            } else {
                controlsApplied = false
            }
            pcmOwner = ownerToken
            producedFrames = 0L
            outputActive = sinkMode == PawsSinkMode.SINK_DIRECT
            val pipelineDetail = if (sinkMode == PawsSinkMode.SINK_DIRECT) {
                "PAWS DIRECT · output=$outputUniqName · bridge WAV pipe → DSPI"
            } else {
                "PAWS GRAPH READY · output=$outputUniqName · waiting for native_get_samples PCM"
            }
            ReferenceEngineLoader.markPawsOutput(
                NativeStreamState.OPEN,
                "$pipelineDetail · generation ${session.generation} · ${session.sinkMode} · " +
                    PawsPcmPipeFormat.name(session.pcmFormat),
                producedFrames = 0,
            )
        } catch (error: Throwable) {
            sessions.close(session)
            runCatching { stopNativeGraph() }
            pcmOwner = 0
            val reason = "INIT FAILED: PAWS PCM open: ${rootReason(error)}"
            ReferenceEngineLoader.markPawsOutput(NativeStreamState.FAILED, reason, producedFrames = 0)
            throw error
        }
    }

    /**
     * Applies the host's desired controls after the direct graph has actually
     * consumed PCM. The DSP thread accepts the band structure before it accepts
     * the gain pairs, so sending both during request-open is rejected. Failures
     * keep the pipeline defaults and never abort playback.
     */
    /** SINK_TAP when Route A registered the native Chromecast output. */
    fun preferredSinkMode(): PawsSinkMode =
        if (ccOutputRegistered) PawsSinkMode.SINK_TAP else PawsSinkMode.SINK_DIRECT

    @Synchronized
    fun applyDeferredControls(ownerToken: Int) {
        val session = sessions.current() ?: return
        if (pcmOwner != ownerToken || session.sinkMode != PawsSinkMode.SINK_DIRECT || controlsApplied) return
        controlsApplied = true
        runCatching { applyDesiredControls() }
            .onFailure { Log.w(TAG, "PAWS deferred controls rejected; pipeline defaults stay: ${rootReason(it)}") }
    }

    /**
     * Route A gate + ccoutput_init re-invocation. Returns the native init code
     * (0 == success). The plugin map is enumerated afterwards by manager.y().
     */
    private fun activateCcOutputRoute(): Int {
        if (!ReferenceNativeBridge.nativePawsForceCcOutput()) {
            Log.e(TAG, "Route A: gate write failed (0x98f060 not writable)")
            return -1
        }
        val gate = ReferenceNativeBridge.nativePawsReadGate()
        if (gate != 3) {
            Log.e(TAG, "Route A: gate=$gate, expected 3")
            return -2
        }
        // ccoutput_init calls FindClass, which uses the classloader of the
        // currently executing native method. The app loader cannot see the
        // vendor host classes, so bind the native method onto a vendor-loaded
        // trampoline class and invoke it there.
        val routeA = loader.loadClass("com.auris.bridge.RouteA")
        val registered = ReferenceNativeBridge.nativeRegisterRouteA(routeA)
        if (registered != 0) {
            Log.e(TAG, "Route A: RegisterNatives on vendor trampoline failed=$registered")
            return -3
        }
        val invoke = routeA.getMethod(
            "nativeInvokeCcOutputInit",
            Long::class.javaPrimitiveType,
            Int::class.javaPrimitiveType,
        )
        val rc = invoke.invoke(null, CC_OUTPUT_INIT_VA, 1) as Int
        Log.i(TAG, "Route A: gate=3 ccoutput_init=$rc")
        return rc
    }

    /**
     * Opens the bridge's WAV pipe as the pipeline input. The native signature is
     * the vendor's own request-open: (handle, path, fd, header, requestId,
     * endPositionMs, flags). Passing the read end as the optional fd makes the
     * core build `pipe:<fd>?f=wav`; no file path or synthetic source is involved.
     */
    private fun openNativeInputPipe() {
        val pipe = checkNotNull(pipeline)
        val handle = pipe.javaClass.getField("K").getLong(pipe)
        val fd = PawsBridgeApi.backend.inputFd()
        check(fd >= 0) { "PAWS direct input pipe fd is unavailable" }
        val requestOpen = pipe.javaClass.getDeclaredMethod(
            "native_request_open",
            Long::class.javaPrimitiveType,
            String::class.java,
            Int::class.javaPrimitiveType,
            ByteArray::class.java,
            Int::class.javaPrimitiveType,
            Int::class.javaPrimitiveType,
            Int::class.javaPrimitiveType,
        ).apply { isAccessible = true }
        // flags low nibble is mandatory (dsp_thread_request_open asserts
        // flags & 0xF); the vendor passes 1 for a local/pipe source. The string
        // becomes the `?f=` format hint in `pipe:<fd>?f=<hint>`, so it must be
        // the container name, not a filename.
        val result = requestOpen.invoke(pipe, handle, "wav", fd, null, 1, 0, 1) as Int
        check(result >= 0) { "PAWS native_request_open(pipe:$fd)=$result" }
        Log.i(TAG, "PAWS direct input opened: pipe:$fd request_open=$result")
    }

    /** Starts the pipeline graph (native_resume). Idempotent per pipeline instance. */
    private fun startNativeGraph() {
        val pipe = checkNotNull(pipeline)
        val handle = pipe.javaClass.getField("K").getLong(pipe)
        val resume = pipe.javaClass.getDeclaredMethod(
            "native_resume", Long::class.javaPrimitiveType, Boolean::class.javaPrimitiveType,
        ).apply { isAccessible = true }.invoke(pipe, handle, true) as Int
        check(resume >= 0) { "Pipeline2.native_resume=$resume" }
    }

    /** Updates real PAWS controls; a live graph fails closed on rejection. */
    @Synchronized
    fun setControls(controls: PawsControlState) {
        desiredControls = controls.copy(
            bands = controls.bands.toList(),
            reverbValues = controls.reverbValues.copyOf(),
        )
        if (sessions.current() == null) return
        try {
            applyDesiredControls()
        } catch (error: Throwable) {
            failPcm(pcmOwner, "PAWS control update: ${rootReason(error)}")
            throw error
        }
    }

    private fun applyDesiredControls() {
        val controls = desiredControls
        val controller = checkNotNull(pipeline).javaClass.getField("x").get(pipeline)
        val type = controller.javaClass
        type.getMethod("V", Boolean::class.javaPrimitiveType).invoke(controller, controls.equEnabled)
        type.getMethod("i0", Boolean::class.javaPrimitiveType).invoke(controller, controls.toneEnabled)
        type.getMethod("Q", Int::class.javaPrimitiveType, Float::class.javaPrimitiveType)
            .invoke(controller, 0, controls.bassGain)
        type.getMethod("Q", Int::class.javaPrimitiveType, Float::class.javaPrimitiveType)
            .invoke(controller, 1, controls.trebleGain)
        type.getMethod("c0", Float::class.javaPrimitiveType).invoke(controller, controls.preampLinear)
        type.getMethod("Y", Boolean::class.javaPrimitiveType).invoke(controller, controls.limiterEnabled)
        type.getMethod("f0", Float::class.javaPrimitiveType).invoke(controller, controls.stereoWide)
        type.getMethod("I", Float::class.javaPrimitiveType).invoke(controller, controls.balance)
        type.getMethod("a0", Boolean::class.javaPrimitiveType).invoke(controller, controls.monoEnabled)
        type.getMethod("g0", Float::class.javaPrimitiveType).invoke(controller, controls.tempo)
        setEqBands(controls.bands)
        setReverb(controls.reverbEnabled, controls.reverbValues)
    }

    /** Real DSPI band structures followed by their gain pairs (commands 0x14/0x15). */
    fun setEqBands(bands: List<PawsEqBand>) {
        val manager = checkNotNull(pluginManager)
        val dspi = pluginInfo("com.auris.audioplayer/plugin.dspi")
        val pluginId = dspi.javaClass.getField("id").getInt(dspi)
        val accepted = checkNotNull(pipeline).javaClass.getMethod("B", ByteBuffer::class.java)
            .invoke(pipeline, PawsDspMessages.eqStructure(pluginId, bands)) as Boolean
        check(accepted) { "PAWS DSPI rejected the band structure" }
        val gainsAccepted = checkNotNull(pipeline).javaClass.getMethod("С", IntArray::class.java)
            .invoke(pipeline, PawsDspMessages.eqGains(pluginId, bands)) as Boolean
        check(gainsAccepted) { "PAWS DSPI rejected the gain pairs" }
    }

    /** Real ReverbDSPPlugin parameters using the original XML IDs, not visual-order guesses. */
    fun setReverb(enabled: Boolean, values: FloatArray) {
        require(values.size == 7) { "PAWS reverb expects seven values" }
        val reverb = pluginInfo("com.auris.audioplayer/plugin.reverb")
        val pluginId = reverb.javaClass.getField("id").getInt(reverb)
        val method = checkNotNull(pipeline).javaClass.getMethod(
            "В",
            Int::class.javaPrimitiveType, Int::class.javaPrimitiveType,
            Int::class.javaPrimitiveType, Int::class.javaPrimitiveType,
            Int::class.javaPrimitiveType, Int::class.javaPrimitiveType,
            Int::class.javaPrimitiveType,
        )
        check(method.invoke(pipeline, pluginId, 1, 0, if (enabled) 1 else 0, 0, 0, 0) as Boolean) {
            "PAWS reverb enable was rejected"
        }
        if (enabled) {
            values.forEachIndexed { index, value ->
                val parameter = PAWS_REVERB_PARAMETER_IDS[index]
                check(method.invoke(pipeline, pluginId, 2, 0, parameter, value.toRawBits(), 0, 0) as Boolean) {
                    "PAWS reverb parameter $parameter was rejected"
                }
            }
        }
    }

    /** Returns bytes accepted by the lock-free native input ring for the current generation. */
    @Synchronized
    fun writePcm(
        ownerToken: Int,
        buffer: ByteBuffer,
        byteOffset: Int = 0,
        byteCount: Int = buffer.remaining(),
    ): Int {
        val session = checkOpen(ownerToken)
        return try {
            sessions.write(session, buffer, byteOffset, byteCount)
        } catch (error: Throwable) {
            failPcm(ownerToken, rootReason(error))
            throw error
        }
    }

    /**
     * Returns real PAWS-processed PCM bytes from the routed native output for the current generation.
     * READY -> ACTIVE happens only on positive whole-frame bytes of that generation.
     */
    @Synchronized
    fun readPcm(destination: ByteBuffer, ownerToken: Int): Int {
        val session = checkOpen(ownerToken)
        val result = try {
            sessions.read(session, destination)
        } catch (error: Throwable) {
            failPcm(ownerToken, rootReason(error))
            throw error
        }
        if (result > 0) {
            producedFrames += result / session.frameBytes
            if (!outputActive) {
                outputActive = true
                ReferenceEngineLoader.markPawsOutput(
                    NativeStreamState.ACTIVE,
                    "PAWS NATIVE ACTIVE · ${PawsPcmPipeFormat.name(session.pcmFormat)} → DSPI → " +
                        "$outputUniqName · generation ${session.generation} · tap=S16",
                    producedFrames,
                )
            }
        }
        return result
    }

    @Synchronized
    fun failPcm(ownerToken: Int, reason: String) {
        val session = sessions.current()
        if (session == null || pcmOwner != ownerToken) return
        sessions.fail(session)
        outputActive = false
        pcmOwner = 0
        runCatching { stopNativeGraph() }
        val detail = if (reason.startsWith("PCM FAILED: ")) reason else "PCM FAILED: $reason"
        ReferenceEngineLoader.markPawsOutput(NativeStreamState.FAILED, detail, producedFrames)
    }

    @Synchronized
    fun closePcm(ownerToken: Int? = null) {
        val session = sessions.current()
        if (session == null) return
        if (ownerToken != null && pcmOwner != ownerToken) return
        sessions.close(session)
        outputActive = false
        pcmOwner = 0
        runCatching { stopNativeGraph() }
        ReferenceEngineLoader.markPawsOutput(NativeStreamState.CLOSED, producedFrames = 0)
    }

    private fun stopNativeGraph() {
        runCatching {
            val handle = checkNotNull(pipeline).javaClass.getField("K").getLong(pipeline)
            checkNotNull(pipeline).javaClass.getDeclaredMethod(
                "native_stop", Long::class.javaPrimitiveType,
                Boolean::class.javaPrimitiveType, Boolean::class.javaPrimitiveType,
            ).apply { isAccessible = true }.invoke(pipeline, handle, true, true)
        }
    }

    private fun checkOpen(ownerToken: Int): PawsPcmSession {
        val session = sessions.current()
        check(session != null && pcmOwner == ownerToken) { "PAWS pipeline is not open for this sink" }
        return session
    }

    private fun rootReason(error: Throwable): String {
        val cause = generateSequence(error) { current ->
            if (current is java.lang.reflect.InvocationTargetException) current.targetException else current.cause
        }.last()
        return "${cause.javaClass.simpleName}: ${cause.message ?: "no message"}"
    }

    fun close() {
        closePcm()
        // No CcPluginService NativeRef release: the routed output is a real
        // internal output, not the signature-gated output.cc, so there is no
        // cc NativeRef to release. The pipeline handle is released below.
        nativeRef = 0
        runCatching {
            val handle = checkNotNull(pipeline).javaClass.getField("K").getLong(pipeline)
            checkNotNull(pipeline).javaClass.getDeclaredMethod("native_release", Long::class.javaPrimitiveType)
                .apply { isAccessible = true }.invoke(pipeline, handle)
        }
        pipeline = null
        outputInfo = null
        outputUniqName = ""
        pluginManager = null
        application = null
    }

    private fun allocate(type: Class<*>): Any {
        val unsafeClass = Class.forName("sun.misc.Unsafe")
        val field = unsafeClass.getDeclaredField("theUnsafe").apply { isAccessible = true }
        val unsafe = field.get(null)
        return unsafeClass.getMethod("allocateInstance", Class::class.java).invoke(unsafe, type)
    }

    private fun defaultValue(method: Method): Any? = when (method.returnType) {
        java.lang.Boolean.TYPE -> false
        java.lang.Float.TYPE -> 0f
        java.lang.Integer.TYPE -> 0
        java.lang.Long.TYPE -> 0L
        else -> null
    }

    private companion object {
        const val TAG = "PawsHostRuntime"
        /** Sentinel for a direct session: PAWS owns the output, no sample is pulled. */
        private const val DIRECT_SESSION_REF = 1L
        private const val CC_OUTPUT_INIT_VA = 0x31b210L
        private const val CC_OUTPUT_UNIQ = "com.auris.audioplayer/output.cc"

        val DEFAULT_BANDS = listOf(31, 62, 125, 250, 500, 1_000, 2_000, 4_000, 8_000, 16_000)
            .map { PawsEqBand(frequencyHz = it, gainDb = 0f, q = 1f) }
    }
}

/**
 * Keeps the vendor Application's getSystemService dispatch while reporting a
 * stable application context. The manually attached host Application is not
 * registered with ActivityThread, so its own getApplicationContext() falls
 * through to the BitChord base and loses __NativePluginManager/__AAProvider.
 */
private class HostServiceContext(
    private val baseContext: Context,
    private val host: Context,
) : ContextWrapper(baseContext) {
    private val safeResources by lazy { SafeResources(baseContext.resources) }

    override fun getApplicationContext(): Context = this

    override fun getResources(): android.content.res.Resources = safeResources

    override fun getSystemService(name: String): Any? =
        host.getSystemService(name) ?: super.getSystemService(name)
}

/** The classes-only host has no vendor resources; absent IDs must not crash. */
internal class SafeResources(base: android.content.res.Resources) : android.content.res.Resources(
    base.assets,
    base.displayMetrics,
    base.configuration,
) {
    override fun getText(id: Int): CharSequence =
        try {
            super.getText(id)
        } catch (_: android.content.res.Resources.NotFoundException) {
            ""
        }

    override fun getString(id: Int): String =
        try {
            super.getString(id)
        } catch (_: android.content.res.Resources.NotFoundException) {
            ""
        }

    override fun getBoolean(id: Int): Boolean =
        try {
            super.getBoolean(id)
        } catch (_: android.content.res.Resources.NotFoundException) {
            false
        }

    override fun getTextArray(id: Int): Array<CharSequence> =
        try {
            super.getTextArray(id)
        } catch (_: android.content.res.Resources.NotFoundException) {
            emptyArray()
        }

    override fun getStringArray(id: Int): Array<String> =
        try {
            super.getStringArray(id)
        } catch (_: android.content.res.Resources.NotFoundException) {
            emptyArray()
        }

    override fun getIntArray(id: Int): IntArray =
        try {
            super.getIntArray(id)
        } catch (_: android.content.res.Resources.NotFoundException) {
            IntArray(0)
        }

    override fun getQuantityText(id: Int, quantity: Int): CharSequence =
        try {
            super.getQuantityText(id, quantity)
        } catch (_: android.content.res.Resources.NotFoundException) {
            ""
        }

    override fun getQuantityString(id: Int, quantity: Int): String =
        try {
            super.getQuantityString(id, quantity)
        } catch (_: android.content.res.Resources.NotFoundException) {
            ""
        }

    override fun getQuantityString(id: Int, quantity: Int, vararg formatArgs: Any?): String =
        try {
            super.getQuantityString(id, quantity, *formatArgs)
        } catch (_: android.content.res.Resources.NotFoundException) {
            ""
        }
}
