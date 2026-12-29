package com.music.bitchord.playback

import android.app.Service
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.view.KeyEvent
import androidx.core.content.IntentCompat

/**
 * A headset or car button starts the service "in the foreground", and Android takes the whole app down when nothing is
 * shown within ten seconds of that. Media3 shows something only once music plays. On Android 10 and 11 it hands every
 * button to the service, so Pause, Next or a car switching off, with nothing playing, ended the app; on every Android
 * Play did when there was nothing to play or it took that long to find.
 *
 * So a start by a button is looked at a moment later: when the service is not in the foreground by itself, it is put
 * there for as long as it takes: at once out again for the other buttons, until the music plays for Play.
 */
internal class ButtonStart(
    private val inFront: () -> Boolean,
    private val plays: () -> Boolean,
    private val show: () -> Boolean,
    private val hide: () -> Unit,
    private val later: (Long, () -> Unit) -> Unit,
) {
    private var turn = 0
    private var shown = false

    /** [play]: the button asks for music (Play, Play/Pause, the one on a cable). Before Media3 has handled it. */
    fun pressed(play: Boolean) {
        val mine = ++turn
        // Already in the foreground: Android asks for nothing.
        if (!shown && inFront()) return
        later(SOON) { if (mine == turn) look(mine, if (play) LONGEST else 0L) }
    }

    /** The service goes. */
    fun gone() {
        turn++
    }

    private fun look(mine: Int, left: Long) {
        if (!shown) {
            if (inFront()) return
            if (!show()) return
            shown = true
        }
        when {
            // Media3 shows its own now, and with it this one is gone.
            plays() -> shown = false
            left <= 0 -> {
                shown = false
                hide()
            }
            else -> later(EVERY) { if (mine == turn) look(mine, left - EVERY) }
        }
    }

    companion object {
        /** Play from a paused notification has its music by then, and nothing extra is seen. */
        const val SOON = 300L
        const val EVERY = 500L
        const val LONGEST = 20_000L

        /** What [intent] asks for: true for music, false for any other button, null when it is no button at all. */
        fun asks(intent: Intent?): Boolean? {
            if (intent?.action != Intent.ACTION_MEDIA_BUTTON) return null
            val key = IntentCompat.getParcelableExtra(intent, Intent.EXTRA_KEY_EVENT, KeyEvent::class.java)?.keyCode
            return key == KeyEvent.KEYCODE_MEDIA_PLAY || key == KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE || key == KeyEvent.KEYCODE_HEADSETHOOK
        }

        fun of(service: Service, plays: () -> Boolean, show: () -> Unit): ButtonStart {
            val main = Handler(Looper.getMainLooper())
            return ButtonStart(
                inFront = { service.foregroundServiceType != 0 },
                plays = plays,
                show = {
                    runCatching(show).onFailure { android.util.Log.w("BitChord", "a button may not start the music now: ${it.message}") }.isSuccess
                },
                hide = { service.stopForeground(Service.STOP_FOREGROUND_REMOVE) },
                later = { ms, what -> main.postDelayed({ what() }, ms) },
            )
        }
    }
}
