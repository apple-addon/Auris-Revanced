package com.music.bitchord.ui

import android.app.Application
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.music.bitchord.ui.components.WideGrid
import com.music.bitchord.ui.components.centred
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper

/** Tablets, Chromebooks and PCs: a mouse, a keyboard and a wide window (2026-12-27). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class DeskInputTest {
    private val desk = DeskInput(Robolectric.buildActivity(ComponentActivity::class.java).setup().get())

    private fun event(action: Int, buttons: Int, tool: Int = MotionEvent.TOOL_TYPE_MOUSE, meta: Int = 0, wheel: Float = 0f): MotionEvent {
        val one = arrayOf(MotionEvent.PointerProperties().apply { id = 0; toolType = tool })
        val spot = arrayOf(MotionEvent.PointerCoords().apply { x = 30f; y = 40f; setAxisValue(MotionEvent.AXIS_VSCROLL, wheel) })
        return MotionEvent.obtain(100, 100, action, 1, one, spot, meta, buttons, 1f, 1f, 3, 0, InputDevice.SOURCE_MOUSE, 0)
    }

    @Test
    fun `the left button is a finger, and a finger stays one`() {
        val down = desk.touch(event(MotionEvent.ACTION_DOWN, MotionEvent.BUTTON_PRIMARY)) { true }!!
        assertEquals(MotionEvent.TOOL_TYPE_FINGER, down.getToolType(0))
        assertEquals(30f, down.x)
        assertEquals(MotionEvent.TOOL_TYPE_FINGER, desk.touch(event(MotionEvent.ACTION_MOVE, MotionEvent.BUTTON_PRIMARY)) { true }!!.getToolType(0))
        val finger = event(MotionEvent.ACTION_DOWN, 0, MotionEvent.TOOL_TYPE_FINGER)
        assertSame(finger, desk.touch(finger) { true })
    }

    @Test
    fun `the right button rests until a menu is open, however soon it is let go`() {
        val sent = mutableListOf<Int>()
        assertNotNull(desk.touch(event(MotionEvent.ACTION_DOWN, MotionEvent.BUTTON_SECONDARY)) { sent += it.actionMasked; true })
        assertNull(desk.touch(event(MotionEvent.ACTION_UP, 0)) { true })
        assertEquals(emptyList<Int>(), sent)
        ShadowLooper.runUiThreadTasksIncludingDelayedTasks()
        assertEquals(listOf(MotionEvent.ACTION_UP), sent)
        // The next press is an ordinary one again.
        assertNotNull(desk.touch(event(MotionEvent.ACTION_DOWN, MotionEvent.BUTTON_PRIMARY)) { true })
        assertNotNull(desk.touch(event(MotionEvent.ACTION_UP, 0)) { true })
    }

    @Test
    fun `shift and the wheel go sideways, the wheel alone does not`() {
        val turned = desk.wheel(event(MotionEvent.ACTION_SCROLL, 0, meta = KeyEvent.META_SHIFT_ON, wheel = -1f))
        assertEquals(1f, turned.getAxisValue(MotionEvent.AXIS_HSCROLL))
        assertEquals(0f, turned.getAxisValue(MotionEvent.AXIS_VSCROLL))
        val plain = event(MotionEvent.ACTION_SCROLL, 0, wheel = -1f)
        assertSame(plain, desk.wheel(plain))
    }

    @Test
    fun `the keys`() {
        assertEquals(Shortcut.PLAY, Shortcut.of(KeyEvent.KEYCODE_SPACE, ctrl = false))
        assertEquals(Shortcut.NEXT, Shortcut.of(KeyEvent.KEYCODE_DPAD_RIGHT, ctrl = true))
        assertEquals(Shortcut.SEARCH, Shortcut.of(KeyEvent.KEYCODE_F, ctrl = true))
        assertEquals(Shortcut.BACK, Shortcut.of(KeyEvent.KEYCODE_ESCAPE, ctrl = false))
        // Letters and the arrows by themselves belong to the page.
        assertNull(Shortcut.of(KeyEvent.KEYCODE_F, ctrl = false))
        assertNull(Shortcut.of(KeyEvent.KEYCODE_DPAD_RIGHT, ctrl = false))
    }

    @Test
    fun `as many across as Apple has, and a phone as before`() {
        assertEquals(listOf(2, 2, 3, 4, 5, 6, 6), listOf(360, 411, 480, 800, 900, 1024, 1600).map { WideGrid.covers(it.dp) })
        assertEquals(listOf(2, 4, 6, 7), listOf(411, 800, 1280, 1920).map { WideGrid.genres(it.dp) })
        assertEquals(listOf(3, 3, 6), listOf(360, 411, 800).map { WideGrid.stations(it.dp) })
        assertEquals(3 to 2, WideGrid.posters(411.dp) to WideGrid.wide(411.dp))
    }

    @Test
    fun `rows stand in the middle of a wide window, and a phone's padding is left alone`() {
        val bars = PaddingValues(top = 64.dp, bottom = 90.dp)
        assertSame(bars, bars.centred(411.dp))
        val wide = bars.centred(1280.dp)
        assertEquals(280.dp, wide.calculateLeftPadding(LayoutDirection.Ltr))
        assertEquals(280.dp, wide.calculateRightPadding(LayoutDirection.Rtl))
        assertEquals(64.dp, wide.calculateTopPadding())
        assertEquals(90.dp, wide.calculateBottomPadding())
    }
}
