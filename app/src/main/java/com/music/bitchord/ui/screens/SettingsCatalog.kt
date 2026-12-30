package com.music.bitchord.ui.screens

import androidx.annotation.StringRes
import com.music.bitchord.R

/**
 * The categories the settings are sorted into, and the one place that says
 * which setting belongs to which.
 *
 * Every setting in the app lives in exactly one category. That is the whole
 * point of this file: a setting that appears in two places is a setting
 * somebody will change in one of them and not find in the other, and a
 * setting that appears in none of them is a setting nobody can find at all.
 */
enum class SettingsCategory(
    /** The prefix every setting identifier in this category carries. */
    val id: String,
    @StringRes val titleRes: Int,
) {
    AUDIO("audio", R.string.settings_category_audio),
    PLAYBACK("playback", R.string.settings_category_playback),
    DOWNLOADS("downloads", R.string.settings_category_downloads),
    NOW_PLAYING("now_playing", R.string.settings_category_now_playing),
    APPEARANCE("appearance", R.string.settings_category_appearance),
    PERFORMANCE("performance", R.string.settings_category_performance),
    LANGUAGE("language", R.string.settings_category_language),
    ADVANCED("advanced", R.string.settings_category_advanced),
    ;

    companion object {
        /** The category with this identifier, or null if there is none. */
        fun fromId(id: String): SettingsCategory? = entries.firstOrNull { it.id == id }
    }
}

/**
 * The pages the Settings index opens, most-used first.
 *
 * Fourteen categories on the index was a list to read rather than a map: one
 * page held a single row (Language), two held two (Performance,
 * Advanced), and Downloads sat apart from the audio quality it is about. A
 * page shows one or more categories, each under its own heading, so every
 * setting keeps its home in its category and the index stays short.
 *
 * A page's [id] is its first category's, so a link to any category still
 * lands on the page that holds it — see [forCategoryId].
 */
enum class SettingsPage(
    @StringRes val titleRes: Int,
    val categories: List<SettingsCategory>,
) {
    GENERAL(R.string.settings_category_general, listOf(SettingsCategory.AUDIO, SettingsCategory.DOWNLOADS)),
    PLAYBACK(R.string.settings_category_playback, listOf(SettingsCategory.PLAYBACK)),
    /** The player, its words and its cover. They were the lower half of a Playback eight groups long, and of Appearance (2026-12-30). */
    NOW_PLAYING(R.string.settings_category_now_playing, listOf(SettingsCategory.NOW_PLAYING)),
    APPEARANCE(
        R.string.settings_category_appearance,
        listOf(SettingsCategory.APPEARANCE, SettingsCategory.PERFORMANCE, SettingsCategory.LANGUAGE),
    ),
    ADVANCED(R.string.settings_category_advanced, listOf(SettingsCategory.ADVANCED)),
    ;

    val id: String get() = categories.first().id

    companion object {
        /** The page holding the category with this identifier, or null. */
        fun forCategoryId(id: String?): SettingsPage? {
            val category = SettingsCategory.fromId(id ?: return null) ?: return null
            return entries.firstOrNull { category in it.categories }
        }
    }
}
