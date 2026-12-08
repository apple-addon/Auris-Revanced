package com.music.bitchord.playback.reference.paws

import android.content.BroadcastReceiver
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.net.wifi.WifiManager
import android.os.PowerManager
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.audio.ForwardingAudioSink
import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.data.settings.AudioEngineMode
import com.music.bitchord.data.settings.ReferenceEngineMode
import com.music.bitchord.playback.audio.AudioBlock
import com.music.bitchord.playback.audio.AurisDspProcessor
import com.music.bitchord.playback.audio.AurisDspQuantizer
import com.music.bitchord.playback.audio.BitPerfectMixer
import com.music.bitchord.playback.audio.AurisDspResampler
import com.music.bitchord.playback.audio.DspChain
import com.music.bitchord.playback.audio.PcmEncoding
import com.music.bitchord.playback.audio.PrecisionAudioSink
import com.music.bitchord.playback.decoder.RawDsdUac2Packer
import com.decent.usbaudio.ControlTransferPort
import com.decent.usbaudio.DacQuirks
import com.decent.usbaudio.Uac2ClockDescriptors
import com.decent.usbaudio.Uac2DsdDescriptors
import com.decent.usbaudio.Uac2FeatureUnitVolume
import com.decent.usbaudio.UsbAudioDevice
import com.decent.usbaudio.UsbAudioStream
import com.music.bitchord.playback.usb.ExclusiveUsbOutput
import com.music.bitchord.playback.usb.UsbDacMonitor
import com.music.bitchord.playback.reference.ReferenceDiagnostics
import com.music.bitchord.playback.reference.ReferenceEngineLoader
import com.music.bitchord.ui.reference.MsebState
import com.music.bitchord.ui.reference.PowerampEqBand
import com.music.bitchord.ui.reference.PowerampEqDefaults
import com.music.bitchord.ui.reference.PowerampEqState
import com.music.bitchord.ui.reference.PowerampFilterShape
import com.music.bitchord.ui.reference.PowerampCompressorState
import com.music.bitchord.ui.reference.PowerampReverbState
import com.music.bitchord.ui.audiophile.ResamplerPhase
import com.music.bitchord.ui.audiophile.ResamplerSettingsState
import com.music.bitchord.ui.audiophile.ResamplerType
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt
import org.json.JSONArray
import org.json.JSONObject

private const val ACTION = "com.music.bitchord.PAWS_SELFTEST"
private const val TAG = "PawsSelfTest"
private const val RATE = 48_000
private const val CHANNELS = 2

/**
 * Debug-only PAWS measurement rig. Not compiled into release builds.
 *
 * A broadcast opens a real PAWS PCM session, feeds a deterministic signal and
 * writes the S16 tap output plus the exact input to the app's external files
 * directory. tools/verify_all_controls.py launches the scenarios and measures
 * the captured files.
 *
 * adb shell am broadcast -a com.music.bitchord.PAWS_SELFTEST \
 *   -p com.dev.bitchord.revanced --es scenario flat_multisine
 */
class PawsSelfTestReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION) return
        val pending = goAsync()
        val app = context.applicationContext
        val scenario = intent.getStringExtra("scenario") ?: "flat_multisine"
        Thread({
            val started = SystemClock.elapsedRealtime()
            ReferenceDiagnostics.selfTestActive.value = true
            try {
                val result = if (scenario == "usb_permission") {
                    Stage2UsbPermission(app).run(intent)
                } else if (scenario == "usb_descriptors") {
                    Stage2UsbProbe(app).descriptors(intent)
                } else if (scenario == "usb_play" || scenario == "usb_dop") {
                    Stage2UsbProbe(app).play(scenario, intent)
                } else if (scenario == "usb_dsd") {
                    Stage2UsbProbe(app).dsd(intent)
                } else if (scenario == "usb_volume") {
                    Stage2UsbProbe(app).volume(intent)
                } else if (scenario == "usb_processed") {
                    Stage2UsbProcessed(app).run(intent)
                } else if (scenario == "usb_rates") {
                    Stage2UsbProbe(app).rates(intent)
                } else if (scenario == "usb_os_bitperfect") {
                    Stage2OsBitPerfect(app).run(intent)
                } else if (scenario == "usb_soak") {
                    Stage2UsbProbe(app).soak(intent)
                } else if (scenario == "usb_yank") {
                    Stage2UsbProbe(app).yank(intent)
                } else if (scenario.startsWith("live_") || scenario == "toggle10") {
                    Stage1Probe(app).run(scenario, intent)
                } else {
                    PawsSelfTest(app).run(scenario, intent)
                }
                Log.i(TAG, "PASS scenario=$scenario ${result} in ${SystemClock.elapsedRealtime() - started}ms")
            } catch (error: Throwable) {
                Log.e(TAG, "FAIL scenario=$scenario: ${error.javaClass.simpleName}: ${error.message}", error)
            } finally {
                ReferenceDiagnostics.selfTestActive.value = false
                pending.finish()
            }
        }, "PawsSelfTest").start()
    }
}

private class PawsSelfTest(private val context: Context) {

    fun run(scenario: String, intent: Intent): String {
        val spec = buildSpec(scenario, intent)
        val token = intent.getStringExtra("token") ?: ""
        val signal = Signal.build(spec.signalKind, spec.signalSeconds, spec.toneHz)
        val direct = intent.getBooleanExtra("direct", false)
        if (direct) {
            return runDirect(scenario, token, spec, signal)
        }
        ReferenceEngineLoader.ensureLoaded(context, ReferenceEngineMode.POWERAMP)
        val host = ReferenceEngineLoader.pawsHost
            ?: error("PAWS host did not load: ${ReferenceEngineLoader.status.value.paws.detail}")

        val speakerEq = com.music.bitchord.playback.audio.AurisDspProcessor().apply {
            configure(RATE, CHANNELS)
        }
        val processed = com.music.bitchord.playback.audio.AudioBlock(CHANNELS, 960)
        val owner = 0x5E1F0000 + (System.nanoTime() and 0xFFFF).toInt()
        val out = ByteArrayOutputStream(1 shl 21)
        val input = ByteBuffer.allocateDirect(64 * 1024).order(ByteOrder.LITTLE_ENDIAN)
        val read = ByteBuffer.allocateDirect(256 * 1024).order(ByteOrder.LITTLE_ENDIAN)

        host.setControls(spec.controls)
        host.openPcm(RATE, CHANNELS, owner, PawsAbi.PCM_FLOAT32, PawsSinkMode.SINK_TAP)
        try {
            var frame = 0
            val chunkFrames = 960
            var spins = 0
            val started = SystemClock.elapsedRealtime()
            while (frame < signal.frames) {
                val count = minOf(chunkFrames, signal.frames - frame)
                System.arraycopy(
                    signal.samples,
                    frame * CHANNELS,
                    processed.samples,
                    0,
                    count * CHANNELS,
                )
                processed.setFrameCount(count)
                speakerEq.process(processed, spec.eq, spec.mseb)
                input.clear()
                PawsPcmConvert.encodeFloats(
                    processed.samples,
                    0,
                    count * CHANNELS,
                    PawsAbi.PCM_FLOAT32,
                    input,
                )
                val byteCount = input.position()
                input.flip()
                var offset = 0
                while (offset < byteCount) {
                    val accepted = host.writePcm(owner, input, offset, byteCount - offset)
                    if (accepted <= 0) {
                        drain(host, owner, read, out)
                        Thread.sleep(2)
                        if (++spins > 4_000) error("PAWS input ring stalled at frame $frame")
                    } else {
                        offset += accepted
                        spins = 0
                    }
                }
                frame += count
                drain(host, owner, read, out)
                // The vendor input ring is lock-free: feeding it faster than
                // the graph consumes made the ring wrap and drop PCM. Pace at
                // 1x so every sample reaches the DSP, as ExoPlayer does.
                val target = started + frame * 1_000L / RATE
                val now = SystemClock.elapsedRealtime()
                if (now < target) Thread.sleep(target - now)
            }
            // Wait for the graph to consume the ring. The tap normally trails
            // the input by a packet (~150 ms); only accept a real drain.
            val targetBytes = (signal.frames - RATE / 4L) * CHANNELS * 2L
            val idleStart = SystemClock.elapsedRealtime()
            var idleMs = 0L
            while (out.size() < targetBytes && SystemClock.elapsedRealtime() - idleStart < 20_000) {
                val before = out.size()
                drain(host, owner, read, out)
                if (out.size() == before) {
                    Thread.sleep(10)
                    idleMs += 10
                    if (idleMs > 3_000) break
                } else {
                    idleMs = 0
                }
            }
            drain(host, owner, read, out)
        } finally {
            host.closePcm(owner)
        }

        val directory = File(context.getExternalFilesDir(null), "paws_selftest").apply { mkdirs() }
        File(directory, "${scenario}_in.raw").writeBytes(signal.s16())
        File(directory, "${scenario}_out.raw").writeBytes(out.toByteArray())
        File(directory, "${scenario}.json").writeText(spec.metadata(scenario, signal.frames, out.size(), token))
        File(directory, "done.txt").writeText("$scenario $token ${System.currentTimeMillis()}\n")
        return "inputFrames=${signal.frames} outputBytes=${out.size()}"
    }

    /** Captures the exact float32 output of libaurisdsp, without the PAWS S16 tap. */
    private fun runDirect(
        scenario: String,
        token: String,
        spec: Spec,
        signal: Signal,
    ): String {
        val processor = com.music.bitchord.playback.audio.AurisDspProcessor().apply {
            configure(RATE, CHANNELS)
        }
        val block = com.music.bitchord.playback.audio.AudioBlock(CHANNELS, 960)
        val floatBytes = ByteArrayOutputStream(signal.frames * CHANNELS * 4)
        val buffer = ByteBuffer.allocate(signal.frames.coerceAtMost(960) * CHANNELS * 4)
            .order(ByteOrder.LITTLE_ENDIAN)
        var frame = 0
        while (frame < signal.frames) {
            val count = minOf(960, signal.frames - frame)
            System.arraycopy(signal.samples, frame * CHANNELS, block.samples, 0, count * CHANNELS)
            block.setFrameCount(count)
            processor.process(block, spec.eq, spec.mseb)
            buffer.clear()
            for (index in 0 until count * CHANNELS) buffer.putFloat(block.samples[index])
            floatBytes.write(buffer.array(), 0, buffer.position())
            frame += count
        }
        val directory = File(context.getExternalFilesDir(null), "paws_selftest").apply { mkdirs() }
        File(directory, "${scenario}_in.raw").writeBytes(signal.s16())
        File(directory, "${scenario}_out.raw").writeBytes(floatBytes.toByteArray())
        File(directory, "${scenario}.json").writeText(
            spec.metadata(scenario, signal.frames, floatBytes.size(), token, "float32le"),
        )
        File(directory, "done.txt").writeText("$scenario $token ${System.currentTimeMillis()}\n")
        return "directFrames=${signal.frames} outputBytes=${floatBytes.size()}"
    }

