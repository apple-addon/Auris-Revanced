package com.music.bitchord.ui.audiophile

import com.music.bitchord.playback.audio.drivers.OutputDriver
import com.music.bitchord.ui.audio.AudioSettingsSearchIndex
import org.junit.Assert.assertEquals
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
    fun `only usb dac exposes bit perfect and dsd controls`() {
        val usb = outputControlProfile(AudioOutputRouteId.USB_EXCLUSIVE, OutputDeviceKind.USB_DAC)
        assertTrue(usb.showsBitPerfectControls)
        assertTrue(usb.showsDsdControls)
        assertTrue(usb.showsUsbHardware)

        listOf(
            outputControlProfile(AudioOutputRouteId.AUDIO_TRACK, OutputDeviceKind.SPEAKER),
            outputControlProfile(AudioOutputRouteId.AUDIO_TRACK, OutputDeviceKind.WIRED_HEADSET),
            outputControlProfile(AudioOutputRouteId.AUDIO_TRACK, OutputDeviceKind.BLUETOOTH),
            outputControlProfile(AudioOutputRouteId.CHROMECAST, OutputDeviceKind.CHROMECAST),
            outputControlProfile(AudioOutputRouteId.AUDIO_TRACK, OutputDeviceKind.OTHER),
        ).forEach { control ->
            assertFalse("$control bit perfect", control.showsBitPerfectControls)
            assertFalse("$control dsd", control.showsDsdControls)
            assertFalse("$control usb hardware", control.showsUsbHardware)
            assertFalse("$control usb driver", control.allowsDriver(OutputDriver.USB_EXCLUSIVE))
        }

        val speaker = outputControlProfile(AudioOutputRouteId.AUDIO_TRACK, OutputDeviceKind.SPEAKER)
        assertFalse(speaker.allowsDriver(OutputDriver.HI_RES))
        assertTrue(usb.allowsDriver(OutputDriver.USB_EXCLUSIVE))
        assertTrue(usb.allowsDriver(OutputDriver.HI_RES))

        val wired = outputControlProfile(AudioOutputRouteId.AUDIO_TRACK, OutputDeviceKind.WIRED_HEADSET)
        assertTrue(wired.allowsDriver(OutputDriver.HI_RES))
        assertTrue(wired.showsSampleRate)
        assertTrue(wired.showsSampleFormat)

        val cast = outputControlProfile(AudioOutputRouteId.CHROMECAST, OutputDeviceKind.CHROMECAST)
        assertTrue(cast.allowedDrivers.isEmpty())
        assertFalse(cast.showsBufferAndDelay)
        assertFalse(cast.showsEqualizerPreset)
    }

    @Test
    fun `at most one output profile is active`() {
        val state = AudiophileAudioState(outputDriver = OutputDriver.USB_EXCLUSIVE)
        val active = AudiophileOutputRouting.applyRuntimeOutputs(
            state = state,
            activeKind = OutputDeviceKind.USB_DAC,
            deviceName = "Shanling UA4",
            actualRateHz = 44_100,
            actualFormat = OutputSampleFormat.PCM_24,
            connectedKinds = setOf(OutputDeviceKind.USB_DAC, OutputDeviceKind.SPEAKER),
        )
        val activeProfiles = active.outputs.flatMap { route -> route.profiles }
            .filter { it.connectionStatus == OutputConnectionStatus.ACTIVE }
        assertEquals(1, activeProfiles.size)
        assertEquals(OutputDeviceKind.USB_DAC, activeProfiles.single().kind)
    }

    @Test
    fun `active badge follows the live device when the saved driver is absent`() {
        val state = AudiophileAudioState(outputDriver = OutputDriver.USB_EXCLUSIVE)
        val active = AudiophileOutputRouting.applyRuntimeOutputs(
            state = state,
            activeKind = OutputDeviceKind.SPEAKER,
            deviceName = "Phone",
            actualRateHz = 48_000,
            actualFormat = OutputSampleFormat.FLOAT_32,
            connectedKinds = setOf(OutputDeviceKind.SPEAKER),
        )
        val activeProfiles = active.outputs.flatMap { route -> route.profiles }
            .filter { it.connectionStatus == OutputConnectionStatus.ACTIVE }
        assertEquals(1, activeProfiles.size)
        assertEquals(OutputDeviceKind.SPEAKER, activeProfiles.single().kind)
        assertEquals(
            OutputConnectionStatus.ACTIVE,
            active.outputs.first { it.id == AudioOutputRouteId.AUDIO_TRACK }.status,
        )
        assertEquals(
            OutputConnectionStatus.DISCONNECTED,
            active.outputs.first { it.id == AudioOutputRouteId.USB_EXCLUSIVE }.status,
        )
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
