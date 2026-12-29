package com.music.bitchord.data.settings

import android.app.Activity
import android.app.ActivityManager
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.annotation.AnyRes
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.core.graphics.drawable.toBitmap
import com.music.bitchord.R
import com.music.bitchord.words.word

/** The pictures the app can wear on the home screen. Each is an `activity-alias` in the manifest. */
enum class AppIcon(
    internal val entry: String,
    @StringRes val title: Int,
    @AnyRes val launcher: Int,
    /** The mark alone on the launcher's 108 dp canvas, of which a phone shows the middle 72. */
    @DrawableRes val mark: Int,
    /** The ground behind the mark, top and bottom. */
    val top: Long,
    val bottom: Long,
) {
    BLACK_RED("MainActivity", R.string.app_icon_black_red, R.mipmap.ic_launcher, R.drawable.ic_launcher_foreground, 0xFF333334, 0xFF0D0D0D),
    RED_WHITE("IconRedOnWhite", R.string.app_icon_red_white, R.mipmap.ic_launcher_red_white, R.drawable.ic_launcher_foreground, 0xFFFFFFFF, 0xFFFFFFFF),
    BLACK_WHITE("IconBlackOnWhite", R.string.app_icon_black_white, R.mipmap.ic_launcher_black_white, R.drawable.ic_launcher_mark_black, 0xFFFFFFFF, 0xFFFFFFFF),
    WHITE_BLACK("IconWhiteOnBlack", R.string.app_icon_white_black, R.mipmap.ic_launcher_white_black, R.drawable.ic_launcher_mark_white, 0xFF000000, 0xFF000000),
    ;

    companion object {
        private const val CODE_PACKAGE = "com.music.bitchord"

        internal fun component(context: Context, icon: AppIcon) =
            ComponentName(context.packageName, "$CODE_PACKAGE.${icon.entry}")

        /** Android itself remembers the choice, through updates too; nothing is stored beside it. */
        fun current(context: Context): AppIcon = entries.firstOrNull {
            it != BLACK_RED && context.packageManager.getComponentEnabledSetting(component(context, it)) ==
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED
        } ?: BLACK_RED

        /** What each entry is told when [chosen] is picked: that one on, every other off. */
        internal fun states(chosen: AppIcon): Map<AppIcon, Int> = entries.associateWith {
            when {
                it == chosen -> PackageManager.COMPONENT_ENABLED_STATE_ENABLED
                else -> PackageManager.COMPONENT_ENABLED_STATE_DISABLED
            }
        }

        /** Puts [chosen] on the home screen. The app and its music keep running. */
        fun choose(activity: Activity, chosen: AppIcon) {
            if (chosen == current(activity)) return
            val packages = activity.packageManager
            // The new one first: at no moment is the app without an entry.
            val states = states(chosen).entries.sortedByDescending { it.key == chosen }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                packages.setComponentEnabledSettings(
                    states.map { (icon, state) ->
                        PackageManager.ComponentEnabledSetting(component(activity, icon), state, PackageManager.DONT_KILL_APP)
                    },
                )
            } else {
                states.forEach { (icon, state) ->
                    packages.setComponentEnabledSetting(component(activity, icon), state, PackageManager.DONT_KILL_APP)
                }
            }
            wear(activity, chosen)
            com.music.bitchord.playback.AppShortcuts.publish(activity)
        }

        /**
         * The same picture in Recents, which otherwise shows the standard one.
         * Handed over drawn: home screens pass over an icon given by its number.
         */
        fun wear(activity: Activity, icon: AppIcon = current(activity)) {
            val drawn = activity.getDrawable(icon.launcher)?.toBitmap(RECENTS_PX, RECENTS_PX) ?: return
            @Suppress("DEPRECATION")
            activity.setTaskDescription(ActivityManager.TaskDescription(activity.word(R.string.app_name), drawn, 0))
        }

        private const val RECENTS_PX = 192
    }
}
