package com.music.bitchord.ui.reference

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue

/**
 * One row per preset name. The caller lists the current user state and the
 * built-in "Neutral" separately; after picking Neutral both were called
 * "Neutral" and the menu showed the duplicate twice. When two entries share a
 * name the built-in one wins (it is the row that actually applies a preset),
 * and first-seen order is preserved.
 */
internal fun dedupePresetsForMenu(presets: List<AudioPreset>): List<AudioPreset> {
    val byName = LinkedHashMap<String, AudioPreset>()
    presets.forEach { preset ->
        val key = preset.name.trim().lowercase()
        val existing = byName[key]
        val preferNew = existing == null ||
            (AudioPresetTag.BUILT_IN in preset.tags && AudioPresetTag.BUILT_IN !in existing.tags)
        if (preferNew) byName[key] = preset
    }
    return byName.values.toList()
}

