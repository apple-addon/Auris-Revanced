package com.music.bitchord.playback.reference

import com.music.bitchord.ui.reference.PeqFilterType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Fakes implement the same public method names as the decoded
 * `com.hiby.music.sdk.util.DspUtil` / `com.hiby.music.sdk.SmartAv` hosts, so
 * the runtime's surface interfaces accept them directly.
 */
private class FakeDspUtil : HibyDspUtilSurface {
    val calls = mutableListOf<String>()
    val setIntKeys = mutableListOf<String>()
    val intWrites = mutableMapOf<String, Int>()
    val intReadbackOverrides = mutableMapOf<String, Int>()
    val floatWrites = mutableMapOf<String, Float>()
    val floatReadbackOverrides = mutableMapOf<String, Float>()
    val loadedPlugins = mutableListOf<String>()
    val unloadedPlugins = mutableListOf<String>()
    var failOnAdd = false
    var failOnSetKey: String? = null
    var failPluginLoadFor: String? = null
    private var nextModuleIndex = 0

    override fun OnDspAdd(module: String): Int {
        calls += "OnDspAdd($module)"
        if (failOnAdd) throw RuntimeException("OnDspAdd failed")
        if (module != "MSEB") return -1
        return nextModuleIndex++
    }

    override fun OnDspRemove(index: Int) {
        calls += "OnDspRemove($index)"
    }

    override fun SetDspInfoInt(index: Int, key: String, value: Int) {
        calls += "SetDspInfoInt($index,$key,$value)"
        setIntKeys += key
        if (failOnSetKey == key) throw RuntimeException("native rejected $key")
        intWrites["$index:$key"] = value
    }

    override fun GetDspInfoInt(index: Int, key: String): Int {
        calls += "GetDspInfoInt($index,$key)"
        return intReadbackOverrides["$index:$key"] ?: intWrites["$index:$key"] ?: 0
    }

    override fun SetDspInfoFloat(index: Int, key: String, value: Float) {
        calls += "SetDspInfoFloat($index,$key,$value)"
        if (failOnSetKey == key) throw RuntimeException("native rejected $key")
        floatWrites["$index:$key"] = value
    }

    override fun GetDspInfoFloat(index: Int, key: String): Float {
        calls += "GetDspInfoFloat($index,$key)"
        return floatReadbackOverrides["$index:$key"] ?: floatWrites["$index:$key"] ?: 0f
    }

    override fun onLoadPlugin(path: String) {
        calls += "onLoadPlugin($path)"
        if (path == failPluginLoadFor) throw RuntimeException("dlopen failed: $path")
        loadedPlugins += path
    }

    override fun onUnloadPlugin(path: String): Int {
        calls += "onUnloadPlugin($path)"
        unloadedPlugins += path
        loadedPlugins.remove(path)
        return 0
    }
}

private class FakeSmartAv : HibySmartAvSurface {
    val calls = mutableListOf<String>()
    val objects = mutableMapOf<String, Any?>()
    val objectReadbackOverrides = mutableMapOf<String, Any?>()
    val intAttrs = mutableMapOf<String, Int>()
    val intReadbackOverrides = mutableMapOf<String, Int>()
    /** Ordered granular PEQ calls as (key, value); value keeps its Int/Float overload type. */
    val peqValueCalls = mutableListOf<Pair<String, Number>>()
    var failOnPeqKey: String? = null
    var failOnSetIntKey: String? = null

    override fun native_setObjectAttr(key: String, value: Any) {
        calls += "native_setObjectAttr($key)"
        objects[key] = value
        if (key == HibyPeqContract.BAND_ARRAY_KEY && value is FloatArray && value.isNotEmpty()) {
            // Indexed readback key format peq_param<index>.
            objects["peq_param${value[0].toInt()}"] = value
        }
    }

    override fun getObjectAttr(key: String): Any? {
        calls += "getObjectAttr($key)"
        return objectReadbackOverrides[key] ?: objects[key]
    }

    override fun native_setIntAttr(key: String, value: Int) {
        calls += "native_setIntAttr($key,$value)"
        if (failOnSetIntKey == key) throw RuntimeException("native rejected $key")
        intAttrs[key] = value
    }

    override fun native_getIntAttr(key: String): Int {
        calls += "native_getIntAttr($key)"
        return intReadbackOverrides[key] ?: intAttrs[key] ?: 0
    }

