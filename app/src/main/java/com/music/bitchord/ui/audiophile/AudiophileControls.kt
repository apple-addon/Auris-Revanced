package com.music.bitchord.ui.audiophile

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.util.Locale
import kotlin.math.roundToInt

@Composable
internal fun AudiophilePageList(
    modifier: Modifier = Modifier,
    content: LazyListScope.() -> Unit,
) {
    LazyColumn(
        modifier = modifier,
        contentPadding = PaddingValues(vertical = 8.dp),
        content = content,
    )
}

@Composable
internal fun AudiophileSection(
    title: String? = null,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Column(modifier = modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        if (title != null) {
            Text(
                text = title,
                modifier = Modifier.padding(horizontal = 16.dp).padding(top = 8.dp, bottom = 4.dp),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
        content()
    }
}

@Composable
internal fun AudiophileSwitchRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    enabled: Boolean = true,
) {
    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .toggleable(
                    value = checked,
                    enabled = enabled,
                    role = Role.Switch,
                    onValueChange = onCheckedChange,
                )
                .heightIn(min = 56.dp)
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            AudiophileRowText(
                title = label,
                subtitle = subtitle,
                enabled = enabled,
                modifier = Modifier.weight(1f),
            )
            Switch(
                checked = checked,
                onCheckedChange = null,
                enabled = enabled,
            )
        }
        AudiophileRowDivider()
    }
}

@Composable
internal fun AudiophileNavigationRow(
    title: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    value: String? = null,
    enabled: Boolean = true,
) {
    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(enabled = enabled, onClick = onClick)
                .heightIn(min = 56.dp)
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            AudiophileRowText(
                title = title,
                subtitle = listOfNotNull(subtitle, value).joinToString("\n").takeIf(String::isNotEmpty),
                enabled = enabled,
                modifier = Modifier.weight(1f),
            )
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                contentDescription = null,
                tint = if (enabled) {
                    MaterialTheme.colorScheme.onSurfaceVariant
                } else {
                    MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
                },
            )
        }
        AudiophileRowDivider()
    }
}

@Composable
internal fun AudiophileValueRow(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
) {
    Column(modifier = modifier.fillMaxWidth()) {
        AudiophileRowText(
            title = label,
            subtitle = listOfNotNull(subtitle, value).joinToString("\n").takeIf(String::isNotEmpty),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
        )
        AudiophileRowDivider()
    }
}

@Composable
private fun AudiophileRowText(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    enabled: Boolean = true,
) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.bodyLarge,
            color = if (enabled) {
                MaterialTheme.colorScheme.onSurface
            } else {
                MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
            },
        )
        if (subtitle != null) {
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = if (enabled) {
                    MaterialTheme.colorScheme.onSurfaceVariant
                } else {
                    MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
                },
            )
        }
    }
}

@Composable
private fun AudiophileRowDivider() {
    HorizontalDivider(
        modifier = Modifier.padding(start = 16.dp),
        thickness = 0.5.dp,
        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f),
    )
}

/** Poweramp-style single-choice row: one-way radio semantics with a selected check. */
@Composable
internal fun AudiophileSelectionRow(
    label: String,
    selected: Boolean,
    onSelect: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    enabled: Boolean = true,
) {
    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .selectable(
                    selected = selected,
                    enabled = enabled,
                    role = Role.RadioButton,
                    onClick = onSelect,
                )
                .heightIn(min = 48.dp)
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            AudiophileRowText(
                title = label,
                subtitle = subtitle,
                enabled = enabled,
                modifier = Modifier.weight(1f),
            )
            if (selected) {
                Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = "Selected",
                    tint = if (enabled) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
                    },
                )
            }
        }
        AudiophileRowDivider()
    }
}

@Composable
internal fun <T> AudiophileSelectionGroup(
    label: String,
    options: List<T>,
    selected: T,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    optionLabel: (T) -> String = { it.toString() },
    enabled: Boolean = true,
    subtitle: String? = null,
) {
    Column(modifier = modifier.fillMaxWidth()) {
        AudiophileChoiceHeading(
            label = label,
            subtitle = subtitle,
            enabled = enabled,
            modifier = Modifier.padding(horizontal = 16.dp).padding(top = 12.dp, bottom = 4.dp),
        )
        options.forEach { option ->
            AudiophileSelectionRow(
                label = optionLabel(option),
                selected = selected == option,
                onSelect = { onSelect(option) },
                enabled = enabled,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun <T> AudiophileChoiceChips(
    label: String,
    options: List<T>,
    selected: T,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    optionLabel: (T) -> String = { it.toString() },
    enabled: Boolean = true,
    subtitle: String? = null,
) {
    Column(modifier = modifier.fillMaxWidth()) {
        Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) {
            AudiophileChoiceHeading(label = label, subtitle = subtitle, enabled = enabled)
            FlowRow(
                modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                options.forEach { option ->
                    FilterChip(
                        selected = selected == option,
                        onClick = { onSelect(option) },
                        label = { Text(optionLabel(option)) },
                        enabled = enabled,
                        shape = CircleShape,
                    )
                }
            }
        }
        AudiophileRowDivider()
    }
}

@Composable
internal fun AudiophileBooleanChoiceRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    enabled: Boolean = true,
) {
    AudiophileChoiceChips(
        label = label,
        options = listOf(true, false),
        selected = checked,
        onSelect = onCheckedChange,
        modifier = modifier,
        optionLabel = { value -> if (value) "Enable" else "Disable" },
        enabled = enabled,
        subtitle = subtitle,
    )
}

@Composable
private fun AudiophileChoiceHeading(
    label: String,
    subtitle: String?,
    enabled: Boolean,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            color = if (enabled) {
                MaterialTheme.colorScheme.onSurface
            } else {
                MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
            },
        )
        if (subtitle != null) {
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = if (enabled) {
                    MaterialTheme.colorScheme.onSurfaceVariant
                } else {
                    MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
                },
            )
        }
    }
}

