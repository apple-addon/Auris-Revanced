package com.music.bitchord.data.account

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.os.SystemClock
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import com.music.bitchord.data.Http
import com.music.bitchord.data.TrackLog
import com.music.bitchord.data.apple.AppleManifestLocator
import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.data.sources.addon.SongOpening
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.json.JSONObject

/**
 * Whose turn it is, of the devices of one account. See [TurnKeeper] for the rules.
 *
 * Asked and told over the app's own connection, the one the sound comes through: a link somebody
 * typed in has no signed number, and the server knows the phone by its connection then.
 */
internal object Turn {
    private val keeper = TurnKeeper(
        scope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
        ask = ::ask,
        take = ::take,
        stop = { stopped ->
            TrackLog.d("BitChord", "TURN went to another device: $stopped")
            stopped.forEach { stops[it]?.invoke() }
        },
        now = SystemClock::elapsedRealtime,
    )

    private val stops = ConcurrentHashMap<TurnKeeper.Source, () -> Unit>()

    /** The link that sounds or was pressed last; the listener's own one until then. */
    @Volatile
    private var base: String? = null

    /** "Second device started playing", with a button to switch back. */
    val question: StateFlow<Boolean> get() = keeper.question
    val here: Boolean get() = keeper.here
    val last: TurnKeeper.Source get() = keeper.last

    /** [client] for the player: what it asks for sound follows the turn. */
    fun over(client: OkHttpClient): OkHttpClient =
        client.newBuilder().apply { interceptors().add(0, TurnGate(keeper)) }.build()

    fun start(context: Context) {
        SongOpening.listening = { here }
        SongOpening.turnHad = { claimed() }
        CoroutineScope(Dispatchers.Main).launch {
            ProcessLifecycleOwner.get().lifecycle.addObserver(
                object : DefaultLifecycleObserver {
                    override fun onStart(owner: LifecycleOwner) = keeper.appOpened()
                },
            )
        }
        val manager = context.applicationContext.getSystemService(ConnectivityManager::class.java) ?: return
        runCatching {
            manager.registerDefaultNetworkCallback(
                object : ConnectivityManager.NetworkCallback() {
                    override fun onAvailable(network: Network) = keeper.networkChanged()
                },
            )
        }
    }

    /** How [source] is stopped when somebody presses play elsewhere. Called on any thread. */
    fun stopWith(source: TurnKeeper.Source, stop: (() -> Unit)?) {
        if (stop == null) stops.remove(source) else stops[source] = stop
    }

    fun pressed(source: TurnKeeper.Source, link: String? = null) {
        base = link
        keeper.pressed(source)
    }

    fun playing(source: TurnKeeper.Source, on: Boolean, link: String? = null) {
        if (on) base = link
        keeper.playing(source, on)
    }

    fun refused() = keeper.refused()
    fun claimed(): Boolean = keeper.claimedBlocking()
    fun putAway() = keeper.putAway()

    private val patient: OkHttpClient by lazy {
        Http.client.newBuilder().readTimeout(35, TimeUnit.SECONDS).callTimeout(45, TimeUnit.SECONDS).cache(null).build()
    }
    private val quick: OkHttpClient by lazy {
        Http.client.newBuilder().callTimeout(6, TimeUnit.SECONDS).cache(null).build()
    }

    private fun link(): String? =
        (base ?: AppleManifestLocator.ownBase())?.trimEnd('/')?.takeUnless { AppSettings.effectiveOffline.value }

    private suspend fun ask(): TurnKeeper.Answer {
        val link = link() ?: return TurnKeeper.Answer.FAILED
        val (code, body) = patient.newCall(Request.Builder().url("$link/turn").build()).answer() ?: return TurnKeeper.Answer.FAILED
        return answerOf(code, body)
    }

    private suspend fun take(): TurnKeeper.Taken {
        val link = link() ?: return TurnKeeper.Taken.Failed
        val began = SystemClock.elapsedRealtime()
        val (code, body) = quick.newCall(Request.Builder().url("$link/here").post(ByteArray(0).toRequestBody()).build()).answer()
            ?: return TurnKeeper.Taken.Failed
        TrackLog.d("BitChord", "TURN taken: $code after ${SystemClock.elapsedRealtime() - began} ms")
        return takenOf(code, body)
    }

    internal fun answerOf(code: Int, body: String): TurnKeeper.Answer = when {
        code != 200 -> TurnKeeper.Answer.FAILED
        runCatching { JSONObject(body).getBoolean("mine") }.getOrDefault(true) -> TurnKeeper.Answer.MINE
        else -> TurnKeeper.Answer.THEIRS
    }

    internal fun takenOf(code: Int, body: String): TurnKeeper.Taken = when (code) {
        in 200..299 -> TurnKeeper.Taken.Done
        429 -> TurnKeeper.Taken.Wait(runCatching { kotlin.math.ceil(JSONObject(body).getDouble("wait")).toInt() }.getOrDefault(15))
        else -> TurnKeeper.Taken.Failed
    }

    /** Code and words of the answer; null without one. Stops waiting, and asking, when the caller does. */
    private suspend fun Call.answer(): Pair<Int, String>? = suspendCancellableCoroutine { waiting ->
        waiting.invokeOnCancellation { cancel() }
        enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) = waiting.resume(null)
            override fun onResponse(call: Call, response: Response) =
                waiting.resume(runCatching { response.use { it.code to it.body.string() } }.getOrNull())
        })
    }
}