    override fun native_setPeqValue(key: String, value: Float) {
        calls += "native_setPeqValue($key,$value:F)"
        if (failOnPeqKey == key) throw RuntimeException("native rejected peq $key")
        peqValueCalls += key to value
    }

    override fun native_setPeqValue(key: String, value: Int) {
        calls += "native_setPeqValue($key,$value:I)"
        if (failOnPeqKey == key) throw RuntimeException("native rejected peq $key")
        peqValueCalls += key to value
    }

    override fun native_replayGain(path: String, type: String, defaultGainDb: Int) {
        calls += "native_replayGain($path,$type,$defaultGainDb)"
    }
}

private fun host(dsp: FakeDspUtil = FakeDspUtil(), av: FakeSmartAv = FakeSmartAv()) =
    Triple(HibyHostRuntime(dsp, av), dsp, av)

class HibyMsebWritesTest {
    @Test
    fun `MSEB uses unprefixed DspUtil keys with OnDspAdd MSEB as master module`() {
        val (host, dsp, _) = host()
        val result = host.setMseb(true, IntArray(10) { it * 10 - 40 }, 3.5f)

        assertTrue(dsp.calls.contains("OnDspAdd(MSEB)"))
        // Every DspUtil int write uses an unprefixed dimension key; no invented master key.
        assertEquals(HibyHostRuntime.MSEB_DSP_KEYS.toSet(), dsp.setIntKeys.toSet())
        assertTrue(dsp.setIntKeys.none { it.startsWith("mseb_") })
        assertEquals(3.5f, dsp.floatWrites["0:preamp"]!!)
        assertTrue(result.states.all { it is NativeSettingState.Verified<*> })
        assertEquals(0, result.moduleIndex)
        assertNull(result.failureText())
    }

    @Test
    fun `MSEB disable removes the module via OnDspRemove and writes no keys`() {
        val (host, dsp, _) = host()
        host.setMseb(true, IntArray(10) { 0 }, 0f)
        dsp.calls.clear()

        val result = host.setMseb(false, IntArray(10) { 0 }, 0f)

        assertTrue(dsp.calls.contains("OnDspRemove(0)"))
        assertTrue(dsp.calls.none { it.startsWith("SetDspInfo") })
        assertTrue(result.removal is NativeSettingState.Verified<*>)
        assertTrue(result.dimensions.isEmpty())
    }

    @Test
    fun `MSEB clamps dimensions to -100 to 100 and preamp to -45 to 45`() {
        val (host, dsp, _) = host()
        val result = host.setMseb(true, intArrayOf(250, -250, 0, 0, 0, 0, 0, 0, 0, 101), 100f)

        assertEquals(100, dsp.intWrites["0:master_temp"]!!)
        assertEquals(-100, dsp.intWrites["0:bass0"]!!)
        assertEquals(100, dsp.intWrites["0:air"]!!)
        assertEquals(45f, dsp.floatWrites["0:preamp"]!!)
        assertTrue(result.dimensions[0] is NativeSettingState.Verified<*>)
        val preamp = result.preamp as NativeSettingState.Verified<*>
        assertEquals(45f, preamp.value)

        host.setMseb(true, IntArray(10) { 0 }, -100f)
        assertEquals(-45f, dsp.floatWrites["0:preamp"]!!)
    }

    @Test
    fun `MSEB readback mismatch is returned as state, never thrown`() {
        val (host, dsp, _) = host()
        dsp.intReadbackOverrides["0:bass0"] = 7
        dsp.floatReadbackOverrides["0:preamp"] = -1f

        val result = host.setMseb(true, IntArray(10) { 5 }, 10f)

        val bass = result.dimensions[1]
        assertTrue(bass is NativeSettingState.ReadbackMismatch<*>)
        assertEquals(5, (bass as NativeSettingState.ReadbackMismatch<*>).value)
        assertEquals(7, bass.readback)
        assertTrue(result.preamp is NativeSettingState.ReadbackMismatch<*>)
        assertTrue(result.dimensions.filter { it is NativeSettingState.Verified<*> }.size == 9)
        assertTrue(result.failureText()!!.contains("bass0"))
        assertTrue(result.failureText()!!.contains("MISMATCH"))
    }

    @Test
    fun `MSEB native failure returns Error state, never throws`() {
        val (host, dsp, _) = host()
        dsp.failOnSetKey = "vocal"

        val result = host.setMseb(true, IntArray(10) { 0 }, 0f)

        assertTrue(result.dimensions[4] is NativeSettingState.Error)
        assertTrue(result.failureText()!!.contains("vocal"))
    }

