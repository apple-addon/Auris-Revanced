package com.music.bitchord.ui.audiophile

import com.music.bitchord.ui.audio.AudioSettingsSearchIndex
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AudioSettingsRoutingPolicyTest {
    @Test
    fun `every output id resolves to an editable factory route and profile`() {
        val state = AudiophileAudioState()
        AudioOutputRouteId.entries.forEach { id ->
            val route = state.outputRouteOrDefault(id)
            assertNotNull("route $id", route)
            assertTrue("route $id has profiles", route!!.profiles.isNotEmpty())
            assertNotNull("profile $id", route.outputProfileOrDefault(null))
            assertNotNull("named profile $id", route.outputProfileOrDefault("missing-profile"))
        }
    }

    @Test
    fun `disconnected routes keep their pages instead of an unavailable state`() {
        val state = AudiophileAudioState(
            outputs = AudiophileAudioDefaults.outputRoutes.map {
                it.copy(available = false, status = OutputConnectionStatus.DISCONNECTED)
            },
        )
        AudioOutputRouteId.entries.forEach { id ->
            val route = state.outputRouteOrDefault(id)
            assertNotNull(route)
            assertFalse(route!!.available)
            assertNotNull(route.outputProfileOrDefault(null))
        }
    }

    @Test
    fun `chromecast has no local dac or dsd controls`() {
        assertFalse(showsLocalOutputControls(AudioOutputRouteId.CHROMECAST))
        assertTrue(showsLocalOutputControls(AudioOutputRouteId.USB_EXCLUSIVE))
        assertTrue(showsLocalOutputControls(AudioOutputRouteId.AUDIO_TRACK))
    }

    @Test
    fun `search index resolves every entry`() {
        assertTrue(AudioSettingsSearchIndex.entries.isNotEmpty())
        AudioSettingsSearchIndex.entries.forEach { entry ->
            assertTrue(
                "entry ${entry.title} has a destination",
                entry.page != null || entry.route != null,
            )
        }
        assertTrue(AudioSettingsSearchIndex.search("bit perfect").any { it.page == AudiophileAudioPage.BIT_PERFECT })
        assertTrue(AudioSettingsSearchIndex.search("chromecast").any { it.route == AudioOutputRouteId.CHROMECAST })
        assertTrue(AudioSettingsSearchIndex.search("usb exclusive").any { it.route == AudioOutputRouteId.USB_EXCLUSIVE })
        assertTrue(AudioSettingsSearchIndex.search("no such setting anywhere").isEmpty())
    }

    @Test
    fun `no user facing remasterd typo`() {
        val texts = buildList {
            addAll(AudioSettingsSearchIndex.entries.flatMap { listOf(it.title, it.subtitle) })
            addAll(AudioOutputRouteId.entries.flatMap { listOf(it.label, it.description) })
            addAll(OutputDeviceKind.entries.map { it.label })
        }
        texts.forEach { text ->
            assertFalse("typo in: $text", text.contains("remasterd", ignoreCase = true))
        }
    }
}
