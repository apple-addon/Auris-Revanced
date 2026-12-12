package com.music.bitchord.playback.reference

import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.data.settings.AudioEngineMode
import com.music.bitchord.playback.usb.UsbExclusiveArbiter
import com.music.bitchord.ui.reference.MsebState
import com.music.bitchord.ui.reference.PowerampEqState
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class UnifiedAudioGraphRouterTest {

    private lateinit var previousMode: AudioEngineMode
    private lateinit var previousEq: PowerampEqState
    private lateinit var previousMseb: MsebState

    @Before
    fun save() {
        previousMode = AppSettings.audioEngineMode.value
        previousEq = AppSettings.powerampEqState.value
        previousMseb = AppSettings.hibyMsebState.value
    }

    @After
    fun restore() {
        AppSettings.audioEngineMode.value = previousMode
        AppSettings.powerampEqState.value = previousEq
        AppSettings.hibyMsebState.value = previousMseb
    }

    private fun router(arbiter: UsbExclusiveArbiter = UsbExclusiveArbiter(), usbPresent: Boolean = true) =
        UnifiedAudioGraphRouter(arbiter = arbiter, usbPresent = { usbPresent })

    @Test
    fun `Bit Perfect with a DAC goes untouched to the app's UAC2 driver`() {
        AppSettings.audioEngineMode.value = AudioEngineMode.PURE_BIT_PERFECT
        assertEquals(UnifiedAudioGraphRouter.GraphRoute.PURE_BIT_PERFECT_USB, router().resolve())
        assertEquals(true, router().bitPerfectMode())
    }

    @Test
    fun `Hybrid with a DAC sends the processed stream to the app's UAC2 driver whatever is switched on`() {
        AppSettings.audioEngineMode.value = AudioEngineMode.UNIFIED_MASTER
        for (eq in listOf(false, true)) for (mseb in listOf(false, true)) {
            AppSettings.powerampEqState.value = PowerampEqState(equEnabled = eq, toneEnabled = false)
            AppSettings.hibyMsebState.value = MsebState(enabled = mseb)
            assertEquals("eq=$eq mseb=$mseb", UnifiedAudioGraphRouter.GraphRoute.DSP_TO_USB, router().resolve())
        }
    }

    @Test
    fun `no USB device means Android's own output in both modes`() {
        for (mode in AudioEngineMode.entries) {
            AppSettings.audioEngineMode.value = mode
            assertEquals(UnifiedAudioGraphRouter.GraphRoute.FALLBACK_AUDIOTRACK, router(usbPresent = false).resolve())
        }
    }

    @Test
    fun `USB routes hold the UAC2 driver and the Android route releases it`() {
        val arbiter = UsbExclusiveArbiter()
        val router = router(arbiter = arbiter)
        assertTrue(router.handoffFor(UnifiedAudioGraphRouter.GraphRoute.DSP_TO_USB))
        assertTrue(arbiter.isHeldBy(UsbExclusiveArbiter.Owner.DECENT_UAC2_DRIVER))
        assertFalse(arbiter.isHeldBy(UsbExclusiveArbiter.Owner.HIBY_SMART_USB))
        assertTrue(router.handoffFor(UnifiedAudioGraphRouter.GraphRoute.FALLBACK_AUDIOTRACK))
        assertFalse(arbiter.isHeldBy(UsbExclusiveArbiter.Owner.DECENT_UAC2_DRIVER))
        assertTrue(router.handoffFor(UnifiedAudioGraphRouter.GraphRoute.PURE_BIT_PERFECT_USB))
        assertTrue(arbiter.isHeldBy(UsbExclusiveArbiter.Owner.DECENT_UAC2_DRIVER))
    }
}
