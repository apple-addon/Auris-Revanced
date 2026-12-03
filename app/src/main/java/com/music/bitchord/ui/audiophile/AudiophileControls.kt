package com.music.bitchord.ui.audiophile

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.music.bitchord.ui.audio.components.AudioLeftBarCallout
import com.music.bitchord.ui.audio.components.AudioPillChipFlowRow
import com.music.bitchord.ui.audio.components.AudioRestoreDefaultsRow
import com.music.bitchord.ui.audio.components.AudioSettingNavRow
import com.music.bitchord.ui.audio.components.AudioSliderRow
import com.music.bitchord.ui.audio.components.AudioSwitchRow
import com.music.bitchord.ui.audio.components.AudioSettingsDivider
import com.music.bitchord.ui.audio.theme.AudioSettingsTokens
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
    Column(modifier = modifier.fillMaxWidth()) {
        if (title != null) {
            Text(
                text = title,
                modifier = Modifier.padding(
                    start = AudioSettingsTokens.screenPadding,
                    end = AudioSettingsTokens.screenPadding,
                    top = AudioSettingsTokens.sectionTopPadding,
                    bottom = AudioSettingsTokens.sectionBottomPadding,
                ),
                fontSize = AudioSettingsTokens.overlineSize,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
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
    AudioSwitchRow(
        title = label,
        checked = checked,
        onCheckedChange = onCheckedChange,
        modifier = modifier,
        subtitle = subtitle,
        enabled = enabled,
    )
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
    AudioSettingNavRow(
        title = title,
        subtitle = listOfNotNull(subtitle, value).joinToString("\n").takeIf(String::isNotEmpty),
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
    )
}

@Composable
internal fun AudiophileValueRow(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
) {
    Column(modifier = modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = AudioSettingsTokens.screenPadding, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Text(
                text = label,
                fontSize = AudioSettingsTokens.titleSize,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = listOfNotNull(subtitle, value).joinToString("\n"),
                fontSize = AudioSettingsTokens.subtitleSize,
                lineHeight = AudioSettingsTokens.subtitleLineHeight,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        AudioSettingsDivider()
    }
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
                .padding(
                    horizontal = AudioSettingsTokens.screenPadding,
                    vertical = 12.dp,
                ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Text(
                    text = label,
                    fontSize = AudioSettingsTokens.titleSize,
                    color = if (enabled) {
                        MaterialTheme.colorScheme.onSurface
                    } else {
                        MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
                    },
                )
                if (!subtitle.isNullOrBlank()) {
                    Text(
                        text = subtitle,
                        fontSize = AudioSettingsTokens.subtitleSize,
                        lineHeight = AudioSettingsTokens.subtitleLineHeight,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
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
        AudioSettingsDivider()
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
            modifier = Modifier.padding(
                start = AudioSettingsTokens.screenPadding,
                end = AudioSettingsTokens.screenPadding,
                top = 12.dp,
                bottom = 4.dp,
            ),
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
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = AudioSettingsTokens.screenPadding, vertical = 12.dp),
        ) {
            AudiophileChoiceHeading(label = label, subtitle = subtitle, enabled = enabled)
            AudioPillChipFlowRow(
                options = options,
                selected = selected,
                onSelect = onSelect,
                modifier = Modifier.padding(top = 10.dp),
                enabled = enabled,
                optionLabel = optionLabel,
            )
        }
        AudioSettingsDivider()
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
    // A two-state setting is a switch. Auto/Enable/Disable pills are reserved
    // for settings that really have three states.
    AudioSwitchRow(
        title = label,
        checked = checked,
        onCheckedChange = onCheckedChange,
        modifier = modifier,
        subtitle = subtitle,
        enabled = enabled,
    )
}

@Composable
private fun AudiophileChoiceHeading(
    label: String,
    subtitle: String?,
    enabled: Boolean,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(
            text = label,
            fontSize = AudioSettingsTokens.titleSize,
            color = if (enabled) {
                MaterialTheme.colorScheme.onSurface
            } else {
                MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
            },
        )
        if (subtitle != null) {
            Text(
                text = subtitle,
                fontSize = AudioSettingsTokens.subtitleSize,
                lineHeight = AudioSettingsTokens.subtitleLineHeight,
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
    AudioSliderRow(
        title = label,
        valueText = valueText,
        value = value.coerceIn(range).toFloat(),
        valueRange = range.first.toFloat()..range.last.toFloat(),
        onValueChange = { raw ->
            val snapped = range.first + ((raw - range.first) / step).roundToInt() * step
            onValueChange(snapped.coerceIn(range))
        },
        modifier = modifier,
        steps = steps ?: (intervals - 1).coerceAtLeast(0),
        hint = subtitle,
        enabled = enabled,
    )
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
    AudioSliderRow(
        title = label,
        valueText = valueText,
        value = value,
        valueRange = range,
        onValueChange = onValueChange,
        modifier = modifier,
        steps = steps,
        hint = subtitle,
        enabled = enabled,
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AudiophileBadges(
    badges: List<AudioStatusBadge>,
    modifier: Modifier = Modifier,
) {
    FlowRow(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = AudioSettingsTokens.screenPadding, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        badges.forEach { badge ->
            val container = when (badge.tone) {
                AudioStatusBadgeTone.NEUTRAL -> MaterialTheme.colorScheme.surfaceContainerHighest
                AudioStatusBadgeTone.ACTIVE -> MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
                AudioStatusBadgeTone.SUCCESS -> MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
                AudioStatusBadgeTone.WARNING -> MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.55f)
                AudioStatusBadgeTone.ERROR -> MaterialTheme.colorScheme.errorContainer
            }
            val content = when (badge.tone) {
                AudioStatusBadgeTone.NEUTRAL -> MaterialTheme.colorScheme.onSurfaceVariant
                AudioStatusBadgeTone.ACTIVE,
                AudioStatusBadgeTone.SUCCESS,
                -> MaterialTheme.colorScheme.primary
                AudioStatusBadgeTone.WARNING,
                AudioStatusBadgeTone.ERROR,
                -> MaterialTheme.colorScheme.onErrorContainer
            }
            Surface(shape = CircleShape, color = container) {
                Text(
                    text = badge.label,
                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                    fontSize = 12.sp,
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
    label: String = "Restore Defaults",
) {
    AudioRestoreDefaultsRow(onClick = onClick, modifier = modifier, label = label)
}

/** Kept for call sites that render a left-bar note rather than a card. */
@Composable
internal fun AudiophileCallout(
    paragraphs: List<String>,
    modifier: Modifier = Modifier,
    title: String? = null,
    isWarning: Boolean = false,
) {
    AudioLeftBarCallout(
        paragraphs = paragraphs,
        modifier = modifier,
        title = title,
        isWarning = isWarning,
    )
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
