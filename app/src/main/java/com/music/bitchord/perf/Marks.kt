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
        if (asked("AppixTrace")) println("AppixTrace ${SystemClock.uptimeMillis()} $what")
    }

    /**
     * Whether a computer set `log.tag.[tag]` to DEBUG. `AppixStands` makes a film ask for a lighter picture after half
     * a second of waiting instead of eight: the way down can be tried without a slow line.
     */
    fun asked(tag: String): Boolean = runCatching { Log.isLoggable(tag, Log.DEBUG) }.getOrDefault(false)
}
