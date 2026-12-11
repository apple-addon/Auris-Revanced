package com.music.bitchord.playback.reference

import android.content.Context
import com.music.bitchord.data.settings.AppSettings
import java.io.File
import java.lang.reflect.InvocationTargetException

/**
 * Method names mirror `com.hiby.music.sdk.util.DspUtil` exactly (signatures
 * verified against the decoded host smali and
 * `docs/native_audit/discovered_contracts.json`): `OnDspAdd(String): int`,
 * `OnDspRemove(int): void`, `SetDspInfoInt(int, String, int): void`,
 * `GetDspInfoInt(int, String): int`, `SetDspInfoFloat(int, String, float): void`,
 * `GetDspInfoFloat(int, String): float`, `onLoadPlugin(String): void`,
 * `onUnloadPlugin(String): int`. Tests substitute fakes with these same names.
 */
internal interface HibyDspUtilSurface {
    fun OnDspAdd(module: String): Int
    fun OnDspRemove(index: Int)
    fun SetDspInfoInt(index: Int, key: String, value: Int)
    fun GetDspInfoInt(index: Int, key: String): Int
    fun SetDspInfoFloat(index: Int, key: String, value: Float)
    fun GetDspInfoFloat(index: Int, key: String): Float
    fun onLoadPlugin(path: String)
    fun onUnloadPlugin(path: String): Int
}

/**
 * Method names mirror `com.hiby.music.sdk.SmartAv` exactly:
 * `native_setObjectAttr(String, Object): void`, `getObjectAttr(String): Object`,
 * `native_setIntAttr(String, int): void`, `native_getIntAttr(String): int`,
 * `native_setPeqValue(String, float): void`, `native_setPeqValue(String, int): void`,
 * `native_replayGain(String, String, int): void`.
 */
internal interface HibySmartAvSurface {
    fun native_setObjectAttr(key: String, value: Any)
    fun getObjectAttr(key: String): Any?
    fun native_setIntAttr(key: String, value: Int)
    fun native_getIntAttr(key: String): Int
    fun native_setPeqValue(key: String, value: Float)
    fun native_setPeqValue(key: String, value: Int)
    fun native_replayGain(path: String, type: String, defaultGainDb: Int)
}

/** Reflection adapter used in production; reflection stays confined to setup/control calls, never the PCM writer. */
private class ReflectiveDspUtil(private val target: Any) : HibyDspUtilSurface {
    private fun method(name: String, vararg params: Class<*>) = target.javaClass.getMethod(name, *params)
    override fun OnDspAdd(module: String): Int =
        method("OnDspAdd", String::class.java).invoke(target, module) as Int
    override fun OnDspRemove(index: Int) {
        method("OnDspRemove", Int::class.javaPrimitiveType!!).invoke(target, index)
    }
    override fun SetDspInfoInt(index: Int, key: String, value: Int) {
        method("SetDspInfoInt", Int::class.javaPrimitiveType!!, String::class.java, Int::class.javaPrimitiveType!!)
            .invoke(target, index, key, value)
    }
    override fun GetDspInfoInt(index: Int, key: String): Int =
        method("GetDspInfoInt", Int::class.javaPrimitiveType!!, String::class.java).invoke(target, index, key) as Int
    override fun SetDspInfoFloat(index: Int, key: String, value: Float) {
        method("SetDspInfoFloat", Int::class.javaPrimitiveType!!, String::class.java, Float::class.javaPrimitiveType!!)
            .invoke(target, index, key, value)
    }
    override fun GetDspInfoFloat(index: Int, key: String): Float =
        method("GetDspInfoFloat", Int::class.javaPrimitiveType!!, String::class.java).invoke(target, index, key) as Float
    override fun onLoadPlugin(path: String) {
        method("onLoadPlugin", String::class.java).invoke(target, path)
    }
    override fun onUnloadPlugin(path: String): Int =
        method("onUnloadPlugin", String::class.java).invoke(target, path) as Int
}

