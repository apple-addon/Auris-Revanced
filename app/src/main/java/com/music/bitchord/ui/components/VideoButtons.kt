package com.music.bitchord.ui.components

import android.content.Context
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.Player
import androidx.media3.session.MediaSession

/**
 * Makes a video known to the phone as what plays: the headphones' button, a watch and the car stop
 * and start it. Without it the button did nothing to a video, and play began the music queue and
 * ended the video (seen on two phones, 2026-12-26).
 *
 * Only while the app is on screen: a video is paused with the app, in every size it has, and is not
 * started again behind another one.
 */
internal class VideoButtons(context: Context, private val video: Player, private val onScreen: Lifecycle = ProcessLifecycleOwner.get().lifecycle) {
    private val leaving = object : DefaultLifecycleObserver {
        override fun onStop(owner: LifecycleOwner) = video.pause()
    }

    /** What the buttons reach. */
    internal val reached: Player = object : ForwardingPlayer(video) {
        override fun play() {
            if (seen()) super.play()
        }

        override fun setPlayWhenReady(playWhenReady: Boolean) {
            if (!playWhenReady || seen()) super.setPlayWhenReady(playWhenReady)
        }
    }

    private val session = MediaSession.Builder(context.applicationContext, reached).setId(ID).build()

    init {
        onScreen.addObserver(leaving)
    }

    private fun seen() = onScreen.currentState.isAtLeast(Lifecycle.State.STARTED)

    /** Before the player is released. */
    fun release() {
        onScreen.removeObserver(leaving)
        session.release()
    }

    private companion object {
        /** The music's own session has none. */
        const val ID = "video"
    }
}
