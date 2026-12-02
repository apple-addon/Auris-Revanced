package com.music.bitchord.playback.audio

/** Stateful integer quantizer/dither for the USB exclusive integer path. */
internal class AurisDspQuantizer {
    private var handle = 0L

    fun configure(sampleRate: Int, channels: Int) {
        if (!AurisDspNative.available) return
        if (handle == 0L) handle = AurisDspNative.nativeCreate(sampleRate, channels)
        else AurisDspNative.nativeConfigure(handle, sampleRate, channels)
    }

    fun quantize16(samples: FloatArray, frames: Int, out: ByteArray, dither: Boolean, shaped: Int) {
        if (handle == 0L) return
        AurisDspNative.nativeQuantize16(handle, samples, frames, out, dither, shaped)
    }

    fun quantize24(samples: FloatArray, frames: Int, out: ByteArray, dither: Boolean, shaped: Int) {
        if (handle == 0L) return
        AurisDspNative.nativeQuantize24(handle, samples, frames, out, dither, shaped)
    }

    fun reset() {
        if (handle != 0L) AurisDspNative.nativeReset(handle)
    }

    fun release() {
        if (handle != 0L) {
            AurisDspNative.nativeDestroy(handle)
            handle = 0L
        }
    }
}
