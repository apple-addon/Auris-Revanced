package com.music.bitchord.playback

import androidx.media3.common.Timeline
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.LoadControl
import androidx.media3.exoplayer.analytics.PlayerId
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.TrackGroupArray
import androidx.media3.exoplayer.trackselection.ExoTrackSelection
import androidx.media3.exoplayer.upstream.Allocator

/**
 * "Preload Gapless Tracks": keeps at least [preloadMs] of audio read ahead,
 * past the byte ceiling of [delegate]. Near the end of a track that read-ahead
 * is the start of the next one, so slow storage has it decoded in time for a
 * gapless join. 0 = the delegate's own policy only. Read live on every call.
 *
 * Every method is forwarded by hand. Kotlin's `by` delegation skips Java
 * default methods, and LoadControl's defaults fall through to stubs that
 * throw "not implemented" (that crashed PlaybackService.onCreate).
 */
@UnstableApi
internal class PreloadAwareLoadControl(
    private val delegate: LoadControl,
    private val preloadMs: () -> Int,
) : LoadControl {
    override fun shouldContinueLoading(parameters: LoadControl.Parameters): Boolean {
        if (delegate.shouldContinueLoading(parameters)) return true
        val floorUs = preloadMs().coerceIn(0, 5_000) * 1_000L
        return floorUs > 0 && parameters.bufferedDurationUs < floorUs
    }

    override fun onPrepared(playerId: PlayerId) = delegate.onPrepared(playerId)

    override fun onTracksSelected(
        parameters: LoadControl.Parameters,
        trackGroups: TrackGroupArray,
        trackSelections: Array<out ExoTrackSelection?>,
    ) = delegate.onTracksSelected(parameters, trackGroups, trackSelections)

    override fun onStopped(playerId: PlayerId) = delegate.onStopped(playerId)

    override fun onReleased(playerId: PlayerId) = delegate.onReleased(playerId)

    override fun getAllocator(playerId: PlayerId): Allocator = delegate.getAllocator(playerId)

    override fun getBackBufferDurationUs(playerId: PlayerId): Long = delegate.getBackBufferDurationUs(playerId)

    override fun retainBackBufferFromKeyframe(playerId: PlayerId): Boolean =
        delegate.retainBackBufferFromKeyframe(playerId)

    override fun shouldContinuePreloading(
        playerId: PlayerId,
        timeline: Timeline,
        mediaPeriodId: MediaSource.MediaPeriodId,
        bufferedDurationUs: Long,
    ): Boolean = delegate.shouldContinuePreloading(playerId, timeline, mediaPeriodId, bufferedDurationUs)

    override fun shouldStartPlayback(parameters: LoadControl.Parameters): Boolean =
        delegate.shouldStartPlayback(parameters)
}
