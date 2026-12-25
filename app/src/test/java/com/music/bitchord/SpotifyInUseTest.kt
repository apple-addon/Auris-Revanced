package com.music.bitchord

import com.music.bitchord.data.spotify.SpotifyOps
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** Only a phone that uses something of Spotify's reads its table ahead at a start: megabytes for nothing otherwise. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class SpotifyInUseTest {
    @Test
    fun `in use from the first question, for two weeks`() {
        SpotifyOps.init(RuntimeEnvironment.getApplication())
        assertFalse(SpotifyOps.inUse())
        SpotifyOps.asked()
        val now = System.currentTimeMillis()
        assertTrue(SpotifyOps.inUse(now))
        assertTrue(SpotifyOps.inUse(now + 13L * 24 * 3_600_000))
        assertFalse(SpotifyOps.inUse(now + 15L * 24 * 3_600_000))
    }
}
