package com.music.bitchord.playback.reference.paws

import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Byte-level conversion between canonical Float32 samples and the PAWS WAV pipe
 * formats (PCM_FLOAT32, PCM_S32). S32 uses the full signed 32-bit range with
 * saturation at +/-1.0f; Float64 and raw DSD never enter this pipe.
 */
internal object PawsPcmConvert {
    private const val S32_SCALE = 2_147_483_648f

    fun bytesPerSample(format: Int): Int = PawsAbi.bytesPerSample(format)

    /** Encodes [count] float samples from [samples] into [out] at its current position. */
    fun encodeFloats(samples: FloatArray, offset: Int, count: Int, format: Int, out: ByteBuffer) {
        when (format) {
            PawsAbi.PCM_FLOAT32 -> {
                val view = out.asFloatBuffer()
                view.put(samples, offset, count)
                out.position(out.position() + count * Float.SIZE_BYTES)
            }
            PawsAbi.PCM_S32 -> {
                val view = out.asIntBuffer()
                for (index in 0 until count) {
                    view.put(floatToS32(samples[offset + index]))
                }
                out.position(out.position() + count * Int.SIZE_BYTES)
            }
            else -> throw PawsReferenceException(
                "PAWS pipe cannot encode ${PawsPcmPipeFormat.name(format)}; only PCM_FLOAT32/PCM_S32",
            )
        }
    }

    /** Decodes [byteCount] bytes from [src] (starting at its position) into [dst] floats. */
    fun decodeToFloats(src: ByteBuffer, byteCount: Int, format: Int, dst: FloatArray, dstOffset: Int): Int {
        when (format) {
            PawsAbi.PCM_FLOAT32, PawsAbi.PCM_S32, PawsAbi.PCM_S16 -> Unit
            else -> throw PawsReferenceException(
                "PAWS output cannot decode ${PawsPcmPipeFormat.name(format)}; " +
                    "the Cc tap is s16, the WAV input is Float32/S32",
            )
        }
        val samples = byteCount / bytesPerSample(format)
        when (format) {
            PawsAbi.PCM_FLOAT32 -> {
                val view = src.asFloatBuffer()
                view.limit(samples)
                view.get(dst, dstOffset, samples)
            }
            PawsAbi.PCM_S32 -> {
                val view = src.asIntBuffer()
                view.limit(samples)
                for (index in 0 until samples) {
                    dst[dstOffset + index] = s32ToFloat(view.get())
                }
            }
            PawsAbi.PCM_S16 -> {
                val view = src.asShortBuffer()
                view.limit(samples)
                for (index in 0 until samples) {
                    dst[dstOffset + index] = view.get() / 32768f
                }
            }
            else -> throw PawsReferenceException(
                "PAWS pipe cannot decode ${PawsPcmPipeFormat.name(format)}; only PCM_FLOAT32/PCM_S32",
            )
        }
        src.position(src.position() + samples * bytesPerSample(format))
        return samples
    }

    /** Saturation-preserving float -> S32 sample. */
    fun floatToS32(value: Float): Int {
        if (value.isNaN()) return 0
        return (value.coerceIn(-1f, 1f) * S32_SCALE).toInt()
    }

    /** S32 sample -> normalized float in [-1.0, 1.0] (Int.MAX_VALUE rounds to 2^31f). */
    fun s32ToFloat(bits: Int): Float = bits.toFloat() / S32_SCALE

    fun directBuffer(capacityBytes: Int): ByteBuffer =
        ByteBuffer.allocateDirect(capacityBytes).order(ByteOrder.LITTLE_ENDIAN)
}
