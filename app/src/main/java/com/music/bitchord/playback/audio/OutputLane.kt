package com.music.bitchord.playback.audio

/**
 * One player's output: what the service needs to know about its sink.
 *
 * There are two players, and so two sinks. The service gives each its own lane
 * and tells which one the listener hears by which lane holds the active role.
 * Nothing here touches audio.
 */
class OutputLane {
    /** The bitrate this player's decoder is reading at, for the stats line. */
    val bitrate = LiveBitrateMeter()

    /** When this player last said where it is; see [com.music.bitchord.playback.playheadMs]. */
    val playhead = com.music.bitchord.playback.PlayheadStamp()

    /**
     * How far ahead of the speaker this player's DSP chain is running, in
     * media microseconds; written by [PrecisionAudioSink], 0 when it has
     * nothing to say. On a float route the output buffer behind the chain
     * holds about four seconds. The crossfade reads it to know how early the
     * player starts reading into the next song.
     */
    @Volatile
    var leadUs: Long = 0L

    /** What of this player's sound is heard right now. */
    val clock = TrackClock()

    /** What it has sounded like over the last seconds. */
    val trail = SoundTrail()

    /** Shut while this player listens ahead in silence; see [SoundGate]. */
    val gate = SoundGate()
}
