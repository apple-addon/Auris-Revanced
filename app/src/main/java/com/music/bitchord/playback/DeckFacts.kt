package com.music.bitchord.playback

import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.exoplayer.audio.AudioSink

/**
 * What one of the two players last opened: its decoder and its output. A player gets ready while the other one is heard, so
 * by the time it takes over it has told both already, to nobody: after a change to Dolby the pipeline page went on naming the
 * lossless decoder and a conversion to 44.1 kHz that did not exist (S22, 2026-12-30). Each player keeps its own facts from
 * the day it is built, and [publish] says them again. Main thread, like the players.
 */
internal class DeckFacts : AnalyticsListener {
    private class Track(val encoding: Int, val rate: Int, val buffer: Int, val channels: Int)

    private var decoder: String? = null
    private var track: Track? = null

    fun decoder(name: String?) {
        decoder = name
    }

    fun track(encoding: Int, rate: Int, buffer: Int, channels: Int) {
        track = Track(encoding, rate, buffer, channels)
    }

    fun publish() {
        decoder?.let(AudioOutputStatus::publishDecoder)
        track?.let { AudioOutputStatus.publishAudioTrack(it.encoding, it.rate, it.buffer, it.channels) }
    }

    override fun onAudioDecoderInitialized(
        eventTime: AnalyticsListener.EventTime,
        decoderName: String,
        initializedTimestampMs: Long,
        initializationDurationMs: Long,
    ) = decoder(decoderName)

    override fun onAudioDecoderReleased(eventTime: AnalyticsListener.EventTime, decoderName: String) {
        // The next one may already stand: only its own going counts.
        if (decoder == decoderName) decoder = null
    }

    override fun onAudioTrackInitialized(eventTime: AnalyticsListener.EventTime, audioTrackConfig: AudioSink.AudioTrackConfig) = track(
        audioTrackConfig.encoding,
        audioTrackConfig.sampleRate,
        audioTrackConfig.bufferSize,
        AudioOutputStatus.channelCountOf(audioTrackConfig.channelConfig),
    )
}