    private fun drain(
        host: PawsHostRuntime,
        owner: Int,
        buffer: ByteBuffer,
        out: ByteArrayOutputStream,
    ) {
        while (true) {
            buffer.clear()
            val count = host.readPcm(buffer, owner)
            if (count <= 0) return
            buffer.position(0)
            val bytes = ByteArray(count)
            buffer.get(bytes, 0, count)
            out.write(bytes, 0, count)
        }
    }

    private fun buildSpec(scenario: String, intent: Intent): Spec {
        val flatBands = List(10) { index ->
            PowerampEqBand(
                frequencyHz = listOf(31f, 62f, 125f, 250f, 500f, 1_000f, 2_000f, 4_000f, 8_000f, 16_000f)[index],
            )
        }
        val offEq = PowerampEqState(equEnabled = false, toneEnabled = false, bands = flatBands)
        val offMseb = MsebState(enabled = false)
        var eq = offEq
        var mseb = offMseb
        var preampLinearOverride: Float? = null
        var tone = false
        var bass = 0f
        var treble = 0f
        var limiter = false
        var balance = 0f
        var stereo = 0f
        var mono = false
        var tempo = 1f
        var reverb = PowerampReverbState()
        var signalKind = "multisine"
        var signalSeconds = 4.0
        var toneHz = 0.0

        when (scenario) {
            "flat_multisine" -> Unit
            "flat_preamp" -> {
                val db = intent.getFloatExtra("db", 0.0f).coerceIn(-24f, 24f)
                eq = PowerampEqState(
                    equEnabled = true,
                    toneEnabled = false,
                    preampDb = db,
                    bands = flatBands,
                )
            }
            "poweramp_band" -> {
                val index = intent.getIntExtra("band", 4).coerceIn(0, 63)
                val gain = intent.getFloatExtra("gain", 6.0f).toDouble().toFloat()
                val count = intent.getIntExtra("bands", 10).coerceIn(5, 64)
                val filterHz = intent.getFloatExtra("freq", 0.0f).toDouble()
                // The probe tone defaults to the band's own frequency; "tone"
                // measures any other point on the curve, e.g. a shelf's slope.
                toneHz = intent.getFloatExtra("tone", filterHz.toFloat()).toDouble()
                val bands = List(count) { bandIndex ->
                    PowerampEqBand(
                        frequencyHz = if (bandIndex == index && filterHz > 0.0) {
                            filterHz.toFloat()
                        } else {
                            bandFrequency(bandIndex, count)
                        },
                        gainDb = if (bandIndex == index) gain else 0f,
                        q = if (bandIndex == index) {
                            intent.getFloatExtra("q", 1.0f).toDouble().toFloat()
                        } else {
                            1f
                        },
                        enabled = true,
                        shape = if (bandIndex == index) {
                            shapeOf(intent.getStringExtra("shape"))
                        } else {
                            com.music.bitchord.ui.reference.PowerampFilterShape.PEAK
                        },
                    )
                }
                if (toneHz > 0.0) {
                    signalKind = "toneAt"
                    signalSeconds = 2.0
                }
                eq = PowerampEqState(
                    equEnabled = true,
                    toneEnabled = false,
                    parametricMode = intent.getBooleanExtra("parametric", false),
                    bands = bands,
                )
            }
            "mseb_preamp" -> {
                val db = intent.getFloatExtra("db", 0.0f).coerceIn(-24f, 24f)
                mseb = MsebState(
                    enabled = true,
                    preampDb = db,
                    values = List(10) { 0f },
                )
                signalKind = "toneAt"
                toneHz = intent.getFloatExtra("freq", 1000.0f).toDouble()
                signalSeconds = 2.0
            }
            "mseb_slider" -> {
                val index = intent.getIntExtra("index", 0).coerceIn(0, 9)
                val value = intent.getIntExtra("value", 100).toFloat().coerceIn(-100f, 100f)
                mseb = MsebState(
                    enabled = true,
                    values = List(10) { if (it == index) value else 0f },
                )
                toneHz = intent.getFloatExtra("freq", 0.0f).toDouble()
                if (index == 8) {
                    signalKind = "impulse"
                    signalSeconds = 3.0
                } else if (toneHz > 0.0) {
                    signalKind = "toneAt"
                    signalSeconds = 2.0
                }
            }
            "tone" -> {
                tone = true
                bass = intent.getFloatExtra("bass", 0.0f).toDouble().toFloat().coerceIn(0f, 1f)
                treble = intent.getFloatExtra("treble", 0.0f).toDouble().toFloat().coerceIn(0f, 1f)
                val at = intent.getFloatExtra("freq", 0.0f).toDouble()
                if (at > 0.0) {
                    toneHz = at
                    signalKind = "toneAt"
                    signalSeconds = 2.0
                }
            }
            "balance" -> {
                balance = intent.getFloatExtra("balance", 0.0f).toDouble().toFloat().coerceIn(-1f, 1f)
                signalKind = "stereo"
                signalSeconds = 2.0
            }
            "stereo" -> {
                stereo = intent.getFloatExtra("stereo", 0.0f).toDouble().toFloat().coerceIn(0f, 1f)
                signalKind = "stereo"
                signalSeconds = 2.0
            }
            "mono" -> {
                mono = intent.getBooleanExtra("mono", true)
                signalKind = "stereo"
                signalSeconds = 2.0
            }
            "compressor" -> {
                eq = eq.copy(
                    compressor = com.music.bitchord.ui.reference.PowerampCompressorState(
                        enabled = intent.getBooleanExtra("enabled", true),
                        thresholdDb = -20f,
                        ratio = 4f,
                        attackMs = 5f,
                        releaseMs = 100f,
                        kneeDb = 0f,
                        makeupDb = 0f,
                    ),
                )
                signalKind = "hot"
                signalSeconds = 2.0
            }
            "limiter" -> {
                limiter = intent.getBooleanExtra("limiter", true)
                signalKind = "hot"
                signalSeconds = 2.0
            }
            "reverb" -> {
                reverb = PowerampReverbState(
                    enabled = true,
                    size = intent.getFloatExtra("size", 0.6f).toDouble().toFloat(),
                    damp = intent.getFloatExtra("damp", 0.4f).toDouble().toFloat(),
                    filter = intent.getFloatExtra("filter", 0.5f).toDouble().toFloat(),
                    fade = intent.getFloatExtra("fade", 0.5f).toDouble().toFloat(),
                    preDelay = intent.getFloatExtra("preDelay", 0.2f).toDouble().toFloat(),
                    preDelayMix = intent.getFloatExtra("preDelayMix", 0.4f).toDouble().toFloat(),
                    mix = intent.getFloatExtra("mix", 0.5f).toDouble().toFloat(),
                )
                signalKind = "impulse"
                signalSeconds = 3.0
            }
            "tempo" -> {
                tempo = intent.getFloatExtra("tempo", 1.0f).toDouble().toFloat().coerceIn(0.5f, 3f)
                signalKind = "tone"
                signalSeconds = 3.0
            }
            else -> error("unknown scenario $scenario")
        }

        eq = eq.copy(
            toneEnabled = tone,
            bassGain = bass,
            trebleGain = treble,
            limiterEnabled = limiter,
            balance = balance,
            stereoWidth = stereo,
            monoEnabled = mono,
            tempo = tempo,
            reverb = reverb,
        )
        val preampLinear = preampLinearOverride ?: 1f
        // Production keeps PAWS' DSPI EQ flat on the speaker: the app-side
        // exact cascade has already applied Poweramp/MSEB/PEQ. Tone and the
        // remaining PAWS stages stay native.
        val controls = PawsControlState(
            bands = listOf(
                PawsEqBand(
                    frequencyHz = 1_000,
                    gainDb = 0f,
                    q = 1f,
                    type = 2,
                    enabled = false,
                    parametric = false,
                ),
            ),
            preampLinear = 1f,
            equEnabled = false,
            // Tone is app-side now; keep PAWS' own tone stage neutral.
            toneEnabled = false,
            limiterEnabled = eq.limiterEnabled,
            bassGain = 0f,
            trebleGain = 0f,
            stereoWide = eq.stereoWidth,
            balance = eq.balance,
            monoEnabled = eq.monoEnabled,
            tempo = eq.tempo,
            reverbEnabled = eq.reverb.enabled,
            reverbValues = floatArrayOf(
                eq.reverb.damp,
                eq.reverb.filter,
                eq.reverb.fade,
                eq.reverb.preDelay,
                eq.reverb.preDelayMix,
                eq.reverb.size,
                eq.reverb.mix,
            ),
        )
        return Spec(scenario, eq, mseb, controls, preampLinear, signalKind, signalSeconds, toneHz)
    }

    private fun shapeOf(name: String?): PowerampFilterShape = when (name) {
        "low_shelf" -> PowerampFilterShape.LOW_SHELF
        "high_shelf" -> PowerampFilterShape.HIGH_SHELF
        "low_pass" -> PowerampFilterShape.LOW_PASS
        "high_pass" -> PowerampFilterShape.HIGH_PASS
        "notch" -> PowerampFilterShape.NOTCH
        "band_pass" -> PowerampFilterShape.BAND_PASS
        else -> PowerampFilterShape.PEAK
    }

    private fun bandFrequency(index: Int, count: Int): Float {
        val fraction = index.toDouble() / (count - 1)
        return (20.0 * (20_000.0 / 20.0).pow(fraction)).toFloat()
    }

