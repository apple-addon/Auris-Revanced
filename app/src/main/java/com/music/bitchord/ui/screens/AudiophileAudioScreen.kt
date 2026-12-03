package com.music.bitchord.ui.screens

import android.media.AudioFormat
import android.media.AudioManager
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.music.bitchord.data.NerdStats
import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.playback.AudioOutputStatus
import com.music.bitchord.playback.audio.drivers.OutputDriver
import com.music.bitchord.playback.AudioRouting
import com.music.bitchord.playback.audio.TransportType
import com.music.bitchord.playback.audio.drivers.DsdOutputMode
import com.music.bitchord.playback.reference.ReferenceEngineSnapshot
import com.music.bitchord.playback.reference.ReferenceEngineLoader
import com.music.bitchord.ui.audiophile.AudioInfoEntry
import com.music.bitchord.ui.audiophile.AudioOutputRouteId
import com.music.bitchord.ui.audiophile.AudiophileAudioState
import com.music.bitchord.ui.audiophile.AudiophileOutputRouting
import com.music.bitchord.ui.audiophile.OutputConnectionStatus
import com.music.bitchord.ui.audiophile.OutputDeviceKind
import com.music.bitchord.ui.audiophile.OutputSampleFormat
import com.music.bitchord.ui.audiophile.AudioInfoState
import com.music.bitchord.ui.audiophile.AudioStatusBadge
import com.music.bitchord.ui.audiophile.AudiophileAudioPage
import com.music.bitchord.ui.audiophile.AudioStatusBadgeTone
import com.music.bitchord.ui.audiophile.AudiophileAudioSettingsScreen
import com.music.bitchord.ui.audiophile.effectiveDriver
import com.music.bitchord.ui.audiophile.outputControlProfile
import com.music.bitchord.ui.audiophile.AudiophileAudioUiState
import com.music.bitchord.ui.policy.ProviderAudioSurface
import com.music.bitchord.ui.policy.ProviderAudioTheme
import com.music.bitchord.ui.reference.PowerampEqState
import com.music.bitchord.ui.reference.PowerampReverbState

