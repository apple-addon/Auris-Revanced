package com.music.bitchord

import android.content.ComponentName
import android.content.Context
import androidx.appcompat.app.AppCompatActivity
import com.music.bitchord.ui.theme.AppDensity
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** The page size goes onto a real activity by the very steps [MainActivity] takes. */
@RunWith(RobolectricTestRunner::class)
@Config(application = android.app.Application::class, sdk = [34, 35], qualifiers = "w384dp-h832dp-port-450dpi")
class AppDensityStartTest {
    class Page : AppCompatActivity() {
        var dpi: Int? = null

        override fun attachBaseContext(newBase: Context) {
            dpi = AppDensity.attach(this, newBase, stock = 450) { super.attachBaseContext(newBase) }
        }
    }

    @Before
    fun known() {
        val app = RuntimeEnvironment.getApplication()
        shadowOf(app.packageManager).addActivityIfNotPresent(ComponentName(app, Page::class.java))
    }

    @Test
    fun `an activity starts with the page size on it`() {
        val started = Robolectric.buildActivity(Page::class.java).create()
        val page = started.get()
        assertEquals(425, page.dpi)
        assertEquals(425, page.resources.displayMetrics.densityDpi)
        assertEquals(425 / 160f, page.resources.displayMetrics.density, 0.001f)
        assertEquals(AppDensity.fontScale(1f), page.resources.configuration.fontScale, 0.001f)
        assertEquals("the phone's own", 450, page.baseContext.resources.configuration.densityDpi)
        assertEquals("a second look agrees", 425, AppDensity.dpiFor(page.baseContext, 450))
    }
}
