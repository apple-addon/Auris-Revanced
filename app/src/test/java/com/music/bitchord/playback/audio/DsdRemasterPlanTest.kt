package com.music.bitchord.playback.audio

import com.music.bitchord.playback.audio.drivers.DsdOutputMode
import com.music.bitchord.playback.audio.drivers.DsdPackingMode
import com.music.bitchord.ui.audiophile.BitPerfectSettingsState
import com.music.bitchord.ui.audiophile.DsdRate
import java.nio.ByteOrder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DsdRemasterPlanTest {
    private val on = BitPerfectSettingsState(dsdRemasteringEnabled = true)

    @Test fun offMeansNoPlan() {
        assertNull(DsdRemasterPlan.resolve(BitPerfectSettingsState(), 44_100, DsdOutputMode.DOP, DsdPackingMode.U32_BE))
    }

    @Test fun dsd64OverDop() {
        val p = DsdRemasterPlan.resolve(on, 44_100, DsdOutputMode.DOP, DsdPackingMode.U32_BE)!!
        assertEquals(2_822_400, p.dsdBitRate)
        assertEquals(176_400, p.carrierRateHz)
        assertEquals(24, p.wireBits)
        assertEquals(352_800, p.intermediateRateHz)
        assertEquals(8, p.upFactor)
        assertEquals(-2.0, p.gainDb, 1e-9)
    }

    @Test fun pcmSettingRemastersOverDopAndRawUsesSlots() {
        assertEquals(DsdOutputMode.DOP, DsdRemasterPlan.resolve(on, 44_100, DsdOutputMode.PCM, DsdPackingMode.U32_BE)!!.mode)
        val raw = DsdRemasterPlan.resolve(on.copy(dsdRate = DsdRate.DSD256), 96_000, DsdOutputMode.NATIVE_RAW, DsdPackingMode.U32_LE)!!
        assertEquals(44_100, raw.baseRateHz) // 48k family not allowed
        assertEquals(352_800, raw.carrierRateHz) // 11.2896 MHz / 32
        assertEquals(32, raw.wireBits)
        assertEquals(ByteOrder.LITTLE_ENDIAN, raw.rawByteOrder)
        assertEquals(DsdOutputMode.DOP, DsdRemasterPlan.resolve(on, 44_100, DsdOutputMode.NATIVE_RAW, DsdPackingMode.DOP_ONLY)!!.mode)
    }

    @Test fun family48kAndStepDown() {
        val p = DsdRemasterPlan.resolve(on.copy(dsdRemaster48kFamilyEnabled = true, dsdRate = DsdRate.DSD128), 48_000, DsdOutputMode.DOP, DsdPackingMode.U32_BE)!!
        assertEquals(6_144_000, p.dsdBitRate)
        assertEquals(384_000, p.carrierRateHz)
        assertEquals(64, p.lower()!!.multiple)
        assertNull(p.lower()!!.lower())
        assertEquals(44_100, DsdRemasterPlan.resolve(on.copy(dsdRemaster48kFamilyEnabled = true), 44_100, DsdOutputMode.DOP, DsdPackingMode.U32_BE)!!.baseRateHz)
    }
}