private class ReflectiveSmartAv(private val target: Any) : HibySmartAvSurface {
    private fun method(name: String, vararg params: Class<*>) = target.javaClass.getMethod(name, *params)
    override fun native_setObjectAttr(key: String, value: Any) {
        method("native_setObjectAttr", String::class.java, Any::class.java).invoke(target, key, value)
    }
    override fun getObjectAttr(key: String): Any? =
        method("getObjectAttr", String::class.java).invoke(target, key)
    override fun native_setIntAttr(key: String, value: Int) {
        method("native_setIntAttr", String::class.java, Int::class.javaPrimitiveType!!).invoke(target, key, value)
    }
    override fun native_getIntAttr(key: String): Int =
        method("native_getIntAttr", String::class.java).invoke(target, key) as Int
    override fun native_setPeqValue(key: String, value: Float) {
        method("native_setPeqValue", String::class.java, Float::class.javaPrimitiveType!!).invoke(target, key, value)
    }
    override fun native_setPeqValue(key: String, value: Int) {
        method("native_setPeqValue", String::class.java, Int::class.javaPrimitiveType!!).invoke(target, key, value)
    }
    override fun native_replayGain(path: String, type: String, defaultGainDb: Int) {
        method("native_replayGain", String::class.java, String::class.java, Int::class.javaPrimitiveType!!)
            .invoke(target, path, type, defaultGainDb)
    }
}

/** Unwraps reflection wrappers and walks to the root cause for honest error text. */
internal fun hibyRootMessage(error: Throwable): String {
    var current = error
    while (current is InvocationTargetException && current.targetException != null) {
        current = current.targetException
    }
    var root = current
    while (root.cause != null && root.cause !== root) root = root.cause!!
    return "${root.javaClass.simpleName}: ${root.message ?: "no message"}"
}

/** Result of one [HibyHostRuntime.setMseb] pass: module add/remove plus one state per dimension and preamp. */
data class MsebApplyResult(
    val enabled: Boolean,
    val moduleIndex: Int,
    val module: NativeSettingState<Int>?,
    val removal: NativeSettingState<Int>?,
    val dimensions: List<NativeSettingState<Int>>,
    val preamp: NativeSettingState<Float>?,
) {
    val states: List<NativeSettingState<*>>
        get() = listOfNotNull(module, removal) + dimensions + listOfNotNull(preamp)
    val failures: List<NativeSettingState<*>>
        get() = states.filter { it !is NativeSettingState.Verified }
    fun failureText(): String? = failures.takeIf { it.isNotEmpty() }?.joinToString("; ") { it.describe() }
}

class HibyHostRuntime {
    private var loader: ClassLoader? = null
    private var smartAv: HibySmartAvSurface? = null
    private var dspUtil: HibyDspUtilSurface? = null
    private var msebIndex: Int = -1

    constructor(loader: ClassLoader) {
        this.loader = loader
    }

    /** Test hook: fakes implement the same public method names as the native host classes. */
    internal constructor(dspUtil: HibyDspUtilSurface, smartAv: HibySmartAvSurface) {
        this.dspUtil = dspUtil
        this.smartAv = smartAv
    }

    fun initialize(context: Context) {
        val classLoader = loader ?: error("HiBy host class loader missing")
        val configuration = classLoader.loadClass("com.hiby.music.sdk.HibySdkConfiguration")
            .getConstructor(Boolean::class.javaPrimitiveType, Int::class.javaPrimitiveType)
            .newInstance(true, -1)
        classLoader.loadClass("com.hiby.music.sdk.HibyMusicSdk")
            .getMethod("init", Context::class.java, configuration.javaClass)
            .invoke(null, context.applicationContext, configuration)
        smartAv = ReflectiveSmartAv(
            classLoader.loadClass("com.hiby.music.sdk.SmartAv").getMethod("getInstance").invoke(null),
        )
        dspUtil = ReflectiveDspUtil(
            classLoader.loadClass("com.hiby.music.sdk.util.DspUtil").getMethod("getInstance").invoke(null),
        )
    }

