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

/** "3 days ago" in Android's own words, in every language it knows; null for the last minute. */
internal fun timeAgo(then: java.time.Instant, locale: java.util.Locale): String? {
    val age = java.time.Duration.between(then, java.time.Instant.now())
    val days = age.toDays()
    val (count, unit) = when {
        age.toMinutes() < 1 -> return null
        age.toMinutes() < 60 -> age.toMinutes() to android.icu.text.RelativeDateTimeFormatter.RelativeUnit.MINUTES
        age.toHours() < 24 -> age.toHours() to android.icu.text.RelativeDateTimeFormatter.RelativeUnit.HOURS
        days < 7 -> days to android.icu.text.RelativeDateTimeFormatter.RelativeUnit.DAYS
        days < 35 -> days / 7 to android.icu.text.RelativeDateTimeFormatter.RelativeUnit.WEEKS
        days < 365 -> days / 30 to android.icu.text.RelativeDateTimeFormatter.RelativeUnit.MONTHS
        else -> days / 365 to android.icu.text.RelativeDateTimeFormatter.RelativeUnit.YEARS
    }
    return android.icu.text.RelativeDateTimeFormatter.getInstance(locale)
        .format(count.toDouble(), android.icu.text.RelativeDateTimeFormatter.Direction.LAST, unit)
}
