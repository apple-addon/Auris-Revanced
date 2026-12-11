package com.music.bitchord.playback.audio

/** JNI surface for the 64-bit double DSP engine. All buffers are direct/primitive. */
internal object AurisDspNative {
    val available: Boolean = runCatching { System.loadLibrary("aurisdsp") }.isSuccess

    external fun nativeCreate(sampleRate: Int, channels: Int): Long
    external fun nativeDestroy(handle: Long)
    external fun nativeConfigure(handle: Long, sampleRate: Int, channels: Int)
    external fun nativeSetConfig(handle: Long, config: DoubleArray): Boolean
    external fun nativeProcess(handle: Long, samples: FloatArray, frames: Int)
    external fun nativeReset(handle: Long)
    external fun nativeTelemetry(handle: Long, out: DoubleArray)
    external fun nativeQuantize16(
        handle: Long, input: FloatArray, frames: Int,
        output: ByteArray, dither: Boolean, shaped: Int,
    )
    external fun nativeQuantize24(
        handle: Long, input: FloatArray, frames: Int,
        output: ByteArray, dither: Boolean, shaped: Int,
    )
    external fun nativeResamplerCreate(
        inRate: Int, outRate: Int, channels: Int,
        cutoffPermille: Int, minimumPhase: Boolean, steep: Boolean,
    ): Long
    external fun nativeResamplerProcess(
        handle: Long, input: FloatArray, inputFrames: Int,
        output: FloatArray, outputCapacityFrames: Int,
    ): Int
    external fun nativeResamplerReset(handle: Long)
    external fun nativeResamplerDestroy(handle: Long)

    // DSD Remastering (auris_dsd_modulator.cpp).
    external fun nativeDsdCreate(channels: Int, upFactor: Int, gainDb: Double): Long
    external fun nativeDsdProcess(handle: Long, input: FloatArray, frames: Int, output: ByteArray): Int
    external fun nativeDsdReset(handle: Long)
    external fun nativeDsdLoopResets(handle: Long): Long
    external fun nativeDsdDestroy(handle: Long)
}
