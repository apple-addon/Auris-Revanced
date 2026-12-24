/*
 * The Equalizer's page over the app: which touches it keeps. Named to match the exclusion for hosts
 * without Robolectric in `app/build.gradle.kts`, see ThinSliderInteractionTest.
 */

package com.music.bitchord.ui.apple

import android.app.Application
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.music.bitchord.ui.components.PageHolder
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], application = Application::class)
class PageHolderInteractionTest {
    private var leaving = false
    private var beneath = 0
    private var page = 0

    private fun counting(add: () -> Unit) = View(ApplicationProvider.getApplicationContext()).apply {
        setOnTouchListener { _, ev -> if (ev.actionMasked == MotionEvent.ACTION_DOWN) add(); true }
    }

    private val root = FrameLayout(ApplicationProvider.getApplicationContext()).apply {
        addView(counting { beneath++ }, 100, 100)
        addView(PageHolder(context) { leaving }.apply { addView(counting { page++ }, 100, 100) }, 100, 100)
        measure(View.MeasureSpec.makeMeasureSpec(100, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(100, View.MeasureSpec.EXACTLY))
        layout(0, 0, 100, 100)
    }

    private fun touch(action: Int) = MotionEvent.obtain(0, 0, action, 50f, 50f, 0).let { root.dispatchTouchEvent(it); it.recycle() }

    @Test
    fun aClosingPageLeavesNewTouchesToThePageBeneath() {
        touch(MotionEvent.ACTION_DOWN); touch(MotionEvent.ACTION_UP)
        assertEquals(1 to 0, page to beneath)
        leaving = true
        touch(MotionEvent.ACTION_DOWN); touch(MotionEvent.ACTION_UP)
        assertEquals(1 to 1, page to beneath)
    }

    @Test
    fun aTouchThatBeganOnThePageStaysWithIt() {
        touch(MotionEvent.ACTION_DOWN)
        leaving = true
        touch(MotionEvent.ACTION_MOVE); touch(MotionEvent.ACTION_UP)
        assertEquals(1 to 0, page to beneath)
    }
}
