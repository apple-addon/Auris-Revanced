package com.music.bitchord.ui.audio

import com.music.bitchord.ui.audiophile.AudioOutputRouteId
import com.music.bitchord.ui.audiophile.AudiophileAudioPage

/**
 * In-memory index for the Audio settings Search action. Every entry names the
 * destination page (or output route) it belongs to, so a result can be opened
 * without guessing from the title.
 */
data class AudioSettingsSearchEntry(
    val title: String,
    val subtitle: String,
    val page: AudiophileAudioPage? = null,
    val route: AudioOutputRouteId? = null,
    val keywords: String = "",
) {
    val searchableText: String
        get() = "$title $subtitle $keywords".lowercase()
}

object AudioSettingsSearchIndex {
    val entries: List<AudioSettingsSearchEntry> = listOf(
        AudioSettingsSearchEntry(
            "Audio Info",
            "Detailed info about the audio processing and live pipeline telemetry",
            page = AudiophileAudioPage.AUDIO_INFO,
            keywords = "pipeline signal status telemetry diagnostics",
        ),
        AudioSettingsSearchEntry(
            "Fades & Gapless",
            "Fade on skip, pause and seek; gapless; silence between songs",
            page = AudiophileAudioPage.CROSSFADE_FADE_GAPLESS,
            keywords = "fade crossfade manual skip silence preload gapless",
        ),
        AudioSettingsSearchEntry(
            "Replay Gain",
            "Even out loudness between songs and albums",
            page = AudiophileAudioPage.REPLAY_GAIN,
            keywords = "replaygain album track clipping preamp",
        ),
        AudioSettingsSearchEntry(
            "Calls & Interruptions",
            "Pause or lower the music for calls, notifications and navigation",
            page = AudiophileAudioPage.AUDIO_FOCUS,
            keywords = "audio focus duck call notification navigation resume",
        ),
        AudioSettingsSearchEntry(
            "Equalizer",
            "Equalizer, tone, compressor, reverb, AutoEQ",
            page = AudiophileAudioPage.EQUALIZER,
            keywords = "eq tone bass treble compressor limiter reverb bands",
        ),
        AudioSettingsSearchEntry(
            "Resampler & Dither",
            "SoX VHQ resampler cutoff, phase, target rate and integer dither",
            page = AudiophileAudioPage.RESAMPLER,
            keywords = "sox vhq dither tpdf shaped phase cutoff",
        ),
        AudioSettingsSearchEntry(
            "Volume Control (DVC)",
            "DAC hardware volume, Bluetooth absolute volume, headroom",
            page = AudiophileAudioPage.DIRECT_VOLUME_CONTROL,
            keywords = "volume hardware uac2 absolute bluetooth gain",
        ),
        AudioSettingsSearchEntry(
            "Audio Outputs",
            "Wired headset, speaker, Bluetooth, USB DAC, Chromecast and other outputs",
            page = AudiophileAudioPage.OUTPUTS,
            keywords = "output route device driver",
        ),
        AudioSettingsSearchEntry(
            "Bit Perfect",
            "64-bit audio pipeline, follow track sample rate, DSD, Perfect Bit Perfect",
            page = AudiophileAudioPage.BIT_PERFECT,
            keywords = "bitperfect 64 dsd remaster perfect follow sample",
        ),
        AudioSettingsSearchEntry(
            "Advanced Tweaks",
            "Volume steps, MusicFX, thread priority, preset resets",
            page = AudiophileAudioPage.ADVANCED_TWEAKS,
            keywords = "usb quirk pll settle dsd packing volume steps musicfx",
        ),
        AudioSettingsSearchEntry(
            "64-bit Audio Pipeline",
            "64-bit processing for the equalizer and effects",
            page = AudiophileAudioPage.BIT_PERFECT,
            keywords = "64 bit float pipeline",
        ),
        AudioSettingsSearchEntry(
            "Follow Track Sample Rate",
            "Use the track's own supported output rate",
            page = AudiophileAudioPage.BIT_PERFECT,
            keywords = "auto sample rate follow",
        ),
        AudioSettingsSearchEntry(
            "DSD Remastering",
            "PCM to DSD remastering mode, target rate and gain",
            page = AudiophileAudioPage.BIT_PERFECT,
            keywords = "dsd remaster dop native gain",
        ),
        AudioSettingsSearchEntry(
            "Perfect Bit Perfect",
            "Bypass DSP, gains and crossfade without changing saved settings",
            page = AudiophileAudioPage.BIT_PERFECT,
            keywords = "pure bit perfect bypass",
        ),
        AudioSettingsSearchEntry(
            "Sample Rate",
            "Follow track, auto, or a fixed output rate",
            page = AudiophileAudioPage.OUTPUTS,
            keywords = "44 48 88 96 176 192 384 768",
        ),
        AudioSettingsSearchEntry(
            "Sample Format",
            "Auto, 16-bit, 24-bit, 32-bit or Float32 output",
            page = AudiophileAudioPage.OUTPUTS,
            keywords = "pcm format bit depth",
        ),
        AudioSettingsSearchEntry(
            "Buffer Size",
            "Output buffer and delay tuning",
            page = AudiophileAudioPage.OUTPUTS,
            keywords = "buffer latency delay",
        ),
        AudioSettingsSearchEntry(
            "USB DAC",
            "Direct USB DAC driver, volume, DSD and exclusive output",
            route = AudioOutputRouteId.USB_EXCLUSIVE,
            keywords = "usb dac exclusive uac2 hardware volume",
        ),
        AudioSettingsSearchEntry(
            "Wired Headset / AUX",
            "Wired output driver, format and processing",
            route = AudioOutputRouteId.AUDIO_TRACK,
            keywords = "wired headset aux analog",
        ),
        AudioSettingsSearchEntry(
            "Speaker",
            "Phone speaker output driver and processing",
            route = AudioOutputRouteId.AUDIO_TRACK,
            keywords = "speaker built in phone",
        ),
        AudioSettingsSearchEntry(
            "Bluetooth",
            "Bluetooth output driver, codec and processing",
            route = AudioOutputRouteId.AUDIO_TRACK,
            keywords = "bluetooth a2dp codec",
        ),
        AudioSettingsSearchEntry(
            "Chromecast",
            "Cast output; local hardware toggles do not apply",
            route = AudioOutputRouteId.CHROMECAST,
            keywords = "cast chromecast network",
        ),
        AudioSettingsSearchEntry(
            "Other Output Devices",
            "Additional output routes and named devices",
            page = AudiophileAudioPage.OUTPUTS,
            keywords = "other named device",
        ),
        AudioSettingsSearchEntry(
            "Output Driver",
            "AAudio, AudioTrack, Hi-Res, OpenSL ES or USB Exclusive",
            page = AudiophileAudioPage.OUTPUTS,
            keywords = "driver aaudio audiotrack hires opensl usb exclusive",
        ),
        AudioSettingsSearchEntry(
            "Volume Type",
            "Hardware or software volume for the active output",
            page = AudiophileAudioPage.DIRECT_VOLUME_CONTROL,
            keywords = "volume hardware software dvc",
        ),
        AudioSettingsSearchEntry(
            "Dither",
            "Bypassed, TPDF or shaped integer dither",
            page = AudiophileAudioPage.RESAMPLER,
            keywords = "dither tpdf shaped",
        ),
        AudioSettingsSearchEntry(
            "Crossfade Length",
            "Automatic transition fade duration",
            page = AudiophileAudioPage.CROSSFADE_FADE_GAPLESS,
            keywords = "crossfade length fade",
        ),
    )

    fun search(query: String): List<AudioSettingsSearchEntry> {
        val needle = query.trim().lowercase()
        if (needle.isEmpty()) return entries
        val parts = needle.split(' ').filter { it.isNotEmpty() }
        return entries.filter { entry -> parts.all { entry.searchableText.contains(it) } }
            .sortedBy { entry ->
                when {
                    entry.title.lowercase().startsWith(needle) -> 0
                    entry.title.lowercase().contains(needle) -> 1
                    else -> 2
                }
            }
    }
}