    @Test
    fun `MSEB wrong value count returns per-key errors instead of throwing`() {
        val (host, _, _) = host()
        val result = host.setMseb(true, IntArray(3) { 0 }, 0f)
        assertEquals(10, result.dimensions.size)
        assertTrue(result.dimensions.all { it is NativeSettingState.Error })
    }

    @Test
    fun `MSEB module add failure returns Error and does not throw`() {
        val (host, dsp, _) = host()
        dsp.failOnAdd = true

        val result = host.setMseb(true, IntArray(10) { 0 }, 0f)

        assertTrue(result.module is NativeSettingState.Error)
        assertEquals(-1, result.moduleIndex)
        assertTrue(result.failureText()!!.contains("MSEB"))
    }
}

class HibyPeqWritesTest {
    @Test
    fun `PEQ band array sends Q before gain in native order`() {
        val (host, _, av) = host()
        // Caller order: on, Hz, Q, gain dB, filter. Q=2.5 must land before gain=3.0.
        val result = host.setPeq(true, 0f, arrayOf(floatArrayOf(1f, 1000f, 2.5f, 3f, 1f)))

        val sent = av.objects[HibyPeqContract.BAND_ARRAY_KEY] as FloatArray
        assertEquals(
            listOf(0f, 1f, 1000f, 2.5f, 3f, 1f).toFloatArray().toList(),
            sent.toList(),
        )
        assertEquals(2.5f, sent[3]) // Q
        assertEquals(3f, sent[4]) // gainDb
        assertTrue(result.bands[0] is NativeSettingState.Verified<*>)
        assertNull(result.failureText())
    }

    @Test
    fun `PEQ live update uses typed granular setters in official order index,on,freq,Q,boost,mode`() {
        val (host, _, av) = host()
        host.setPeq(true, 0f, arrayOf(floatArrayOf(1f, 500f, 1.5f, -4f, 2f)))

        assertEquals(
            listOf("index", "on", "freq", "Q", "boost", "mode"),
            av.peqValueCalls.map { it.first },
        )
        val byKey = av.peqValueCalls.toMap()
        assertTrue(byKey["index"] is Int)
        assertTrue(byKey["on"] is Int)
        assertTrue(byKey["mode"] is Int)
        assertTrue(byKey["freq"] is Float)
        assertTrue(byKey["Q"] is Float)
        assertTrue(byKey["boost"] is Float)
        assertEquals(500f, byKey["freq"])
        assertEquals(1.5f, byKey["Q"])
        assertEquals(-4f, byKey["boost"])
        assertEquals(2, byKey["mode"])
        // peq_param_set_* names are command handlers, never called as granular setters.
        assertTrue(av.calls.none { it.contains("peq_param_set_") })
    }

    @Test
    fun `PEQ global uses peq_global_param_peq layout and never the three-element peq_global_param`() {
        val (host, _, av) = host()
        val result = host.setPeq(true, 5f, arrayOf(floatArrayOf(1f, 1000f, 1f, 0f, 1f)))

        val global = av.objects[HibyPeqContract.GLOBAL_KEY] as FloatArray
        // [enable, preampDb clamped to -9..+2, en_preamp]
        assertEquals(listOf(1f, 2f, 1f), global.toList())
        assertFalse(av.objects.containsKey("peq_global_param"))
        assertTrue(result.global is NativeSettingState.Verified<*>)
    }

    @Test
    fun `PEQ band scalars clamp to native ranges`() {
        val (host, _, av) = host()
        host.setPeq(true, 0f, arrayOf(floatArrayOf(1f, 10f, 0.05f, 20f, 1f)))

        val sent = av.objects[HibyPeqContract.BAND_ARRAY_KEY] as FloatArray
        assertEquals(30f, sent[2]) // freq min 30 Hz
        assertEquals(0.2f, sent[3]) // Q min 0.2
        assertEquals(9f, sent[4]) // gain max +9 dB
    }

