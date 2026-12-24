package com.music.bitchord

import android.app.Application
import android.media.AudioManager
import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.ui.player.MusicStreamVolume
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** The volume bar against Android's own volume, which only knows fifteen steps. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
class MusicStreamVolumeTest {
    private val app = RuntimeEnvironment.getApplication()
    private val phone = app.getSystemService(AudioManager::class.java)
    private val before = AppSettings.playerVolume.value

    @After
    fun restore() = AppSettings.setPlayerVolume(before)

    private fun turnPhoneTo(step: Int) = phone.setStreamVolume(AudioManager.STREAM_MUSIC, step, 0)

    @Test
    fun `the bar stays where the finger left it`() {
        turnPhoneTo(10)
        val bar = MusicStreamVolume(app)
        for (level in listOf(0.4962f, 0.573f, 0.651f, 0.01f, 0.99f)) {
            bar.set(level)
            bar.refresh() // Android tells every listener once it has saved the step
            assertEquals(level, bar.level.value, 0f)
            assertEquals(level, AppSettings.playerVolume.value, 0f)
        }
    }

    @Test
    fun `the phone's keys still move it`() {
        turnPhoneTo(10)
        val bar = MusicStreamVolume(app)
        val steps = phone.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        bar.set(0.4962f)
        for (step in listOf(8, 7, 0, steps)) {
            turnPhoneTo(step)
            bar.refresh()
            assertEquals(step / steps.toFloat(), bar.level.value, 0f)
        }
    }
}
