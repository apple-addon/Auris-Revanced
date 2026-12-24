package com.music.bitchord

import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import com.music.bitchord.data.settings.AppIcon
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = android.app.Application::class, sdk = [30, 35])
class AppIconTest {
    private val activity: Activity = Robolectric.buildActivity(Activity::class.java).get()

    /** What a home screen would list for the app: the entry's name, its window and its icon. */
    private fun onHomeScreen() = activity.packageManager.queryIntentActivities(
        Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setPackage(activity.packageName), 0,
    ).filter { it.activityInfo.name.startsWith("com.music.bitchord.") }
        .map { Triple(it.activityInfo.name.substringAfterLast('.'), it.activityInfo.targetActivity, it.activityInfo.iconResource) }

    private fun entry(icon: AppIcon) = listOf(Triple(icon.entry, AppActivity::class.java.name, icon.launcher))

    @Test
    fun `a fresh install wears black and red under the name it always had`() {
        assertEquals(AppIcon.BLACK_RED, AppIcon.current(activity))
        assertEquals("MainActivity", AppIcon.BLACK_RED.entry)
        assertEquals(entry(AppIcon.BLACK_RED), onHomeScreen())
    }

    @Test
    fun `whatever is picked, exactly that one is on the home screen`() {
        for (icon in AppIcon.entries + AppIcon.entries.reversed()) {
            AppIcon.choose(activity, icon)
            assertEquals(icon, AppIcon.current(activity))
            assertEquals(entry(icon), onHomeScreen())
        }
    }

    @Test
    fun `one entry is on and the rest are off`() {
        for (icon in AppIcon.entries) {
            val on = AppIcon.states(icon).filterValues { it == PackageManager.COMPONENT_ENABLED_STATE_ENABLED }.keys
            assertEquals(setOf(icon), on)
            assertEquals(AppIcon.entries.size, AppIcon.states(icon).size)
        }
    }
}