@Composable
internal fun AudiophileIntSliderRow(
    label: String,
    value: Int,
    range: IntRange,
    onValueChange: (Int) -> Unit,
    modifier: Modifier = Modifier,
    valueText: String = value.toString(),
    step: Int = 1,
    steps: Int? = null,
    enabled: Boolean = true,
    subtitle: String? = null,
) {
    require(step > 0) { "step must be positive" }
    val intervals = ((range.last - range.first) / step).coerceAtLeast(1)
    AudiophileSliderFrame(label, valueText, subtitle, modifier) {
        Slider(
            value = value.coerceIn(range).toFloat(),
            onValueChange = { raw ->
                val snapped = range.first + ((raw - range.first) / step).roundToInt() * step
                onValueChange(snapped.coerceIn(range))
            },
            valueRange = range.first.toFloat()..range.last.toFloat(),
            steps = steps ?: (intervals - 1).coerceAtLeast(0),
            enabled = enabled,
        )
    }
}

@Composable
internal fun AudiophileFloatSliderRow(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    valueText: String = String.format(Locale.US, "%.1f", value),
    steps: Int = 0,
    enabled: Boolean = true,
    subtitle: String? = null,
) {
    AudiophileSliderFrame(label, valueText, subtitle, modifier) {
        Slider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = onValueChange,
            valueRange = range,
            steps = steps,
            enabled = enabled,
        )
    }
}

@Composable
private fun AudiophileSliderFrame(
    label: String,
    valueText: String,
    subtitle: String?,
    modifier: Modifier,
    slider: @Composable () -> Unit,
) {
    Column(modifier = modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = label,
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.bodyMedium,
                )
                Text(
                    text = valueText,
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            slider()
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        AudiophileRowDivider()
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AudiophileBadges(
    badges: List<AudioStatusBadge>,
    modifier: Modifier = Modifier,
) {
    FlowRow(
        modifier = modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        badges.forEach { badge ->
            val container = when (badge.tone) {
                AudioStatusBadgeTone.NEUTRAL -> MaterialTheme.colorScheme.surfaceContainerHighest
                AudioStatusBadgeTone.ACTIVE -> MaterialTheme.colorScheme.secondaryContainer
                AudioStatusBadgeTone.SUCCESS -> MaterialTheme.colorScheme.tertiaryContainer
                AudioStatusBadgeTone.WARNING -> MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.55f)
                AudioStatusBadgeTone.ERROR -> MaterialTheme.colorScheme.errorContainer
            }
            val content = when (badge.tone) {
                AudioStatusBadgeTone.NEUTRAL -> MaterialTheme.colorScheme.onSurfaceVariant
                AudioStatusBadgeTone.ACTIVE -> MaterialTheme.colorScheme.onSecondaryContainer
                AudioStatusBadgeTone.SUCCESS -> MaterialTheme.colorScheme.onTertiaryContainer
                AudioStatusBadgeTone.WARNING,
                AudioStatusBadgeTone.ERROR,
                -> MaterialTheme.colorScheme.onErrorContainer
            }
            Surface(
                shape = MaterialTheme.shapes.small,
                color = container,
            ) {
                Text(
                    text = badge.label,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    style = MaterialTheme.typography.labelSmall,
                    color = content,
                )
            }
        }
    }
}

@Composable
internal fun AudiophileRestoreButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    label: String = "Restore defaults",
) {
    TextButton(
        onClick = onClick,
        modifier = modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
    ) {
        Icon(Icons.Rounded.Restore, contentDescription = null)
        Text(text = label, modifier = Modifier.padding(start = 8.dp))
    }
}

internal fun formatMilliseconds(value: Int): String = when {
    value >= 1_000 && value % 1_000 == 0 -> "${value / 1_000} s"
    else -> "$value ms"
}

internal fun formatSampleRate(value: Int): String = when {
    value <= 0 -> "Auto (follow track)"
    value % 1_000 == 0 -> String.format(Locale.US, "%.0f kHz", value / 1_000f)
    else -> String.format(Locale.US, "%.1f kHz", value / 1_000f)
}

internal fun formatDb(value: Float): String = String.format(Locale.US, "%+.1f dB", value)
