package com.music.bitchord.playback.reference

/**
 * Outcome of one native control write (plus its readback, where the contract
 * provides one). Every HiBy control write returns one of these instead of
 * throwing: a readback mismatch or a failed native call must never kill
 * playback, it is surfaced to telemetry instead.
 *
 * Sources: `docs/native_audit/discovered_contracts.json` (`hiby.mseb`,
 * `hiby.peq`) and `docs/hiby_mseb_map.md`.
 */
sealed interface NativeSettingState<out T> {
    /** The DspUtil key, SmartAv attribute key, module name or plugin path the state belongs to. */
    val key: String

    /** Write returned and the native readback matches the requested value. */
    data class Verified<T>(
        override val key: String,
        val value: T,
        val readback: T,
    ) : NativeSettingState<T>

    /**
     * Write returned but the native readback differs from the requested value.
     * Returned, never thrown; the caller decides how to surface it.
     */
    data class ReadbackMismatch<T>(
        override val key: String,
        val value: T,
        val readback: T,
    ) : NativeSettingState<T>

    /** The write or the readback itself failed (exception, missing host, rejected call). */
    data class Error(
        override val key: String,
        val message: String,
    ) : NativeSettingState<Nothing>
}

fun NativeSettingState<*>.isVerified(): Boolean = this is NativeSettingState.Verified

/** One-line human-readable form for telemetry failure text. */
fun NativeSettingState<*>.describe(): String = when (this) {
    is NativeSettingState.Verified -> "$key=${value.pretty()} verified"
    is NativeSettingState.ReadbackMismatch -> "$key=${value.pretty()} readback=${readback.pretty()} MISMATCH"
    is NativeSettingState.Error -> "$key ERROR: $message"
}

private fun Any?.pretty(): String = when (this) {
    null -> "null"
    is FloatArray -> joinToString(prefix = "[", postfix = "]") { it.toString() }
    is IntArray -> joinToString(prefix = "[", postfix = "]") { it.toString() }
    is Array<*> -> joinToString(prefix = "[", postfix = "]") { it.pretty() }
    else -> toString()
}
