package com.music.bitchord.data.account

import com.music.bitchord.data.Http
import com.music.bitchord.data.apple.AppleManifestLocator
import com.music.bitchord.ui.appText
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject

/** Why the addon does not answer this phone, though the plan runs. */
internal enum class Refusal(val code: String) {
    OTHER_PLACE("other_place"),
    TOO_MANY_DEVICES("too_many_devices"),
    DEVICE_REMOVED("device_removed"),

    /** The owner stopped a link that was used in many places. */
    STOPPED("stopped"),
    ;

    val words: String
        get() = when (this) {
            OTHER_PLACE -> appText("Your account is playing in another place.")
            TOO_MANY_DEVICES -> appText("Your account is on three devices already.")
            DEVICE_REMOVED -> appText("This phone was removed from your account. Sign in to use it here again.")
            STOPPED -> appText("Your place has been stopped because your link was used in many places. Please write to us.")
        }

    companion object {
        fun of(code: String?): Refusal? = entries.firstOrNull { it.code == code }

        /**
         * The device of the account that plays now, "POCO X6 Pro 5G"; "" when the server does not
         * say, as for another app that uses the link. It answers the first question everybody has.
         */
        fun playingOn(body: String): String =
            runCatching { JSONObject(body).run { if (isNull("on")) "" else getString("on") } }.getOrDefault("").trim().take(60)

        /** What the player says in place of the song; null for an ended plan or anything else. */
        fun wordsIn(body: String): String? {
            val refusal = inBody(body) ?: return null
            val device = playingOn(body)
            return if (refusal == OTHER_PLACE && device.isNotEmpty()) {
                appText("Your account is playing on %1\$s, in another place.", device)
            } else {
                refusal.words
            }
        }

        /** From the body of a 402; null for an ended plan or anything else. */
        fun inBody(body: String): Refusal? = of(CODE.find(body)?.groupValues?.get(1))

        private val CODE = Regex("\"code\"\\s*:\\s*\"([a-z_]+)\"")
    }
}

/** The one question a refusal raises, asked once however many requests were refused. */
internal object Refusals {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val _open = MutableStateFlow<Refusal?>(null)
    val open: StateFlow<Refusal?> = _open.asStateFlow()

    /** The device that plays while [open] is [Refusal.OTHER_PLACE]; "" when that is not known. */
    @Volatile
    var playingOn: String = ""
        private set

    /** Put away by the listener: not asked again until something was played or a minute has gone. */
    private var quietUntil = 0L

    fun install() {
        Http.onRefused = { code, body -> Refusal.of(code)?.let { seen(it, body) } }
    }

    private fun seen(refusal: Refusal, body: String) {
        when (refusal) {
            Refusal.DEVICE_REMOVED -> scope.launch { Devices.removed() }
            Refusal.TOO_MANY_DEVICES -> scope.launch { Devices.again() }
            Refusal.OTHER_PLACE, Refusal.STOPPED -> if (System.currentTimeMillis() > quietUntil) {
                playingOn = Refusal.playingOn(body)
                _open.value = refusal
            }
        }
    }

    fun putAway() {
        quietUntil = System.currentTimeMillis() + 60_000L
        _open.value = null
    }

    sealed interface Moved
    data object Here : Moved
    /** Moved a moment ago: not again before [seconds] have gone. */
    data class Wait(val seconds: Int) : Moved
    data object Failed : Moved

    /** The account plays here from now on, and no longer where it did. */
    suspend fun playHere(): Moved = withContext(Dispatchers.IO) {
        val base = AppleManifestLocator.ownBase() ?: return@withContext Failed
        runCatching {
            Http.client.newCall(Request.Builder().url(base.trimEnd('/') + "/here").post(ByteArray(0).toRequestBody()).build()).execute().use { response ->
                when {
                    response.isSuccessful -> Here
                    response.code == 429 -> Wait(runCatching { JSONObject(response.body?.string().orEmpty()).optInt("wait", 30) }.getOrDefault(30))
                    else -> throw IOException("HTTP ${response.code}")
                }
            }
        }.getOrDefault(Failed).also { if (it == Here) _open.value = null }
    }
}