    /**
     * Applies the MSEB module. Module add/remove is `OnDspAdd("MSEB")` /
     * `OnDspRemove(index)` only — the audit found no standalone master-enable
     * DspUtil key, so none is invented. Dimension keys are UNPREFIXED DspUtil
     * keys; values clamp to -100..100, preamp (`preamp` float key) to
     * -45..+45 dB. Every write is read back via GetDspInfoInt/GetDspInfoFloat
     * and returned as a [NativeSettingState]; mismatches and failures are
     * returned, never thrown, and never kill playback.
     */
    fun setMseb(enabled: Boolean, values: IntArray, preampDb: Float): MsebApplyResult {
        val dsp = dspUtil
        if (dsp == null) {
            val error = NativeSettingState.Error(MSEB_MODULE, "HiBy DspUtil not initialized")
            return MsebApplyResult(
                enabled = enabled,
                moduleIndex = -1,
                module = if (enabled) error else null,
                removal = if (!enabled) error else null,
                dimensions = MSEB_DSP_KEYS.map { NativeSettingState.Error(it, "HiBy DspUtil not initialized") },
                preamp = NativeSettingState.Error(MSEB_PREAMP_KEY, "HiBy DspUtil not initialized"),
            )
        }
        if (!enabled) {
            val removal: NativeSettingState<Int>? = if (msebIndex >= 0) {
                val removedIndex = msebIndex
                try {
                    dsp.OnDspRemove(removedIndex)
                    msebIndex = -1
                    NativeSettingState.Verified(MSEB_MODULE, removedIndex, removedIndex)
                } catch (error: Throwable) {
                    NativeSettingState.Error(MSEB_MODULE, hibyRootMessage(error))
                }
            } else {
                null
            }
            return MsebApplyResult(
                enabled = false,
                moduleIndex = msebIndex,
                module = null,
                removal = removal,
                dimensions = emptyList(),
                preamp = null,
            )
        }
        if (values.size != MSEB_DSP_KEYS.size) {
            // A short/long array is a caller bug: fail the whole pass with
            // per-key Error states instead of applying a partial MSEB.
            val message = "MSEB needs ${MSEB_DSP_KEYS.size} values, got ${values.size}"
            return MsebApplyResult(
                enabled = true,
                moduleIndex = msebIndex,
                module = null,
                removal = null,
                dimensions = MSEB_DSP_KEYS.map { NativeSettingState.Error(it, message) },
                preamp = NativeSettingState.Error(MSEB_PREAMP_KEY, message),
            )
        }
        var module: NativeSettingState<Int> = NativeSettingState.Verified(MSEB_MODULE, msebIndex, msebIndex)
        if (msebIndex < 0) {
            module = try {
                val index = dsp.OnDspAdd(MSEB_MODULE)
                if (index < 0) {
                    NativeSettingState.Error(MSEB_MODULE, "DspUtil.OnDspAdd($MSEB_MODULE) returned $index")
                } else {
                    msebIndex = index
                    NativeSettingState.Verified(MSEB_MODULE, index, index)
                }
            } catch (error: Throwable) {
                NativeSettingState.Error(MSEB_MODULE, hibyRootMessage(error))
            }
        }
        val dimensions = MSEB_DSP_KEYS.mapIndexed { index, key ->
            val expected = values[index].coerceIn(MSEB_VALUE_MIN, MSEB_VALUE_MAX)
            try {
                dsp.SetDspInfoInt(msebIndex, key, expected)
                val actual = dsp.GetDspInfoInt(msebIndex, key)
                if (actual == expected) {
                    NativeSettingState.Verified(key, expected, actual)
                } else {
                    NativeSettingState.ReadbackMismatch(key, expected, actual)
                }
            } catch (error: Throwable) {
                NativeSettingState.Error(key, hibyRootMessage(error))
            }
        }
        val expectedPreamp = preampDb.coerceIn(MSEB_PREAMP_MIN_DB, MSEB_PREAMP_MAX_DB)
        val preamp: NativeSettingState<Float> = try {
            dsp.SetDspInfoFloat(msebIndex, MSEB_PREAMP_KEY, expectedPreamp)
            val actual = dsp.GetDspInfoFloat(msebIndex, MSEB_PREAMP_KEY)
            if (kotlin.math.abs(actual - expectedPreamp) <= PREAMP_READBACK_TOLERANCE) {
                NativeSettingState.Verified(MSEB_PREAMP_KEY, expectedPreamp, actual)
            } else {
                NativeSettingState.ReadbackMismatch(MSEB_PREAMP_KEY, expectedPreamp, actual)
            }
        } catch (error: Throwable) {
            NativeSettingState.Error(MSEB_PREAMP_KEY, hibyRootMessage(error))
        }
        return MsebApplyResult(
            enabled = true,
            moduleIndex = msebIndex,
            module = module,
            removal = null,
            dimensions = dimensions,
            preamp = preamp,
        )
    }

