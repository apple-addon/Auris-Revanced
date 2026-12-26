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

/** "9 songs, 28 minutes", "31 songs, 1 hour 39 minutes": what an Apple album or playlist holds, in whole words. */
internal fun songsAndTime(context: Context, songs: Int, minutes: Int): String {
    val res = context.resources
    val counted = res.getQuantityString(R.plurals.song_count_plural, songs, songs)
    val hours = minutes / 60
    val rest = minutes % 60
    val time = when {
        minutes <= 0 -> return counted
        hours == 0 -> res.getQuantityString(R.plurals.minute_count, rest, rest)
        rest == 0 -> res.getQuantityString(R.plurals.hour_count, hours, hours)
        else -> context.getString(
            R.string.hours_and_minutes,
            res.getQuantityString(R.plurals.hour_count, hours, hours),
            res.getQuantityString(R.plurals.minute_count, rest, rest),
        )
    }
    return context.getString(R.string.songs_and_time, counted, time)
}

/** "3 days ago" in Android's own words, in every language it knows; null for the last minute. */
internal fun timeAgo(then: java.time.Instant, locale: java.util.Locale, short: Boolean = false): String? {
    if (short && locale.language == "en") return shortTimeAgo(then)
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
    // "1d ago", as Apple has it; older Androids write even their narrowest style out.
    return android.icu.text.RelativeDateTimeFormatter.getInstance(
        android.icu.util.ULocale.forLocale(locale),
        null,
        android.icu.text.RelativeDateTimeFormatter.Style.NARROW,
        android.icu.text.DisplayContext.CAPITALIZATION_NONE,
    )
        .format(count.toDouble(), android.icu.text.RelativeDateTimeFormatter.Direction.LAST, unit)
}

/** "1d ago", "2hr ago", "3w ago", as Apple writes it. Samsung's Android spells even its narrowest style out. */
private fun shortTimeAgo(then: java.time.Instant): String? {
    val age = java.time.Duration.between(then, java.time.Instant.now())
    val days = age.toDays()
    return when {
        age.toMinutes() < 1 -> null
        age.toMinutes() < 60 -> "${age.toMinutes()}m ago"
        age.toHours() < 24 -> "${age.toHours()}hr ago"
        days < 7 -> "${days}d ago"
        days < 35 -> "${days / 7}w ago"
        days < 365 -> "${days / 30}mo ago"
        else -> "${days / 365}y ago"
    }
}
