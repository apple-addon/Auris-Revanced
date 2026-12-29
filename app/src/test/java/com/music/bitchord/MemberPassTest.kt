package com.music.bitchord

import com.music.bitchord.data.LocalFolderPlaylists
import com.music.bitchord.data.apple.AddonDashboardState
import com.music.bitchord.data.pathOfTree
import com.music.bitchord.ui.screens.partLeft
import com.music.bitchord.ui.screens.waveOf
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class MemberPassTest {

    @Test
    fun aMembersWaveStaysTheirOwn() {
        assertArrayEquals(waveOf(7), waveOf(7), 0f)
        assertFalse(waveOf(7).contentEquals(waveOf(8)))
        for (seed in listOf(0, 1, -5, Int.MAX_VALUE, Int.MIN_VALUE)) assertTrue(waveOf(seed).all { it in 0.14f..1f })
    }

    @Test
    fun theWaveIsFullAsFarAsThereAreDays() {
        assertEquals(0.5f, AddonDashboardState(planDays = 30).partLeft(15), 0.001f)
        assertEquals(1f, AddonDashboardState(planDays = 30).partLeft(45), 0f)
        assertEquals(0.02f, AddonDashboardState(planDays = 0).partLeft(0), 0f)
    }

    @Test
    fun anOldFolderLimitIsReadAsAPath() {
        val tree = "content://com.android.externalstorage.documents/tree/"
        assertEquals("/storage/emulated/0/Music/My Songs", pathOfTree(tree + "primary%3AMusic%2FMy%20Songs"))
        assertEquals("/storage/12AB-34CD/Flac", pathOfTree(tree + "12AB-34CD%3AFlac"))
        assertEquals("/storage/emulated/0/Download/x", pathOfTree("content://com.android.providers.downloads.documents/tree/raw%3A%2Fstorage%2Femulated%2F0%2FDownload%2Fx"))
        assertNull(pathOfTree(tree + "primary%3A"))
        assertNull(pathOfTree(""))
        assertNull(pathOfTree("nonsense"))
    }

    @Test
    fun anOldFolderLimitBecomesTheChoiceOfLibrary() {
        LocalFolderPlaylists.init(RuntimeEnvironment.getApplication())
        LocalFolderPlaylists.takeOver("content://com.android.externalstorage.documents/tree/primary%3AMusic%2FOne")
        assertEquals(listOf("/storage/emulated/0/Music/One"), LocalFolderPlaylists.folders.value.map { it.path })
        // What was chosen in Library since then is not touched.
        LocalFolderPlaylists.takeOver("content://com.android.externalstorage.documents/tree/primary%3AMusic%2FTwo")
        assertEquals(listOf("/storage/emulated/0/Music/One"), LocalFolderPlaylists.folders.value.map { it.path })
    }
}
