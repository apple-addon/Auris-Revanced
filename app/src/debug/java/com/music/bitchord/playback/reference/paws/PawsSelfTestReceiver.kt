package com.music.bitchord.playback.reference.paws

import android.content.BroadcastReceiver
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
import com.music.bitchord.playback.audio.DspChain
import com.music.bitchord.playback.audio.PcmEncoding
import com.music.bitchord.playback.audio.PrecisionAudioSink
import com.music.bitchord.playback.reference.ReferenceDiagnostics
import com.music.bitchord.playback.reference.ReferenceEngineLoader
import com.music.bitchord.ui.reference.MsebState
import com.music.bitchord.ui.reference.PowerampEqBand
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
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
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
                val result = if (scenario.startsWith("live_") || scenario == "toggle10") {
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
                val index = intent.getIntExtra("band", 4).coerceIn(0, 31)
                val gain = intent.getFloatExtra("gain", 6.0f).toDouble().toFloat()
                val count = intent.getIntExtra("bands", 10).coerceIn(5, 32)
                toneHz = intent.getFloatExtra("freq", 0.0f).toDouble()
                val bands = List(count) { bandIndex ->
                    PowerampEqBand(
                        frequencyHz = if (bandIndex == index && toneHz > 0.0) {
                            toneHz.toFloat()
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
            "mseb_slider" -> {
                val index = intent.getIntExtra("index", 0).coerceIn(0, 9)
                val value = intent.getIntExtra("value", 100).toFloat().coerceIn(-100f, 100f)
                mseb = MsebState(
                    enabled = true,
                    values = List(10) { if (it == index) value else 0f },
                )
                toneHz = intent.getFloatExtra("freq", 0.0f).toDouble()
                if (toneHz > 0.0) {
                    signalKind = "toneAt"
                    signalSeconds = 2.0
                }
            }
            "tone" -> {
                tone = true
                bass = intent.getFloatExtra("bass", 0.0f).toDouble().toFloat().coerceIn(0f, 1f)
                treble = intent.getFloatExtra("treble", 0.0f).toDouble().toFloat().coerceIn(0f, 1f)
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
                .put(
                    "appPreamp",
                    com.music.bitchord.playback.reference.ExactParametricEq()
                        .effectivePreamp(eq, mseb).toDouble(),
                )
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
