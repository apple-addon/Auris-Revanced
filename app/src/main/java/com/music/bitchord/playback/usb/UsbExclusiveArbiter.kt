package com.music.bitchord.playback.usb

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack

/**
 * Standalone arbiter for who owns the USB DAC's exclusive path.
 *
 * Exactly one owner at a time: the decent UAC2 usbdevfs driver, the HiBy
 * smart-USB plugin, or the PAWS USB plugin. Claims are serialized, failures
 * back off exponentially so a flapping device cannot spin the control path,
 * and every transition is recorded in [Diagnostics] for the signal-path UI.
 *
 * When no native owner wants the DAC, the arbiter can still delegate the
 * platform speaker route to the USB device using only public SDK calls —
 * [AudioTrack.setPreferredDevice] with the [AudioDeviceInfo] the mixer
 * reports. No hidden APIs anywhere.
 *
 * This class holds no USB device itself and never claims hardware: it is a
 * policy gate in front of whoever does.
 */
class UsbExclusiveArbiter(
    private val speakerRouter: SpeakerRouter? = null,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    /** Who can hold the exclusive USB audio path. */
    enum class Owner {
        NONE,
        DECENT_UAC2_DRIVER,
        HIBY_SMART_USB,
        PAWS_USB_PLUGIN,
    }

    /** Result of a claim attempt. */
    sealed interface ClaimResult {
        data class Granted(val owner: Owner) : ClaimResult
        data class Rejected(val reason: String) : ClaimResult
    }

    /** Immutable snapshot of the arbiter state for diagnostics UI. */
    data class Diagnostics(
        val owner: Owner,
        val claimCount: Int,
        val releaseCount: Int,
        val failedClaimCount: Int,
        val lastClaimOwner: Owner,
        val lastError: String?,
        val backoffRemainingMs: Long,
        val speakerRoutedDeviceId: Int?,
        val fingerprint: String,
    )

    /**
     * Public-SDK-only speaker delegation. The default implementation routes
     * through [AudioTrack.setPreferredDevice]; tests inject a fake.
     */
    fun interface SpeakerRouter {
        /**
         * Route the platform output to the USB [AudioDeviceInfo] with
         * [deviceId], or clear the preference when null.
         * @return true when the platform accepted the routing.
         */
        fun routeToUsbSpeaker(deviceId: Int?): Boolean
    }

    private val lock = Any()
    private var owner: Owner = Owner.NONE
    private var claimCount = 0
    private var releaseCount = 0
    private var failedClaimCount = 0
    private var lastClaimOwner: Owner = Owner.NONE
    private var lastError: String? = null
    private var consecutiveFailures = 0
    private var backoffUntilMs = 0L
    private var speakerRoutedDeviceId: Int? = null
    private var fingerprint: String = ""

    private val router: SpeakerRouter by lazy { speakerRouter ?: SystemSpeakerRouter() }

    /**
     * Claim the exclusive path for [candidate]. Fails when another owner
     * holds it, or while a failure backoff is running. [deviceFingerprint]
     * is recorded so diagnostics can show which physical DAC was claimed.
     */
    fun claim(candidate: Owner, deviceFingerprint: String = ""): ClaimResult {
        if (candidate == Owner.NONE) return ClaimResult.Rejected("owner NONE cannot claim")
        synchronized(lock) {
            val now = clock()
            if (now < backoffUntilMs) {
                failedClaimCount++
                lastError = "backoff ${backoffUntilMs - now} ms remaining"
                return ClaimResult.Rejected(lastError!!)
            }
            if (owner != Owner.NONE && owner != candidate) {
                failedClaimCount++
                consecutiveFailures++
                backoffUntilMs = now + backoffMs(consecutiveFailures)
                lastError = "held by $owner"
                return ClaimResult.Rejected(lastError!!)
            }
            owner = candidate
            claimCount++
            lastClaimOwner = candidate
            consecutiveFailures = 0
            backoffUntilMs = 0L
            if (deviceFingerprint.isNotEmpty()) fingerprint = deviceFingerprint
            lastError = null
            return ClaimResult.Granted(candidate)
        }
    }

    /**
     * Release the exclusive path. Only the current owner may release;
     * anything else is a no-op that records a failed claim.
     */
    fun release(candidate: Owner): Boolean {
        synchronized(lock) {
            if (owner == Owner.NONE || owner != candidate) {
                failedClaimCount++
                lastError = "release by non-owner $candidate (owner=$owner)"
                return false
            }
            owner = Owner.NONE
            releaseCount++
            lastError = null
            return true
        }
    }

    /** Current owner, or [Owner.NONE] when the path is free. */
    fun currentOwner(): Owner = synchronized(lock) { owner }

    /** True when [candidate] currently holds the exclusive path. */
    fun isHeldBy(candidate: Owner): Boolean = synchronized(lock) { owner == candidate }

    /**
     * Delegate the platform speaker route to the USB device the mixer
     * reports, via public-SDK [AudioTrack.setPreferredDevice] only.
     * Clears the preference when [deviceId] is null.
     */
    fun routeSpeakerToUsb(deviceId: Int?): Boolean {
        val ok = router.routeToUsbSpeaker(deviceId)
        synchronized(lock) {
            speakerRoutedDeviceId = if (ok) deviceId else speakerRoutedDeviceId
            if (!ok && deviceId == null) speakerRoutedDeviceId = null
        }
        return ok
    }

    /**
     * Ask the platform audio policy for urgent audio while an exclusive USB
     * session runs (the SCHED_FIFO/nice fallback path when the thread cannot
     * be raised). Uses only the public [AudioManager.setParameters] entry
     * point; any refusal is swallowed to false — never a hidden API.
     */
    fun requestUrgentAudio(enabled: Boolean, audioManager: AudioManager?): Boolean {
        val mgr = audioManager ?: return false
        return runCatching {
            mgr.setParameters(if (enabled) "urgent_audio=true" else "urgent_audio=false")
            true
        }.getOrDefault(false)
    }

    /** Snapshot for the diagnostics surface. */
    fun diagnostics(): Diagnostics = synchronized(lock) {
        Diagnostics(
            owner = owner,
            claimCount = claimCount,
            releaseCount = releaseCount,
            failedClaimCount = failedClaimCount,
            lastClaimOwner = lastClaimOwner,
            lastError = lastError,
            backoffRemainingMs = (backoffUntilMs - clock()).coerceAtLeast(0L),
            speakerRoutedDeviceId = speakerRoutedDeviceId,
            fingerprint = fingerprint,
        )
    }

    private fun backoffMs(failures: Int): Long {
        // 250 ms doubling per consecutive failure, capped at 8 s.
        val shift = (failures - 1).coerceIn(0, 5)
        return (250L shl shift).coerceAtMost(8_000L)
    }

    /**
     * Default [SpeakerRouter]: finds the USB output [AudioDeviceInfo] via
     * [AudioManager.getDevices] and applies it with
     * [AudioTrack.setPreferredDevice] on a minimal silent track. Every call
     * is public SDK (API 23+); failures are swallowed to false.
     */
    private class SystemSpeakerRouter(context: Context? = null) : SpeakerRouter {
        private val appContext = context?.applicationContext
        private var audioManager: AudioManager? =
            appContext?.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        @Volatile private var delegateTrack: AudioTrack? = null

        override fun routeToUsbSpeaker(deviceId: Int?): Boolean = runCatching {
            val manager = audioManager ?: return@runCatching false
            val target: AudioDeviceInfo? = if (deviceId == null) {
                null
            } else {
                manager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
                    .firstOrNull { it.id == deviceId && it.isUsbOutput() }
            }
            if (target == null && deviceId != null) return@runCatching false
            val track = delegateTrack ?: createSilentTrack().also { delegateTrack = it }
            track.setPreferredDevice(target)
            true
        }.getOrDefault(false)

        private fun createSilentTrack(): AudioTrack = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build(),
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setSampleRate(8_000)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .build(),
            )
            .setBufferSizeInBytes(256)
            .setTransferMode(AudioTrack.MODE_STREAM)
            .build()

        private fun AudioDeviceInfo.isUsbOutput(): Boolean =
            type == AudioDeviceInfo.TYPE_USB_DEVICE ||
                type == AudioDeviceInfo.TYPE_USB_HEADSET ||
                type == AudioDeviceInfo.TYPE_USB_ACCESSORY
    }
}
