package com.music.bitchord.ui.audiophile

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.music.bitchord.playback.AudioOutputStatus
import com.music.bitchord.playback.audio.bluetooth.BluetoothCodecAccess
import com.music.bitchord.playback.audio.bluetooth.BluetoothTelemetry

private const val NEARBY = "android.permission.BLUETOOTH_CONNECT"

/** Whether Android lets the app see which codec the earbuds run on. */
internal fun codecReadable(context: Context): Boolean = Build.VERSION.SDK_INT < 31 ||
    ContextCompat.checkSelfPermission(context, NEARBY) == PackageManager.PERMISSION_GRANTED

/**
 * A codec at 88.2 or 96 kHz that the phone computes itself. On a quiet screen some phones
 * clock so low that it comes too late, and the sound breaks up (POCO X6 Pro, LHDC V3,
 * 2026-12-26: 11 to 50 drop-outs in ten seconds at 96 kHz, none at 48).
 */
internal fun codecIsHeavy(telemetry: BluetoothTelemetry?): Boolean =
    telemetry?.hasNamedCodec == true && (telemetry.sampleRateHz ?: 0) > 48_000

/** Which codec the earbuds really use; without the permission, a tap asks for it. */
@Composable
internal fun BluetoothCodecRow() {
    val context = LocalContext.current
    val output by AudioOutputStatus.current.collectAsStateWithLifecycle()
    var allowed by remember { mutableStateOf(codecReadable(context)) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        allowed = it
        if (it) BluetoothCodecAccess.granted()
    }
    val telemetry = output.bluetoothTelemetry
    Column(if (allowed) Modifier else Modifier.clickable { ask.launch(NEARBY) }) {
        AudiophileValueRow(
            label = "Bluetooth codec",
            value = when {
                !allowed -> "Tap to allow Nearby devices; the codec shows after that"
                telemetry?.hasNamedCodec == true -> telemetry.formattedSummary()
                else -> "Not reported"
            },
        )
        if (codecIsHeavy(telemetry)) {
            AudiophileValueRow(
                label = "If the sound breaks up",
                value = "Choose 48 kHz for these earbuds in the phone's Bluetooth or developer settings. Most songs are 44.1 or 48 kHz, so nothing is lost.",
            )
        }
    }
}