/** Full-screen Poweramp-shaped Audio hierarchy; the sheet editors remain separate. */
@Composable
internal fun AudiophileAudioScreen(
    contentPadding: PaddingValues,
    initialPage: AudiophileAudioPage = AudiophileAudioPage.HOME,
    onExit: () -> Unit,
    onOpenPowerampEq: () -> Unit = {},
    onOpenHibyMseb: () -> Unit = {},
) {
    val settings by AppSettings.audiophileAudioState.collectAsStateWithLifecycle()
    val providerAxes by AppSettings.providerAxes.collectAsStateWithLifecycle()
    val output by AudioOutputStatus.current.collectAsStateWithLifecycle()
    val nerdStats by NerdStats.current.collectAsStateWithLifecycle()
    val engines by ReferenceEngineLoader.status.collectAsStateWithLifecycle()
    val dsdOutputMode by AppSettings.dsdOutputMode.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val audioManager = remember(context) {
        context.getSystemService(android.content.Context.AUDIO_SERVICE) as? AudioManager
    }
    val connectedKinds = remember(output) {
        audioManager?.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
            ?.mapNotNull { audioOutputKind(it.type) }
            ?.toSet()
            .orEmpty()
    }
    var uiState by remember(initialPage) {
        mutableStateOf(AudiophileAudioUiState(page = initialPage))
    }
    val dsdSource = nerdStats?.mimeType?.startsWith("audio/dsd") == true || nerdStats?.container == "SACD ISO"
    val rawDsdOutput = nerdStats?.mimeType?.startsWith("audio/dsd") == true &&
        dsdOutputMode != DsdOutputMode.PCM &&
        output.exclusiveUsbActive &&
        output.transportType == TransportType.DIRECT_USB

    val exclusiveBits = output.exclusiveUsbDetail
        ?.let { Regex("(\\d+)-bit").find(it)?.groupValues?.getOrNull(1)?.toIntOrNull() }
    val exclusiveRate = output.exclusiveUsbDetail
        ?.let { Regex("(\\d+) Hz").find(it)?.groupValues?.getOrNull(1)?.toIntOrNull() }
    val audioInfo = AudioInfoState(
        trackTitle = nerdStats?.sourceName ?: "No active track",
        source = listOfNotNull(
            nerdStats?.mimeType?.let { AudioInfoEntry("Format", it) },
            nerdStats?.sampleRateHz?.let { AudioInfoEntry("Source rate", "$it Hz") },
            nerdStats?.channels?.let { AudioInfoEntry("Channels", it.toString()) },
            nerdStats?.bitDepth?.let { AudioInfoEntry("Source depth", "$it-bit") },
        ),
        processing = buildList {
            add(AudioInfoEntry("Reference graph", ReferenceEngineLoader.telemetrySummary()))
            if (dsdSource) {
                add(AudioInfoEntry(
                    "DSD / SACD",
                    if (rawDsdOutput) {
                        "${dsdOutputMode.label} over exclusive USB; packed DSD unchanged and DSP bypassed"
                    } else {
                        "Decoded to Float32 PCM by the native decimator; raw DSD/DoP is not active"
                    },
                ))
            }
            add(AudioInfoEntry("Tracker modules", "MOD/IT/S3M/XM signature detection only; no tracker decoder is advertised"))
            add(AudioInfoEntry(
                "Resampler",
                "${settings.resampler.type.label} / ${settings.resampler.quality.label} is a saved request; no arbitrary output-rate converter is claimed",
            ))
            if (settings.bitPerfect.dsdRemasteringEnabled) {
                add(AudioInfoEntry("DSD remastering", "Requested, not active: the installed DSD path decodes to PCM and does not re-encode DSD"))
            }
        },
        output = listOfNotNull(
            AudioInfoEntry(
                "Driver",
                if (output.exclusiveUsbActive) "USB Exclusive (usbdevfs)"
                else engines.driverTelemetry?.driver ?: output.sink.ifBlank { "Not reported" },
            ),
            AudioInfoEntry("Device", output.deviceName.ifBlank { "System default" }),
            (exclusiveRate ?: engines.driverTelemetry?.sampleRateHz ?: output.actualSampleRateHz)
                ?.let { AudioInfoEntry("Output stream rate", "$it Hz") },
            (exclusiveBits ?: engines.driverTelemetry?.bitDepth)?.takeIf { it > 0 }
                ?.let { AudioInfoEntry("Output stream depth", "$it-bit") },
            engines.driverTelemetry?.sharing?.let { AudioInfoEntry("Sharing", it) },
            engines.driverTelemetry?.detail?.let { AudioInfoEntry("Driver detail", it) },
        ),
        badges = buildList {
            if (settings.qualityOptionsEnabled) {
                add(AudioStatusBadge("Quality Options", AudioStatusBadgeTone.ACTIVE))
            }
            if (settings.bitPerfect.perfectBitPerfectEnabled) {
                add(AudioStatusBadge("Bit Perfect", AudioStatusBadgeTone.SUCCESS))
            }
            if (output.exclusiveUsbActive) {
                add(AudioStatusBadge("USB Exclusive", AudioStatusBadgeTone.SUCCESS))
            }
            if (engines.pawsOutputActive) {
                add(AudioStatusBadge("PAWS PCM Active", AudioStatusBadgeTone.SUCCESS))
            }
            if (engines.hibyOutputActive) {
                add(AudioStatusBadge("HiBy Native Active", AudioStatusBadgeTone.SUCCESS))
            }
        },
    )

    val runtimeSettings = settings.withRuntimeOutputs(output, engines, connectedKinds)
    val activeProfileDriver = runtimeSettings.outputs
        .asSequence()
        .flatMap { route -> route.profiles.asSequence().map { profile -> route to profile } }
        .firstOrNull { (_, profile) -> profile.connectionStatus == OutputConnectionStatus.ACTIVE }
        ?.let { (route, profile) ->
            effectiveDriver(outputControlProfile(route.id, profile.kind), profile)
        }
    // Keep the single playback route aligned with the connected device's own
    // profile driver. Without this the USB page could show USB Exclusive while
    // the service still used the last global driver, leaving AudioFlinger in
    // the path.
    LaunchedEffect(activeProfileDriver, runtimeSettings.outputDriver) {
        if (activeProfileDriver != null && activeProfileDriver != runtimeSettings.outputDriver) {
            AppSettings.setOutputDriver(activeProfileDriver)
        }
    }

    ProviderAudioTheme(provider = providerAxes.ui, surface = ProviderAudioSurface.SETTINGS) {
        AudiophileAudioSettingsScreen(
            settings = runtimeSettings,
            audioInfo = audioInfo,
            uiState = uiState,
            launchRoot = initialPage,
            onSettingsChange = AppSettings::setAudiophileAudioState,
            onUiStateChange = { uiState = it },
            onExit = onExit,
            onResetEqualizerPresets = { AppSettings.setPowerampEqState(PowerampEqState()) },
            onResetReverbPresets = {
                AppSettings.setPowerampEqState(
                    AppSettings.powerampEqState.value.copy(reverb = PowerampReverbState()),
                )
            },
            onOpenPowerampEq = onOpenPowerampEq,
            onOpenHibyMseb = onOpenHibyMseb,
            modifier = Modifier.fillMaxSize().padding(contentPadding),
        )
    }
}

