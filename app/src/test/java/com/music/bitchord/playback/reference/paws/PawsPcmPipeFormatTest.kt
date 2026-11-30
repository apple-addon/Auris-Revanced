package com.music.bitchord.playback.reference.paws

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class PawsPcmPipeFormatTest {
    @Test
    fun `WAV pipe carries exactly Float32 and S32`() {
        assertEquals(setOf(PawsAbi.PCM_FLOAT32, PawsAbi.PCM_S32), PawsPcmPipeFormat.WAV_PIPE_FORMATS)
        PawsPcmPipeFormat.requireWavPipeFormat(PawsAbi.PCM_FLOAT32)
        PawsPcmPipeFormat.requireWavPipeFormat(PawsAbi.PCM_S32)
    }

    @Test
    fun `Float64 fails explicit and names the unresolved 64-bit pipeline`() {
        try {
            PawsPcmPipeFormat.requireWavPipeFormat(PawsAbi.PCM_FLOAT64)
            fail("Float64 must fail explicit in the WAV pipe")
        } catch (error: PawsReferenceException) {
            assertTrue(error.message!!.contains("PCM_FLOAT64"))
            assertTrue(error.message!!.contains("UNRESOLVED"))
        }
    }

    @Test
    fun `raw DSD and every other format fail explicit`() {
        for (format in listOf(PawsAbi.PCM_S24_PACKED, PawsAbi.PCM_S16, PawsAbi.PCM_U8, 999, -1)) {
            try {
                PawsPcmPipeFormat.requireWavPipeFormat(format)
                fail("format $format must fail explicit")
            } catch (error: PawsReferenceException) {
                assertTrue(error.message!!.contains("raw DSD"))
                assertTrue(error.message!!.contains("PCM_FLOAT32"))
                assertTrue(error.message!!.contains("PCM_S32"))
            }
        }
    }

    @Test
    fun `CC acceptance set stays S32 S24 Float32 and excludes Float64`() {
        assertEquals(setOf(PawsAbi.PCM_S32, PawsAbi.PCM_S24_PACKED, PawsAbi.PCM_FLOAT32), PawsAbi.CC_SUPPORTED_PCM_FORMATS)
        assertTrue(PawsAbi.PCM_FLOAT64 !in PawsAbi.CC_SUPPORTED_PCM_FORMATS)
    }

    @Test
    fun `frame bytes follow channels times bytes per sample`() {
        assertEquals(8, PawsPcmPipeFormat.frameBytes(PawsAbi.PCM_FLOAT32, 2))
        assertEquals(8, PawsPcmPipeFormat.frameBytes(PawsAbi.PCM_S32, 2))
        assertEquals(6, PawsPcmPipeFormat.frameBytes(PawsAbi.PCM_S24_PACKED, 2))
        assertEquals(4, PawsPcmPipeFormat.frameBytes(PawsAbi.PCM_FLOAT32, 1))
        assertEquals(0, PawsPcmPipeFormat.frameBytes(PawsAbi.PCM_FLOAT32, 0))
        assertEquals(0, PawsPcmPipeFormat.frameBytes(999, 2))
    }

    @Test
    fun `WAV audio format tag is 3 for float and 1 for integer PCM`() {
        assertEquals(3, PawsPcmPipeFormat.wavAudioFormatTag(PawsAbi.PCM_FLOAT32))
        assertEquals(1, PawsPcmPipeFormat.wavAudioFormatTag(PawsAbi.PCM_S32))
        assertEquals(1, PawsPcmPipeFormat.wavAudioFormatTag(PawsAbi.PCM_S24_PACKED))
        assertEquals(1, PawsPcmPipeFormat.wavAudioFormatTag(PawsAbi.PCM_S16))
        try {
            PawsPcmPipeFormat.wavAudioFormatTag(PawsAbi.PCM_FLOAT64)
            fail("Float64 has no WAV tag on this pipe")
        } catch (_: PawsReferenceException) {
        }
    }
}
