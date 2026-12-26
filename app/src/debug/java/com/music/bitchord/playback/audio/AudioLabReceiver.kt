package com.music.bitchord.playback.audio

import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.data.settings.AudioEngineMode
import com.music.bitchord.playback.ActiveOutputProfile
import com.music.bitchord.playback.AudioOutputStatus
import com.music.bitchord.playback.PlaybackService
import com.music.bitchord.playback.audio.drivers.DsdOutputMode
import com.music.bitchord.playback.audio.drivers.DsdPackingMode
import com.music.bitchord.playback.audio.drivers.OutputDriver
import com.music.bitchord.playback.usb.ExclusiveUsbOutput
import com.music.bitchord.playback.usb.UsbRateSwitchSequence
import com.music.bitchord.ui.audiophile.AudioOutputRouteId
import com.music.bitchord.ui.audiophile.AudiophileAudioReducer
import com.music.bitchord.ui.audiophile.DsdRate
import com.music.bitchord.ui.audiophile.OutputBufferPreset
import com.music.bitchord.ui.audiophile.OutputDeviceKind
import com.music.bitchord.ui.audiophile.OutputDeviceProfile
import com.music.bitchord.ui.audiophile.OutputSampleFormat
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Debug-only audio lab, for measuring every output setting on a real device.
 *
 *   am broadcast -a com.music.bitchord.AUDIO_LAB -p app.appix.music --es cmd <cmd> ...
 *
 * cmd=set    --es json '{"usb.syncHardwareVolume":false,"engine":"PURE_BIT_PERFECT",...}'
 *            Settings go through the same reducer/AppSettings setters as the UI.
 * cmd=play   --es uri file:///... [--el posMs 0]
 * cmd=pause | resume | stop | next
 * cmd=status Logs one "AUDIO_LAB status {json}" line.
 * cmd=capture --el bytes N --el waitMs T --es tag NAME
 *            Copies the next N bytes sent to the DAC (after conversion and
 *            DoP/raw packing) to files/lab/cap_NAME.bin plus a .json of the
 *            session state at capture time. Without a live USB stream: the
 *            next N bytes for Android's own output, whichever driver it is.
 * Every reply is a single logcat line tagged AUDIO_LAB.
 */
class AudioLabReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext
        val pending = goAsync()
        val cmd = intent.getStringExtra("cmd").orEmpty()
        val main = Handler(Looper.getMainLooper())
        Thread {
            try {
                when (cmd) {
                    "set" -> reply("set", applySettings(JSONObject(intent.getStringExtra("json") ?: "{}")))
                    "status" -> reply("status", status(app, main))
                    "capture" -> reply("capture", capture(app, intent))
                    "arm" -> {
                        ExclusiveUsbOutput.debugArmCapture = intent.getLongExtra("bytes", 1L shl 20)
                        reply("arm", JSONObject().put("armed", ExclusiveUsbOutput.debugArmCapture))
                    }
                    "startcap" -> {
                        val bytes = intent.getLongExtra("bytes", 1L shl 20)
                        val usb = ExclusiveUsbOutput.debugInstance?.debugStartCapture(bytes) ?: false
                        if (!usb) mixerStart(bytes)
                        reply("startcap", JSONObject().put("ok", true).put("mixer", !usb))
                    }
                    "take" -> reply("take", take(app, intent))
                    "tracer" -> { main.post { nameCompositions() }; reply("tracer", JSONObject().put("ok", true)) }
                    // The place in the song as the screens see it, against the clock: how far it strays.
                    "playhead" -> {
                        val seconds = intent.getStringExtra("seconds")?.toIntOrNull() ?: 20
                        val c = controller(app, main)
                        val off = ArrayList<Long>()
                        repeat(seconds * 10) {
                            off += onMain(main) { c.currentPosition - android.os.SystemClock.elapsedRealtime() }
                            Thread.sleep(100)
                        }
                        val top = off.max()
                        reply(
                            "playhead",
                            JSONObject().put("behindMs", off.map { top - it }.sorted().let { "median ${it[it.size / 2]} most ${it.last()}" })
                                .put("course", off.filterIndexed { i, _ -> i % 10 == 0 }.joinToString(" ") { (it - top).toString() }),
                        )
                    }
                    // The sleep timer in seconds; the app's own choices start at 15 minutes.
                    "sleep" -> {
                        val seconds = intent.getStringExtra("seconds")?.toLongOrNull() ?: 0L
                        main.post {
                            if (seconds > 0) com.music.bitchord.playback.SleepTimer.deadline.value =
                                android.os.SystemClock.elapsedRealtime() + seconds * 1000
                            else com.music.bitchord.playback.SleepTimer.cancel()
                        }
                        reply("sleep", JSONObject().put("seconds", seconds))
                    }
                    "knob" -> {
                        val db = intent.getStringExtra("db")?.toDoubleOrNull() ?: 0.0
                        val ok = ExclusiveUsbOutput.debugInstance?.debugSetKnobDb(db) ?: false
                        reply("knob", JSONObject().put("db", db).put("ok", ok))
                    }
                    "play", "pause", "resume", "stop", "next", "seek" -> reply(cmd, control(app, main, cmd, intent))
                    "saveQueue" -> reply(cmd, saveQueue(app, main))
                    "restoreQueue" -> reply(cmd, restoreQueue(app, main))
                    else -> reply("error", JSONObject().put("error", "unknown cmd '$cmd'"))
                }
            } catch (t: Throwable) {
                Log.e(TAG, "cmd=$cmd failed", t)
                reply("error", JSONObject().put("cmd", cmd).put("error", t.toString()))
            } finally {
                pending.finish()
            }
        }.start()
    }

    /** Every composable under its own name in a system trace (atrace -a app.appix.music): what a slow frame is made of. */
    @OptIn(androidx.compose.runtime.InternalComposeTracingApi::class)
    private fun nameCompositions() {
        androidx.compose.runtime.Composer.setTracer(object : androidx.compose.runtime.CompositionTracer {
            override fun traceEventStart(key: Int, dirty1: Int, dirty2: Int, info: String) =
                android.os.Trace.beginSection("C:" + info.take(110))
            override fun traceEventEnd() = android.os.Trace.endSection()
            override fun isTraceInProgress(): Boolean = android.os.Trace.isEnabled()
        })
        // Which values changed between two frames: what made a page compose a second time.
        androidx.compose.runtime.snapshots.Snapshot.registerApplyObserver { changed, _ ->
            if (!android.os.Trace.isEnabled()) return@registerApplyObserver
            val said = changed.mapNotNull { s ->
                (s as? androidx.compose.runtime.State<*>)?.let { "${it.value}".replace('\n', ' ').take(70) + "#" + System.identityHashCode(it).toString(16) }
                    ?: s.javaClass.simpleName
            }
            Log.i("CHANGED", "${System.nanoTime() / 1_000_000}  " + said.joinToString(" ; ").take(900))
        }
    }

    private fun reply(kind: String, body: JSONObject) {
        Log.i(TAG, "$kind $body")
    }

    // ---- settings ----

    private fun applySettings(json: JSONObject): JSONObject {
        val applied = JSONObject()
        var state = AppSettings.audiophileAudioState.value
        val usbRoute = AudioOutputRouteId.USB_EXCLUSIVE
        val usbId = state.outputs.firstOrNull { it.id == usbRoute }
            ?.profiles?.firstOrNull { it.kind == OutputDeviceKind.USB_DAC }?.id
        val speakerId = state.outputs.firstOrNull { it.id == AudioOutputRouteId.AUDIO_TRACK }
            ?.profiles?.firstOrNull { it.kind == OutputDeviceKind.SPEAKER }?.id
        for (key in json.keys()) {
            val v = json.get(key)
            when {
                key == "engine" -> {
                    val mode = AudioEngineMode.valueOf(v as String)
                    state = state.copy(bitPerfect = state.bitPerfect.copy(
                        perfectBitPerfectEnabled = mode == AudioEngineMode.PURE_BIT_PERFECT,
                    ))
                    AppSettings.setAudiophileAudioState(state)
                    AppSettings.setAudioEngineMode(mode)
                    state = AppSettings.audiophileAudioState.value
                }
                key == "quick" -> QuickEffects.active = v as Boolean
                key == "compare" -> EffectsCompare.bypassed.value = v as Boolean
                key == "dsdOutputMode" -> AppSettings.setDsdOutputMode(DsdOutputMode.valueOf(v as String))
                key == "usbKeepAlive" -> AppSettings.setUsbKeepAlive(v as Boolean)
                key == "outputDriver" -> AppSettings.setOutputDriver(OutputDriver.valueOf(v as String))
                key == "eqBand" -> {
                    val a = v as JSONArray
                    val eq = AppSettings.powerampEqState.value
                    val bands = eq.bands.toMutableList()
                    bands[a.getInt(0)] = bands[a.getInt(0)].copy(gainDb = a.getDouble(1).toFloat())
                    AppSettings.setPowerampEqState(eq.copy(bands = bands))
                }
                key == "eqEnabled" -> AppSettings.setPowerampEqState(AppSettings.powerampEqState.value.copy(equEnabled = v as Boolean))
                key == "eqSnapshot" -> { savedEq = AppSettings.powerampEqState.value; savedMseb = AppSettings.hibyMsebState.value }
                key == "eqRestore" -> { savedEq?.let(AppSettings::setPowerampEqState); savedMseb?.let(AppSettings::setHibyMsebState) }
                key == "eqBandAt" -> {
                    // [frequencyHz, gainDb]: the band nearest that frequency.
                    val a = v as JSONArray
                    val eq = AppSettings.powerampEqState.value
                    val hz = a.getDouble(0)
                    val i = eq.bands.indices.minBy { kotlin.math.abs(kotlin.math.ln(eq.bands[it].frequencyHz.toDouble() / hz)) }
                    val bands = eq.bands.toMutableList()
                    bands[i] = bands[i].copy(gainDb = a.getDouble(1).toFloat(), enabled = true)
                    AppSettings.setPowerampEqState(eq.copy(bands = bands))
                }
                key == "eqFlat" -> {
                    val eq = AppSettings.powerampEqState.value
                    AppSettings.setPowerampEqState(eq.copy(
                        preampDb = 0f, bands = eq.bands.map { it.copy(gainDb = 0f) }, leftBands = null, rightBands = null,
                        bassGain = 0f, trebleGain = 0f, balance = 0f, stereoWidth = 0f, monoEnabled = false,
                        limiterEnabled = false, reverb = eq.reverb.copy(enabled = false), compressor = eq.compressor.copy(enabled = false),
                    ))
                    AppSettings.setHibyMsebState(AppSettings.hibyMsebState.value.copy(enabled = false))
                }
                key == "eqBands" || key == "eqBandsL" || key == "eqBandsR" -> {
                    // [[frequencyHz, gainDb, q, "SHAPE"], ...] replaces the band list.
                    val a = v as JSONArray
                    val list = List(a.length()) { i ->
                        val b = a.getJSONArray(i)
                        com.music.bitchord.ui.reference.PowerampEqBand(
                            frequencyHz = b.getDouble(0).toFloat(), gainDb = b.getDouble(1).toFloat(),
                            q = b.getDouble(2).toFloat(), enabled = true,
                            shape = com.music.bitchord.ui.reference.PowerampFilterShape.valueOf(b.getString(3)),
                        )
                    }
                    val eq = AppSettings.powerampEqState.value
                    AppSettings.setPowerampEqState(when (key) {
                        "eqBandsL" -> eq.copy(leftBands = list, rightBands = eq.rightBands ?: eq.bands)
                        "eqBandsR" -> eq.copy(rightBands = list, leftBands = eq.leftBands ?: eq.bands)
                        else -> eq.copy(bands = list, leftBands = null, rightBands = null)
                    }.copy(parametricMode = true))
                }
                key.startsWith("rs.") -> {
                    val r = state.resampler
                    state = state.copy(resampler = when (key.removePrefix("rs.")) {
                        "type" -> r.copy(type = com.music.bitchord.ui.audiophile.ResamplerType.valueOf(v as String))
                        "targetRateHz" -> r.copy(targetRateHz = (v as Number).toInt())
                        "dither" -> r.copy(dither = com.music.bitchord.ui.audiophile.DitherMode.valueOf(v as String))
                        "quality" -> r.copy(quality = com.music.bitchord.ui.audiophile.ResamplerQuality.valueOf(v as String))
                        "cutoff" -> r.copy(cutoffFrequencyPercent = (v as Number).toFloat())
                        "phase" -> r.copy(phase = com.music.bitchord.ui.audiophile.ResamplerPhase.valueOf(v as String))
                        "steep" -> r.copy(steepFilterEnabled = v as Boolean)
                        else -> throw IllegalArgumentException("unknown $key")
                    })
                    AppSettings.setAudiophileAudioState(state)
                }
                key == "stateSnapshot" -> savedState = state
                key == "stateRestore" -> savedState?.let { state = it; AppSettings.setAudiophileAudioState(it) }
                key.startsWith("dvc.") -> {
                    val d = state.directVolumeControl
                    state = state.copy(directVolumeControl = when (key.removePrefix("dvc.")) {
                        "enabled" -> d.copy(dvcEnabled = v as Boolean)
                        "compensation" -> d.copy(volumeCompensationEnabled = v as Boolean)
                        "headroomDb" -> d.copy(noDvcHeadroomGainDb = (v as Number).toFloat())
                        else -> throw IllegalArgumentException("unknown $key")
                    })
                    AppSettings.setAudiophileAudioState(state)
                }
                key.startsWith("eqs.") -> {
                    val q = state.equalizer
                    state = state.copy(equalizer = when (key.removePrefix("eqs.")) {
                        "smoothGains" -> q.copy(smoothGains = v as Boolean)
                        "bassHz" -> q.copy(toneBassHz = (v as Number).toInt())
                        "bassQ" -> q.copy(toneBassQ = (v as Number).toFloat())
                        "trebleHz" -> q.copy(toneTrebleHz = (v as Number).toInt())
                        "trebleQ" -> q.copy(toneTrebleQ = (v as Number).toFloat())
                        else -> throw IllegalArgumentException("unknown $key")
                    })
                    AppSettings.setAudiophileAudioState(state)
                }
                key.startsWith("fade.") -> when (key.removePrefix("fade.")) {
                    "mode" -> AppSettings.setCrossfadeMode(
                        com.music.bitchord.data.settings.CrossfadeMode.valueOf(v as String),
                    )
                    "seconds" -> AppSettings.setCrossfadeSeconds((v as Number).toInt())
                    else -> throw IllegalArgumentException("unknown $key")
                }
                key.startsWith("eq.") -> {
                    val eq = AppSettings.powerampEqState.value
                    AppSettings.setPowerampEqState(when (key.removePrefix("eq.")) {
                        "toneEnabled" -> eq.copy(toneEnabled = v as Boolean)
                        "parametricMode" -> eq.copy(parametricMode = v as Boolean)
                        "bassGain" -> eq.copy(bassGain = (v as Number).toFloat())
                        "trebleGain" -> eq.copy(trebleGain = (v as Number).toFloat())
                        "balance" -> eq.copy(balance = (v as Number).toFloat())
                        "stereoWidth" -> eq.copy(stereoWidth = (v as Number).toFloat())
                        "monoEnabled" -> eq.copy(monoEnabled = v as Boolean)
                        "limiterEnabled" -> eq.copy(limiterEnabled = v as Boolean)
                        "truePeakLimiterEnabled" -> eq.copy(truePeakLimiterEnabled = v as Boolean)
                        "comp.enabled" -> eq.copy(compressor = eq.compressor.copy(enabled = v as Boolean))
                        "comp.thresholdDb" -> eq.copy(compressor = eq.compressor.copy(thresholdDb = (v as Number).toFloat()))
                        "comp.attackMs" -> eq.copy(compressor = eq.compressor.copy(attackMs = (v as Number).toFloat()))
                        "comp.releaseMs" -> eq.copy(compressor = eq.compressor.copy(releaseMs = (v as Number).toFloat()))
                        "comp.kneeDb" -> eq.copy(compressor = eq.compressor.copy(kneeDb = (v as Number).toFloat()))
                        "rev.filter" -> eq.copy(reverb = eq.reverb.copy(filter = (v as Number).toFloat()))
                        "rev.fade" -> eq.copy(reverb = eq.reverb.copy(fade = (v as Number).toFloat()))
                        "comp.ratio" -> eq.copy(compressor = eq.compressor.copy(ratio = (v as Number).toFloat()))
                        "rev.enabled" -> eq.copy(reverb = eq.reverb.copy(enabled = v as Boolean))
                        "rev.size" -> eq.copy(reverb = eq.reverb.copy(size = (v as Number).toFloat()))
                        "rev.mix" -> eq.copy(reverb = eq.reverb.copy(mix = (v as Number).toFloat()))
                        "rev.damp" -> eq.copy(reverb = eq.reverb.copy(damp = (v as Number).toFloat()))
                        "rev.preDelay" -> eq.copy(reverb = eq.reverb.copy(preDelay = (v as Number).toFloat()))
                        "rev.preDelayMix" -> eq.copy(reverb = eq.reverb.copy(preDelayMix = (v as Number).toFloat()))
                        "extendedRange" -> eq.copy(extendedRange = v as Boolean)
                        "comp.makeupDb" -> eq.copy(compressor = eq.compressor.copy(makeupDb = (v as Number).toFloat()))
                        else -> throw IllegalArgumentException("unknown $key")
                    })
                }
                key.startsWith("mseb.") -> {
                    val m = AppSettings.hibyMsebState.value
                    AppSettings.setHibyMsebState(when (key.removePrefix("mseb.")) {
                        "enabled" -> m.copy(enabled = v as Boolean)
                        "preampDb" -> m.copy(preampDb = (v as Number).toFloat())
                        "value" -> (v as JSONArray).let { a -> m.copy(values = m.values.toMutableList().also { it[a.getInt(0)] = a.getDouble(1).toFloat() }) }
                        else -> throw IllegalArgumentException("unknown $key")
                    })
                }
                key == "msebZero" -> AppSettings.setHibyMsebState(AppSettings.hibyMsebState.value.let { m -> m.copy(preampDb = 0f, values = m.values.map { 0f }) })
                key == "eqPreamp" -> AppSettings.setPowerampEqState(AppSettings.powerampEqState.value.copy(preampDb = (v as Number).toFloat()))
                key == "playerVolume" -> AppSettings.setPlayerVolume((v as Number).toFloat())
                key == "crossfadeSeconds" -> AppSettings.setCrossfadeSeconds((v as Number).toInt())
                key.startsWith("bp.") -> state = state.copy(bitPerfect = patchBitPerfect(state.bitPerfect, key.removePrefix("bp."), v))
                key.startsWith("adv.") -> state = state.copy(advancedTweaks = patchAdvanced(state.advancedTweaks, key.removePrefix("adv."), v))
                key.startsWith("usb.") && usbId != null ->
                    state = AudiophileAudioReducer.updateOutputProfile(state, usbRoute, usbId) { patchProfile(it, key.removePrefix("usb."), v) }
                key.startsWith("spk.") && speakerId != null ->
                    state = AudiophileAudioReducer.updateOutputProfile(state, AudioOutputRouteId.AUDIO_TRACK, speakerId) { patchProfile(it, key.removePrefix("spk."), v) }
                else -> throw IllegalArgumentException("unknown key $key")
            }
            applied.put(key, v)
            if (key.startsWith("bp.") || key.startsWith("adv.") || key.startsWith("usb.") || key.startsWith("spk.")) {
                AppSettings.setAudiophileAudioState(state)
                state = AppSettings.audiophileAudioState.value
            }
        }
        return applied
    }

    private fun patchBitPerfect(b: com.music.bitchord.ui.audiophile.BitPerfectSettingsState, k: String, v: Any) = when (k) {
        "pipeline64Enabled" -> b.copy(pipeline64Enabled = v as Boolean)
        "followTrackSampleRate" -> b.copy(followTrackSampleRate = v as Boolean)
        "dsdRemasteringEnabled" -> b.copy(dsdRemasteringEnabled = v as Boolean)
        "dsdRate" -> b.copy(dsdRate = DsdRate.valueOf(v as String))
        "dsdRemaster48kFamilyEnabled" -> b.copy(dsdRemaster48kFamilyEnabled = v as Boolean)
        "dsdRemasterGainDb" -> b.copy(dsdRemasterGainDb = (v as Number).toFloat())
        else -> throw IllegalArgumentException("unknown bp.$k")
    }

    private fun patchAdvanced(a: com.music.bitchord.ui.audiophile.AdvancedTweaksState, k: String, v: Any) = when (k) {
        "usbSoftwareVolumeEnabled" -> a.copy(usbSoftwareVolumeEnabled = v as Boolean)
        "usbRateSwitchSequence" -> a.copy(usbRateSwitchSequence = UsbRateSwitchSequence.valueOf(v as String))
        "usbGainCompensationEnabled" -> a.copy(usbGainCompensationEnabled = v as Boolean)
        "usbGainCompensationDb" -> a.copy(usbGainCompensationDb = (v as Number).toFloat())
        "dsdPackingMode" -> a.copy(dsdPackingMode = DsdPackingMode.valueOf(v as String))
        "usbPllSettleMs" -> a.copy(usbPllSettleMs = (v as Number).toInt())
        else -> throw IllegalArgumentException("unknown adv.$k")
    }

    private fun patchProfile(p: OutputDeviceProfile, k: String, v: Any): OutputDeviceProfile = when (k) {
        "enabled" -> p.copy(enabled = v as Boolean)
        "driver" -> p.copy(driver = (v as String).takeIf { it != "null" }?.let(OutputDriver::valueOf))
        "sampleRateHz" -> p.copy(sampleRateHz = (v as Number).toInt())
        "sampleFormat" -> p.copy(sampleFormat = OutputSampleFormat.valueOf(v as String))
        "allowedSampleRatesHz" -> p.copy(allowedSampleRatesHz = (v as JSONArray).let { a -> List(a.length()) { a.getInt(it) } })
        "baseRateSynchronousScaling" -> p.copy(baseRateSynchronousScaling = v as Boolean)
        "syncHardwareVolume" -> p.copy(syncHardwareVolume = v as Boolean)
        "restoreHardwareVolumeOnRelease" -> p.copy(restoreHardwareVolumeOnRelease = v as Boolean)
        "reconfigurationDelayMs" -> p.copy(reconfigurationDelayMs = (v as Number).toInt())
        "releaseUsbWhilePaused" -> p.copy(releaseUsbWhilePaused = v as Boolean)
        "usbWarmupOnStartup" -> p.copy(usbWarmupOnStartup = v as Boolean)
        "usbFormatWarmups" -> p.copy(usbFormatWarmups = v as Boolean)
        "noDvc" -> p.copy(noDvc = v as Boolean)
        "noHeadroomGain" -> p.copy(noHeadroomGain = v as Boolean)
        "noEquTone" -> p.copy(noEquTone = v as Boolean)
        "noDuck" -> p.copy(noDuck = v as Boolean)
        "equalizerPresetId" -> p.copy(equalizerPresetId = (v as String).takeIf { it != "null" })
        "visualizationLyricsDelayMs" -> p.copy(visualizationLyricsDelayMs = (v as Number).toInt())
        "bufferPreset" -> p.copy(bufferPreset = OutputBufferPreset.valueOf(v as String))
        "bufferMs" -> p.copy(bufferMs = (v as Number).toInt())
        "bufferCount" -> p.copy(bufferCount = (v as Number).toInt())
        else -> throw IllegalArgumentException("unknown profile field $k")
    }

    // ---- playback ----

    private fun <T> onMain(main: Handler, block: () -> T): T {
        var result: Result<T>? = null
        val lock = Object()
        main.post {
            val r = runCatching(block)
            synchronized(lock) { result = r; lock.notifyAll() }
        }
        synchronized(lock) { while (result == null) lock.wait(5_000) }
        return result!!.getOrThrow()
    }

    private fun controller(app: Context, main: Handler): MediaController {
        cached?.let { c -> if (onMain(main) { c.isConnected }) return c }
        val token = SessionToken(app, ComponentName(app, PlaybackService::class.java))
        val future = onMain(main) { MediaController.Builder(app, token).setApplicationLooper(Looper.getMainLooper()).buildAsync() }
        val c = future.get(15, java.util.concurrent.TimeUnit.SECONDS)
        cached = c
        return c
    }

    private fun control(app: Context, main: Handler, cmd: String, intent: Intent): JSONObject {
        val c = controller(app, main)
        onMain(main) {
            when (cmd) {
                "play" -> {
                    val uri = intent.getStringExtra("uri")
                    // Capture the first bytes of this track on the phone, with
                    // no adb round trip: arm a new session, or start on the
                    // live one when the format lets it be reused.
                    val cap = intent.getLongExtra("capBytes", 0L)
                    if (cap > 0) {
                        ExclusiveUsbOutput.debugArmCapture = cap
                        ExclusiveUsbOutput.debugInstance?.debugStartCapture(cap)
                    }
                    c.repeatMode = if (intent.getBooleanExtra("loop", false)) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF
                    // "uris": several songs, '|'-separated, for crossfade runs.
                    val items = (intent.getStringExtra("uris")?.split('|') ?: listOf(requireNotNull(uri) { "uri or uris" }))
                        .map { u -> MediaItem.Builder().setUri(Uri.parse(u)).setMediaId(u).build() }
                    c.setMediaItems(items, 0, intent.getLongExtra("posMs", 0L))
                    c.prepare()
                    c.play()
                }
                "pause" -> c.pause()
                "resume" -> c.play()
                "stop" -> c.stop()
                "next" -> c.seekToNext()
                "seek" -> c.seekTo(intent.getLongExtra("posMs", 0L))
            }
        }
        return playerJson(c, main)
    }

    /** Remembers the listener's queue, position and play state before a lab run. */
    private fun saveQueue(app: Context, main: Handler): JSONObject {
        val c = controller(app, main)
        return onMain(main) {
            savedQueue = SavedQueue(
                items = List(c.mediaItemCount) { c.getMediaItemAt(it) },
                index = c.currentMediaItemIndex,
                positionMs = c.currentPosition,
                playing = c.playWhenReady,
                repeatMode = c.repeatMode,
            )
            JSONObject().put("items", c.mediaItemCount).put("index", c.currentMediaItemIndex)
                .put("posMs", c.currentPosition).put("playing", c.playWhenReady)
        }
    }

    /** Puts the saved queue back, paused or playing as it was. */
    private fun restoreQueue(app: Context, main: Handler): JSONObject {
        val q = savedQueue ?: return JSONObject().put("error", "nothing saved")
        val c = controller(app, main)
        return onMain(main) {
            c.repeatMode = q.repeatMode
            c.setMediaItems(q.items, q.index.coerceAtLeast(0), q.positionMs)
            c.prepare()
            c.playWhenReady = q.playing
            savedQueue = null
            JSONObject().put("items", q.items.size).put("index", q.index).put("posMs", q.positionMs)
        }
    }

    private class SavedQueue(
        val items: List<MediaItem>,
        val index: Int,
        val positionMs: Long,
        val playing: Boolean,
        val repeatMode: Int,
    )

    private fun playerJson(c: MediaController, main: Handler): JSONObject = onMain(main) {
        JSONObject()
            .put("state", when (c.playbackState) {
                Player.STATE_IDLE -> "IDLE"; Player.STATE_BUFFERING -> "BUFFERING"
                Player.STATE_READY -> "READY"; Player.STATE_ENDED -> "ENDED"; else -> "?"
            })
            .put("playWhenReady", c.playWhenReady)
            .put("isPlaying", c.isPlaying)
            .put("posMs", c.currentPosition)
            .put("error", c.playerError?.let { "${it.errorCodeName}: ${it.message} / ${it.cause}" })
            .put("item", c.currentMediaItem?.localConfiguration?.uri?.toString())
    }

    private fun status(app: Context, main: Handler): JSONObject {
        val out = JSONObject()
        val usb = ExclusiveUsbOutput.debugInstance
        out.put("usb", usb?.debugStatus()?.let { JSONObject(it.mapValues { (_, v) -> v ?: JSONObject.NULL }) })
        out.put("player", runCatching { playerJson(controller(app, main), main) }.getOrElse { JSONObject().put("error", it.toString()) })
        out.put("engine", AppSettings.audioEngineMode.value.name)
        out.put("bitPerfect", AppSettings.bitPerfect.value)
        out.put("outputDriver", AppSettings.outputDriver.value.name)
        out.put("dsdOutputMode", AppSettings.dsdOutputMode.value.name)
        out.put("playerVolume", AppSettings.playerVolume.value.toDouble())
        out.put("crossfadeSeconds", AppSettings.crossfadeSeconds.value)
        out.put("crossfadeMode", AppSettings.crossfadeMode.value.name)
        val snap = AudioOutputStatus.current.value
        out.put("route", "${snap.routeKind} '${snap.deviceName}'")
        out.put("sink", snap.sink)
        out.put("transport", "${snap.requestedTransportType}->${snap.transportType}")
        out.put("actual", "${snap.actualSampleRateHz}Hz enc=${snap.actualEncoding} ch=${snap.actualChannelCount}")
        out.put("fallback", "${snap.fallbackReason} ${snap.fallbackDetail}")
        out.put("pipeline", JSONObject().put("exact", snap.outputExact ?: JSONObject.NULL).put("detail", snap.outputExactDetail ?: "")
            .put("decoder", snap.decoderOutputEncoding ?: "").put("resampler", snap.resampler ?: "").put("bypassed", snap.dspBypassed)
            .put("volume", "${snap.volumeApplication} ${snap.volumeGain}").put("usb", snap.exclusiveUsbDetail ?: ""))
        out.put("mixerRateHz", snap.systemMixerRateHz)
        out.put("decoderName", snap.decoderName)
        val prof = ActiveOutputProfile.current()
        out.put("activeProfile", prof?.let { "${it.kind}/${it.id} rate=${it.sampleRateHz} buf=${it.bufferPreset}" })
        out.put("lyricsDelayMs", ActiveOutputProfile.lyricsDelayMs.value)
        out.put("eqToneDisabled", ActiveOutputProfile.eqToneDisabled())
        AppSettings.audiophileAudioState.value.let { s ->
            File(app.filesDir, "lab").mkdirs(); File(app.filesDir, "lab/settings.txt").writeText(s.toString() + "\n" + AppSettings.powerampEqState.value + "\n" + AppSettings.hibyMsebState.value)
            out.put("rs.type", s.resampler.type.name)
            out.put("rs.dither", s.resampler.dither.name)
            out.put("adv.usbSoftwareVolumeEnabled", s.advancedTweaks.usbSoftwareVolumeEnabled)
        }
        out.put("eq", AppSettings.powerampEqState.value.let { "equ=${it.equEnabled} tone=${it.toneEnabled} preamp=${it.preampDb} bands=${it.bands.map { b -> b.gainDb }}" })
        return out
    }

    private fun capture(app: Context, intent: Intent): JSONObject {
        val usb = ExclusiveUsbOutput.debugInstance
        val bytes = intent.getLongExtra("bytes", 1L shl 20)
        val waitMs = intent.getLongExtra("waitMs", 3_000L)
        val tag = intent.getStringExtra("tag") ?: "cap"
        if (usb == null || !usb.debugStartCapture(bytes)) {
            mixerStart(bytes)
            Thread.sleep(waitMs)
            return mixerTake(app, intent, tag)
        }
        val before = usb.debugStatus()
        Thread.sleep(waitMs)
        val data = usb.debugTakeCapture()
        val dir = File(app.filesDir, "lab").apply { mkdirs() }
        File(dir, "cap_$tag.bin").writeBytes(data)
        val meta = JSONObject(before.mapValues { (_, v) -> v ?: JSONObject.NULL })
        if (intent.getBooleanExtra("withStatus", false)) meta.put("page", status(app, Handler(Looper.getMainLooper())))
            .put("capturedBytes", data.size)
        File(dir, "cap_$tag.json").writeText(meta.toString())
        return meta.put("file", File(dir, "cap_$tag.bin").absolutePath)
    }

    /**
     * Without an exclusive USB stream the sound is read just before Android's own output, whichever
     * driver carries it: speaker, cable, Bluetooth. Written as packed 24-bit PCM like the DAC's bytes,
     * so the same tools check both; float carries 24 bits exactly.
     */
    private fun mixerStart(bytes: Long) {
        OutputMeter.capture = OutputMeter.Capture((bytes * 4 / 3).toInt().coerceAtLeast(1 shl 16))
    }

    private fun mixerTake(app: Context, intent: Intent, tag: String): JSONObject {
        val c = OutputMeter.capture ?: return JSONObject().put("error", "nothing was being captured")
        OutputMeter.capture = null
        val raw = java.nio.ByteBuffer.wrap(c.room.array(), 0, c.room.position()).order(java.nio.ByteOrder.nativeOrder())
        val float = c.encoding == androidx.media3.common.C.ENCODING_PCM_FLOAT
        val data = if (!float) c.room.array().copyOf(c.room.position()) else ByteArray(raw.remaining() / 4 * 3).also { out ->
            for (i in 0 until out.size / 3) {
                val v = Math.round(raw.getFloat(i * 4).toDouble() * 8_388_608.0).coerceIn(-8_388_608L, 8_388_607L).toInt()
                out[i * 3] = v.toByte(); out[i * 3 + 1] = (v shr 8).toByte(); out[i * 3 + 2] = (v shr 16).toByte()
            }
        }
        val dir = File(app.filesDir, "lab").apply { mkdirs() }
        File(dir, "cap_$tag.bin").writeBytes(data)
        val meta = JSONObject().put("mixer", true).put("output", c.output).put("encoding", c.encoding)
            .put("wireBits", if (float) 24 else 16).put("rateHz", c.rate).put("capturedBytes", data.size)
        if (intent.getBooleanExtra("withStatus", false)) meta.put("page", status(app, Handler(Looper.getMainLooper())))
        File(dir, "cap_$tag.json").writeText(meta.toString())
        return meta.put("file", File(dir, "cap_$tag.bin").absolutePath)
    }

    private fun take(app: Context, intent: Intent): JSONObject {
        val tag = intent.getStringExtra("tag") ?: "take"
        if (OutputMeter.capture != null) return mixerTake(app, intent, tag)
        val usb = ExclusiveUsbOutput.debugInstance ?: return JSONObject().put("error", "no USB output")
        ExclusiveUsbOutput.debugArmCapture = 0L
        val data = usb.debugTakeCapture()
        val dir = File(app.filesDir, "lab").apply { mkdirs() }
        File(dir, "cap_$tag.bin").writeBytes(data)
        val meta = JSONObject(usb.debugStatus().mapValues { (_, v) -> v ?: JSONObject.NULL })
            .put("capturedBytes", data.size)
        return meta.put("file", File(dir, "cap_$tag.bin").absolutePath)
    }

    companion object {
        @Volatile private var savedEq: com.music.bitchord.ui.reference.PowerampEqState? = null
        @Volatile private var savedState: com.music.bitchord.ui.audiophile.AudiophileAudioState? = null
        @Volatile private var savedMseb: com.music.bitchord.ui.reference.MsebState? = null
        const val TAG = "AUDIO_LAB"
        @Volatile private var cached: MediaController? = null
        @Volatile private var savedQueue: SavedQueue? = null
    }
}