    private data class Spec(
        val name: String,
        val eq: PowerampEqState,
        val mseb: MsebState,
        val controls: PawsControlState,
        val preampLinear: Float,
        val signalKind: String,
        val signalSeconds: Double,
        val toneHz: Double,
    ) {
        fun metadata(
            scenario: String,
            inputFrames: Int,
            outputBytes: Int,
            token: String,
            outputEncoding: String = "s16le",
        ): String {
            val json = JSONObject()
                .put("scenario", scenario)
                .put("token", token)
                .put("sampleRate", RATE)
                .put("channels", CHANNELS)
                .put("inputFrames", inputFrames)
                .put("outputBytes", outputBytes)
                .put("inputEncoding", "s16le")
                .put("outputEncoding", outputEncoding)
                .put("preampLinear", preampLinear.toDouble())
                // The exact native cascade no longer applies static headroom.
                // User preamp is part of the requested effect, not a
                // normalization term, so response/gain measurements start at
                // unity.
                .put("appPreamp", 1.0)
                .put("signalKind", signalKind)
                .put("toneHz", toneHz)
                .put("equEnabled", controls.equEnabled)
                .put("toneEnabled", controls.toneEnabled)
                .put("limiterEnabled", controls.limiterEnabled)
                .put("bassGain", controls.bassGain.toDouble())
                .put("trebleGain", controls.trebleGain.toDouble())
                .put("stereoWide", controls.stereoWide.toDouble())
                .put("balance", controls.balance.toDouble())
                .put("mono", controls.monoEnabled)
                .put("tempo", controls.tempo.toDouble())
                .put("reverbEnabled", controls.reverbEnabled)
            val bands = JSONArray()
            controls.bands.forEach { band ->
                bands.put(
                    JSONObject()
                        .put("frequencyHz", band.frequencyHz)
                        .put("gainDb", band.gainDb.toDouble())
                        .put("q", band.q.toDouble())
                        .put("type", band.type)
                        .put("enabled", band.enabled),
                )
            }
            json.put("bands", bands)
            val reverb = JSONArray()
            controls.reverbValues.forEach { reverb.put(it.toDouble()) }
            json.put("reverbValues", reverb)
            return json.toString(2)
        }
    }
}

private class Signal(
    val samples: FloatArray,
    val frames: Int,
) {
    fun s16(): ByteArray {
        val out = ByteBuffer.allocate(samples.size * 2).order(ByteOrder.LITTLE_ENDIAN)
        for (sample in samples) {
            out.putShort((sample.coerceIn(-1f, 1f) * 32767f).roundToInt().toShort())
        }
        return out.array()
    }

    companion object {
        fun build(kind: String, seconds: Double, toneHz: Double = 0.0): Signal {
            val bodyFrames = (seconds * RATE).roundToInt()
            return when (kind) {
                "multisine" -> multisine(bodyFrames)
                "stereo" -> twoTone(bodyFrames)
                "hot" -> sine(bodyFrames, 1_000.0, 1.4f, both = true)
                "tone" -> sine(bodyFrames, 1_000.0, 0.2f, both = true)
                "toneAt" -> sine(bodyFrames, toneHz.coerceIn(22.0, 20_000.0), 0.1f, both = true)
                "impulse" -> impulse(bodyFrames)
                else -> error("unknown signal $kind")
            }
        }

        /** 24 log-spaced tones quantized to 0.25 Hz so a 4 s rectangular FFT is exact. */
        fun multisine(bodyFrames: Int): Signal {
            val lead = (0.8 * RATE).roundToInt()
            val tail = (0.8 * RATE).roundToInt()
            val total = lead + bodyFrames + tail
            val samples = FloatArray(total * CHANNELS)
            val frequencies = DoubleArray(24) { index ->
                val fraction = index.toDouble() / 23.0
                val raw = 31.0 * (20_000.0 / 31.0).pow(fraction)
                // Round to a bin of the actual analysis window.
                (raw * bodyFrames / RATE).roundToInt().coerceAtLeast(1) * RATE.toDouble() / bodyFrames
            }
            val phases = DoubleArray(24) { index -> (index * 1.61803398875 * 2.0 * PI) % (2.0 * PI) }
            val amplitude = 0.05f
            for (index in 0 until total) {
                if (index < lead || index >= lead + bodyFrames) continue
                val t = (index - lead).toDouble() / RATE
                var value = 0.0
                for (tone in frequencies.indices) {
                    value += sin(2.0 * PI * frequencies[tone] * t + phases[tone])
                }
                val sample = (value * amplitude).toFloat()
                samples[index * 2] = sample
                samples[index * 2 + 1] = sample
            }
            return Signal(samples, total)
        }

        fun twoTone(bodyFrames: Int): Signal {
            val lead = (0.5 * RATE).roundToInt()
            val tail = (0.8 * RATE).roundToInt()
            val total = lead + bodyFrames + tail
            val samples = FloatArray(total * CHANNELS)
            for (index in 0 until total) {
                if (index < lead || index >= lead + bodyFrames) continue
                val t = (index - lead).toDouble() / RATE
                val fadeFrames = (0.01 * RATE).roundToInt().coerceAtMost(bodyFrames / 2)
                val position = index - lead
                val fade = minOf(
                    1.0,
                    position.toDouble() / fadeFrames,
                    (bodyFrames - position).toDouble() / fadeFrames,
                ).coerceIn(0.0, 1.0)
                samples[index * 2] = (0.2 * fade * sin(2.0 * PI * 440.0 * t)).toFloat()
                samples[index * 2 + 1] = (0.2 * fade * sin(2.0 * PI * 1_000.0 * t)).toFloat()
            }
            return Signal(samples, total)
        }

        fun sine(bodyFrames: Int, frequency: Double, amplitude: Float, both: Boolean): Signal {
            val lead = (0.3 * RATE).roundToInt()
            val tail = (0.8 * RATE).roundToInt()
            val total = lead + bodyFrames + tail
            val samples = FloatArray(total * CHANNELS)
            val fadeFrames = (0.005 * RATE).roundToInt().coerceAtMost(bodyFrames / 2)
            for (index in 0 until total) {
                if (index < lead || index >= lead + bodyFrames) continue
                val position = index - lead
                val fade = minOf(
                    1.0,
                    position.toDouble() / fadeFrames,
                    (bodyFrames - position).toDouble() / fadeFrames,
                ).coerceIn(0.0, 1.0)
                val value = (amplitude * fade * sin(2.0 * PI * frequency * position / RATE)).toFloat()
                samples[index * 2] = value
                if (both) samples[index * 2 + 1] = value
            }
            return Signal(samples, total)
        }

        fun impulse(bodyFrames: Int): Signal {
            val lead = (0.4 * RATE).roundToInt()
            val total = lead + bodyFrames + (0.5 * RATE).roundToInt()
            val samples = FloatArray(total * CHANNELS)
            samples[lead * 2] = 0.5f
            samples[lead * 2 + 1] = 0.5f
            return Signal(samples, total)
        }
    }
}

/**
 * Debug-only live-sink probe. It runs the real [PrecisionAudioSink] against a
 * real [DefaultAudioSink]/AudioTrack on the phone speaker, records the exact
 * Float32 output, and reports the AudioTrack rate/encoding and underruns.
 */
@OptIn(UnstableApi::class)
private class Stage1Probe(private val context: Context) {

    private class RecordingSink(delegate: AudioSink) : ForwardingAudioSink(delegate) {
        val recorded = ByteArrayOutputStream(8 shl 20)

        override fun handleBuffer(
            buffer: ByteBuffer,
            presentationTimeUs: Long,
            encodedAccessUnitCount: Int,
        ): Boolean {
            val start = buffer.position()
            val accepted = super.handleBuffer(buffer, presentationTimeUs, encodedAccessUnitCount)
            val end = buffer.position()
            if (end > start) {
                val copy = buffer.duplicate()
                copy.position(start)
                copy.limit(end)
                val bytes = ByteArray(copy.remaining())
                copy.get(bytes)
                synchronized(recorded) { recorded.write(bytes) }
            }
            return accepted
        }
    }