    @Test
    fun `PEQ filter enum exposes only verified types 0 to 2`() {
        assertEquals(listOf(0, 1, 2), HibyPeqFilterType.entries.map { it.nativeValue })
        assertEquals(HibyPeqFilterType.LOW_SHELF, HibyPeqFilterType.fromNativeValue(0))
        assertEquals(HibyPeqFilterType.PEAK, HibyPeqFilterType.fromNativeValue(1))
        assertEquals(HibyPeqFilterType.HIGH_SHELF, HibyPeqFilterType.fromNativeValue(2))
        assertNull(HibyPeqFilterType.fromNativeValue(3))
        assertNull(HibyPeqFilterType.fromNativeValue(6))
        // Every UI enum entry maps into 0..2; unverified 3..6 are never emitted.
        PeqFilterType.entries.forEach { type ->
            assertTrue(type.toString(), type.toHibyNativeFilterValue() in 0..2)
        }
        assertEquals(0, PeqFilterType.LOW_SHELF.toHibyNativeFilterValue())
        assertEquals(1, PeqFilterType.PEAK.toHibyNativeFilterValue())
        assertEquals(2, PeqFilterType.HIGH_SHELF.toHibyNativeFilterValue())
    }

    @Test
    fun `PEQ rejects unverified filter type 3 to 6 without writing the band array`() {
        val (host, _, av) = host()
        val result = host.applyPeqBand(0, floatArrayOf(1f, 1000f, 1f, 0f, 3f))

        assertTrue(result is NativeSettingState.Error)
        assertFalse(av.objects.containsKey(HibyPeqContract.BAND_ARRAY_KEY))
    }

    @Test
    fun `PEQ band readback mismatch is returned as state, never thrown`() {
        val (host, _, av) = host()
        av.objectReadbackOverrides["peq_param0"] = floatArrayOf(0f, 1f, 1000f, 9f, 0f, 1f)

        val result = host.setPeq(true, 0f, arrayOf(floatArrayOf(1f, 1000f, 1f, 0f, 1f)))

        val band = result.bands[0]
        assertTrue(band is NativeSettingState.ReadbackMismatch<*>)
        val mismatch = band as NativeSettingState.ReadbackMismatch<FloatArray>
        assertEquals(1f, mismatch.value[3]) // Q written
        assertEquals(9f, mismatch.readback[3]) // but Q read back transposed/corrupt
        assertTrue(result.failureText()!!.contains("peq_param0"))
    }

    @Test
    fun `PEQ granular setter failure returns Error, never throws`() {
        val (host, _, av) = host()
        av.failOnPeqKey = "Q"

        val result = host.applyPeqBand(2, floatArrayOf(1f, 1000f, 1f, 0f, 1f))

        assertTrue(result is NativeSettingState.Error)
        assertTrue(result.key == "peq_param2")
    }

    @Test
    fun `peq_response parses as two contiguous planes and width is not a band count`() {
        val width = 200 // not the official 10-band UI count; must not crash or be reinterpreted
        val raw = FloatArray(width * 2) { index -> if (index < width) index.toFloat() else 1000f + index }

        val parsed = parsePeqResponse(raw)

        assertTrue(parsed is NativeSettingState.Verified<*>)
        val response = (parsed as NativeSettingState.Verified<HibyPeqResponse>).value
        assertEquals(width, response.planeWidth)
        assertEquals((0 until width).map { it.toFloat() }, response.grid.toList())
        assertEquals((width until width * 2).map { 1000f + it }, response.response.toList())
        // Composite response only; selected-band curve is explicitly unsupported.
        assertFalse(response.selectedBandCurveSupported)
    }

    @Test
    fun `peq_response malformed payloads are errors, never crashes`() {
        assertTrue(parsePeqResponse(null) is NativeSettingState.Error)
        assertTrue(parsePeqResponse(FloatArray(0)) is NativeSettingState.Error)
        assertTrue(parsePeqResponse(FloatArray(7) { it.toFloat() }) is NativeSettingState.Error)
    }

    @Test
    fun `readPeqResponse reads through SmartAv getObjectAttr`() {
        val (host, _, av) = host()
        av.objects[HibyPeqContract.RESPONSE_KEY] = FloatArray(4) { it * 1f }

        val state = host.readPeqResponse()

        assertTrue(state is NativeSettingState.Verified<*>)
        assertEquals(2, (state as NativeSettingState.Verified<HibyPeqResponse>).value.planeWidth)
        assertTrue(av.calls.contains("getObjectAttr(peq_response)"))
    }
}

