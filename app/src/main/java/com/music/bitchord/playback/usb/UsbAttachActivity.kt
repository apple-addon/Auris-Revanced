package com.music.bitchord.playback.usb

import android.app.Activity
import android.content.Intent
import android.os.Bundle

/**
 * Receives USB_DEVICE_ATTACHED for audio-class devices and does nothing else.
 *
 * Declaring the filter is what lets Android grant the app access to a DAC the
 * moment it is plugged in — once the listener ticks "always" for it — instead
 * of a permission dialog on every re-plug. Starting this activity is the
 * grant, so it only nudges the monitor to look again and finishes: it has no
 * window, and it does not bring the player forward or touch playback.
 */
class UsbAttachActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        runCatching {
            sendBroadcast(Intent(UsbDacMonitor.ACTION_USB_PERMISSION).setPackage(packageName))
        }
        // "Show Auris for USB DACs" (Settings › Audio › Audio Outputs › Advanced).
        // Read straight from prefs: the app may not be running yet.
        val show = runCatching {
            getSharedPreferences("bitchord_settings", MODE_PRIVATE)
                .getBoolean("show_for_usb_dacs", false)
        }.getOrDefault(false) || com.music.bitchord.data.settings.AppSettings.showForUsbDacs.value
        if (show) {
            runCatching {
                packageManager.getLaunchIntentForPackage(packageName)?.let {
                    startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT))
                }
            }
        }
        finish()
    }
}