    fun run(scenario: String, intent: Intent): String {
        // AudioTrack's routing listener uses the current looper; the broadcast
        // worker is a plain thread, so give it one before the first buffer.
        if (Looper.myLooper() == null) Looper.prepare()
        val token = intent.getStringExtra("token") ?: ""
        val previousAudio = AppSettings.audiophileAudioState.value
        val previousEq = AppSettings.powerampEqState.value
        val previousMseb = AppSettings.hibyMsebState.value
        val previousMode = AppSettings.audioEngineMode.value
        val recording = RecordingSink(
            DefaultAudioSink.Builder(context).setEnableFloatOutput(true).build(),
        )
        var trackConfig: AudioSink.AudioTrackConfig? = null
        var underruns = 0
        var sinkError: String? = null
        val toggleMarks = ArrayList<Long>()
        val transitionMs = ArrayList<Long>()
        val engineTelemetry = DoubleArray(7)
        try {
            AppSettings.audioEngineMode.value = AudioEngineMode.UNIFIED_MASTER
            val resampler = when (scenario) {
                "live_48" -> ResamplerSettingsState(
                    type = ResamplerType.SOX, targetRateHz = 48_000,
                    cutoffFrequencyPercent = 98f, phase = ResamplerPhase.LINEAR,
                )
                "live_skip" -> ResamplerSettingsState(
                    type = ResamplerType.SOX, targetRateHz = 48_000,
                    cutoffFrequencyPercent = 98f, phase = ResamplerPhase.LINEAR,
                )
                "live_96" -> ResamplerSettingsState(
                    type = ResamplerType.SOX, targetRateHz = 96_000,
                    cutoffFrequencyPercent = 98f, phase = ResamplerPhase.LINEAR,
                )
                else -> ResamplerSettingsState(type = ResamplerType.BYPASS)
            }
            AppSettings.audiophileAudioState.value = previousAudio.copy(resampler = resampler)

            val bands = List(10) { index ->
                PowerampEqBand(
                    frequencyHz = listOf(31f, 62f, 125f, 250f, 500f, 1_000f, 2_000f, 4_000f, 8_000f, 16_000f)[index],
                    gainDb = if (scenario == "live_extended") 50f else if (index == 5) 6f else 0f,
                )
            }
            val baseEq = previousEq.copy(
                equEnabled = true,
                toneEnabled = true,
                bands = bands,
                bassGain = 0.35f,
                trebleGain = 0.25f,
                limiterEnabled = scenario == "live_extended",
                truePeakLimiterEnabled = true,
                extendedRange = scenario == "live_extended",
                reverb = PowerampReverbState(enabled = false),
                compressor = PowerampCompressorState(enabled = false),
            )
            AppSettings.powerampEqState.value = baseEq
            AppSettings.hibyMsebState.value = MsebState(
                enabled = false,
                values = List(10) { if (scenario == "toggle10") 35f else 0f },
            )

            // DefaultAudioSink registers the platform spatializer lazily and
            // needs the main looper for it, exactly as PlaybackService does.
            val main = Handler(Looper.getMainLooper())
            val ready = CountDownLatch(1)
            var sinkRef: PrecisionAudioSink? = null
            main.post {
                try {
                    val chain = DspChain(
                        isolateLegacy = true,
                        audible = { true },
                        speakerOutput = { true },
                    )
                    val sink = PrecisionAudioSink(
                        delegate = recording,
                        dspChain = chain,
                        enableFloatOutput = true,
                        preferredOutputEncodingProvider = { PcmEncoding.PCM_FLOAT },
                        bitPerfect = { false },
                    )
                    sink.setListener(object : AudioSink.Listener {
                        override fun onPositionDiscontinuity() = Unit
                        override fun onUnderrun(
                            bufferSize: Int,
                            byteCount: Long,
                            elapsedSinceLastFeedMs: Long,
                        ) {
                            underruns++
                        }
                        override fun onSkipSilenceEnabledChanged(enabled: Boolean) = Unit
                        override fun onAudioSinkError(error: Exception) {
                            sinkError = "${error.javaClass.simpleName}: ${error.message}"
                        }
                        override fun onAudioTrackInitialized(config: AudioSink.AudioTrackConfig) {
                            trackConfig = config
                        }
                    })
                    val sourceFormat = Format.Builder()
                        .setSampleMimeType(MimeTypes.AUDIO_RAW)
                        .setPcmEncoding(C.ENCODING_PCM_16BIT)
                        .setSampleRate(44_100)
                        .setChannelCount(2)
                        .build()
                    sink.configure(AudioSink.AudioSinkConfig.Builder(sourceFormat).build())
                    sinkRef = sink
                } catch (error: Throwable) {
                    sinkError = "${error.javaClass.simpleName}: ${error.message}"
                } finally {
                    ready.countDown()
                }
            }
            if (!ready.await(10, TimeUnit.SECONDS)) error("sink configure timed out")
            val sink = sinkRef ?: error("sink configure failed: ${sinkError ?: "unknown"}")

            val totalFrames = when (scenario) {
                "toggle10" -> 44_100 * 6
                "live_skip" -> 44_100 * 3 / 2
                else -> 44_100 * 4
            }
            val flushFrame = if (scenario == "live_skip") 44_100 else Int.MAX_VALUE
            var didFlush = false
            val chunkFrames = 512
            val pcm = ByteBuffer.allocateDirect(chunkFrames * 2 * 2)
                .order(ByteOrder.LITTLE_ENDIAN)
            // Prefill 200 ms before the real-time clock starts so AudioTrack
            // does not log a startup underrun while it is being primed.
            val prefillFrames = 44_100 / 5
            var started = 0L
            var pacedBase = 0
            var frame = 0
            var nextToggleFrame = 44_100 / 2
            var toggleCycle = 0
            var pendingToggleAt = 0L
            while (frame < totalFrames) {
                val count = minOf(chunkFrames, totalFrames - frame)
                if (scenario == "toggle10" && frame >= nextToggleFrame && toggleCycle < 10) {
                    val on = toggleCycle % 2 == 0
                    AppSettings.powerampEqState.value = baseEq.copy(
                        equEnabled = on,
                        toneEnabled = on,
                        limiterEnabled = on,
                        monoEnabled = on,
                        reverb = baseEq.reverb.copy(enabled = on),
                        compressor = baseEq.compressor.copy(enabled = on),
                    )
                    AppSettings.hibyMsebState.value =
                        AppSettings.hibyMsebState.value.copy(enabled = on)
                    val toggleAt = SystemClock.elapsedRealtime()
                    toggleMarks += toggleAt - started
                    pendingToggleAt = toggleAt
                    toggleCycle++
                    nextToggleFrame += 44_100 / 2
                }
                if (scenario == "live_skip" && !didFlush && frame >= flushFrame) {
                    sink.flush()
                    didFlush = true
                }
                pcm.clear()
                for (index in 0 until count) {
                    val silent = scenario == "live_skip" && didFlush
                    val value = if (silent) 0 else {
                        (0.1 * sin(2.0 * PI * 1_000.0 * (frame + index) / 44_100.0) *
                            32767.0).roundToInt().toShort()
                    }
                    pcm.putShort(value)
                    pcm.putShort(value)
                }
                pcm.flip()
                val pts = frame * 1_000_000L / 44_100L
                while (!sink.handleBuffer(pcm, pts, 1)) {
                    if (started == 0L && !sink.isEnded) runCatching { sink.play() }
                    Thread.sleep(1)
                }
                if (pendingToggleAt > 0L) {
                    val appliedAt = sink.dspChain.lastConfigAppliedAtMs()
                    if (appliedAt >= pendingToggleAt) {
                        transitionMs += appliedAt - pendingToggleAt
                        pendingToggleAt = 0L
                    }
                }
                frame += count
                if (started == 0L && frame >= prefillFrames) {
                    sink.play()
                    started = SystemClock.elapsedRealtime()
                    pacedBase = frame
                }
                if (started != 0L) {
                    val target = started + (frame - pacedBase) * 1_000L / 44_100L
                    val now = SystemClock.elapsedRealtime()
                    if (now < target) Thread.sleep(target - now)
                }
            }
            runCatching { sink.dspChain.exactEqTelemetry(engineTelemetry) }
            val done = CountDownLatch(1)
            main.post {
                runCatching { sink.pause() }
                runCatching { sink.flush() }
                runCatching { sink.release() }
                done.countDown()
            }
            done.await(5, TimeUnit.SECONDS)
        } finally {
            AppSettings.audiophileAudioState.value = previousAudio
            AppSettings.powerampEqState.value = previousEq
            AppSettings.hibyMsebState.value = previousMseb
            AppSettings.audioEngineMode.value = previousMode
        }

        val directory = File(context.getExternalFilesDir(null), "paws_selftest").apply { mkdirs() }
        val rawBytes = synchronized(recording.recorded) { recording.recorded.toByteArray() }
        File(directory, "${scenario}_sink.raw").writeBytes(rawBytes)
        val json = JSONObject()
            .put("scenario", scenario)
            .put("effectivePreAttenDb", engineTelemetry[4])
            .put("computedHeadroomDb", engineTelemetry[3])
            .put("limiterTruePeak", engineTelemetry[6])
            .put("frames", rawBytes.size / 8)
            .put("outputEncoding", trackConfig?.encoding ?: -1)
            .put("outputSampleRate", trackConfig?.sampleRate ?: -1)
            .put("offload", trackConfig?.offload ?: true)
            .put("tunneling", trackConfig?.tunneling ?: true)
            .put("underruns", underruns)
            .put("sinkError", sinkError ?: "")
            .put("toggles", JSONArray(toggleMarks))
            .put("transitionMs", JSONArray(transitionMs))
            .put("token", token)
        File(directory, "${scenario}.json").writeText(json.toString())
        File(directory, "done.txt").writeText("$scenario $token ${System.currentTimeMillis()}\n")
        Log.i(TAG, "STAGE1 scenario=$scenario $json bytes=${rawBytes.size}")
        return "sinkFrames=${rawBytes.size / 8} rate=${trackConfig?.sampleRate} " +
            "encoding=${trackConfig?.encoding} underruns=$underruns"
    }
}


/** Debug-only helper that triggers the real USB host permission dialog. */
private class Stage2UsbPermission(private val context: Context) {
    fun run(intent: Intent): String {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val monitor = UsbDacMonitor(context, scope)
        try {
            monitor.refresh()
            val before = monitor.state.value.dac
            monitor.requestPermission()
            Thread.sleep(1_500)
            monitor.refresh()
            val dac = monitor.state.value.dac
            val directory = File(context.getExternalFilesDir(null), "paws_selftest").apply { mkdirs() }
            val json = JSONObject()
                .put("name", dac?.name ?: "")
                .put("vendorId", dac?.vendorId ?: -1)
                .put("productId", dac?.productId ?: -1)
                .put("sampleRates", JSONArray(dac?.sampleRatesHz ?: emptyList<Int>()))
                .put("channelCounts", JSONArray(dac?.channelCounts ?: emptyList<Int>()))
                .put("permissionGranted", dac?.usbPermissionGranted ?: false)
                .put("hasUsbPeripheral", dac?.hasUsbPeripheral ?: false)
                .put("beforePermission", before?.usbPermissionGranted ?: false)
                .put("token", intent.getStringExtra("token") ?: "")
            File(directory, "usb_permission.json").writeText(json.toString())
            File(directory, "done.txt").writeText(
                "usb_permission ${intent.getStringExtra("token") ?: ""} ${System.currentTimeMillis()}\n",
            )
            return json.toString()
        } finally {
            monitor.release()
            scope.cancel()
        }
    }
}


/** Debug-only UAC descriptor / clock / Feature Unit dump. */
internal class Stage2UsbProbe(private val context: Context) {
    fun descriptors(intent: Intent): String {
        val usbAudio = UsbAudioDevice.getInstance(context)
        val device = usbAudio.findUsbAudioDevice() ?: error("no USB audio device")
        val info = usbAudio.openDevice(device) ?: error("openDevice failed: ${usbAudio.lastOpenError}")
        try {
            val raw = info.connection.rawDescriptors ?: ByteArray(0)
            val alts = Uac2DsdDescriptors.parse(raw)
            val layout = Uac2ClockDescriptors.parse(raw, info.interfaceId)
            val controlInterface = (0 until device.interfaceCount)
                .map { device.getInterface(it) }
                .firstOrNull { it.interfaceClass == 1 && it.interfaceSubclass == 1 }
                ?.id ?: 0
            val port = ControlTransferPort { requestType, request, value, index, buffer, timeoutMs ->
                info.connection.controlTransfer(
                    requestType, request, value, index, buffer, buffer.size, timeoutMs,
                )
            }
            val feature = Uac2FeatureUnitVolume(port, controlInterface)
            val featureAttached = runCatching { feature.attach(raw) }.getOrDefault(false)
            val quirk = DacQuirks.forDevice(device.vendorId, device.productId)
            val rates = runCatching { usbAudio.querySupportedSampleRates() }.getOrDefault(emptyList())
            val clockRange = runCatching { usbAudio.readClockRangeRaw(info.clockSourceId) }
                .getOrDefault(ByteArray(0))
            val clockRangeHex = clockRange.joinToString("") { "%02x".format(it) }
            val altArray = JSONArray()
            alts.forEach { alt ->
                altArray.put(
                    JSONObject()
                        .put("interface", alt.interfaceNumber)
                        .put("alt", alt.alternateSetting)
                        .put("channels", alt.channels)
                        .put("bSubframeSize", alt.subframeBytes)
                        .put("bBitResolution", alt.bitResolution)
                        .put("rates", JSONArray(alt.sampleRatesHz))
                        .put("minRate", alt.minSampleRateHz)
                        .put("maxRate", alt.maxSampleRateHz)
                        .put("rawDsd", alt.rawDsd)
                        .put("endpointOut", alt.endpointOut)
                        .put("maxPacketSize", alt.maxPacketSize)
                        .put("dataInterval", alt.dataInterval)
                        .put("feedbackEndpoint", alt.feedbackEndpoint ?: -1)
                        .put("feedbackPacketSize", alt.feedbackPacketSize ?: -1)
                        .put("feedbackInterval", alt.feedbackInterval ?: -1)
                        .put("rawFormats", alt.rawFormats),
                )
            }
            val json = JSONObject()
                .put("name", device.productName ?: device.deviceName)
                .put("manufacturer", device.manufacturerName ?: "")
                .put("serial", device.serialNumber ?: "")
                .put("vendorId", device.vendorId)
                .put("productId", device.productId)
                .put("uacVersion", info.uacVersion)
                .put("descriptorFingerprint", info.descriptorFingerprint)
                .put("playbackInterfaceId", info.interfaceId)
                .put("controlInterfaceId", controlInterface)
                .put("endpointOut", info.endpointOutAddress)
                .put("endpointFeedback", info.endpointFeedbackAddress)
                .put("maxPacketSize", info.maxPacketSize)
                .put("dataInterval", info.dataInterval)
                .put("feedbackPacketSize", info.feedbackPacketSize)
                .put("feedbackInterval", info.feedbackInterval)
                .put("altSettingCount", info.altSettingCount)
                .put("clockSourceId", info.clockSourceId)
                .put("bestAltSetting", info.bestAltSetting)
                .put("bestBitDepth", info.bestBitDepth)
                .put("supportedRates", JSONArray(rates))
                .put("clockRangeBytes", clockRange.size)
                .put("clockRangeHex", clockRangeHex)
                .put("clockSources", JSONArray(layout.clockSourceIds))
                .put("clockSelector", layout.clockSelectorId)
                .put("clockSelectorPins", JSONArray(layout.clockSelectorPins))
                .put("playbackTerminalLink", layout.playbackTerminalLink)
                .put("linkedClockSource", layout.linkedClockSourceId)
                .put("featureAttached", featureAttached)
                .put("featureUnitId", feature.featureUnitId)
                .put("featureChannels", JSONArray(feature.channels.toList()))
                .put("featureMinDb", feature.minDb())
                .put("featureMaxDb", feature.maxDb())
                .put("featureResDb", feature.resolutionDb())
                .put("featureCurrentDb", feature.currentDb() ?: JSONObject.NULL)
                .put("featureOriginalDb", feature.originalDb() ?: JSONObject.NULL)
                .put("settleDelayMs", quirk.settleDelayMs)
                .put("altBeforeSetCur", quirk.altBeforeSetCur)
                .put("continuousFeedback", quirk.continuousFeedback)
                .put("implicitFeedback", quirk.implicitFeedback)
                .put("alts", altArray)
                .put("token", intent.getStringExtra("token") ?: "")
            val directory = File(context.getExternalFilesDir(null), "paws_selftest").apply { mkdirs() }
            File(directory, "usb_raw.bin").writeBytes(raw)
            File(directory, "usb_descriptors.json").writeText(json.toString(2))
            File(directory, "done.txt").writeText(
                "usb_descriptors ${intent.getStringExtra("token") ?: ""} ${System.currentTimeMillis()}\n",
            )
            return json.toString()
        } finally {
            usbAudio.closeDevice()
        }
    }

