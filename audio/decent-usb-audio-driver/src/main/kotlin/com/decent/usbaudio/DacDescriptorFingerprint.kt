package com.decent.usbaudio

import java.security.MessageDigest

/**
 * Stable fingerprint of a DAC's raw USB configuration descriptors.
 *
 * Two attach events of the same physical DAC must produce the same
 * fingerprint; a different DAC (or a firmware update) must not. Used to key
 * quirk profiles and to detect that a re-attach is genuinely the same device
 * before resuming a session against it.
 */
object DacDescriptorFingerprint {
    /** SHA-256 over the raw descriptor blob, hex-encoded (64 chars). */
    fun of(rawDescriptors: ByteArray?): String {
        if (rawDescriptors == null || rawDescriptors.isEmpty()) return ""
        val digest = MessageDigest.getInstance("SHA-256").digest(rawDescriptors)
        return digest.joinToString("") { "%02x".format(it) }
    }

    /** Short form for logs: first 16 hex chars. */
    fun shortOf(rawDescriptors: ByteArray?): String = of(rawDescriptors).take(16)
}
