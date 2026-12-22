package com.music.bitchord.playback.audio

/** Stateful SoX VHQ stream used at L6, after DSP and before quantization. */
internal class AurisDspResampler {
    private var handle = 0L

    /** [steep]: SoX's steep filter (SOXR_STEEP_FILTER), a sharper transition band. */
    fun configure(
        inputRate: Int,
        outputRate: Int,
        channels: Int,
        cutoffPercent: Float,
        /** 0 linear, 1 minimum, 2 intermediate. */
        phase: Int,
        steep: Boolean = false,
    ) {
        reset()
        if (!AurisDspNative.available || inputRate == outputRate) return
        handle = AurisDspNative.nativeResamplerCreate(
            inputRate,
            outputRate,
            channels,
            (cutoffPercent * 10f).toInt().coerceIn(800, 997),
            phase,
            steep,
        )
    }

    fun process(
        input: FloatArray,
        inputFrames: Int,
        output: FloatArray,
        outputCapacityFrames: Int,
        channels: Int,
    ): Int {
        if (handle == 0L) {
            if (inputFrames > outputCapacityFrames) return 0
            System.arraycopy(input, 0, output, 0, inputFrames * channels)
            return inputFrames
        }
        return AurisDspNative.nativeResamplerProcess(handle, input, inputFrames, output, outputCapacityFrames)
    }

    val isActive: Boolean get() = handle != 0L

    fun reset() {
        if (handle != 0L) AurisDspNative.nativeResamplerReset(handle)
    }

    fun release() {
        if (handle != 0L) {
            AurisDspNative.nativeResamplerDestroy(handle)
            handle = 0L
        }
    }
}
