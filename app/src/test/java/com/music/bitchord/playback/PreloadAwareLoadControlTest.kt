package com.music.bitchord.playback

import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.analytics.PlayerId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

@UnstableApi
class PreloadAwareLoadControlTest {
    /** Every call ExoPlayer makes at build time must reach the real control (no "not implemented"). */
    @Test
    fun forwardsTheMethodsExoPlayerCallsOnBuild() {
        val real = DefaultLoadControl()
        val control = PreloadAwareLoadControl(real) { 0 }
        val id = PlayerId.UNSET
        assertEquals(real.getBackBufferDurationUs(id), control.getBackBufferDurationUs(id))
        assertEquals(real.retainBackBufferFromKeyframe(id), control.retainBackBufferFromKeyframe(id))
        assertNotNull(control.getAllocator(id))
        control.onPrepared(id)
        control.onStopped(id)
        control.onReleased(id)
    }
}
