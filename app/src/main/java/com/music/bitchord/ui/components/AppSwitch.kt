package com.music.bitchord.ui.components

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SwitchColors
import androidx.compose.material3.SwitchDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color

/**
 * Material's switch, with a knob that shows when it is off. Material draws
 * that knob in the theme's outline, which in the dark themes is the grey of
 * the cards the switches sit on: an off switch looked like an empty pill.
 */
@Composable
internal fun Switch(
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    colors: SwitchColors = appSwitchColors(),
) = androidx.compose.material3.Switch(
    checked = checked,
    onCheckedChange = onCheckedChange,
    modifier = modifier,
    enabled = enabled,
    colors = colors,
)

@Composable
internal fun appSwitchColors(): SwitchColors {
    val scheme = MaterialTheme.colorScheme
    return SwitchDefaults.colors(
        checkedTrackColor = scheme.primary,
        checkedBorderColor = scheme.primary,
        uncheckedThumbColor = Color.White,
        uncheckedTrackColor = scheme.onSurface.copy(alpha = 0.20f),
        uncheckedBorderColor = Color.Transparent,
        disabledUncheckedThumbColor = Color.White.copy(alpha = 0.35f),
        disabledUncheckedTrackColor = scheme.onSurface.copy(alpha = 0.10f),
        disabledUncheckedBorderColor = Color.Transparent,
    )
}
