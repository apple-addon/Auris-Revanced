package com.music.bitchord.ui

import android.content.Context
import com.music.bitchord.R

/** "35 min", "1 hr", "2 hr 5 min", in the app's language: one hour is not "1 hours" in Hindi or Urdu either. */
internal fun durationText(context: Context, minutes: Int): String {
    val hours = minutes / 60
    val rest = context.getString(R.string.minutes_short, minutes % 60)
    if (hours == 0) return rest
    val counted = context.resources.getQuantityString(R.plurals.hours_short, hours, hours)
    return if (minutes % 60 == 0) counted else "$counted $rest"
}
