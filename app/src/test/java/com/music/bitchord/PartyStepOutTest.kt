package com.music.bitchord

import androidx.media3.common.Player
import com.music.bitchord.playback.stoppedByAndroid
import org.junit.Assert.assertEquals
import org.junit.Test

/** Which stops the party must not undo on this phone. */
class PartyStepOutTest {
    @Test
    fun `pulled headphones and another app's sound stay stopped, a press is the listener's own`() {
        assertEquals(true, stoppedByAndroid(Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_BECOMING_NOISY))
        assertEquals(true, stoppedByAndroid(Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_FOCUS_LOSS))
        assertEquals(false, stoppedByAndroid(Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST))
        assertEquals(false, stoppedByAndroid(Player.PLAY_WHEN_READY_CHANGE_REASON_REMOTE))
        assertEquals(false, stoppedByAndroid(Player.PLAY_WHEN_READY_CHANGE_REASON_END_OF_MEDIA_ITEM))
    }
}
