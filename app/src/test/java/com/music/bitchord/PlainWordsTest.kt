package com.music.bitchord

import com.music.bitchord.ui.videoKeyHeld
import androidx.media3.common.PlaybackException
import com.music.bitchord.ui.AppTexts
import com.music.bitchord.ui.plainWords
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** No words of the program in front of a listener. */
@RunWith(RobolectricTestRunner::class)
@Config(application = android.app.Application::class, sdk = [35])
class PlainWordsTest {
    private val app = RuntimeEnvironment.getApplication()
    private var before: android.content.Context? = null

    @Before
    fun start() {
        before = AppTexts.app
        AppTexts.app = app
    }

    @After
    fun stop() {
        AppTexts.app = before
    }

    private fun video(code: Int) = PlaybackException("Source error", null, code).plainWords(R.string.ui_this_title_could_not_be_played)

    @Test
    fun `a video that fails says so`() {
        assertEquals(app.getString(R.string.ui_this_title_could_not_be_played), video(PlaybackException.ERROR_CODE_DRM_LICENSE_ACQUISITION_FAILED))
        assertEquals(app.getString(R.string.connection_broken), video(PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED))
    }

    /** What the player throws when the key's address answers 503 with a reason (SERVER, 2026-12-28). */
    private fun keyRefused(body: String) = PlaybackException(
        "Source error",
        androidx.media3.exoplayer.drm.DrmSession.DrmSessionException(
            androidx.media3.exoplayer.drm.MediaDrmCallbackException(
                androidx.media3.datasource.DataSpec(android.net.Uri.parse("https://music.example/a/secret/tv/license")),
                android.net.Uri.parse("https://music.example/a/secret/tv/license"), emptyMap(), 0L,
                androidx.media3.datasource.HttpDataSource.InvalidResponseCodeException(
                    503, "Service Unavailable", null, emptyMap(),
                    androidx.media3.datasource.DataSpec(android.net.Uri.parse("https://music.example/a/secret/tv/license")), body.toByteArray(),
                ),
            ),
            PlaybackException.ERROR_CODE_DRM_LICENSE_ACQUISITION_FAILED,
        ),
        PlaybackException.ERROR_CODE_DRM_LICENSE_ACQUISITION_FAILED,
    )

    @Test
    fun `a film whose picture Apple keeps back says why`() {
        val held = keyRefused("""{"error": {"code": "no_picture_key", "message": "Apple TV gave this film's sound"}}""")
        assertEquals(app.getString(R.string.video_picture_held), held.plainWords(R.string.ui_this_title_could_not_be_played))
        assertEquals(R.string.video_all_busy, keyRefused("""{"error":{"code":"tvplus_pool_busy"}}""").videoKeyHeld())
        // Any other refusal is one of quality: the player goes a step down for it, as before.
        assertEquals(null, keyRefused("").videoKeyHeld())
        assertEquals(null, keyRefused("<html>503</html>").videoKeyHeld())
        assertEquals(app.getString(R.string.ui_this_title_could_not_be_played), keyRefused("").plainWords(R.string.ui_this_title_could_not_be_played))
    }

    @Test
    fun `an address never reaches the screen`() {
        val said = java.io.IOException("unexpected end of stream on https://music.example/a/secret/...").plainWords()
        assertFalse(said, "secret" in said)
        assertEquals(app.getString(R.string.no_internet_connection), java.net.UnknownHostException("Unable to resolve host \"x\"").plainWords())
    }
}