    fun play(scenario: String, intent: Intent): String {
        val rate = intent.getIntExtra("rate", 48_000)
        val bits = intent.getIntExtra("bits", 24)
        val seconds = intent.getIntExtra("seconds", 3).coerceIn(1, 15)
        val dop = scenario == "usb_dop"
        val usbAudio = UsbAudioDevice.getInstance(context)
        val device = usbAudio.findUsbAudioDevice() ?: error("no USB audio device")
        val info = usbAudio.openDevice(device) ?: error("openDevice failed: ${usbAudio.lastOpenError}")
        var stream: UsbAudioStream? = null
        var selectedAlt = 0
        var selectedBits = bits
        var inputPcm: ByteArray? = null
        try {
            if (dop) {
                val dopAlt = usbAudio.findDopAltSetting(rate, 2)
                    ?: error("DAC exposes no 24-bit DoP PCM alt at ${rate}Hz")
                if (!usbAudio.setSampleRate(rate)) error("SET_CUR $rate failed")
                if (!usbAudio.setAltSetting(dopAlt.alternateSetting)) {
                    error("setAltSetting ${dopAlt.alternateSetting} failed")
                }
                Thread.sleep(DacQuirks.forDevice(device.vendorId, device.productId).settleDelayMs.toLong())
                selectedAlt = dopAlt.alternateSetting
                selectedBits = dopAlt.bitResolution
                stream = UsbAudioStream(
                    info.fd, info.interfaceId, info.endpointOutAddress, info.endpointFeedbackAddress,
                    rate, 2, dopAlt.bitResolution, info.maxPacketSize, info.dataInterval,
                    info.feedbackPacketSize, info.feedbackInterval,
                    continuousFeedback = true,
                ).also {
                    it.configureAudioThread()
                    it.setContinuousFeedback(true)
                    if (!it.isReady) error("DoP stream not ready")
                    it.start()
                }
                val frames = rate * seconds
                val pcm = doPsilence(frames)
                inputPcm = pcm
                stream.writeRaw(pcm, 0x15)
                Thread.sleep(250)
            } else {
                val alt = usbAudio.findAltSetting(bits, rate, 2)
                    ?: error("no USB alt carries 2ch ${bits}-bit at ${rate}Hz")
                selectedAlt = alt.first
                selectedBits = alt.second
                if (!usbAudio.setSampleRate(rate)) error("SET_CUR $rate failed")
                if (!usbAudio.setAltSetting(alt.first)) error("setAltSetting ${alt.first} failed")
                val quirk = DacQuirks.forDevice(device.vendorId, device.productId)
                Thread.sleep(quirk.settleDelayMs.toLong())
                stream = UsbAudioStream(
                    info.fd, info.interfaceId, info.endpointOutAddress, info.endpointFeedbackAddress,
                    rate, 2, alt.second, info.maxPacketSize, info.dataInterval,
                    info.feedbackPacketSize, info.feedbackInterval,
                    settleDelayMs = quirk.settleDelayMs,
                    continuousFeedback = true,
                ).also {
                    it.configureAudioThread()
                    it.setContinuousFeedback(true)
                    if (!it.isReady) error("PCM stream not ready")
                    it.start()
                }
                val frames = rate * seconds
                val pcm = pcmSine(frames, rate, bits)
                inputPcm = pcm
                var offset = 0
                val chunkFrames = 2048
                while (offset < frames) {
                    val count = minOf(chunkFrames, frames - offset)
                    val bytes = when (bits) {
                        16 -> count * 2 * 2
                        24 -> count * 3 * 2
                        else -> count * 4 * 2
                    }
                    val start = offset * (bytes / count)
                    val end = start + bytes
                    stream.writeRaw(pcm.copyOfRange(start, end), when (bits) {
                        16 -> 0x02
                        24 -> 0x15
                        else -> 0x16
                    })
                    offset += count
                }
                Thread.sleep(250)
            }
            val active = stream ?: error("stream vanished")
            val input = inputPcm ?: error("no input PCM")
            val submittedBytes = active.submittedBytes
            val submittedHash = active.submittedHash
            val covered = submittedBytes.coerceIn(0L, input.size.toLong()).toInt()
            val expectedFnv = fnv1a(input, covered)
            val inputSha = MessageDigest.getInstance("SHA-256").digest(input)
                .joinToString("") { "%02x".format(it) }
            val feedbackHz = active.feedbackRateHz
            val feedbackPpm = if (feedbackHz > 0.0) (feedbackHz / rate - 1.0) * 1_000_000.0 else 0.0
            val json = JSONObject()
                .put("scenario", scenario)
                .put("rate", rate)
                .put("bits", bits)
                .put("seconds", seconds)
                .put("dop", dop)
                .put("alt", selectedAlt)
                .put("wireBits", selectedBits)
                .put("uacVersion", info.uacVersion)
                .put("fingerprint", info.descriptorFingerprint)
                .put("framesWritten", active.framesWritten)
                .put("submittedBytes", submittedBytes)
                .put("inputBytes", input.size)
                .put("inputFnv", expectedFnv)
                .put("submittedFnv", submittedHash)
                .put("hashMatch", expectedFnv == submittedHash)
                .put("inputSha256", inputSha)
                .put("feedbackRateHz", feedbackHz)
                .put("feedbackPpm", feedbackPpm)
                .put("feedbackCount", active.feedbackCount)
                .put("transportStrikes", active.transportStrikes)
                .put("xrunCount", active.xrunCount)
                .put("detached", active.isDetached)
                .put("readbackRate", usbAudio.readSampleRate())
                .put("token", intent.getStringExtra("token") ?: "")
            active.stop()
            active.drainUrbs()
            active.release()
            stream = null
            val directory = File(context.getExternalFilesDir(null), "paws_selftest").apply { mkdirs() }
            File(directory, "${scenario}_${rate}_${bits}.json").writeText(json.toString(2))
            File(directory, "done.txt").writeText(
                "$scenario ${intent.getStringExtra("token") ?: ""} ${System.currentTimeMillis()}\n",
            )
            return json.toString()
        } finally {
            runCatching { stream?.stop() }
            runCatching { stream?.release() }
            usbAudio.closeDevice()
        }
    }