    /**
     * Applies global PEQ plus every band. The global write uses
     * `peq_global_param_peq` with layout `[enable, preampDb, en_preamp]`
     * (the three-element `peq_global_param` is not used: its ARM64 handler
     * consumes only element 0). Each band is pushed through the typed
     * `native_setPeqValue` overloads in the official apply order
     * index, on, freq, Q, boost, mode, then written as the six-float
     * `peq_param` array `[index, on, frequencyHz, Q, gainDb, filterType]` —
     * Q before gain — and read back via `peq_param<index>`. All results are
     * returned as [NativeSettingState]s; nothing throws on mismatch.
     *
     * [bands] entries are five floats in caller order
     * `[on, frequencyHz, Q, gainDb, filterType]`; the band index is the
     * entry position, clamped to the native metadata range 0..31.
     */
    fun setPeq(enabled: Boolean, preampDb: Float, bands: Array<FloatArray>): PeqApplyResult {
        val av = smartAv
        if (av == null) {
            return PeqApplyResult(
                global = NativeSettingState.Error(HibyPeqContract.GLOBAL_KEY, "HiBy SmartAv not initialized"),
                bands = bands.mapIndexed { index, _ ->
                    NativeSettingState.Error(HibyPeqContract.bandReadbackKey(index), "HiBy SmartAv not initialized")
                },
            )
        }
        val global = setPeqGlobal(enabled, preampDb)
        val bandStates = bands.mapIndexed { index, band -> applyPeqBand(index, band) }
        return PeqApplyResult(global = global, bands = bandStates)
    }

    /** Writes `peq_global_param_peq` = `[enable, preampDb, en_preamp]` and reads it back. */
    fun setPeqGlobal(enabled: Boolean, preampDb: Float): NativeSettingState<FloatArray> {
        val av = smartAv ?: return NativeSettingState.Error(HibyPeqContract.GLOBAL_KEY, "HiBy SmartAv not initialized")
        val enable = if (enabled) 1f else 0f
        val expected = floatArrayOf(
            enable,
            HibyPeqContract.clampPreampDb(preampDb),
            enable, // en_preamp
        )
        return try {
            av.native_setObjectAttr(HibyPeqContract.GLOBAL_KEY, expected)
            val actual = av.getObjectAttr(HibyPeqContract.GLOBAL_KEY) as? FloatArray
            when {
                actual == null -> NativeSettingState.Error(
                    HibyPeqContract.GLOBAL_KEY,
                    "readback returned a non-float object",
                )
                actual.matchesPeqArray(expected) -> NativeSettingState.Verified(HibyPeqContract.GLOBAL_KEY, expected, actual)
                else -> NativeSettingState.ReadbackMismatch(HibyPeqContract.GLOBAL_KEY, expected, actual)
            }
        } catch (error: Throwable) {
            NativeSettingState.Error(HibyPeqContract.GLOBAL_KEY, hibyRootMessage(error))
        }
    }

    /**
     * Applies one band: typed granular setters in official order, then the
     * `peq_param` six-float array, then `peq_param<index>` readback.
     * [band] is `[on, frequencyHz, Q, gainDb, filterType]`.
     */
    fun applyPeqBand(index: Int, band: FloatArray): NativeSettingState<FloatArray> {
        val key = HibyPeqContract.bandReadbackKey(index)
        val av = smartAv ?: return NativeSettingState.Error(key, "HiBy SmartAv not initialized")
        if (index !in HibyPeqContract.INDEX_MIN..HibyPeqContract.INDEX_MAX) {
            return NativeSettingState.Error(key, "band index $index outside native metadata range 0..31")
        }
        if (band.size != 5) {
            return NativeSettingState.Error(key, "band $index needs [on, frequencyHz, Q, gainDb, filterType], got ${band.size} floats")
        }
        val on = band[0]
        val frequencyHz = HibyPeqContract.clampFrequency(band[1])
        val q = HibyPeqContract.clampQ(band[2])
        val gainDb = HibyPeqContract.clampGainDb(band[3])
        val filterType = band[4].toInt()
        if (filterType !in HibyPeqFilterType.entries.map { it.nativeValue } ||
            kotlin.math.abs(band[4] - filterType.toFloat()) > 0.01f
        ) {
            // Only 0 Low Shelf, 1 Peaking, 2 High Shelf are verified; 3..6 are never sent.
            return NativeSettingState.Error(key, "unverified filter type ${band[4]}; only 0..2 are sent to native")
        }
        // Official live-update order: index, on, freq, Q, boost, mode — typed overloads.
        for (name in HibyPeqContract.BAND_APPLY_ORDER) {
            val value: Number = when (name) {
                "index" -> index
                "on" -> if (on >= 0.5f) 1 else 0
                "freq" -> frequencyHz
                "Q" -> q
                "boost" -> gainDb
                "mode" -> filterType
                else -> return NativeSettingState.Error(key, "unknown granular PEQ key $name")
            }
            try {
                if (name in HibyPeqContract.GRANULAR_INT_KEYS) {
                    av.native_setPeqValue(name, value.toInt())
                } else {
                    av.native_setPeqValue(name, value.toFloat())
                }
            } catch (error: Throwable) {
                return NativeSettingState.Error(key, "native_setPeqValue($name) failed: ${hibyRootMessage(error)}")
            }
        }
        // Six-float band array, native order [index, on, frequencyHz, Q, gainDb, filterType].
        val expected = floatArrayOf(index.toFloat(), on, frequencyHz, q, gainDb, filterType.toFloat())
        return try {
            av.native_setObjectAttr(HibyPeqContract.BAND_ARRAY_KEY, expected)
            val actual = av.getObjectAttr(key) as? FloatArray
            when {
                actual == null -> NativeSettingState.Error(key, "readback returned a non-float object")
                actual.matchesPeqArray(expected) -> NativeSettingState.Verified(key, expected, actual)
                else -> NativeSettingState.ReadbackMismatch(key, expected, actual)
            }
        } catch (error: Throwable) {
            NativeSettingState.Error(key, hibyRootMessage(error))
        }
    }

