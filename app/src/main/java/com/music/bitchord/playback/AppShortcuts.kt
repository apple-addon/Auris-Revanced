package com.music.bitchord.playback

import android.app.Activity
import android.content.Intent
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import android.graphics.drawable.Icon
import com.music.bitchord.AppActivity
import com.music.bitchord.R
import com.music.bitchord.data.settings.AppIcon

/**
 * What holding the app's icon on the home screen offers: go on listening, or
 * straight to Search, Library or Radio.
 *
 * Written from the app rather than listed in the manifest, for two reasons: a
 * listed one restarts the app's whole window, and it carries the phone's
 * language instead of the app's.
 */
object AppShortcuts {
    const val ACTION = "com.music.bitchord.SHORTCUT"
    const val EXTRA_PLACE = "place"

    enum class Place(val label: Int, val icon: Int) {
        SEARCH(R.string.search, R.mipmap.shortcut_search),
        LIBRARY(R.string.library, R.mipmap.shortcut_library),
        RADIO(R.string.radio, R.mipmap.shortcut_radio),
        RESUME(R.string.shortcut_resume, R.mipmap.shortcut_play),
    }

    /** Belongs to the icon that is on the home screen now, so it is written again when another one is chosen. */
    fun publish(activity: Activity) {
        runCatching {
            val home = AppIcon.component(activity, AppIcon.current(activity))
            activity.getSystemService(ShortcutManager::class.java)?.dynamicShortcuts = Place.entries.mapIndexed { rank, place ->
                ShortcutInfo.Builder(activity, place.name.lowercase())
                    .setActivity(home)
                    .setShortLabel(activity.getString(place.label))
                    .setIcon(Icon.createWithResource(activity, place.icon))
                    .setRank(rank)
                    .setIntent(
                        Intent(ACTION).setClass(activity, AppActivity::class.java).putExtra(EXTRA_PLACE, place.name),
                    )
                    .build()
            }
        }
    }

    fun read(intent: Intent): LinkRequest? =
        when (val place = Place.entries.firstOrNull { it.name == intent.getStringExtra(EXTRA_PLACE) }) {
            null -> null
            Place.RESUME -> LinkRequest.Resume
            else -> LinkRequest.Tab(place)
        }
}