    fun dsd(intent: Intent): String {
        val dsdRate = intent.getIntExtra("dsdRate", 2_822_400)
        val carrier = dsdRate / 32
        val seconds = intent.getIntExtra("seconds", 2).coerceIn(1, 10)
        val usbAudio = UsbAudioDevice.getInstance(context)
        val device = usbAudio.findUsbAudioDevice() ?: error("no USB audio device")
        val info = usbAudio.openDevice(device) ?: error("openDevice failed: ${usbAudio.lastOpenError}")
        var stream: UsbAudioStream? = null
        try {
            val alt = usbAudio.findRawDsdAltSetting(carrier, 2)
                ?: error("no raw-DSD alt at carrier $carrier")
            if (!alt.rawDsd || alt.bitResolution != 32) error("alt4 is not raw 32-bit DSD")
            if (!usbAudio.setSampleRate(carrier)) error("SET_CUR $carrier failed")
            if (!usbAudio.setAltSetting(alt.alternateSetting)) {
                error("setAltSetting ${alt.alternateSetting} failed")
            }
            val quirk = DacQuirks.forDevice(device.vendorId, device.productId)
            Thread.sleep(quirk.settleDelayMs.toLong())
            val active = UsbAudioStream(
                info.fd, info.interfaceId, info.endpointOutAddress, info.endpointFeedbackAddress,
                carrier, 2, 32, info.maxPacketSize, info.dataInterval,
                info.feedbackPacketSize, info.feedbackInterval,
                settleDelayMs = quirk.settleDelayMs, continuousFeedback = true,
            )
            stream = active
            active.configureAudioThread()
            active.setContinuousFeedback(true)
            if (!active.isReady) error("raw DSD stream not ready")
            if (!active.start()) error("raw DSD start failed")
            val frames = carrier * seconds
            val input = dsdInterleaved(frames, dsdRate)
            val wire = RawDsdUac2Packer(2).pack(input)
            active.writeDsd(wire, 32)
            Thread.sleep(250)
            val submitted = active.submittedBytes.coerceIn(0L, wire.size.toLong()).toInt()
            val expected = fnv1a(wire, submitted)
            val json = JSONObject()
                .put("scenario", "usb_dsd")
                .put("dsdRate", dsdRate)
                .put("carrierRate", carrier)
                .put("alt", alt.alternateSetting)
                .put("rawDsd", alt.rawDsd)
                .put("rawFormats", alt.rawFormats)
                .put("wireBits", 32)
                .put("framesWritten", active.framesWritten)
                .put("submittedBytes", active.submittedBytes)
                .put("inputBytes", wire.size)
                .put("inputFnv", expected)
                .put("submittedFnv", active.submittedHash)
                .put("hashMatch", expected == active.submittedHash)
                .put("inputSha256", MessageDigest.getInstance("SHA-256").digest(wire)
                    .joinToString("") { "%02x".format(it) })
                .put("feedbackRateHz", active.feedbackRateHz)
                .put("feedbackPpm", if (active.feedbackRateHz > 0)
                    (active.feedbackRateHz / carrier - 1.0) * 1_000_000.0 else 0.0)
                .put("feedbackCount", active.feedbackCount)
                .put("xrunCount", active.xrunCount)
                .put("transportStrikes", active.transportStrikes)
                .put("detached", active.isDetached)
                .put("readbackRate", usbAudio.readSampleRate())
                .put("token", intent.getStringExtra("token") ?: "")
            active.stop()
            active.drainUrbs()
            active.release()
            stream = null
            val directory = File(context.getExternalFilesDir(null), "paws_selftest").apply { mkdirs() }
            File(directory, "usb_dsd_${dsdRate}.json").writeText(json.toString(2))
            File(directory, "done.txt").writeText(
                "usb_dsd ${intent.getStringExtra("token") ?: ""} ${System.currentTimeMillis()}\n",
            )
            return json.toString()
        } finally {
            runCatching { stream?.stop() }
            runCatching { stream?.release() }
            usbAudio.closeDevice()
        }
    }

    /** Build interleaved DSD bytes in the 4-bytes-per-channel slot layout. */
    private fun dsdInterleaved(frames: Int, dsdRate: Int): ByteArray {
        val bits = frames * 32
        val bytesPerChannel = bits / 8
        val channels = 2
        val perChannel = Array(channels) { ByteArray(bytesPerChannel) }
        val integrators = DoubleArray(channels)
        val frequency = 1_000.0
        for (bitIndex in 0 until bits) {
            val target = sin(2.0 * PI * frequency * bitIndex / dsdRate)
            for (ch in 0 until channels) {
                integrators[ch] += target
                val bit = integrators[ch] >= 0.0
                integrators[ch] -= if (bit) 1.0 else -1.0
                if (bit) {
                    val byteIndex = bitIndex / 8
                    perChannel[ch][byteIndex] =
                        (perChannel[ch][byteIndex].toInt() or (0x80 shr (bitIndex % 8))).toByte()
                }
            }
        }
        val interleaved = ByteArray(frames * channels * 4)
        var destination = 0
        for (frame in 0 until frames) {
            for (slotByte in 0 until 4) {
                for (ch in 0 until channels) {
                    interleaved[destination++] = perChannel[ch][frame * 4 + slotByte]
                }
            }
        }
        return interleaved
    }

    fun yank(intent: Intent): String {
        val rate = 48_000
        val seconds = intent.getIntExtra("seconds", 90).coerceIn(15, 180)
        val session = ExclusiveUsbOutput(context)
        session.setWanted(true)
        session.setListenerLevel(1.0f)
        val format = Format.Builder()
            .setSampleMimeType(MimeTypes.AUDIO_RAW)
            .setPcmEncoding(AudioFormat.ENCODING_PCM_24BIT_PACKED)
            .setSampleRate(rate)
            .setChannelCount(2)
            .build()
        val events = JSONArray()
        val chunk = pcmSine(rate / 10, rate, 24)
        val monitorScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val monitor = UsbDacMonitor(context, monitorScope)
        var askedPermission = false
        val started = SystemClock.elapsedRealtime()
        var recovered = false
        var detachedAt = 0L
        var previousAlive = false
        var detachedHandled = false
        var fed = 0L
        val manager = context.getSystemService(Context.USB_SERVICE) as android.hardware.usb.UsbManager
        try {
            if (!session.configure(format, bitDepthHint = 24)) {
                error("initial configure: ${session.lastFailureReason}")
            }
            val deadline = started + seconds * 1_000L
            while (SystemClock.elapsedRealtime() < deadline) {
                val alive = session.isStreamAlive()
                if (alive != previousAlive) {
                    events.put(
                        JSONObject()
                            .put("ms", SystemClock.elapsedRealtime() - started)
                            .put("alive", alive)
                            .put("active", session.isActive())
                            .put("rate", session.currentRateHz())
                            .put("failure", session.lastFailureReason ?: ""),
                    )
                    if (!alive) detachedAt = SystemClock.elapsedRealtime()
                    previousAlive = alive
                }
                if (!alive) {
                    // A physical yank leaves the old fd dead. Close it once,
                    // then wait for a replugged device with a fresh grant;
                    // resetting every retry only floods logcat.
                    if (!detachedHandled) {
                        session.reset()
                        detachedHandled = true
                    }
                    val device = manager.deviceList.values.firstOrNull { dev ->
                        (0 until dev.interfaceCount).any {
                            dev.getInterface(it).interfaceClass ==
                                android.hardware.usb.UsbConstants.USB_CLASS_AUDIO
                        }
                    }
                    if (device != null && !manager.hasPermission(device) && !askedPermission) {
                        askedPermission = true
                        monitor.requestPermission()
                    }
                    if (device != null && manager.hasPermission(device) &&
                        session.configure(format, bitDepthHint = 24)
                    ) {
                        recovered = true
                        detachedHandled = false
                        events.put(
                            JSONObject()
                                .put("ms", SystemClock.elapsedRealtime() - started)
                                .put("alive", true)
                                .put("active", true)
                                .put("rate", session.currentRateHz())
                                .put("failure", ""),
                        )
                    }
                    Thread.sleep(500)
                    continue
                }
                if (session.write(ByteBuffer.wrap(chunk), fed * 1_000_000L / rate, false)) {
                    fed += chunk.size / 6
                }
                Thread.sleep(80)
            }
            val json = JSONObject()
                .put("scenario", "usb_yank")
                .put("rate", rate)
                .put("recovered", recovered)
                .put("framesWritten", session.framesWritten())
                .put("feedbackRateHz", session.feedbackRateHz())
                .put("xrunCount", session.xrunCount())
                .put("transportStrikes", session.transportStrikes())
                .put("detachedAtMs", if (detachedAt > 0) detachedAt - started else -1)
                .put("events", events)
                .put("token", intent.getStringExtra("token") ?: "")
            val directory = File(context.getExternalFilesDir(null), "paws_selftest").apply { mkdirs() }
            File(directory, "usb_yank.json").writeText(json.toString(2))
            File(directory, "done.txt").writeText(
                "usb_yank ${intent.getStringExtra("token") ?: ""} ${System.currentTimeMillis()}\n",
            )
            return json.toString()
        } finally {
            runCatching { session.reset() }
            runCatching { session.release() }
            runCatching { monitor.release() }
            monitorScope.cancel()
        }
    }

