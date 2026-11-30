package com.music.bitchord.ui.audio

import com.music.bitchord.playback.AudioOutputStatus
import com.music.bitchord.playback.reference.NativeSettingState
import com.music.bitchord.playback.reference.describe
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AudioSettingsContractTest {
    @Test
    fun `default ui state is unified master with frozen four-stage path`() {
        val state = AudioSettingsUiState()
        assertEquals(AudioEngineMode.UNIFIED_MASTER, state.mode)
        assertEquals(AudioSettingsPage.HOME, state.page)
        assertNull(state.activeDialog)
        assertEquals(
            listOf("Source", "Decoder", "Native engine", "Final sink"),
            with(state.signalPath) { listOf(source.label, decoder.label, engine.label, sink.label) },
        )
        assertTrue(state.nativeStates.isEmpty())
    }

    @Test
    fun `native readback contract keeps requested and actual separate`() {
        val mismatch = NativeSettingState.ReadbackMismatch("peq_global_param_peq", 1f, 0f)
        assertEquals("peq_global_param_peq", mismatch.key)
        assertEquals(1f, mismatch.value)
        assertEquals(0f, mismatch.readback)
        assertTrue(mismatch.describe().contains("MISMATCH"))
        assertEquals(AudioOutputStatus.StageStatus.UNKNOWN, AudioOutputStatus.Stages().engine.status)
    }
}
