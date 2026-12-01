package com.music.bitchord.playback.reference.paws

/**
 * Explicit PAWS sink model.
 *
 * [SINK_TAP] reads post-DSP PCM back from the Cc output. Only the
 * signature-gated `output.cc` exposes that native ref, so on a re-signed build
 * this mode fails closed.
 *
 * [SINK_DIRECT] feeds PCM into the live Pipeline2 graph through its WAV pipe
 * (`native_request_open("pipe:<fd>")`) and lets PAWS drive a real registered
 * output (osl/usbx/aa). No sample is read back and none is faked.
 */
enum class PawsSinkMode {
    SINK_TAP,
    SINK_DIRECT;

    fun requireSupported() {
        // Both modes are explicit contracts; failures are reported by the host
        // with the exact native status, never silently converted.
        check(this == SINK_TAP || this == SINK_DIRECT)
    }

    val isImplemented: Boolean get() = this == SINK_TAP || this == SINK_DIRECT
}