    fun soak(intent: Intent): String {
        val seconds = intent.getIntExtra("seconds", 600).coerceIn(30, 900)
        val rate = 48_000
        val power = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
        val wifi = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
        val wake = power?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "Auris:Stage2Soak")?.apply {
            setReferenceCounted(false)
            acquire(seconds * 1_000L + 120_000L)
        }
        val wifiLock = wifi?.createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF, "Auris:Stage2Soak")?.apply {
            setReferenceCounted(false)
            acquire()
        }
        val usbAudio = UsbAudioDevice.getInstance(context)
        var stream: UsbAudioStream? = null
        try {
            val device = usbAudio.findUsbAudioDevice() ?: error("no USB audio device")
            val info = usbAudio.openDevice(device) ?: error("openDevice failed: ${usbAudio.lastOpenError}")
            val alt = usbAudio.findAltSetting(24, rate, 2) ?: error("no 24-bit alt at $rate")
            if (!usbAudio.setSampleRate(rate)) error("SET_CUR $rate failed")
            if (!usbAudio.setAltSetting(alt.first)) error("setAltSetting failed")
            val quirk = DacQuirks.forDevice(device.vendorId, device.productId)
            Thread.sleep(quirk.settleDelayMs.toLong())
            val active = UsbAudioStream(
                info.fd, info.interfaceId, info.endpointOutAddress, info.endpointFeedbackAddress,
                rate, 2, alt.second, info.maxPacketSize, info.dataInterval,
                info.feedbackPacketSize, info.feedbackInterval,
                settleDelayMs = quirk.settleDelayMs, continuousFeedback = true,
            )
            stream = active
            active.configureAudioThread()
            active.setContinuousFeedback(true)
            if (!active.isReady) error("stream not ready")
            if (!active.start()) error("start failed")
            val chunk = pcmSine(rate, rate, 24)
            val samples = JSONArray()
            val started = SystemClock.elapsedRealtime()
            var lastSample = 0L
            for (second in 0 until seconds) {
                active.writeRaw(chunk, 0x15)
                val now = SystemClock.elapsedRealtime() - started
                if (now - lastSample >= 30_000L) {
                    lastSample = now
                    samples.put(
                        JSONObject()
                            .put("elapsedMs", now)
                            .put("framesWritten", active.framesWritten)
                            .put("feedbackRateHz", active.feedbackRateHz)
                            .put("feedbackCount", active.feedbackCount)
                            .put("xrunCount", active.xrunCount)
                            .put("transportStrikes", active.transportStrikes)
                            .put("detached", active.isDetached),
                    )
                }
            }
            val json = JSONObject()
                .put("scenario", "usb_soak")
                .put("seconds", seconds)
                .put("rate", rate)
                .put("fingerprint", info.descriptorFingerprint)
                .put("framesWritten", active.framesWritten)
                .put("feedbackRateHz", active.feedbackRateHz)
                .put("feedbackCount", active.feedbackCount)
                .put("xrunCount", active.xrunCount)
                .put("transportStrikes", active.transportStrikes)
                .put("detached", active.isDetached)
                .put("samples", samples)
                .put("token", intent.getStringExtra("token") ?: "")
            active.stop()
            active.drainUrbs()
            active.release()
            stream = null
            val directory = File(context.getExternalFilesDir(null), "paws_selftest").apply { mkdirs() }
            File(directory, "usb_soak.json").writeText(json.toString(2))
            File(directory, "done.txt").writeText(
                "usb_soak ${intent.getStringExtra("token") ?: ""} ${System.currentTimeMillis()}\n",
            )
            return json.toString()
        } finally {
            runCatching { stream?.stop() }
            runCatching { stream?.release() }
            runCatching { usbAudio.closeDevice() }
            runCatching { if (wake?.isHeld == true) wake.release() }
            runCatching { if (wifiLock?.isHeld == true) wifiLock.release() }
        }
    }

    fun rates(intent: Intent): String {
        val rates = intArrayOf(
            44_100, 96_000, 48_000, 192_000, 44_100, 88_200,
            192_000, 48_000, 96_000, 44_100, 176_400, 352_800,
        )
        val usbAudio = UsbAudioDevice.getInstance(context)
        val device = usbAudio.findUsbAudioDevice() ?: error("no USB audio device")
        val info = usbAudio.openDevice(device) ?: error("openDevice failed: ${usbAudio.lastOpenError}")
        val results = JSONArray()
        try {
            for (rate in rates) {
                val alt = usbAudio.findAltSetting(24, rate, 2)
                    ?: error("no 24-bit alt at $rate")
                if (!usbAudio.setSampleRate(rate)) error("SET_CUR $rate failed")
                if (!usbAudio.setAltSetting(alt.first)) error("setAltSetting $rate failed")
                val quirk = DacQuirks.forDevice(device.vendorId, device.productId)
                Thread.sleep(quirk.settleDelayMs.toLong())
                val stream = UsbAudioStream(
                    info.fd, info.interfaceId, info.endpointOutAddress, info.endpointFeedbackAddress,
                    rate, 2, alt.second, info.maxPacketSize, info.dataInterval,
                    info.feedbackPacketSize, info.feedbackInterval,
                    settleDelayMs = quirk.settleDelayMs, continuousFeedback = true,
                )
                if (!stream.isReady) error("stream not ready at $rate")
                stream.configureAudioThread()
                stream.setContinuousFeedback(true)
                if (!stream.start()) error("start failed at $rate")
                val frames = rate / 2
                val pcm = pcmSine(frames, rate, 24)
                stream.writeRaw(pcm, 0x15)
                Thread.sleep(80)
                val bytes = stream.submittedBytes.coerceIn(0L, pcm.size.toLong()).toInt()
                val expected = fnv1a(pcm, bytes)
                val readback = usbAudio.readSampleRate()
                results.put(
                    JSONObject()
                        .put("rate", rate)
                        .put("alt", alt.first)
                        .put("wireBits", alt.second)
                        .put("readbackRate", readback)
                        .put("submittedBytes", stream.submittedBytes)
                        .put("hashMatch", expected == stream.submittedHash)
                        .put("feedbackRateHz", stream.feedbackRateHz)
                        .put("feedbackCount", stream.feedbackCount)
                        .put("transportStrikes", stream.transportStrikes)
                        .put("xrunCount", stream.xrunCount)
                        .put("detached", stream.isDetached),
                )
                stream.stop()
                stream.drainUrbs()
                stream.release()
            }
            val json = JSONObject()
                .put("scenario", "usb_rates")
                .put("transitions", rates.size)
                .put("results", results)
                .put("fingerprint", info.descriptorFingerprint)
                .put("token", intent.getStringExtra("token") ?: "")
            val directory = File(context.getExternalFilesDir(null), "paws_selftest").apply { mkdirs() }
            File(directory, "usb_rates.json").writeText(json.toString(2))
            File(directory, "done.txt").writeText(
                "usb_rates ${intent.getStringExtra("token") ?: ""} ${System.currentTimeMillis()}\n",
            )
            return json.toString()
        } finally {
            usbAudio.closeDevice()
        }
    }

    fun volume(intent: Intent): String {
        val rate = intent.getIntExtra("rate", 48_000)
        val usbAudio = UsbAudioDevice.getInstance(context)
        val device = usbAudio.findUsbAudioDevice() ?: error("no USB audio device")
        val info = usbAudio.openDevice(device) ?: error("openDevice failed: ${usbAudio.lastOpenError}")
        var stream: UsbAudioStream? = null
        try {
            val controlInterface = (0 until device.interfaceCount)
                .map { device.getInterface(it) }
                .firstOrNull { it.interfaceClass == 1 && it.interfaceSubclass == 1 }
                ?.id ?: 0
            val port = ControlTransferPort { requestType, request, value, index, buffer, timeoutMs ->
                info.connection.controlTransfer(
                    requestType, request, value, index, buffer, buffer.size, timeoutMs,
                )
            }
            val feature = Uac2FeatureUnitVolume(port, controlInterface)
            if (!feature.attach(info.connection.rawDescriptors ?: ByteArray(0))) {
                error("No writable UAC Feature Unit volume control")
            }
            val original = feature.currentDb()
            val alt = usbAudio.findAltSetting(24, rate, 2) ?: error("no 24-bit alt at $rate")
            if (!usbAudio.setSampleRate(rate)) error("SET_CUR $rate failed")
            if (!usbAudio.setAltSetting(alt.first)) error("setAltSetting ${alt.first} failed")
            val quirk = DacQuirks.forDevice(device.vendorId, device.productId)
            Thread.sleep(quirk.settleDelayMs.toLong())
            stream = UsbAudioStream(
                info.fd, info.interfaceId, info.endpointOutAddress, info.endpointFeedbackAddress,
                rate, 2, alt.second, info.maxPacketSize, info.dataInterval,
                info.feedbackPacketSize, info.feedbackInterval,
                settleDelayMs = quirk.settleDelayMs, continuousFeedback = true,
            ).also {
                it.configureAudioThread()
                it.setContinuousFeedback(true)
                if (!it.isReady) error("stream not ready")
                it.start()
            }
            val frames = rate * 4
            val pcm = pcmSine(frames, rate, 24)
            val levels = listOf(
                1.00 to feature.maxDb(),
                0.75 to (feature.minDb() + 0.75 * (feature.maxDb() - feature.minDb())),
                0.50 to (feature.minDb() + 0.50 * (feature.maxDb() - feature.minDb())),
                0.25 to (feature.minDb() + 0.25 * (feature.maxDb() - feature.minDb())),
                1.00 to feature.maxDb(),
            )
            val results = JSONArray()
            val chunkFrames = 2048
            var offset = 0
            var levelIndex = 0
            val levelInterval = rate / 2
            while (offset < frames) {
                val count = minOf(chunkFrames, frames - offset)
                val start = offset * 6
                val end = start + count * 6
                stream.writeRaw(pcm.copyOfRange(start, end), 0x15)
                offset += count
                if (levelIndex < levels.size && offset >= (levelIndex + 1) * levelInterval) {
                    val (fraction, db) = levels[levelIndex]
                    val set = feature.setDb(db)
                    Thread.sleep(60)
                    val bytes = stream.submittedBytes.coerceIn(0L, pcm.size.toLong()).toInt()
                    val expected = fnv1a(pcm, bytes)
                    results.put(
                        JSONObject()
                            .put("fraction", fraction)
                            .put("db", db)
                            .put("set", set)
                            .put("readbackDb", feature.currentDb() ?: JSONObject.NULL)
                            .put("submittedBytes", stream.submittedBytes)
                            .put("hashMatch", expected == stream.submittedHash)
                            .put("feedbackRateHz", stream.feedbackRateHz),
                    )
                    levelIndex++
                }
            }
            val json = JSONObject()
                .put("scenario", "usb_volume")
                .put("rate", rate)
                .put("featureUnitId", feature.featureUnitId)
                .put("featureMinDb", feature.minDb())
                .put("featureMaxDb", feature.maxDb())
                .put("featureResDb", feature.resolutionDb())
                .put("originalDb", original ?: JSONObject.NULL)
                .put("levels", results)
                .put("transportStrikes", stream.transportStrikes)
                .put("xrunCount", stream.xrunCount)
                .put("token", intent.getStringExtra("token") ?: "")
            if (original != null) feature.setDb(original)
            stream.stop()
            stream.drainUrbs()
            stream.release()
            stream = null
            val directory = File(context.getExternalFilesDir(null), "paws_selftest").apply { mkdirs() }
            File(directory, "usb_volume.json").writeText(json.toString(2))
            File(directory, "done.txt").writeText(
                "usb_volume ${intent.getStringExtra("token") ?: ""} ${System.currentTimeMillis()}\n",
            )
            return json.toString()
        } finally {
            runCatching { stream?.stop() }
            runCatching { stream?.release() }
            usbAudio.closeDevice()
        }
    }

    private fun fnv1a(bytes: ByteArray, length: Int): Long {
        var hash = -3750763034362895579L
        for (index in 0 until length) {
            hash = hash xor (bytes[index].toLong() and 0xFF)
            hash *= 1099511628211L
        }
        return hash
    }

    private fun pcmSine(frames: Int, rate: Int, bits: Int): ByteArray {
        val bytesPer = bits / 8
        val out = ByteArray(frames * 2 * bytesPer)
        val amplitude = 0.25
        var index = 0
        for (frame in 0 until frames) {
            val value = amplitude * sin(2.0 * PI * 1_000.0 * frame / rate)
            for (channel in 0 until 2) {
                when (bits) {
                    16 -> {
                        val sample = (value * 32767.0).roundToInt().toShort().toInt()
                        out[index++] = (sample and 0xFF).toByte()
                        out[index++] = ((sample shr 8) and 0xFF).toByte()
                    }
                    24 -> {
                        val sample = (value * 8388607.0).roundToInt()
                        out[index++] = (sample and 0xFF).toByte()
                        out[index++] = ((sample shr 8) and 0xFF).toByte()
                        out[index++] = ((sample shr 16) and 0xFF).toByte()
                    }
                    else -> {
                        val sample = (value * 2147483647.0).roundToInt()
                        out[index++] = (sample and 0xFF).toByte()
                        out[index++] = ((sample shr 8) and 0xFF).toByte()
                        out[index++] = ((sample shr 16) and 0xFF).toByte()
                        out[index++] = ((sample shr 24) and 0xFF).toByte()
                    }
                }
            }
        }
        return out
    }

    private fun doPsilence(frames: Int): ByteArray {
        val out = ByteArray(frames * 2 * 3)
        var index = 0
        var marker = 0x05
        for (frame in 0 until frames) {
            for (channel in 0 until 2) {
                // DSD silence pattern, packed as a 24-bit DoP word.
                out[index++] = marker.toByte()
                out[index++] = 0x69.toByte()
                out[index++] = 0x96.toByte()
                marker = if (marker == 0x05) 0xFA else 0x05
            }
        }
        return out
    }
}


