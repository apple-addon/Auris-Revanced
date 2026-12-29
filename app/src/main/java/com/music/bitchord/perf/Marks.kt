package com.music.bitchord.perf

import android.os.SystemClock
import android.util.Log

/**
 * What a start is made of, step by step, also in a build that keeps its log to itself. Silent unless a computer asks:
 *
 *     adb shell setprop log.tag.AppixTrace DEBUG
 *
 * Never an address or a name in here: it stands in the phone's own log.
 */
internal object Marks {
    fun say(what: String) {
        if (runCatching { Log.isLoggable("AppixTrace", Log.DEBUG) }.getOrDefault(false)) {
            println("AppixTrace ${SystemClock.uptimeMillis()} $what")
        }
    }
}
