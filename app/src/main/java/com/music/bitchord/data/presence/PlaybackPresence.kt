package com.music.bitchord.data.presence

import kotlinx.coroutines.withTimeoutOrNull
import android.os.PowerManager
import android.content.Context
import android.os.SystemClock
import com.music.bitchord.BuildConfig
import com.music.bitchord.auth.AppAuth
import com.music.bitchord.data.Http
import com.music.bitchord.data.NerdStats
import com.music.bitchord.data.apple.AppleManifestLocator
import com.music.bitchord.data.model.Song
import com.music.bitchord.data.model.artworkAt
import com.music.bitchord.data.model.durationMillis
import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.data.sources.SourceTrackKeys
import com.music.bitchord.data.sources.module.AurisModuleIdentity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.UUID
import java.util.concurrent.TimeUnit

/**
 * Appix's own presence: tells our server what this signed-in listener is
 * playing, so its live page and statistics show what was heard instead of
 * guessing from what was downloaded.
 *
 * The player calls in on its own thread; everything slow happens on one
 * background worker, and a failure is never more than a late report. Plays that
 * could not be sent (no network, Offline mode) are kept and sent later.
 *
 * Nothing is sent when signed out, with [AppSettings.sharePlayback] off, or for
 * the listener's own files.
 */
object PlaybackPresence {
    private const val PATH = "/account/api/presence"
    private const val PREFS = "playback_presence"
    private const val KEY_DEVICE = "device"
    private const val KEY_OWNER = "owner"
    private const val KEY_WAITING = "waiting"

    /** Lets a run of skips, or the pause around a seek, settle into one report. */
    private const val SETTLE_MS = 1_500L

    /** The server counts the position on by itself, so this only confirms it. */
    private const val ROUTINE_MS = 120_000L
    private const val ART_PX = 300

    /** Long enough for the settling, one call and its first repeats. */
    private const val AWAKE_MS = 20_000L
    private val JSON = "application/json".toMediaType()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val wake = Channel<Unit>(Channel.CONFLATED)
    private val ledger = PlayLedger { UUID.randomUUID().toString() }
    private var appContext: Context? = null
    private var lastAskedAt = 0L

    /** Ends the settling early: a stop is final, and the app may be gone a moment later. */
    private val hurry = Channel<Unit>(Channel.CONFLATED)

    /** Reports in a row that did not get through. */
    @Volatile private var failures = 0

    /**
     * Held from a pause until its report is out. With the screen off the phone sleeps as soon as the
     * music stops, before the report had settled, and the server showed the song as playing.
     */
    private var awake: PowerManager.WakeLock? = null

    /** Once the server has been told something, it also has to be told it ended. */
    @Volatile private var announced = false