    /**
     * Reads `peq_response` and splits it into two contiguous planes of
     * PEQ_ViewWidth floats (grid first, composite response second). The plane
     * width is not a band count and any even width is accepted; the
     * selected-band curve stays explicitly unsupported.
     */
    fun readPeqResponse(): NativeSettingState<HibyPeqResponse> {
        val av = smartAv ?: return NativeSettingState.Error(HibyPeqContract.RESPONSE_KEY, "HiBy SmartAv not initialized")
        return try {
            parsePeqResponse(av.getObjectAttr(HibyPeqContract.RESPONSE_KEY) as? FloatArray)
        } catch (error: Throwable) {
            NativeSettingState.Error(HibyPeqContract.RESPONSE_KEY, hibyRootMessage(error))
        }
    }

    /**
     * Writes one SmartAv int attribute and reads it back. Returns the state;
     * a mismatch is [NativeSettingState.ReadbackMismatch], a failed call
     * [NativeSettingState.Error] — neither is thrown.
     */
    fun setOutputRule(key: String, value: Int): NativeSettingState<Int> {
        val av = smartAv ?: return NativeSettingState.Error(key, "HiBy SmartAv not initialized")
        return try {
            av.native_setIntAttr(key, value)
            val actual = av.native_getIntAttr(key)
            if (actual == value) {
                NativeSettingState.Verified(key, value, actual)
            } else {
                NativeSettingState.ReadbackMismatch(key, value, actual)
            }
        } catch (error: Throwable) {
            NativeSettingState.Error(key, hibyRootMessage(error))
        }
    }

    /** Reads one SmartAv int attribute; there is no requested value, so success is [NativeSettingState.Verified] of the readback. */
    fun outputRule(key: String): NativeSettingState<Int> {
        val av = smartAv ?: return NativeSettingState.Error(key, "HiBy SmartAv not initialized")
        return try {
            val actual = av.native_getIntAttr(key)
            NativeSettingState.Verified(key, actual, actual)
        } catch (error: Throwable) {
            NativeSettingState.Error(key, hibyRootMessage(error))
        }
    }

    /**
     * Applies the fixed output rules from settings. Returns one state per key;
     * no `check` and no throw — rejections surface as mismatch/error states.
     */
    fun applyOutputRules(): Map<String, NativeSettingState<Int>> = applyOutputRules(
        fixedRateHz = AppSettings.hibyFixedOutputRateHz.value,
        // DoP/raw DSD only toward a USB DAC; other outputs get DSD as PCM.
        dsdModeNativeValue = if (com.music.bitchord.playback.AudioOutputStatus.current.value.routeKind ==
            com.music.bitchord.playback.AudioRouting.Kind.USB
        ) {
            AppSettings.dsdOutputMode.value.nativeValue
        } else {
            com.music.bitchord.playback.audio.drivers.DsdOutputMode.PCM.nativeValue
        },
        usbVolumeLock = AppSettings.hibyUsbVolumeLock.value,
    )

    internal fun applyOutputRules(
        fixedRateHz: Int,
        dsdModeNativeValue: Int,
        usbVolumeLock: Boolean,
    ): Map<String, NativeSettingState<Int>> {
        val rules = linkedMapOf(
            "enable_force_rate" to if (fixedRateHz > 0) 1 else 0,
            "force_rate" to fixedRateHz,
            "dsd_mode" to dsdModeNativeValue,
            "set_hardware_vol" to if (usbVolumeLock) 1 else 0,
            "set_digital_vol" to if (usbVolumeLock) 0 else 1,
            "enable_fade_in" to 1,
            "enable_seamless" to 1,
        )
        return rules.mapValues { (key, value) -> setOutputRule(key, value) }
    }

