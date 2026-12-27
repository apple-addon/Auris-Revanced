package com.music.bitchord.playback.usb

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import com.music.bitchord.data.TrackLog
import kotlinx.coroutines.delay

/**
 * Android gives the headphones' button to the app whose sound it heard last. Music that goes straight to a USB DAC
 * it never hears: the button did nothing, or reached another app (S24 with a Shanling UA4, 2026-12-27). A moment of
 * silence on an ordinary track, once the DAC is ours and each time the music starts, tells it who plays.
 */
internal object HeadsetKeys {
    private const val RATE = 48_000
    private const val FRAMES = RATE / 10

    suspend fun claim() {
        var track: AudioTrack? = null
        try {
            track = AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build(),
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setSampleRate(RATE)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO)
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .build(),
                )
                .setTransferMode(AudioTrack.MODE_STATIC)
                .setBufferSizeInBytes(FRAMES * 4)
                .build()
            track.write(ShortArray(FRAMES * 2), 0, FRAMES * 2)
            track.play()
            delay(300)
        } catch (e: IllegalStateException) {
            TrackLog.w("BitChord", "the headphones' button could not be claimed: ${e.message}")
        } catch (e: UnsupportedOperationException) {
            TrackLog.w("BitChord", "the headphones' button could not be claimed: ${e.message}")
        } finally {
            track?.release()
        }
    }
}
