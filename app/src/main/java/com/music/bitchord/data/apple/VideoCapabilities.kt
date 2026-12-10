package com.music.bitchord.data.apple

import android.content.Context
import android.hardware.display.DisplayManager
import android.media.MediaCodecInfo.CodecProfileLevel
import android.media.MediaCodecList
import android.media.MediaDrm
import android.view.Display
import androidx.media3.common.C

/**
 * What this phone can actually play, so the addon offers the best version
 * of a film it has: Dolby Vision, HDR10, HEVC or H.264, up to 4K, with
 * Dolby Atmos or 5.1 sound when the phone decodes them.
 *
 * Read from the phone's own decoders and display, never assumed: a version
 * the phone cannot decode would only fail to play.
 */
object VideoCapabilities {
    private lateinit var app: Context

    fun init(context: Context) {
        app = context.applicationContext
    }

    /** Hardware-backed Widevine: Apple licenses HD, HDR and 4K only to L1. */
    val isL1: Boolean by lazy {
        runCatching {
            val drm = MediaDrm(C.WIDEVINE_UUID)
            try {
                drm.getPropertyString("securityLevel") == "L1"
            } finally {
                drm.close()
            }
        }.getOrDefault(false)
    }

    private val decoders by lazy {
        MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos.filter { !it.isEncoder }
    }

    private fun decoder(mime: String) = decoders.firstOrNull { info ->
        info.supportedTypes.any { it.equals(mime, ignoreCase = true) } &&
            (android.os.Build.VERSION.SDK_INT < 29 || info.isHardwareAccelerated)
    }

    private fun hasProfile(mime: String, profile: Int): Boolean = decoders.any { info ->
        info.supportedTypes.any { it.equals(mime, ignoreCase = true) } &&
            runCatching {
                info.getCapabilitiesForType(mime).profileLevels.any { it.profile == profile }
            }.getOrDefault(false)
    }

    private val hdrTypes: IntArray by lazy {
        if (!::app.isInitialized) return@lazy IntArray(0)
        val display = app.getSystemService(DisplayManager::class.java)?.getDisplay(Display.DEFAULT_DISPLAY)
        @Suppress("DEPRECATION")
        display?.hdrCapabilities?.supportedHdrTypes ?: IntArray(0)
    }

    private val hevc: Boolean by lazy { decoder("video/hevc") != null }

    private val hevc4k: Boolean by lazy {
        val info = decoder("video/hevc") ?: return@lazy false
        runCatching {
            info.getCapabilitiesForType("video/hevc").videoCapabilities?.isSizeSupported(3840, 2160) == true
        }.getOrDefault(false)
    }

    private val hdr10: Boolean by lazy {
        Display.HdrCapabilities.HDR_TYPE_HDR10 in hdrTypes &&
            hasProfile("video/hevc", CodecProfileLevel.HEVCProfileMain10HDR10)
    }

    /** Apple's Dolby Vision is profile 5 (dvh1.05): it needs a DV decoder and screen. */
    private val dolbyVision: Boolean by lazy {
        Display.HdrCapabilities.HDR_TYPE_DOLBY_VISION in hdrTypes &&
            hasProfile("video/dolby-vision", CodecProfileLevel.DolbyVisionProfileDvheStn)
    }

    private val eac3: Boolean by lazy { decoder("audio/eac3-joc") != null || decoder("audio/eac3") != null }
    private val ac3: Boolean by lazy { decoder("audio/ac3") != null }

    /** The addon's `caps`: hevc, hdr10, dv, eac3, ac3. */
    val caps: String by lazy {
        listOfNotNull(
            "hevc".takeIf { hevc },
            "hdr10".takeIf { hdr10 },
            "dv".takeIf { dolbyVision },
            "eac3".takeIf { eac3 },
            "ac3".takeIf { ac3 },
        ).joinToString(",")
    }

    /**
     * The tallest picture worth asking for. A clear stream (a music film)
     * is limited only by the decoder; a protected one by what Apple will
     * license to this phone's Widevine.
     */
    fun maxHeight(protected: Boolean): Int = when {
        protected && !isL1 -> 540
        hevc4k -> 2160
        else -> 1080
    }
}
