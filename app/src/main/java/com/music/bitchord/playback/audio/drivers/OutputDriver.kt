package com.music.bitchord.playback.audio.drivers

/** User-selectable physical output backend, independent of reference DSP mode. */
enum class OutputDriver(val label: String, val sharingLabel: String) {
    AUDIO_TRACK("AudioTrack", "Shared"),
    HI_RES("Hi-Res", "Direct"),
    USB_EXCLUSIVE("USB Exclusive", "Exclusive"),
    AAUDIO("AAudio", "Exclusive / MMAP"),
    OPENSL_ES("OpenSL ES", "Shared"),
    USB_SYSTEM_BIT_PERFECT("USB System Bit-Perfect", "Direct"),
}

enum class DsdOutputMode(val label: String, val nativeValue: Int) {
    PCM("PCM", 1),
    DOP("DoP", 2),
    NATIVE_RAW("Native Raw", 4),
}

/**
 * Native UAC2 DSD slot packing. U32_BE is the verified default (XMOS/UA4
 * style); U32_LE byte-swaps each four-byte channel slot for DACs that expect
 * DSD_U32_LE; DOP_ONLY refuses raw slots even when Native Raw is selected.
 */
enum class DsdPackingMode(val label: String) {
    U32_BE("U32_BE"),
    U32_LE("U32_LE"),
    DOP_ONLY("DoP only"),
}

/** Apply the packing policy without touching the DSP or DSD-rate choice. */
fun DsdOutputMode.withPacking(packing: DsdPackingMode): DsdOutputMode =
    if (this == DsdOutputMode.NATIVE_RAW && packing == DsdPackingMode.DOP_ONLY) {
        DsdOutputMode.DOP
    } else {
        this
    }

data class OutputDriverTelemetry(
    val driver: String,
    val sharing: String,
    val sampleRateHz: Int,
    val bitDepth: Int,
    val bufferMs: Int,
    val xruns: Long?,
    val detail: String? = null,
)
