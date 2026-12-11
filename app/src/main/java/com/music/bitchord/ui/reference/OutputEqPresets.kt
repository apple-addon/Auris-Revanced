package com.music.bitchord.ui.reference

import android.content.Context
import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.ui.audiophile.EqualizerPresetOption

/**
 * Equalizer presets an output profile can be assigned ("Equalizer Preset" at
 * the top of an output page): the listener's own presets, then the built-ins.
 * The assigned preset is loaded when that output becomes the active one.
 */
internal object OutputEqPresets {
    fun options(context: Context): List<EqualizerPresetOption> =
        PawsEqStore.userPresetNames(context).map {
            EqualizerPresetOption(PawsEqStore.USER_ID_PREFIX + it, it)
        } + PawsBuiltInPresets.ALL.map { EqualizerPresetOption(it.id, it.name) }

    fun nameOf(context: Context, id: String?): String? = id?.let { wanted ->
        options(context).firstOrNull { it.id == wanted }?.name
    }

    /** Loads [id] into the live EQ, keeping the listener's volume. False if it is gone. */
    fun apply(context: Context, id: String): Boolean {
        val current = AppSettings.powerampEqState.value
        val (state, name) = when {
            id.startsWith(PawsEqStore.USER_ID_PREFIX) -> {
                val name = id.removePrefix(PawsEqStore.USER_ID_PREFIX)
                (PawsEqStore.loadUserPreset(context, name) ?: return false).copy(volume = current.volume) to name
            }
            id.startsWith(PawsBuiltInPresets.ID_PREFIX) -> {
                val builtIn = PawsBuiltInPresets.byId(id) ?: return false
                builtIn.applyTo(current) to builtIn.name
            }
            else -> return false
        }
        AppSettings.setPowerampEqState(state, name)
        return true
    }
}
