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
    /** Somebody pressed play on another device of the account; see [Turn]. */
    OTHER_DEVICE("other_place"),
    TOO_MANY_DEVICES("too_many_devices"),
    DEVICE_REMOVED("device_removed"),

    /** The owner stopped a link that was used in many places. */
    STOPPED("stopped"),
    ;

    val words: String
        get() = when (this) {
            OTHER_DEVICE -> appText("Second device started playing")
            TOO_MANY_DEVICES -> appText("Your account is on three devices already.")
            DEVICE_REMOVED -> appText("This phone was removed from your account. Sign in to use it here again.")
            STOPPED -> appText("Your place has been stopped because your link was used in many places. Please write to us.")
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
        Http.onRefused = { code -> Refusal.of(code)?.let(::seen) }
    }

    private fun seen(refusal: Refusal) {
        when (refusal) {
            Refusal.DEVICE_REMOVED -> scope.launch { Devices.removed() }
            Refusal.TOO_MANY_DEVICES -> scope.launch { Devices.again() }
            Refusal.OTHER_DEVICE -> Turn.refused()
            Refusal.STOPPED -> if (System.currentTimeMillis() > quietUntil) _open.value = refusal
        }
    }

    fun putAway() {
        quietUntil = System.currentTimeMillis() + 60_000L
        _open.value = null
    }
}