/** Debug-only UNIFIED_MASTER chain: native DSP -> SoX -> 24-bit dither -> DAC. */
private class Stage2UsbProcessed(private val context: Context) {
    fun run(intent: Intent): String {
        val sourceRate = intent.getIntExtra("sourceRate", 44_100)
        val targetRate = intent.getIntExtra("targetRate", sourceRate)
        val sox = targetRate != sourceRate
        val seconds = intent.getIntExtra("seconds", 4).coerceIn(1, 15)
        val dither = intent.getBooleanExtra("dither", true)
        val extended = intent.getBooleanExtra("extended", false)
        val session = ExclusiveUsbOutput(context)
        session.setWanted(true)
        session.setListenerLevel(1.0f)
        val outFormat = Format.Builder()
            .setSampleMimeType(MimeTypes.AUDIO_RAW)
            .setPcmEncoding(AudioFormat.ENCODING_PCM_24BIT_PACKED)
            .setSampleRate(targetRate)
            .setChannelCount(2)
            .build()
        if (!session.configure(outFormat, bitDepthHint = 24)) {
            return "FAIL ${session.lastFailureReason ?: "configure failed"}"
        }
        val processor = AurisDspProcessor().apply { configure(sourceRate, 2) }
        val resampler = AurisDspResampler()
        if (sox) {
            resampler.configure(sourceRate, targetRate, 2, 98f, false)
        }
        val quantizer = AurisDspQuantizer()
        quantizer.configure(targetRate, 2)
        val block = AudioBlock(2, 4096)
        val outCapacity = kotlin.math.ceil(4096.0 * targetRate / sourceRate).toInt() + 64
        val outBlock = AudioBlock(2, outCapacity)
        val bytes = ByteArray(outCapacity * 2 * 3)
        val output = ByteBuffer.wrap(bytes)
        var baseEq = PowerampEqState(
            equEnabled = true,
            toneEnabled = true,
            limiterEnabled = true,
            truePeakLimiterEnabled = true,
            bands = PowerampEqDefaults.bands.mapIndexed { index, band ->
                if (index == 5) band.copy(gainDb = if (extended) 50f else 6f) else band
            },
            extendedRange = extended,
            bassGain = 0.35f,
            trebleGain = 0.25f,
            reverb = PowerampReverbState(enabled = false),
            compressor = PowerampCompressorState(enabled = false),
        )
        var mseb = MsebState(enabled = true, values = List(10) { 35f })
        var sourceFrames = 0
        var written = 0L
        var sourceRms = 0.0
        var outputRms = 0.0
        var outputPeak = 0.0
        var sourceSamples = 0L
        var outputSamples = 0L
        val transitionMs = ArrayList<Long>()
        val toggleMarks = ArrayList<Long>()
        val started = SystemClock.elapsedRealtime()
        var nextToggle = 250L
        var toggleOn = false
        var pendingToggleAt = 0L
        var toggleCycles = 0
        val totalSourceFrames = sourceRate * seconds
        val chunkFrames = 1024
        while (sourceFrames < totalSourceFrames) {
            val count = minOf(chunkFrames, totalSourceFrames - sourceFrames)
            val now = SystemClock.elapsedRealtime() - started
            if (!extended && now >= nextToggle && toggleCycles < 10) {
                toggleOn = !toggleOn
                baseEq = baseEq.copy(
                    equEnabled = toggleOn,
                    toneEnabled = toggleOn,
                    limiterEnabled = toggleOn,
                    monoEnabled = toggleOn,
                    reverb = baseEq.reverb.copy(enabled = toggleOn),
                    compressor = baseEq.compressor.copy(enabled = toggleOn),
                )
                mseb = mseb.copy(enabled = toggleOn)
                pendingToggleAt = SystemClock.elapsedRealtime()
                toggleMarks += now
                toggleCycles++
                nextToggle += 250L
            }
            block.clear()
            for (index in 0 until count) {
                val value = (0.10 * sin(2.0 * PI * 1_000.0 * (sourceFrames + index) / sourceRate)).toFloat()
                block.samples[index * 2] = value
                block.samples[index * 2 + 1] = value
                sourceRms += value * value
                sourceSamples++
            }
            block.setFrameCount(count)
            processor.process(block, baseEq, mseb)
            var outFrames = count
            var sampleBlock = block
            if (sox) {
                outFrames = resampler.process(
                    block.samples, count, outBlock.samples, outBlock.capacityFrames, 2,
                )
                if (outFrames <= 0) {
                    sourceFrames += count
                    continue
                }
                outBlock.setFrameCount(outFrames)
                sampleBlock = outBlock
            }
            quantizer.quantize24(
                sampleBlock.samples,
                outFrames,
                bytes,
                dither,
                2,
            )
            val byteCount = outFrames * 2 * 3
            output.clear()
            output.put(bytes, 0, byteCount)
            output.flip()
            while (!session.write(output, sourceFrames * 1_000_000L / sourceRate, false)) {
                Thread.sleep(2)
                output.rewind()
            }
            written += byteCount
            for (index in 0 until outFrames) {
                val sample = ((bytes[index * 6].toInt() and 0xFF) or
                    ((bytes[index * 6 + 1].toInt() and 0xFF) shl 8) or
                    (bytes[index * 6 + 2].toInt() shl 16)) / 8388608.0
                outputRms += sample * sample
                outputSamples++
                if (kotlin.math.abs(sample) > outputPeak) outputPeak = kotlin.math.abs(sample)
            }
            if (pendingToggleAt > 0L) {
                val appliedAt = processor.lastConfigAppliedAtMs
                if (appliedAt >= pendingToggleAt) {
                    transitionMs += appliedAt - pendingToggleAt
                    pendingToggleAt = 0L
                }
            }
            sourceFrames += count
            val target = started + sourceFrames * 1_000L / sourceRate
            val current = SystemClock.elapsedRealtime()
            if (current < target) Thread.sleep(target - current)
        }
        val json = JSONObject()
            .put("scenario", "usb_processed")
            .put("sourceRate", sourceRate)
            .put("targetRate", targetRate)
            .put("sox", sox)
            .put("dither", dither)
            .put("extended", extended)
            .put("seconds", seconds)
            .put("configured", true)
            .put("activeRate", session.currentRateHz())
            .put("wireBits", session.activeWireBits())
            .put("clockMatched", session.isClockMatched())
            .put("hardwareVolume", session.hasHardwareVolumeControl())
            .put("framesWritten", session.framesWritten())
            .put("submittedBytes", session.submittedBytes())
            .put("feedbackRateHz", session.feedbackRateHz())
            .put("feedbackCount", session.feedbackCount())
            .put("xrunCount", session.xrunCount())
            .put("transportStrikes", session.transportStrikes())
            .put("sourceRmsDb", 20.0 * kotlin.math.log10(kotlin.math.sqrt(sourceRms / sourceSamples.coerceAtLeast(1))))
            .put("outputRmsDb", 20.0 * kotlin.math.log10(kotlin.math.sqrt(outputRms / outputSamples.coerceAtLeast(1))))
            .put("outputPeak", outputPeak)
            .put("toggleCycles", toggleCycles)
            .put("toggleMarks", JSONArray(toggleMarks))
            .put("transitionMs", JSONArray(transitionMs))
            .put("lastFailure", session.lastFailureReason ?: "")
            .put("token", intent.getStringExtra("token") ?: "")
        session.flush()
        session.setPaused(true)
        session.reset()
        session.release()
        resampler.release()
        quantizer.release()
        processor.release()
        val directory = File(context.getExternalFilesDir(null), "paws_selftest").apply { mkdirs() }
        File(directory, "usb_processed.json").writeText(json.toString(2))
        File(directory, "done.txt").writeText(
            "usb_processed ${intent.getStringExtra("token") ?: ""} ${System.currentTimeMillis()}\n",
        )
        return json.toString()
    }
}


/** Debug-only Android 14+ preferred-mixer bit-perfect fallback probe. */
private class Stage2OsBitPerfect(private val context: Context) {
    fun run(intent: Intent): String {
        val manager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            ?: error("no AudioManager")
        val device = manager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
            .firstOrNull { it.type == android.media.AudioDeviceInfo.TYPE_USB_DEVICE ||
                it.type == android.media.AudioDeviceInfo.TYPE_USB_HEADSET ||
                it.type == android.media.AudioDeviceInfo.TYPE_USB_ACCESSORY }
            ?: error("no USB output device")
        val supported = runCatching { manager.getSupportedMixerAttributes(device) }
            .getOrDefault(emptyList())
        val candidates = JSONArray()
        supported.forEach { mixer ->
            candidates.put(
                JSONObject()
                    .put("encoding", mixer.format.encoding)
                    .put("rate", mixer.format.sampleRate)
                    .put("channels", Integer.bitCount(mixer.format.channelMask))
                    .put("behavior", mixer.mixerBehavior),
            )
        }
        val attributes = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
            .build()
        val first = BitPerfectMixer.apply(
            manager, device, true, 48_000, 2,
            AudioFormat.ENCODING_PCM_24BIT_PACKED, attributes,
        )
        val second = BitPerfectMixer.apply(
            manager, device, true, 96_000, 2,
            AudioFormat.ENCODING_PCM_24BIT_PACKED, attributes,
        )
        val third = BitPerfectMixer.apply(
            manager, device, true, 96_000, 2,
            AudioFormat.ENCODING_PCM_32BIT, attributes,
        )
        val preferred = runCatching {
            manager.getPreferredMixerAttributes(attributes, device)
        }.getOrNull()
        BitPerfectMixer.clear(manager)
        val afterClear = runCatching {
            manager.getPreferredMixerAttributes(attributes, device)
        }.getOrNull()
        val json = JSONObject()
            .put("device", device.productName?.toString() ?: "")
            .put("firstActive", first?.active ?: false)
            .put("firstDetail", first?.detail ?: "")
            .put("secondActive", second?.active ?: false)
            .put("secondDetail", second?.detail ?: "")
            .put("thirdActive", third?.active ?: false)
            .put("thirdDetail", third?.detail ?: "")
            .put("supportedMixerAttributes", candidates)
            .put("preferredRate", preferred?.format?.sampleRate ?: -1)
            .put("preferredEncoding", preferred?.format?.encoding ?: -1)
            .put("preferredBehavior", preferred?.mixerBehavior ?: -1)
            .put("afterClearBehavior", afterClear?.mixerBehavior ?: -1)
            .put("token", intent.getStringExtra("token") ?: "")
        val directory = File(context.getExternalFilesDir(null), "paws_selftest").apply { mkdirs() }
        File(directory, "usb_os_bitperfect.json").writeText(json.toString(2))
        File(directory, "done.txt").writeText(
            "usb_os_bitperfect ${intent.getStringExtra("token") ?: ""} ${System.currentTimeMillis()}\n",
        )
        return json.toString()
    }
}