class HibyOutputRulesTest {
    @Test
    fun `applyOutputRules writes and reads back all seven keys in order`() {
        val (host, _, av) = host()

        val states = host.applyOutputRules(fixedRateHz = 48_000, dsdModeNativeValue = 2, usbVolumeLock = true)

        assertEquals(HibyHostRuntime.OUTPUT_RULE_KEYS, states.keys.toList())
        assertEquals(1, av.intAttrs["enable_force_rate"])
        assertEquals(48_000, av.intAttrs["force_rate"])
        assertEquals(2, av.intAttrs["dsd_mode"])
        assertEquals(1, av.intAttrs["set_hardware_vol"])
        assertEquals(0, av.intAttrs["set_digital_vol"])
        assertEquals(1, av.intAttrs["enable_fade_in"])
        assertEquals(1, av.intAttrs["enable_seamless"])
        assertTrue(states.values.all { it is NativeSettingState.Verified<*> })
    }

    @Test
    fun `output rule readback mismatch is returned as state, never thrown`() {
        val (host, _, av) = host()
        av.intReadbackOverrides["force_rate"] = 44_100

        val state = host.setOutputRule("force_rate", 48_000)

        assertTrue(state is NativeSettingState.ReadbackMismatch<*>)
        assertEquals(48_000, (state as NativeSettingState.ReadbackMismatch<*>).value)
        assertEquals(44_100, state.readback)
        assertEquals("force_rate=48000 readback=44100 MISMATCH", state.describe())
    }

    @Test
    fun `output rule native failure returns Error and other keys still apply`() {
        val (host, _, av) = host()
        av.failOnSetIntKey = "dsd_mode"

        val states = host.applyOutputRules(fixedRateHz = 0, dsdModeNativeValue = 4, usbVolumeLock = false)

        assertTrue(states["dsd_mode"] is NativeSettingState.Error)
        assertTrue(states["force_rate"] is NativeSettingState.Verified<*>)
        assertTrue(states["enable_force_rate"] is NativeSettingState.Verified<*>)
        assertEquals(0, av.intAttrs["enable_force_rate"])
        assertEquals(1, av.intAttrs["set_digital_vol"])
    }
}

class HibySpatialPluginTest {
    private val pluginsDir = File("/data/user/0/app/files/Plugins")

    @Test
    fun `spatial plugin paths are the four symlink paths`() {
        val (host, _, _) = host()
        val paths = host.spatialPluginPaths(pluginsDir)
        assertEquals(
            listOf(
                "Balance.so",
                "EFOSVirtualizer V1.86.so",
                "EFOSpatializer V1.62.so",
                "Sound Field.so",
            ),
            paths.map { it.substringAfterLast('/') },
        )
        assertTrue(paths.all { it.startsWith(pluginsDir.absolutePath) })
    }

    @Test
    fun `load calls onLoadPlugin once per path and returns Verified states`() {
        val (host, dsp, _) = host()

        val states = host.applySpatialPlugins(pluginsDir, load = true)

        assertEquals(host.spatialPluginPaths(pluginsDir).toSet(), states.keys)
        assertEquals(host.spatialPluginPaths(pluginsDir), dsp.loadedPlugins)
        assertTrue(dsp.calls.count { it.startsWith("onLoadPlugin(") } == 4)
        assertTrue(states.values.all { it is NativeSettingState.Verified<*> })
    }

    @Test
    fun `unload calls onUnloadPlugin per path with independent states`() {
        val (host, dsp, _) = host()
        host.applySpatialPlugins(pluginsDir, load = true)

        val states = host.applySpatialPlugins(pluginsDir, load = false)

        assertEquals(host.spatialPluginPaths(pluginsDir), dsp.unloadedPlugins)
        assertTrue(states.values.all { it is NativeSettingState.Verified<*> })
    }

    @Test
    fun `a rejected plugin path is an Error while the other three still load`() {
        val (host, dsp, _) = host()
        val paths = host.spatialPluginPaths(pluginsDir)
        dsp.failPluginLoadFor = paths[1]

        val states = host.applySpatialPlugins(pluginsDir, load = true)

        assertTrue(states[paths[1]] is NativeSettingState.Error)
        assertTrue(states[paths[0]] is NativeSettingState.Verified<*>)
        assertTrue(states[paths[2]] is NativeSettingState.Verified<*>)
        assertTrue(states[paths[3]] is NativeSettingState.Verified<*>)
        // Loaded is never claimed from the filename alone: only the three
        // native-accepted paths are in the fake's loaded set.
        assertEquals(listOf(paths[0], paths[2], paths[3]), dsp.loadedPlugins)
    }
}
