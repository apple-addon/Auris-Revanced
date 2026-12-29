package com.music.bitchord.ui

import android.content.Intent
import android.media.AudioManager
import android.view.InputDevice
import android.view.KeyEvent
import android.view.KeyboardShortcutGroup
import android.view.KeyboardShortcutInfo
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.view.inputmethod.InputMethodManager
import androidx.activity.ComponentActivity
import com.music.bitchord.R
import com.music.bitchord.playback.AppShortcuts
import com.music.bitchord.playback.MusicLink
import com.music.bitchord.words.word
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow

/**
 * The mouse and the keyboard of a Chromebook, a tablet or a PC (2026-12-27).
 *
 * Everything here was made for a finger, and lists do not follow a mouse that drags them. So its left button is
 * handed on as a finger, and its right one as a finger that rests: that is what opens a menu everywhere.
 */
internal class DeskInput(private val activity: ComponentActivity) {
    enum class Key { PLAY, NEXT, PREVIOUS }

    private var asFinger = false
    private var resting = false
    private val lift = Runnable { liftNow?.invoke() }
    private var liftNow: (() -> Unit)? = null

    /** What the page is to hear for [event]; null for what it is not to hear. [again] sends one of our own. */
    fun touch(event: MotionEvent, again: (MotionEvent) -> Boolean): MotionEvent? {
        if (event.getToolType(0) != MotionEvent.TOOL_TYPE_MOUSE) return event
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                asFinger = true
                resting = event.buttonState and MotionEvent.BUTTON_SECONDARY != 0
                if (resting) {
                    val x = event.x
                    val y = event.y
                    val down = event.downTime
                    liftNow = {
                        liftNow = null
                        val up = finger(event = null, down, android.os.SystemClock.uptimeMillis(), MotionEvent.ACTION_UP, x, y)
                        again(up)
                        up.recycle()
                    }
                    activity.window.decorView.postDelayed(lift, ViewConfiguration.getLongPressTimeout() + RESTS_LONGER_MS)
                }
            }
            // The right button is let go long before a finger that rests would be.
            else -> if (resting) return null
        }
        if (!asFinger) return event
        return finger(event, event.downTime, event.eventTime, event.action, event.x, event.y)
    }

    private fun finger(event: MotionEvent?, down: Long, at: Long, action: Int, x: Float, y: Float): MotionEvent {
        val one = arrayOf(MotionEvent.PointerProperties().apply { id = 0; toolType = MotionEvent.TOOL_TYPE_FINGER })
        val spot = arrayOf(MotionEvent.PointerCoords().apply { this.x = x; this.y = y; pressure = 1f; size = 1f })
        return MotionEvent.obtain(
            down, at, action, 1, one, spot, event?.metaState ?: 0, 0,
            event?.xPrecision ?: 1f, event?.yPrecision ?: 1f, event?.deviceId ?: 0, 0, InputDevice.SOURCE_TOUCHSCREEN, 0,
        )
    }

    /** Shift and the wheel move a row sideways, as everywhere on a desktop. */
    fun wheel(event: MotionEvent): MotionEvent {
        if (event.actionMasked != MotionEvent.ACTION_SCROLL || event.metaState and KeyEvent.META_SHIFT_ON == 0) return event
        val turned = event.getAxisValue(MotionEvent.AXIS_VSCROLL)
        if (turned == 0f || event.getAxisValue(MotionEvent.AXIS_HSCROLL) != 0f) return event
        val one = arrayOf(MotionEvent.PointerProperties().also { event.getPointerProperties(0, it) })
        val spot = arrayOf(
            MotionEvent.PointerCoords().also {
                event.getPointerCoords(0, it)
                it.setAxisValue(MotionEvent.AXIS_HSCROLL, -turned)
                it.setAxisValue(MotionEvent.AXIS_VSCROLL, 0f)
            },
        )
        return MotionEvent.obtain(
            event.downTime, event.eventTime, event.action, 1, one, spot, event.metaState, event.buttonState,
            event.xPrecision, event.yPrecision, event.deviceId, event.edgeFlags, event.source, event.flags,
        )
    }

    /** What nothing on the page wanted. True when it was one of ours. */
    fun key(event: KeyEvent): Boolean {
        val what = Shortcut.of(event.keyCode, event.isCtrlPressed || event.isMetaPressed) ?: return false
        // Somebody writes: a space is a space.
        val writes = activity.getSystemService(InputMethodManager::class.java)?.isAcceptingText == true
        if (writes && what != Shortcut.BACK) return false
        if (event.action != KeyEvent.ACTION_DOWN) return true
        when (what) {
            Shortcut.PLAY -> if (event.repeatCount == 0) _pressed.tryEmit(Key.PLAY)
            Shortcut.NEXT -> if (event.repeatCount == 0) _pressed.tryEmit(Key.NEXT)
            Shortcut.PREVIOUS -> if (event.repeatCount == 0) _pressed.tryEmit(Key.PREVIOUS)
            Shortcut.LOUDER, Shortcut.SOFTER -> {
                val louder = what == Shortcut.LOUDER
                val code = if (louder) KeyEvent.KEYCODE_VOLUME_UP else KeyEvent.KEYCODE_VOLUME_DOWN
                // A DAC's own level first, as the phone's keys have it.
                if (!activity.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, code))) {
                    activity.getSystemService(AudioManager::class.java)?.adjustStreamVolume(
                        AudioManager.STREAM_MUSIC,
                        if (louder) AudioManager.ADJUST_RAISE else AudioManager.ADJUST_LOWER,
                        AudioManager.FLAG_SHOW_UI,
                    )
                }
            }
            Shortcut.SEARCH -> MusicLink.consume(
                Intent(AppShortcuts.ACTION).putExtra(AppShortcuts.EXTRA_PLACE, AppShortcuts.Place.SEARCH.name),
            )
            Shortcut.BACK -> {
                // Never out of the app: only out of what lies over its first page.
                if (!activity.onBackPressedDispatcher.hasEnabledCallbacks()) return false
                activity.onBackPressedDispatcher.onBackPressed()
            }
        }
        return true
    }

    /** For the list Android shows on Meta and "/". */
    fun shortcuts(): KeyboardShortcutGroup = KeyboardShortcutGroup(
        activity.word(R.string.app_name),
        listOf(
            KeyboardShortcutInfo(activity.word(R.string.play), KeyEvent.KEYCODE_SPACE, 0),
            KeyboardShortcutInfo(activity.word(R.string.widget_next), KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.META_CTRL_ON),
            KeyboardShortcutInfo(activity.word(R.string.widget_previous), KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.META_CTRL_ON),
            KeyboardShortcutInfo(activity.word(R.string.search), KeyEvent.KEYCODE_F, KeyEvent.META_CTRL_ON),
            KeyboardShortcutInfo(activity.word(R.string.back), KeyEvent.KEYCODE_ESCAPE, 0),
        ),
    )

    companion object {
        /** After the time a press counts as long: the menu is open by then. */
        private const val RESTS_LONGER_MS = 80L

        private val _pressed = MutableSharedFlow<Key>(extraBufferCapacity = 4)
        val pressed: SharedFlow<Key> = _pressed.asSharedFlow()
    }
}

/** Apple's keys on a Mac, with Ctrl for its Command. */
internal enum class Shortcut {
    PLAY, NEXT, PREVIOUS, LOUDER, SOFTER, SEARCH, BACK;

    companion object {
        fun of(key: Int, ctrl: Boolean): Shortcut? = if (ctrl) {
            when (key) {
                KeyEvent.KEYCODE_DPAD_RIGHT -> NEXT
                KeyEvent.KEYCODE_DPAD_LEFT -> PREVIOUS
                KeyEvent.KEYCODE_DPAD_UP -> LOUDER
                KeyEvent.KEYCODE_DPAD_DOWN -> SOFTER
                KeyEvent.KEYCODE_F -> SEARCH
                else -> null
            }
        } else {
            when (key) {
                KeyEvent.KEYCODE_SPACE -> PLAY
                KeyEvent.KEYCODE_ESCAPE -> BACK
                else -> null
            }
        }
    }
}
