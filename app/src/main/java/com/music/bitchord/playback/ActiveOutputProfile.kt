package com.music.bitchord.playback

import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.ui.audiophile.AudioOutputRouteId
import com.music.bitchord.ui.audiophile.AudioOutputRouteState
import com.music.bitchord.ui.audiophile.AudiophileAudioState
import com.music.bitchord.ui.audiophile.OutputDeviceKind
import com.music.bitchord.ui.audiophile.OutputDeviceProfile

/**
 * The output profile of the device that is playing right now: a named
 * profile (e.g. "Shanling UA4") wins over the generic kind (USB DAC, Speaker,
 * Wired, Bluetooth). Every per-output setting is read through this, so a
 * profile's options only act while its device is the one sounding.
 */
object ActiveOutputProfile {
    data class Resolved(val route: AudioOutputRouteState, val profile: OutputDeviceProfile)

    fun resolve(
        state: AudiophileAudioState = AppSettings.audiophileAudioState.value,
        status: AudioOutputStatus.Snapshot = AudioOutputStatus.current.value,
    ): Resolved? = resolve(state, status.routeKind, status.deviceName)

    fun resolve(state: AudiophileAudioState, kind: AudioRouting.Kind, deviceName: String): Resolved? {
        val routeId = when (kind) {
            AudioRouting.Kind.PHONE, AudioRouting.Kind.WIRED, AudioRouting.Kind.BLUETOOTH ->
                AudioOutputRouteId.AUDIO_TRACK
            AudioRouting.Kind.USB -> AudioOutputRouteId.USB_EXCLUSIVE
            else -> return null
        }
        val profileKind = when (kind) {
            AudioRouting.Kind.PHONE -> OutputDeviceKind.SPEAKER
            AudioRouting.Kind.WIRED -> OutputDeviceKind.WIRED_HEADSET
            AudioRouting.Kind.BLUETOOTH -> OutputDeviceKind.BLUETOOTH
            else -> OutputDeviceKind.USB_DAC
        }
        val route = state.outputs.firstOrNull { it.id == routeId } ?: return null
        val profile = route.profiles.firstOrNull {
            it.kind == OutputDeviceKind.NAMED && it.name == deviceName && it.enabled
        } ?: route.profiles.firstOrNull { it.kind == profileKind } ?: return null
        return Resolved(route, profile)
    }

    @Volatile private var memo: Triple<AudiophileAudioState, AudioOutputStatus.Snapshot, OutputDeviceProfile?>? = null

    /**
     * The active profile, or null when it is unknown (then nothing per-output
     * applies). Cheap enough for the audio thread: re-resolved only when the
     * settings or the output status object changes.
     */
    fun current(): OutputDeviceProfile? {
        val state = AppSettings.audiophileAudioState.value
        val status = AudioOutputStatus.current.value
        memo?.let { if (it.first === state && it.second === status) return it.third }
        val profile = resolve(state, status)?.profile
        memo = Triple(state, status, profile)
        return profile
    }

    /** The playing output's Visualization/Lyrics Delay, kept current by the service. */
    val lyricsDelayMs = kotlinx.coroutines.flow.MutableStateFlow(0)

    /** "No Equ/Tone" on the device that is playing. */
    fun eqToneDisabled(): Boolean = current()?.noEquTone == true
}