    @Synchronized
    fun start(context: Context) {
        if (appContext != null) return
        val app = context.applicationContext
        appContext = app
        awake = runCatching {
            (app.getSystemService(Context.POWER_SERVICE) as PowerManager)
                .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "appix:presence").apply { setReferenceCounted(false) }
        }.getOrNull()
        scope.launch {
            val prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            prefs.getString(KEY_WAITING, null)?.let { saved ->
                synchronized(ledger) { ledger.restore(saved) }
            }
            for (ignored in wake) {
                withTimeoutOrNull(SETTLE_MS) { hurry.receive() }
                val through = runCatching { send(app) }.getOrDefault(false)
                runCatching { awake?.let { if (it.isHeld) it.release() } }
                if (through) failures = 0 else tryAgain()
            }
        }
    }

    /**
     * A report lost to a dead line used to be lost for good: after a pause nothing else is sent, so
     * the server went on showing the song as playing.
     */
    private fun tryAgain() {
        val wait = presenceRetryMs(failures++) ?: return
        val attempt = failures
        scope.launch {
            delay(wait)
            // A newer report has been through, or is on its way with the newest state.
            if (failures == attempt) wake.trySend(Unit)
        }
    }

    /**
     * What the player is doing right now. [again] marks the same song starting
     * over by itself; [routine] is a sampler tick rather than a change.
     */
    fun update(
        song: Song?,
        positionMs: Long,
        durationMs: Long,
        playing: Boolean,
        stats: NerdStats.Snapshot?,
        speed: Float,
        again: Boolean = false,
        routine: Boolean = false,
    ) {
        if (appContext == null) return
        if (song == null || !AppSettings.sharePlayback.value || AppAuth.session.value == null || isOwnFile(song)) {
            stopped()
            return
        }
        val now = SystemClock.elapsedRealtime()
        val news = synchronized(ledger) {
            ledger.update(
                key = song.queueEntryId.orEmpty() + "|" + song.videoId,
                song = PresenceSong(
                    id = songId(song.videoId, ::isAppleConfig),
                    title = song.title,
                    artist = song.artist,
                    album = song.albumName.orEmpty(),
                    artwork = song.artworkAt(ART_PX)?.takeIf { it.startsWith("https://") }.orEmpty(),
                ),
                positionMs = positionMs,
                durationMs = durationMs.takeIf { it > 0 } ?: song.durationMillis(),
                playing = playing,
                audio = presenceAudio(stats),
                speed = speed,
                again = again,
                now = now,
                wall = System.currentTimeMillis(),
            )
        }
        if (news || !routine || now - lastAskedAt >= ROUTINE_MS) ask(now, stayAwake = !playing)
    }

    /** The player is gone, or what it plays is not for us. */
    fun stopped() {
        val now = SystemClock.elapsedRealtime()
        if (synchronized(ledger) { ledger.stop(now) }) {
            ask(now, stayAwake = true)
            hurry.trySend(Unit)
        }
    }

    private fun ask(now: Long, stayAwake: Boolean) {
        lastAskedAt = now
        failures = 0
        if (stayAwake) runCatching { awake?.acquire(AWAKE_MS) }
        wake.trySend(Unit)
    }

    /** True when there is nothing left to tell. */
    private fun send(app: Context): Boolean {
        val prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val session = AppAuth.session.value
        val token = session?.sessionToken.orEmpty()
        if (session == null || token.isBlank()) {
            synchronized(ledger) { ledger.clear() }
            announced = false
            prefs.edit().remove(KEY_WAITING).remove(KEY_OWNER).apply()
            return true
        }
        // One person's plays never go out under another's name.
        val owner = session.provider + ":" + session.subject
        val before = prefs.getString(KEY_OWNER, null)
        if (before != owner) {
            if (before != null) synchronized(ledger) { ledger.clear() }
            prefs.edit().putString(KEY_OWNER, owner).remove(KEY_WAITING).apply()
        }

        var more = true
        while (more) {
            val body = synchronized(ledger) {
                if (!ledger.hasPlay && ledger.finishedCount == 0 && !announced) return true
                ledger.report(SystemClock.elapsedRealtime(), System.currentTimeMillis())
            }
            val count = body.getJSONArray("done").length()
            // Offline mode is a choice, not a fault: what was played is sent when it ends.
            val offline = AppSettings.offlineMode.value
            val sent = !offline && post(token, device(app), body)
            synchronized(ledger) {
                if (sent) ledger.delivered(count)
                more = sent && count > 0 && ledger.finishedCount > 0
                prefs.edit().putString(KEY_WAITING, ledger.save()).apply()
            }
            if (sent) announced = body.optString("state") != "stopped" else return offline
        }
        return true
    }

    private fun post(token: String, device: String, body: org.json.JSONObject): Boolean = runCatching {
        body.put("device", device).put("version", BuildConfig.VERSION_NAME)
        val request = Request.Builder()
            .url(AurisModuleIdentity.SITE + PATH)
            .header("Authorization", "Bearer $token")
            .post(body.toString().toRequestBody(JSON))
            .build()
        val call = Http.client.newCall(request)
        call.timeout().timeout(15, TimeUnit.SECONDS)
        call.execute().use { it.isSuccessful }
    }.getOrDefault(false)

    /** Random and local to this install: tells two phones on one account apart. */
    private fun device(app: Context): String {
        val prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        prefs.getString(KEY_DEVICE, null)?.let { return it }
        return UUID.randomUUID().toString().also { prefs.edit().putString(KEY_DEVICE, it).apply() }
    }

    private fun isAppleConfig(configId: String): Boolean =
        AppleManifestLocator.isAppleConfigCached(configId) == true

    /** A file on the phone is keyed by its own address. */
    private fun isOwnFile(song: Song): Boolean = "://" in song.videoId || song.videoId.startsWith("/")
}

/** How long to wait before a lost report is sent again; null after about an hour. */
internal fun presenceRetryMs(failures: Int): Long? = when {
    failures > 15 -> null
    else -> longArrayOf(3_000L, 10_000L, 30_000L, 60_000L, 120_000L, 300_000L).let { it[minOf(failures, it.size - 1)] }
}

/** Apple songs by their catalogue number, as the server knows them already. */
internal fun songId(videoId: String, isApple: (String) -> Boolean): String {
    val (config, track) = SourceTrackKeys.parse(videoId) ?: return "yt.$videoId"
    return if (isApple(config)) track else "src.$track"
}

/** The measured format under the names the server uses, or null before there is one. */
internal fun presenceAudio(stats: NerdStats.Snapshot?): PresenceAudio? {
    val mime = stats?.mimeType ?: return null
    val codec = NerdStats.codecLabel(mime).orEmpty()
    val (quality, variant) = when {
        stats.isDolbyAtmos -> "Dolby Atmos" to "atmos"
        stats.isHiRes -> "Hi-Res Lossless" to "hires"
        stats.isLossless -> "Lossless" to "lossless"
        codec.startsWith("AAC") -> "AAC" to "low"
        else -> codec.ifBlank { "Lossy" } to "other"
    }
    return PresenceAudio(
        quality = quality,
        variant = variant,
        codec = codec,
        sampleRateHz = stats.sampleRateHz ?: 0,
        bitDepth = stats.bitDepth ?: 0,
        channels = stats.channels ?: 0,
        bitrateKbps = stats.displayBitrateKbps() ?: 0,
    )
}