    fun setReplayGain(path: String, type: String, defaultGainDb: Int): NativeSettingState<Unit> {
        val av = smartAv ?: return NativeSettingState.Error("replayGain", "HiBy SmartAv not initialized")
        return try {
            av.native_replayGain(path, type, defaultGainDb)
            NativeSettingState.Verified("replayGain", Unit, Unit)
        } catch (error: Throwable) {
            NativeSettingState.Error("replayGain", hibyRootMessage(error))
        }
    }

    /**
     * Loads one spatial plugin by its exact symlink path via
     * `DspUtil.onLoadPlugin(String)`. There is no plugin readback in the
     * contract, so [NativeSettingState.Verified] here means only that the
     * native call returned without error — loaded is never claimed from the
     * filename alone.
     */
    fun loadPlugin(path: String): NativeSettingState<Unit> {
        val dsp = dspUtil ?: return NativeSettingState.Error(path, "HiBy DspUtil not initialized")
        return try {
            dsp.onLoadPlugin(path)
            NativeSettingState.Verified(path, Unit, Unit)
        } catch (error: Throwable) {
            NativeSettingState.Error(path, hibyRootMessage(error))
        }
    }

    /** Unloads one spatial plugin via `DspUtil.onUnloadPlugin(String)`; the native return code is kept in the state. */
    fun unloadPlugin(path: String): NativeSettingState<Int> {
        val dsp = dspUtil ?: return NativeSettingState.Error(path, "HiBy DspUtil not initialized")
        return try {
            val code = dsp.onUnloadPlugin(path)
            NativeSettingState.Verified(path, code, code)
        } catch (error: Throwable) {
            NativeSettingState.Error(path, hibyRootMessage(error))
        }
    }

    /** Independent load/unload of a single plugin path. */
    fun setPluginLoaded(path: String, load: Boolean): NativeSettingState<*> =
        if (load) loadPlugin(path) else unloadPlugin(path)

    /** The four verified spatial-plugin symlink paths under [pluginsDir] (`filesDir/Plugins`). */
    fun spatialPluginPaths(pluginsDir: File): List<String> =
        HibyPluginSymlinker.PLUGIN_MAPPINGS.map { mapping -> File(pluginsDir, mapping.linkName).absolutePath }

    /** Loads or unloads each of the four plugin paths independently, returning one state per path. */
    fun applySpatialPlugins(pluginsDir: File, load: Boolean): Map<String, NativeSettingState<*>> =
        spatialPluginPaths(pluginsDir).associateWith { path -> setPluginLoaded(path, load) }

    companion object {
        /** Exact native module name for `DspUtil.OnDspAdd`; no standalone master-enable key exists, so none is used. */
        const val MSEB_MODULE = "MSEB"
        const val MSEB_PREAMP_KEY = "preamp"
        const val MSEB_VALUE_MIN = -100
        const val MSEB_VALUE_MAX = 100
        const val MSEB_PREAMP_MIN_DB = -45f
        const val MSEB_PREAMP_MAX_DB = 45f
        const val PREAMP_READBACK_TOLERANCE = 0.01f

        /**
         * DspUtil module keys — UNPREFIXED, in native dimension order
         * (hiby.mseb.controlSurfaces.DspUtil / docs/hiby_mseb_map.md).
         */
        val MSEB_DSP_KEYS = listOf(
            "master_temp",
            "bass0",
            "bass1",
            "thickness",
            "vocal",
            "female",
            "male_vocal",
            "female_vocal",
            "instruments",
            "air",
        )

        /**
         * SmartAv attribute keys — the separate `mseb_`-prefixed surface;
         * native strips the five-byte prefix before forwarding. Never mixed
         * into DspUtil calls.
         */
        val MSEB_SMART_AV_KEYS = MSEB_DSP_KEYS.map { "mseb_$it" }

        /** Preserved public name; now the unprefixed DspUtil key list. */
        val MSEB_KEYS = MSEB_DSP_KEYS

        /** Output attribute keys applied by [applyOutputRules]. */
        val OUTPUT_RULE_KEYS = listOf(
            "enable_force_rate",
            "force_rate",
            "dsd_mode",
            "set_hardware_vol",
            "set_digital_vol",
            "enable_fade_in",
            "enable_seamless",
        )
    }
}