private fun AudiophileAudioState.withRuntimeOutputs(
    output: AudioOutputStatus.Snapshot,
    engines: ReferenceEngineSnapshot,
    connectedKinds: Set<OutputDeviceKind>,
): AudiophileAudioState {
    val actualRate = engines.driverTelemetry?.sampleRateHz?.takeIf { it > 0 } ?: output.actualSampleRateHz
    val exclusiveBits = output.exclusiveUsbDetail
        ?.let { Regex("(\\d+)-bit").find(it)?.groupValues?.getOrNull(1)?.toIntOrNull() }
    val actualFormat = when {
        output.exclusiveUsbActive && exclusiveBits == 16 -> OutputSampleFormat.PCM_16
        output.exclusiveUsbActive && exclusiveBits == 24 -> OutputSampleFormat.PCM_24_PACKED
        output.exclusiveUsbActive && exclusiveBits == 32 -> OutputSampleFormat.PCM_32
        else -> when (output.actualEncoding) {
            AudioFormat.ENCODING_PCM_16BIT -> OutputSampleFormat.PCM_16
            AudioFormat.ENCODING_PCM_24BIT_PACKED -> OutputSampleFormat.PCM_24_PACKED
            AudioFormat.ENCODING_PCM_32BIT -> OutputSampleFormat.PCM_32
            AudioFormat.ENCODING_PCM_FLOAT -> OutputSampleFormat.FLOAT_32
            else -> null
        }
    }
    val activeKind = when (output.routeKind) {
        AudioRouting.Kind.PHONE -> OutputDeviceKind.SPEAKER
        AudioRouting.Kind.WIRED -> OutputDeviceKind.WIRED_HEADSET
        AudioRouting.Kind.BLUETOOTH -> OutputDeviceKind.BLUETOOTH
        AudioRouting.Kind.USB -> OutputDeviceKind.USB_DAC
        AudioRouting.Kind.HDMI, AudioRouting.Kind.OTHER -> OutputDeviceKind.OTHER
    }
    return AudiophileOutputRouting.applyRuntimeOutputs(
        state = if (output.exclusiveUsbActive) copy(outputDriver = OutputDriver.USB_EXCLUSIVE) else this,
        activeKind = activeKind,
        deviceName = output.deviceName,
        actualRateHz = actualRate,
        actualFormat = actualFormat,
        connectedKinds = connectedKinds,
    )
}

private fun audioOutputKind(type: Int): OutputDeviceKind? = when (type) {
    android.media.AudioDeviceInfo.TYPE_BUILTIN_SPEAKER -> OutputDeviceKind.SPEAKER
    android.media.AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
    android.media.AudioDeviceInfo.TYPE_WIRED_HEADSET,
    android.media.AudioDeviceInfo.TYPE_LINE_ANALOG,
    android.media.AudioDeviceInfo.TYPE_AUX_LINE,
    -> OutputDeviceKind.WIRED_HEADSET
    android.media.AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
    android.media.AudioDeviceInfo.TYPE_BLUETOOTH_SCO,
    android.media.AudioDeviceInfo.TYPE_BLE_HEADSET,
    android.media.AudioDeviceInfo.TYPE_BLE_SPEAKER,
    -> OutputDeviceKind.BLUETOOTH
    android.media.AudioDeviceInfo.TYPE_USB_DEVICE,
    android.media.AudioDeviceInfo.TYPE_USB_HEADSET,
    android.media.AudioDeviceInfo.TYPE_USB_ACCESSORY,
    -> OutputDeviceKind.USB_DAC
    else -> null
}
