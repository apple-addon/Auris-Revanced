package com.music.bitchord.ui.audiophile

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class AudioFocusPureModeTest {

    @Test
    fun `pure bit perfect presents pause and no duck without rewriting the saved preference`() {
        val saved = AudioFocusState(
            duckVolumeEnabled = true,
            shortFocusDuckPolicy = AudioFocusDuckPolicy.DUCK,
            notificationDuckPolicy = AudioFocusDuckPolicy.IGNORE,
            navigationDuckingEnabled = true,
            duckVolumePercent = 35,
        )

        val presented = saved.effectiveInPureBitPerfect(pureBitPerfect = true)

        assertFalse(presented.duckVolumeEnabled)
        assertEquals(AudioFocusDuckPolicy.PAUSE, presented.shortFocusDuckPolicy)
        assertEquals(AudioFocusDuckPolicy.PAUSE, presented.notificationDuckPolicy)
        assertFalse(presented.navigationDuckingEnabled)

        // The saved preference survives for when the listener leaves pure mode.
        assertTrue(saved.duckVolumeEnabled)
        assertEquals(AudioFocusDuckPolicy.DUCK, saved.shortFocusDuckPolicy)
        assertEquals(AudioFocusDuckPolicy.IGNORE, saved.notificationDuckPolicy)
        assertEquals(35, saved.duckVolumePercent)
    }

    @Test
    fun `unified master keeps the saved duck policy exactly`() {
        val saved = AudioFocusState(shortFocusDuckPolicy = AudioFocusDuckPolicy.DUCK)
        assertSame(saved, saved.effectiveInPureBitPerfect(pureBitPerfect = false))
    }
}
