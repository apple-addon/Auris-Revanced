package com.music.bitchord.ui.performance

import android.accessibilityservice.AccessibilityServiceInfo.FEEDBACK_ALL_MASK
import android.accessibilityservice.AccessibilityServiceInfo.FEEDBACK_GENERIC
import android.accessibilityservice.AccessibilityServiceInfo.FEEDBACK_SPOKEN
import android.app.Application
import android.view.View
import android.view.accessibility.AccessibilityEvent.TYPE_VIEW_FOCUSED
import android.view.accessibility.AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED
import android.view.accessibility.AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Text
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], application = Application::class)
class EasyScrollingTest {
    @get:Rule
    val compose = createComposeRule()

    private val step = 11_111_111L

    private fun budget(rest: Long = 2_000_000L, idle: Boolean = false, moving: Boolean = false, waited: Int = 0) =
        AheadBudget.nanos(rest, step, idle, moving, waited)

    @Test
    fun `at rest an idle screen prepares a whole row`() {
        assertEquals(AheadBudget.WHOLE, budget(idle = true))
        assertEquals(2_000_000L, budget())
        assertEquals(0L, budget(rest = -5_000_000L))
    }

    @Test
    fun `a late picture in a scroll is not an idle screen`() {
        assertTrue(budget(rest = -20_000_000L, idle = true, moving = true) < step / 2)
        assertEquals(6_000_000L, budget(rest = 6_000_000L, moving = true))
    }

    @Test
    fun `what has waited gets more, and is done in the end`() {
        val given = (0..12).map { budget(rest = -1L, moving = true, waited = it) }
        assertEquals(given.sorted(), given)
        assertTrue(given[6] >= 2 * step)
        assertEquals(AheadBudget.WHOLE, given[12])
    }

    @Test
    fun `screen readers hear everything at once`() {
        val island = ServiceWish(FEEDBACK_GENERIC, TYPE_WINDOW_STATE_CHANGED)
        assertEquals(Telling.ALWAYS, tellingFor(false, emptyList()))
        assertEquals(Telling.ALWAYS, tellingFor(true, listOf(island)))
        assertEquals(Telling.ALWAYS, tellingFor(false, listOf(island, ServiceWish(FEEDBACK_SPOKEN, -1))))
        assertEquals(Telling.ALWAYS, tellingFor(false, listOf(ServiceWish(FEEDBACK_ALL_MASK, TYPE_WINDOW_STATE_CHANGED))))
    }

    @Test
    fun `others hear of the page at rest, or not at all where they never asked`() {
        val island = ServiceWish(FEEDBACK_GENERIC, TYPE_WINDOW_STATE_CHANGED)
        val passwords = ServiceWish(FEEDBACK_GENERIC, TYPE_WINDOW_CONTENT_CHANGED or TYPE_VIEW_FOCUSED)
        assertEquals(Telling.NEVER, tellingFor(false, listOf(island)))
        assertEquals(Telling.AT_REST, tellingFor(false, listOf(island, passwords)))
    }

    /** Red after a Compose update means: look where it keeps these now, and at the rules in proguard-rules.pro. */
    @Test
    fun `Compose still keeps its services where they are looked for`() {
        var view: View? = null
        compose.setContent {
            view = LocalView.current
            EasyScrolling()
            LazyColumn { items(50) { Text("Row $it") } }
        }
        compose.waitForIdle()
        val care = AccessibilityCare.of(view!!)
        assertNotNull(care)
        assertTrue(view!!.getTag(androidx.compose.foundation.R.id.compose_prefetch_scheduler) is RowsAhead)
        care!!.start()
        care.moving = true
        care.moving = false
        care.stop()
        compose.waitForIdle()
    }
}
