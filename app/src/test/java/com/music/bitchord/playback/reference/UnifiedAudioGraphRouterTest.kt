package com.music.bitchord.playback.reference

import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.data.settings.AudioEngineMode
import com.music.bitchord.data.settings.UnifiedMasterTopology
import com.music.bitchord.playback.usb.UsbExclusiveArbiter
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import kotlin.math.abs

class UnifiedAudioGraphRouterTest {

    private lateinit var previousMode: AudioEngineMode
    private lateinit var previousTopology: UnifiedMasterTopology
    private var now = 5_000L

    @Before
    fun save() {
        previousMode = AppSettings.audioEngineMode.value
        previousTopology = AppSettings.unifiedMasterTopology.value
    }

    @After
    fun restore() {
        AppSettings.audioEngineMode.value = previousMode
        AppSettings.unifiedMasterTopology.value = previousTopology
    }

    private fun router(
        arbiter: UsbExclusiveArbiter = UsbExclusiveArbiter(),
        usbPresent: Boolean = true,
        hiby: Boolean = true,
        paws: Boolean = true,
    ) = UnifiedAudioGraphRouter(
        arbiter = arbiter,
        usbPresent = { usbPresent },
        hibyActive = { hiby },
        pawsActive = { paws },
        clock = { now },
    )

    @Test
    fun `PURE_BIT_PERFECT resolves to the decent UAC2 driver route`() {
        AppSettings.audioEngineMode.value = AudioEngineMode.PURE_BIT_PERFECT
        val router = router()
        assertEquals(
            UnifiedAudioGraphRouter.GraphRoute.PURE_BIT_PERFECT_USB,
            router.resolve(),
        )
    }

    @Test
    fun `UNIFIED_MASTER topologies resolve per schema and engine state`() {
        AppSettings.audioEngineMode.value = AudioEngineMode.UNIFIED_MASTER
        AppSettings.unifiedMasterTopology.value = UnifiedMasterTopology.PAWS_ONLY
        assertEquals(UnifiedAudioGraphRouter.GraphRoute.PAWS_TO_USB, router().resolve())

        AppSettings.unifiedMasterTopology.value = UnifiedMasterTopology.HIBY_ONLY
        assertEquals(UnifiedAudioGraphRouter.GraphRoute.HIBY_DIRECT, router(hiby = true).resolve())
        // HiBy engine down: degrades instead of pretending.
        assertEquals(UnifiedAudioGraphRouter.GraphRoute.PAWS_TO_USB, router(hiby = false, paws = true).resolve())
        assertEquals(UnifiedAudioGraphRouter.GraphRoute.FALLBACK_AUDIOTRACK, router(hiby = false, paws = false).resolve())

        AppSettings.unifiedMasterTopology.value = UnifiedMasterTopology.CASCADE
        assertEquals(UnifiedAudioGraphRouter.GraphRoute.CASCADE, router(hiby = true).resolve())
        assertEquals(UnifiedAudioGraphRouter.GraphRoute.PAWS_TO_USB, router(hiby = false, paws = true).resolve())
    }

    @Test
    fun `no USB device means the AudioTrack fallback`() {
        AppSettings.audioEngineMode.value = AudioEngineMode.PURE_BIT_PERFECT
        assertEquals(
            UnifiedAudioGraphRouter.GraphRoute.FALLBACK_AUDIOTRACK,
            router(usbPresent = false).resolve(),
        )
    }

    @Test
    fun `H-OUT-B lock - HiBy route releases DECENT and grants HIBY_SMART_USB, and back`() {
        val arbiter = UsbExclusiveArbiter()
        val router = router(arbiter = arbiter)

        assertTrue(router.handoffFor(UnifiedAudioGraphRouter.GraphRoute.PURE_BIT_PERFECT_USB))
        assertTrue(arbiter.isHeldBy(UsbExclusiveArbiter.Owner.DECENT_UAC2_DRIVER))

        AppSettings.audioEngineMode.value = AudioEngineMode.UNIFIED_MASTER
        AppSettings.unifiedMasterTopology.value = UnifiedMasterTopology.HIBY_ONLY
        assertTrue(router.handoffFor(UnifiedAudioGraphRouter.GraphRoute.HIBY_DIRECT))
        assertTrue(arbiter.isHeldBy(UsbExclusiveArbiter.Owner.HIBY_SMART_USB))
        assertFalse(arbiter.isHeldBy(UsbExclusiveArbiter.Owner.DECENT_UAC2_DRIVER))

        // All HiBy OFF returns the USB path to the decent driver.
        assertTrue(router.releaseHibyToUsb())
        assertTrue(arbiter.isHeldBy(UsbExclusiveArbiter.Owner.DECENT_UAC2_DRIVER))
        assertFalse(arbiter.isHeldBy(UsbExclusiveArbiter.Owner.HIBY_SMART_USB))
    }

    @Test
    fun `route change starts a 30ms equal-power transition`() {
        AppSettings.audioEngineMode.value = AudioEngineMode.PURE_BIT_PERFECT
        val router = router()
        val first = router.currentRoute()
        assertEquals(UnifiedAudioGraphRouter.GraphRoute.PURE_BIT_PERFECT_USB, first)
        val transition = router.transitions.current
        assertNotNull(transition)
        assertEquals(UnifiedAudioGraphRouter.GraphRoute.FALLBACK_AUDIOTRACK.name, transition!!.from)

        now += 15
        val gains = router.transitions.gainsAt(now)!!
        assertTrue(abs(gains.power - 1f) < 1e-5f)

        now += 15
        val done = router.transitions.gainsAt(now)!!
        assertEquals(0f, done.outgoing)
        assertEquals(1f, done.incoming)
        assertEquals(ToggleTransitionController.Phase.COMPLETE, router.transitions.phase)
    }

    @Test
    fun `unified preamp is one-way at or below 0dB on both engines`() {
        val router = router()
        // HiBy host is not loaded in unit tests; the dB verdict is still applied.
        assertEquals(0f, router.applyUnifiedPreampDb(9f, peqEnabled = true))
        assertEquals(1f, router.pawsPreampLinear) // 0dB -> unity, never a boost
        assertEquals(-6f, router.applyUnifiedPreampDb(-6f, peqEnabled = true))
        assertTrue(router.pawsPreampLinear < 1f)
        assertTrue(router.pawsPreampLinear > 0f)
    }
}
