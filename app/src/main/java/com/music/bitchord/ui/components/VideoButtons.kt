package com.music.bitchord.ui.components

import android.view.KeyEvent
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.media3.common.Player

/**
 * What the headphones' button, a watch or the car does to a video. They reach the music's media session,
 * the only one the app has, and that hands them on here while a video is open: pause did nothing to a
 * video before, and play began the music queue and ended it (seen on two phones, 2026-12-26).
 *
 * A session of the video's own was tried for a day: when it went, Android gave the button to nobody,
 * and music played straight to a USB DAC, which Android does not hear, never got it back.
 *
 * Only while the app is on screen: a video is paused with the app, in every size it has, and is not
 * started again behind another one.
 */
internal class VideoButtons(private val video: Player, private val onScreen: Lifecycle = ProcessLifecycleOwner.get().lifecycle) {
    private val leaving = object : DefaultLifecycleObserver {
        override fun onStop(owner: LifecycleOwner) = video.pause()
    }

    init {
        onScreen.addObserver(leaving)
    }

    /** True when the key was one for the player, whatever came of it: the music is not to have it. */
    fun pressed(key: Int): Boolean {
        when (key) {
            KeyEvent.KEYCODE_MEDIA_PAUSE, KeyEvent.KEYCODE_MEDIA_STOP -> video.pause()
            KeyEvent.KEYCODE_MEDIA_PLAY -> play()
            KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, KeyEvent.KEYCODE_HEADSETHOOK -> if (video.playWhenReady) video.pause() else play()
            KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> video.seekForward()
            KeyEvent.KEYCODE_MEDIA_REWIND -> video.seekBack()
            // A video has no next one.
            KeyEvent.KEYCODE_MEDIA_NEXT, KeyEvent.KEYCODE_MEDIA_PREVIOUS -> Unit
            else -> return false
        }
        return true
    }

    private fun play() {
        if (onScreen.currentState.isAtLeast(Lifecycle.State.STARTED)) video.play()
    }

    /** Before the player is released. */
    fun release() = onScreen.removeObserver(leaving)
}
