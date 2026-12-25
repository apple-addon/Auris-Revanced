package com.music.bitchord

import android.app.Application
import android.net.Uri
import com.music.bitchord.data.model.Song
import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.data.spotify.LocalPlaylistStore
import com.music.bitchord.data.stats.Backup
import com.music.bitchord.data.stats.ListeningStats
import com.music.bitchord.ui.reference.PawsEqStore
import com.music.bitchord.ui.reference.PowerampEqState
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class BackupTest {
    private val app: Application get() = RuntimeEnvironment.getApplication()

    @Test
    fun `playlists and presets of this phone are in a backup and come back beside the new ones`() = runBlocking {
        com.music.bitchord.ui.AppTexts.app = app
        LocalPlaylistStore.init(app)
        ListeningStats.init(app)
        val song = Song(videoId = "a", title = "Tum Hi Ho", artist = "Arijit Singh", thumbnailUrl = null)
        val old = LocalPlaylistStore.savePlaylist("Road trip", listOf(song))
        PawsEqStore.saveUserPreset(app, "Car", PowerampEqState())
        val file = Uri.fromFile(File(app.cacheDir, "backup.json").apply { createNewFile() })
        // The playlist is written a moment after it is made.
        repeat(60) {
            if (app.getSharedPreferences("bitchord_local_playlists", 0).getString("playlists_json", null).orEmpty().contains("Road trip")) return@repeat
            Thread.sleep(50)
        }
        assertTrue(Backup.exportTo(app, file).exceptionOrNull().toString(), Backup.exportTo(app, file).isSuccess)
        val text = File(app.cacheDir, "backup.json").readText()
        assertTrue("Road trip" in text && "Tum Hi Ho" in text && "eq:Car" in text)

        LocalPlaylistStore.deletePlaylist(old.id)
        PawsEqStore.deleteUserPreset(app, "Car")
        LocalPlaylistStore.savePlaylist("Made since", listOf(song))
        PawsEqStore.saveUserPreset(app, "Home", PowerampEqState())

        assertTrue(Backup.importFrom(app, file).exceptionOrNull().toString(), Backup.importFrom(app, file).isSuccess)
        assertEquals(setOf("Road trip", "Made since"), LocalPlaylistStore.playlists.value.map { it.title }.toSet())
        assertEquals("Tum Hi Ho", LocalPlaylistStore.playlists.value.first { it.title == "Road trip" }.songs.single().title)
        assertEquals(setOf("Car", "Home"), PawsEqStore.userPresetNames(app).toSet())
        assertTrue(PawsEqStore.loadUserPreset(app, "Car") != null)
    }
}
