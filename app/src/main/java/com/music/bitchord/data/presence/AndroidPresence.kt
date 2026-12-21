package com.music.bitchord.data.presence

import android.app.Application
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner

/**
 * Whether the app is on screen. ProcessLifecycleOwner already waits out an
 * activity restart before it reports a stop, so rotating the phone does not
 * read as closing the app.
 */
object AndroidPresence {
    /**
     * Whether any activity is visible.
     *
     * Background loops use this to tell "someone is looking at the app" from
     * "the playback service is holding the process alive"; polling at screen
     * rates for a screen that is not there is the difference between a party
     * that costs a little battery and one that costs a lot of it.
     */
    @Volatile
    var isForeground: Boolean = false
        private set

    /** Call once from [Application.onCreate], on the main thread. */
    fun install(app: Application) {
        // The random install id of the open-app count that is gone.
        app.deleteSharedPreferences("presence")
        ProcessLifecycleOwner.get().lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onStart(owner: LifecycleOwner) {
                isForeground = true
            }

            override fun onStop(owner: LifecycleOwner) {
                isForeground = false
            }
        })
    }
}
