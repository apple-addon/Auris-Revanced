package com.music.bitchord.ui.player

import androidx.compose.runtime.Composable
import com.music.bitchord.sharedui.resources.*
import org.jetbrains.compose.resources.stringResource

/**
 * What to call an output on screen.
 *
 * Bluetooth and USB devices carry their own name and keep it. The phone's own
 * speaker and a pair of wired headphones do not — `productName` gives the
 * *phone's* model for both, which is why the caption used to read "SM-S911B"
 * — so those get a label from here instead.
 */
@Composable
internal fun outputLabel(device: AudioOutputDevice, accountName: String?): String {
    val firstName = accountName?.trim()?.split(Regex("\\s+"))?.firstOrNull()?.takeIf { it.isNotBlank() }
    return when {
        device.name.isNotBlank() -> device.name
        device.kind == AudioOutputKind.WIRED -> stringResource(Res.string.wired_headphones)
        device.kind == AudioOutputKind.USB -> stringResource(Res.string.usb_audio)
        device.kind == AudioOutputKind.HDMI -> stringResource(Res.string.hdmi_output)
        largeDevice() -> stringResource(Res.string.this_device)
        firstName != null -> stringResource(Res.string.personal_phone, firstName)
        else -> stringResource(Res.string.this_phone)
    }
}

/**
 * The name of whatever is playing the music, for the line under the transport.
 *
 * Derived from the same list the picker shows, so the two can never disagree —
 * which they did constantly when this read `android.media.MediaRouter`'s
 * selected route and the picker read the audio devices.
 */
@Composable
internal fun rememberAudioOutputName(accountName: String?): String {
    val outputs = rememberAudioOutputs()
    val active = outputs.firstOrNull { it.isActive }
        ?: return if (largeDevice()) {
            stringResource(Res.string.this_device)
        } else if (accountName.isNullOrBlank()) {
            stringResource(Res.string.this_phone)
        } else {
            stringResource(
                Res.string.personal_phone,
                accountName.trim().split(Regex("\\s+")).first(),
            )
        }
    return outputLabel(active, accountName)
}

/** A tablet, a Chromebook or a PC, by the window: no phone's is this large both ways. */
@Composable
private fun largeDevice(): Boolean {
    val window = androidx.compose.ui.platform.LocalWindowInfo.current.containerSize
    return with(androidx.compose.ui.platform.LocalDensity.current) { minOf(window.width, window.height).toDp().value } >= 600f
}
