package com.music.bitchord.playback.audio

import com.music.bitchord.playback.AudioRouting
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AudioFidelityTest {

    @Test
    fun exclusiveUsbWithNothingRunningScores100() {
        val result = AudioFidelity.assess(
            AudioFidelity.Inputs(
                routeKind = AudioRouting.Kind.USB,
                exclusiveUsbActive = true,
                outputExact = true,
                dspBypassed = true,
                equalizerActive = true,
            ),
        )

        assertEquals(100, result.score)
        assertEquals("Bit-perfect", result.grade)
        assertTrue(result.activeEffects.isEmpty())
        assertTrue(result.effectsBypassed)
        assertTrue(result.deductions.isEmpty())
    }

    @Test
    fun bluetoothLosesPointsForMixerAndCodecEvenWhenOutputIsExact() {
        val result = AudioFidelity.assess(
            AudioFidelity.Inputs(
                routeKind = AudioRouting.Kind.BLUETOOTH,
                outputExact = true,
                dspBypassed = true,
            ),
        )

        assertEquals(76, result.score)
        assertEquals("High fidelity", result.grade)
        assertTrue(result.deductions.any { it.label.contains("System mixer") })
        assertTrue(result.deductions.any { it.label.contains("Bluetooth") })
    }

    @Test
    fun runningEffectsAreCountedAndNamed() {
        val result = AudioFidelity.assess(
            AudioFidelity.Inputs(
                routeKind = AudioRouting.Kind.WIRED,
                outputExact = true,
                equalizerActive = true,
            ),
        )

        assertEquals(listOf("Equalizer or effects"), result.activeEffects)
        assertEquals(1, result.activeEffects.size)
        assertEquals(100 - 12 - 8, result.score)
        assertFalse(result.effectsBypassed)
    }

    @Test
    fun dsdConversionIsDeductedOnceNotAsAResample() {
        val result = AudioFidelity.assess(
            AudioFidelity.Inputs(
                routeKind = AudioRouting.Kind.USB,
                outputExact = true,
                dspBypassed = true,
                dsd = true,
                sourceRateHz = 2_822_400,
                outputRateHz = 176_400,
            ),
        )

        assertEquals(100 - 12 - 6, result.score)
        assertTrue(result.deductions.any { it.label.contains("DSD") })
        assertFalse(result.deductions.any { it.label.startsWith("Resampled") })
    }

    @Test
    fun changedRateBetweenSourceAndOutputIsNamed() {
        val result = AudioFidelity.assess(
            AudioFidelity.Inputs(
                routeKind = AudioRouting.Kind.WIRED,
                outputExact = true,
                dspBypassed = true,
                sourceRateHz = 96_000,
                outputRateHz = 48_000,
            ),
        )

        assertEquals(100 - 12 - 8, result.score)
        assertTrue(result.deductions.any { it.label == "Resampled 96 kHz -> 48 kHz" })
    }

    @Test
    fun phonePathIsCappedBelowEveryExternalRoute() {
        val result = AudioFidelity.assess(
            AudioFidelity.Inputs(
                routeKind = AudioRouting.Kind.PHONE,
                outputExact = true,
                dspBypassed = true,
            ),
        )

        assertEquals(100 - 12 - 32, result.score)
        assertEquals("Mixed path", result.grade)
    }

    @Test
    fun encodingNarrowerThanTheSourceIsDeducted() {
        val result = AudioFidelity.assess(
            AudioFidelity.Inputs(
                routeKind = AudioRouting.Kind.WIRED,
                outputExact = false,
                dspBypassed = true,
            ),
        )

        assertEquals(100 - 12 - 12, result.score)
        assertTrue(result.deductions.any { it.label.contains("narrower") })
    }

    @Test
    fun passthroughStreamDoesNotInventEncodingOrEffectDeductions() {
        val result = AudioFidelity.assess(
            AudioFidelity.Inputs(
                routeKind = AudioRouting.Kind.HDMI,
                outputExact = false,
                dspAvailable = false,
                equalizerActive = true,
            ),
        )

        assertEquals(100 - 12, result.score)
        assertTrue(result.activeEffects.isEmpty())
        assertFalse(result.deductions.any { it.label.contains("cannot carry") })
        assertFalse(result.deductions.any { it.label.contains("Equalizer") })
    }

    @Test
    fun speakerDelegatedPalAudioTrackIsNotPenalizedWhileExclusiveUsbOwnsTheDac() {
        // UsbExclusiveArbiter routes the phone speaker to the USB device
        // through AudioTrack; the platform route still reads PHONE. That
        // speaker-delegated PAL track is not carrying the audio, so neither
        // the phone nor a Bluetooth penalty may apply.
        val result = AudioFidelity.assess(
            AudioFidelity.Inputs(
                routeKind = AudioRouting.Kind.PHONE,
                exclusiveUsbActive = true,
                outputExact = true,
                dspBypassed = true,
            ),
        )
        assertEquals(100, result.score)
        assertFalse(result.deductions.any { it.label.contains("Built-in speaker") })

        val bt = AudioFidelity.assess(
            AudioFidelity.Inputs(
                routeKind = AudioRouting.Kind.BLUETOOTH,
                exclusiveUsbActive = true,
                outputExact = true,
                dspBypassed = true,
            ),
        )
        assertEquals(100, bt.score)
        assertFalse(bt.deductions.any { it.label.contains("Bluetooth") })
    }

    @Test
    fun theListenersOwnVolumeOnTheSamplesIsNotScored() {
        // A bit-perfect route gives up the mixer's gain, so the app puts the
        // level back on the samples. The volume is the listener's own choice
        // and costs no points.
        val result = AudioFidelity.assess(
            AudioFidelity.Inputs(
                routeKind = AudioRouting.Kind.USB,
                exclusiveUsbActive = true,
                outputExact = true,
                dspBypassed = true,
                volumeInSoftware = true,
            ),
        )

        assertEquals(100, result.score)
        assertTrue(result.deductions.none { it.label.contains("volume", ignoreCase = true) })
        assertEquals("Bit-perfect", result.grade)
    }

    @Test
    fun `dsp running at the same depth is not an encoding loss`() {
        val result = AudioFidelity.assess(
            AudioFidelity.Inputs(
                routeKind = AudioRouting.Kind.USB,
                exclusiveUsbActive = true,
                outputExact = false,
                sourceBitDepth = 24,
                outputBitDepth = 24,
                equalizerActive = true,
            ),
        )

        assertFalse(result.deductions.any { it.label.contains("depth") })
        assertTrue(result.deductions.any { it.label == "Equalizer or effects" })
    }

    @Test
    fun `a truly narrower output is deducted`() {
        val result = AudioFidelity.assess(
            AudioFidelity.Inputs(
                routeKind = AudioRouting.Kind.USB,
                exclusiveUsbActive = true,
                outputExact = false,
                sourceBitDepth = 24,
                outputBitDepth = 16,
            ),
        )

        assertTrue(result.deductions.any { it.label.contains("depth") })
    }

    /** Perfect Bit Perfect on the phone's own speaker said "Bit-exact: Yes" for a 24-bit song sent out as 16-bit (2026-12-30). */
    @Test
    fun `a narrower output is a loss, whatever the sink says of what it was handed`() {
        assertEquals("24-bit song, 16-bit output", AudioFidelity.depthLoss(24, 16))
        assertEquals(null, AudioFidelity.depthLoss(16, 16))
        assertEquals(null, AudioFidelity.depthLoss(24, 32))
        assertEquals(null, AudioFidelity.depthLoss(null, 16))
    }
}
