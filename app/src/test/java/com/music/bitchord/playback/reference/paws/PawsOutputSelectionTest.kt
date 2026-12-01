package com.music.bitchord.playback.reference.paws

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Source contract for the PAWS output-plugin selection: output.cc is
 * signature-gated in the packaged core (ccoutput_init gate byte comes from the
 * APK-signature-verified blob) and must never be selected, faked, or synthesized.
 */
class PawsOutputSelectionTest {
    @Test
    fun `output preference list uses only real internal outputs and never output cc`() {
        val names = PawsAbi.PAWS_OUTPUT_PLUGIN_UNIQ_NAMES
        assertEquals(
            listOf(
                "com.auris.audioplayer/output.usbx",
                "com.auris.audioplayer/output.aa",
                "com.auris.audioplayer/output.osl",
                "com.auris.audioplayer/output.at",
            ),
            names,
        )
        assertFalse(names.any { it.endsWith("/output.cc") })
        assertTrue(names.all { it.startsWith("com.auris.audioplayer/output.") })
        assertEquals(names.distinct().size, names.size)
    }

    @Test
    fun `route device id is valid for native_build and not the output-cc id`() {
        // isValidDeviceId(requested_output_config->routed_device) accepts only 0..5;
        // 5 is hard-coded by yf0/u01 to output.cc, 0xff is rejected.
        assertTrue(PawsAbi.PAWS_ROUTE_DEVICE_ID in 0..4)
        assertEquals(0, PawsAbi.PAWS_ROUTE_DEVICE_ID)
    }

    @Test
    fun `cc selectors stay documented but are not load-time gates`() {
        assertEquals(3, PawsAbi.PIPELINE_OUTPUT_SUBSYSTEM)
        assertEquals(0x1000, PawsAbi.CC_PARAM_OUTPUT_CONTEXT)
        assertEquals(0x1001, PawsAbi.CC_PARAM_NATIVE_REF)
        assertEquals("PawsPluginDump", PawsAbi.PAWS_PLUGIN_DUMP_TAG)
    }
}
