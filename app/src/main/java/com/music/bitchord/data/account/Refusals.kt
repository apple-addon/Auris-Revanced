package com.music.bitchord.data.account

import com.music.bitchord.data.Http
import com.music.bitchord.ui.appText
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** Why the addon does not answer this phone, though the plan runs. */
internal enum class Refusal(val code: String) {
    OTHER_PLACE("other_place"),

    /** As many devices play as may at the same time; see [Turn]. */
    THREE_PLAYING("three_playing"),
    TOO_MANY_DEVICES("too_many_devices"),
    DEVICE_REMOVED("device_removed"),

    /** The owner stopped a link that was used in many places. */
    STOPPED("stopped"),

    /** Paid by UPI, and asked for from outside India. */
    INDIA_ONLY("india_only"),

    /** The member's own subscription at Apple, not the plan. */
    APPLE_ENDED("apple_ended"),
    ;

    val words: String
        get() = when (this) {
            OTHER_PLACE -> appText("Another device is playing")
            THREE_PLAYING -> appText("Three devices are playing on your network")
            TOO_MANY_DEVICES -> appText("Your account is on as many devices as it can be.")
            DEVICE_REMOVED -> appText("This phone was removed from your account. Sign in to use it here again.")
            STOPPED -> appText("Your place has been stopped because your link was used in many places. Please write to us.")
            INDIA_ONLY -> appText("Your plan was paid in India and plays in India. If you use a VPN, switch it off.")
            APPLE_ENDED -> appText("Your Apple Music subscription has ended. Renew it with Apple, and your songs play again a few minutes later.")
        }

    companion object {
        fun of(code: String?): Refusal? = entries.firstOrNull { it.code == code }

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

    /** Put away by the listener: not asked again until something was played or a minute has gone. */
    private var quietUntil = 0L

    fun install() {
        Http.onRefused = { code, body -> Refusal.of(code)?.let { seen(it, body) } }
    }

    private fun seen(refusal: Refusal, body: String) {
        when (refusal) {
            Refusal.DEVICE_REMOVED -> scope.launch { Devices.removed() }
            Refusal.TOO_MANY_DEVICES -> scope.launch { Devices.again() }
            Refusal.OTHER_PLACE, Refusal.THREE_PLAYING -> TurnAnswers.question(body)?.let { Turn.refused(it) }
            Refusal.STOPPED -> if (System.currentTimeMillis() > quietUntil) _open.value = refusal
            // Said where the song or the page would have been; there is nothing to choose.
            Refusal.INDIA_ONLY, Refusal.APPLE_ENDED -> Unit
        }
    }

    fun putAway() {
        quietUntil = System.currentTimeMillis() + 60_000L
        _open.value = null
    }
}
