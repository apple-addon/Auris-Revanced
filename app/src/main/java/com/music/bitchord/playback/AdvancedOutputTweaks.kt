package com.music.bitchord.playback

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.os.Build
import android.os.Handler
import android.os.Process
import android.util.Log
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.ui.audiophile.AdvancedTweaksState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * The PAWS "Advanced tweaks" that act on the output rather than on the
 * samples (none of them touches a sample):
 *
 * - Audio thread priority: the priority of the player's playback thread,
 *   the one that renders and writes to the AudioTrack.
 * - Force Audio On Focus Change ("Enable this if audio stops after
 *   notifications"): after focus comes back, a player that says it plays
 *   but whose position has not moved is restarted where it stands.
 * - Force Speaker Off ("if speaker doesn't switch off after calls"): on
 *   focus regain, a call's speakerphone / communication route is cleared.
 * - Emulate Media Stream ("if volume or other media actions don't work for
 *   the lock screen"): while the USB exclusive path owns the DAC, Android
 *   sees no music stream; a looping silent STREAM_MUSIC track stands in.
 */
internal class AdvancedOutputTweaks(
    context: Context,
    private val scope: CoroutineScope,
    private val players: () -> List<ExoPlayer>,
    private val activePlayer: () -> ExoPlayer?,
    private val usbExclusive: () -> Boolean,
) {
    private val audioManager = context.getSystemService(AudioManager::class.java)
    private var settings: AdvancedTweaksState = AppSettings.audiophileAudioState.value.advancedTweaks
    private var watch: Job? = null
    private var stallCheck: Job? = null
    private var silentTrack: AudioTrack? = null

    fun start() {
        watch?.cancel()
        watch = scope.launch {
            AppSettings.audiophileAudioState
                .map { it.advancedTweaks }
                .distinctUntilChanged()
                .collect { value ->
                    val priorityChanged = value.audioThreadPriority != settings.audioThreadPriority
                    settings = value
                    if (priorityChanged) players().forEach(::applyPriority)
                    updateEmulation()
                }
        }
    }

    /** Each newly built player, so a crossfade's incoming player matches. */
    fun onPlayerBuilt(player: ExoPlayer) {
        if (settings.audioThreadPriority != 0) applyPriority(player)
    }

    fun onIsPlayingChanged() = updateEmulation()

    /** Focus is back (Media3's suppression lifted, or pure mode's GAIN). */
    fun onFocusRegained() {
        if (settings.forceSpeakerOff) clearSpeaker()
        if (!settings.forceAudioOnFocusChange) return
        val player = activePlayer() ?: return
        val before = player.currentPosition
        stallCheck?.cancel()
        stallCheck = scope.launch {
            delay(STALL_CHECK_MS)
            val p = activePlayer() ?: return@launch
            if (p !== player) return@launch
            val stalled = p.playWhenReady &&
                p.playbackState == Player.STATE_READY &&
                p.playbackSuppressionReason == Player.PLAYBACK_SUPPRESSION_REASON_NONE &&
                p.currentPosition == before
            if (stalled) {
                Log.i(TAG, "audio did not resume after focus regain; restarting output at ${p.currentPosition} ms")
                // A seek in place flushes the renderer and reopens the output.
                p.seekTo(p.currentPosition)
            }
        }
    }

    fun release() {
        watch?.cancel()
        stallCheck?.cancel()
        stopSilentTrack()
    }

    private fun applyPriority(player: ExoPlayer) {
        val priority = priorityFor(settings.audioThreadPriority)
        runCatching {
            Handler(player.playbackLooper).post {
                runCatching { Process.setThreadPriority(priority) }
                    .onFailure { Log.w(TAG, "thread priority $priority refused: ${it.message}") }
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun clearSpeaker() {
        val manager = audioManager ?: return
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) manager.clearCommunicationDevice()
            if (manager.isSpeakerphoneOn) manager.isSpeakerphoneOn = false
        }.onFailure { Log.w(TAG, "speaker route not cleared: ${it.message}") }
    }

    private fun updateEmulation() {
        val wanted = settings.emulatedMediaStream &&
            activePlayer()?.isPlaying == true &&
            usbExclusive()
        if (wanted) startSilentTrack() else stopSilentTrack()
    }

    private fun startSilentTrack() {
        if (silentTrack != null) return
        silentTrack = runCatching {
            val frames = SILENT_RATE / 10 // 100 ms of zeros, looped
            AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build(),
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setSampleRate(SILENT_RATE)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .build(),
                )
                .setBufferSizeInBytes(frames * 2)
                .setTransferMode(AudioTrack.MODE_STATIC)
                .build()
                .also { track ->
                    track.write(ShortArray(frames), 0, frames)
                    track.setLoopPoints(0, frames, -1)
                    track.play()
                }
        }.onFailure { Log.w(TAG, "media stream emulation failed: ${it.message}") }.getOrNull()
    }

    private fun stopSilentTrack() {
        val track = silentTrack ?: return
        silentTrack = null
        runCatching {
            track.stop()
            track.release()
        }
    }

    companion object {
        private const val TAG = "AdvancedOutputTweaks"
        private const val STALL_CHECK_MS = 1_200L
        private const val SILENT_RATE = 8_000

        /**
         * The settings' -2..3 onto Android priorities. "Normal" is Media3's
         * own THREAD_PRIORITY_AUDIO, so 0 restores exactly what it set.
         */
        fun priorityFor(level: Int): Int = when (level.coerceIn(-2, 3)) {
            -2 -> -10
            -1 -> -14
            0 -> Process.THREAD_PRIORITY_AUDIO // -16
            1 -> -17
            2 -> -18
            else -> Process.THREAD_PRIORITY_URGENT_AUDIO // -19
        }
    }
}
