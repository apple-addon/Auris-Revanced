package com.decent.usbaudio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DacDescriptorFingerprintTest {

    @Test
    fun `same descriptors produce the same fingerprint`() {
        val raw = byteArrayOf(9, 2, 1, 0, 0x40, 0, 1, 1, 0)
        assertEquals(DacDescriptorFingerprint.of(raw), DacDescriptorFingerprint.of(raw.copyOf()))
    }

    @Test
    fun `fingerprint is 64 hex chars of SHA-256`() {
        val fp = DacDescriptorFingerprint.of(byteArrayOf(1, 2, 3))
        assertEquals(64, fp.length)
        assertTrue(fp.all { it in "0123456789abcdef" })
    }

    @Test
    fun `different descriptors produce different fingerprints`() {
        val a = DacDescriptorFingerprint.of(byteArrayOf(1, 2, 3))
        val b = DacDescriptorFingerprint.of(byteArrayOf(1, 2, 4))
        assertNotEquals(a, b)
    }

    @Test
    fun `empty or null descriptors fingerprint to empty string`() {
        assertEquals("", DacDescriptorFingerprint.of(null))
        assertEquals("", DacDescriptorFingerprint.of(ByteArray(0)))
    }

    @Test
    fun `short form is the first 16 chars`() {
        val raw = byteArrayOf(9, 4, 2, 1, 2, 1, 2, 0x20, 0)
        assertEquals(DacDescriptorFingerprint.of(raw).take(16), DacDescriptorFingerprint.shortOf(raw))
    }
}
