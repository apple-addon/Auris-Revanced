package com.music.bitchord.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import com.music.bitchord.R
import com.music.bitchord.data.apple.AppleManifestLocator
import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.data.settings.MusicProvider
import com.music.bitchord.data.settings.ProviderAxis
import com.music.bitchord.data.settings.ProviderCombination

/**
 * What somebody might type looking for the provider combinations.
 *
 * The service names first, because that is what people look for: they want
 * "Spotify" or "YouTube" and do not know the app calls the choice a
 * combination.
 */
internal val PROVIDER_SOURCE_KEYWORDS = arrayOf(
    "combination", "provider", "catalogue", "source", "appearance", "look", "library", "search",
    "spotify", "youtube", "youtube music", "apple", "apple music",
)

/**
 * The Providers category.
 *
 * One choice of four decides the look and the catalogue together — see
 * [ProviderCombination] (2026-12-15, user: it replaces the separate Source
 * and Appearance choices, the "Apple Music everywhere" switch and the "Only
 * Apple Music tracks" switch). A change restarts the app, because Home, the
 * tabs, Library and Search are all built from it at start.
 *
 * Recommendations stays its own choice: it decides Autoplay only. The two
 * Apple look switches are usable only while an Apple Music addon is
 * installed.
 */
@Composable
internal fun ProviderSettings(
    search: SettingsSearch,
    sheets: SettingsSheets,
    onSources: () -> Unit,
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val axes by AppSettings.providerAxes.collectAsStateWithLifecycle()
    val combination = ProviderCombination.of(axes)
    val applePlayerTheme by AppSettings.applePlayerTheme.collectAsStateWithLifecycle()
    val applePagePalette by AppSettings.applePagePalette.collectAsStateWithLifecycle()

    // Whether the listener's Auris Apple addon is installed and confirmed by
    // its server. Only then are the Apple combinations and the Apple look
    // switches usable (2026-12-15, user). Already known when this opens, so
    // nothing here changes under the listener's eyes.
    val appleAccess by AppleManifestLocator.access.collectAsStateWithLifecycle()
    val appleReady = appleAccess != AppleManifestLocator.Access.NONE
    // The looks only need the listener to have the addon; it may be off.
    val member by AppleManifestLocator.membership.collectAsStateWithLifecycle()
    val looksReady = member != AppleManifestLocator.Access.NONE
    val scope = androidx.compose.runtime.rememberCoroutineScope()

    SearchableSettingsGroup(
        search = search,
        category = SettingsCategory.PROVIDER,
        header = stringResource(R.string.provider_combinations),
        footer = stringResource(R.string.provider_footer),
    ) {
        ProviderCombination.entries.forEach { option ->
            val title = option.localizedLabel()
            row(title, *PROVIDER_SOURCE_KEYWORDS) {
                ProviderCombinationRow(
                    option = option,
                    selected = option == combination,
                    enabled = !option.usesApple || appleReady,
                    onAddAddon = onSources,
                    onClick = {
                        if (option != combination) scope.launch { applyProviderCombination(context, option) }
                    },
                )
            }
        }
    }

    SearchableSettingsGroup(
        search = search,
        category = SettingsCategory.PROVIDER,
        header = stringResource(R.string.provider_more_header),
    ) {
        val recTitle = stringResource(R.string.provider_axis_recommendation)
        row(recTitle, "recommendation", "algorithm", "suggest", "autoplay") {
            ProviderAxisRow(
                axis = ProviderAxis.RECOMMENDATION,
                icon = Icons.Rounded.AutoAwesome,
                title = recTitle,
                subtitle = stringResource(R.string.provider_axis_recommendation_subtitle),
                current = axes.recommendation,
                onPick = { sheets.pickingProviderAxis = ProviderAxis.RECOMMENDATION },
            )
        }

        // The player is a screen of its own: it can wear Apple's artwork-
        // tinted theme while the rest of the app keeps another provider's
        // look. Usable only with an Apple Music addon installed.
        val playerThemeTitle = stringResource(R.string.provider_apple_player_theme)
        row(playerThemeTitle, "player", "theme", "apple", "auris", "colours", "background") {
            SettingsRow(
                icon = Icons.Rounded.Palette,
                title = playerThemeTitle,
                subtitle = stringResource(R.string.provider_apple_player_theme_subtitle),
                enabled = looksReady,
                trailing = {
                    SettingsSwitch(
                        checked = applePlayerTheme && looksReady,
                        enabled = looksReady,
                        onCheckedChange = { wanted ->
                            AppSettings.setApplePlayerTheme(wanted)
                        },
                    )
                },
                onClick = {
                    if (looksReady) AppSettings.setApplePlayerTheme(!applePlayerTheme)
                },
            )
        }

        // The pages have their own palette switch, kept apart from the
        // player's. Usable only with the Auris Apple addon.
        val pagePaletteTitle = stringResource(R.string.provider_apple_page_palette)
        row(pagePaletteTitle, "page", "palette", "colours", "mesh", "apple", "auris") {
            SettingsRow(
                icon = Icons.Rounded.Palette,
                title = pagePaletteTitle,
                subtitle = stringResource(R.string.provider_apple_page_palette_subtitle),
                enabled = looksReady,
                trailing = {
                    SettingsSwitch(
                        checked = applePagePalette && looksReady,
                        enabled = looksReady,
                        onCheckedChange = { wanted ->
                            AppSettings.setApplePagePalette(wanted)
                        },
                    )
                },
                onClick = {
                    if (looksReady) AppSettings.setApplePagePalette(!applePagePalette)
                },
            )
        }
    }
}

/**
 * Switches to [option] and restarts the app. Restarted only when it took: an
 * Apple combination the server has not confirmed is refused, and one it has
 * not been asked about yet is asked about first.
 */
internal suspend fun applyProviderCombination(context: android.content.Context, option: ProviderCombination) {
    if (option.usesApple && AppleManifestLocator.access.value != AppleManifestLocator.Access.READY) {
        AppleManifestLocator.verifyWithServer()
    }
    AppSettings.setProviderCombination(option)
    if (AppSettings.providerCombination == option) com.music.bitchord.util.AppRelaunch.relaunch(context)
}

/** Where the Apple Music addon is got: the Auris website. */
internal const val APPLE_ADDON_WEBSITE = com.music.bitchord.data.sources.module.AurisModuleIdentity.WEBSITE

/** Opens the Auris website, for the Apple Music addon. */
internal fun openAppleAddonWebsite(context: android.content.Context) {
    runCatching {
        context.startActivity(
            android.content.Intent(
                android.content.Intent.ACTION_VIEW,
                android.net.Uri.parse(APPLE_ADDON_WEBSITE),
            ).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }
}

/**
 * The note under a locked Apple combination, with "click here" as a link to
 * the website. Only those words react to a tap (2026-12-16, user).
 * Shown at full strength even though the row above it is greyed out, and
 * even when descriptions are hidden: it is the only way to unlock the row.
 */
@Composable
internal fun AppleAddonNeededNote(
    modifier: Modifier = Modifier,
    text: String = stringResource(R.string.provider_apple_addon_needed),
) {
    val link = stringResource(R.string.provider_apple_addon_needed_link)
    val linkColor = MaterialTheme.colorScheme.primary
    val context = androidx.compose.ui.platform.LocalContext.current
    val styled = androidx.compose.runtime.remember(text, link, linkColor, context) {
        androidx.compose.ui.text.buildAnnotatedString {
            val at = text.indexOf(link)
            if (at < 0) {
                append(text)
            } else {
                append(text.substring(0, at))
                pushLink(
                    androidx.compose.ui.text.LinkAnnotation.Clickable(
                        tag = "apple-addon",
                        styles = androidx.compose.ui.text.TextLinkStyles(
                            androidx.compose.ui.text.SpanStyle(
                                color = linkColor,
                                textDecoration = androidx.compose.ui.text.style.TextDecoration.Underline,
                            ),
                        ),
                        linkInteractionListener = { openAppleAddonWebsite(context) },
                    ),
                )
                append(link)
                pop()
                append(text.substring(at + link.length))
            }
        }
    }
    Text(
        text = styled,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier,
    )
}

/** Beside a locked Apple combination: opens Sources, where an addon is added. */
@Composable
internal fun AddAddonButton(onClick: () -> Unit, modifier: Modifier = Modifier) {
    Text(
        text = stringResource(R.string.provider_add_addon),
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurface,
        maxLines = 1,
        modifier = modifier
            .clip(androidx.compose.foundation.shape.CircleShape)
            .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.14f))
            .clickable(role = androidx.compose.ui.semantics.Role.Button, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 7.dp),
    )
}

/**
 * One provider combination: its name, what it means, and a check when chosen.
 *
 * An Apple combination without the listener's Apple addon is never hidden:
 * it is greyed out with a note and an Add addon button. Only the note's link
 * and that button react to a tap (2026-12-16, user).
 */
@Composable
private fun ProviderCombinationRow(
    option: ProviderCombination,
    selected: Boolean,
    enabled: Boolean,
    onAddAddon: () -> Unit,
    onClick: () -> Unit,
) {
    val locked = !enabled && option.usesApple
    Column(Modifier.fillMaxWidth()) {
        SettingsRow(
            icon = when (option) {
                ProviderCombination.YOUTUBE -> Icons.Rounded.MusicNote
                ProviderCombination.SPOTIFY -> Icons.Rounded.MusicNote
                ProviderCombination.SPOTIFY_APPLE -> Icons.Rounded.LibraryMusic
                ProviderCombination.APPLE -> Icons.Rounded.LibraryMusic
            },
            title = option.localizedLabel(),
            subtitle = option.localizedDescription(),
            enabled = enabled,
            trailing = if (selected) {
                {
                    Icon(
                        Icons.Rounded.Check,
                        contentDescription = stringResource(R.string.selected),
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(22.dp),
                    )
                }
            } else {
                null
            },
            onClick = if (enabled) onClick else null,
        )
        if (locked) {
            // Outside the row above, which is dimmed whole.
            Column(
                Modifier.padding(
                    start = ROW_INSET + ICON_SIZE + ICON_GAP,
                    end = ROW_INSET,
                    bottom = 12.dp,
                ),
            ) {
                AppleAddonNeededNote()
                AddAddonButton(onAddAddon, Modifier.padding(top = 8.dp))
            }
        }
    }
}

/** The combination's name, as its row shows it. */
@Composable
internal fun ProviderCombination.localizedLabel(): String = stringResource(
    when (this) {
        ProviderCombination.YOUTUBE -> R.string.home_provider_youtube
        ProviderCombination.SPOTIFY -> R.string.spotify
        ProviderCombination.SPOTIFY_APPLE -> R.string.provider_combo_spotify_apple
        ProviderCombination.APPLE -> R.string.provider_apple
    },
)

/** What the combination gives, in one line. */
@Composable
internal fun ProviderCombination.localizedDescription(): String = stringResource(
    when (this) {
        ProviderCombination.YOUTUBE -> R.string.provider_combo_youtube_subtitle
        ProviderCombination.SPOTIFY -> R.string.provider_combo_spotify_subtitle
        ProviderCombination.SPOTIFY_APPLE -> R.string.provider_combo_spotify_apple_subtitle
        ProviderCombination.APPLE -> R.string.provider_combo_apple_subtitle
    },
)

/**
 * The four combinations as a sheet: the account sheet's "Music catalogue"
 * opens this. A change restarts the app, as on the Providers page.
 */
@Composable
internal fun ProviderCombinationSheet(
    selected: ProviderCombination,
    appleAvailable: Boolean,
    onSelect: (ProviderCombination) -> Unit,
) {
    val haptics = LocalHapticFeedback.current
    Column(Modifier.fillMaxWidth().padding(bottom = 24.dp)) {
        Row(
            Modifier.padding(horizontal = 22.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                Icons.Rounded.Tune,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
            )
            Spacer(Modifier.width(14.dp))
            Column {
                Text(
                    text = stringResource(R.string.provider_combinations),
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onBackground,
                )
                Text(
                    text = stringResource(R.string.provider_footer),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outline)
        Column(
            modifier = Modifier
                .weight(1f, fill = false)
                .verticalScroll(rememberScrollState()),
        ) {
            ProviderCombination.entries.forEach { option ->
                val available = !option.usesApple || appleAvailable
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(enabled = available) {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onSelect(option)
                        }
                        .padding(horizontal = 22.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = option.localizedLabel(),
                            style = MaterialTheme.typography.bodyLarge,
                            color = if (available) {
                                MaterialTheme.colorScheme.onBackground
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                        )
                        Text(
                            text = option.localizedDescription(),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = if (available) Modifier else Modifier.alpha(0.45f),
                        )
                        if (!available) AppleAddonNeededNote(Modifier.padding(top = 4.dp))
                    }
                    if (option == selected) {
                        Spacer(Modifier.width(12.dp))
                        Icon(
                            Icons.Rounded.Check,
                            contentDescription = stringResource(R.string.selected),
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                }
            }
        }
    }
}

/**
 * One axis's row: the provider it points at, and a tap that changes it.
 *
 * The picker is a sheet rather than a dropdown because the three providers
 * each carry a line of explanation, and the explanation is the point: the
 * axes are easy to confuse and the app should not be the reason they are.
 */
@Composable
private fun ProviderAxisRow(
    axis: ProviderAxis,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    current: MusicProvider,
    onPick: () -> Unit,
) {
    SettingsRow(
        icon = icon,
        title = title,
        subtitle = subtitle,
        value = current.localizedLabel(),
        onClick = onPick,
    )
}

/** The picker for one axis: the three providers, and what each one owns. */
@Composable
internal fun ProviderAxisSheet(
    axis: ProviderAxis,
    selected: MusicProvider,
    onSelect: (MusicProvider) -> Unit,
    appleAvailable: Boolean = true,
) {
    val haptics = LocalHapticFeedback.current
    Column(Modifier.fillMaxWidth().padding(bottom = 24.dp)) {
        Row(
            Modifier.padding(horizontal = 22.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                Icons.Rounded.Tune,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
            )
            Spacer(Modifier.width(14.dp))
            Column {
                Text(
                    text = stringResource(
                        when (axis) {
                            ProviderAxis.UI -> R.string.provider_axis_ui
                            ProviderAxis.RECOMMENDATION -> R.string.provider_axis_recommendation
                            ProviderAxis.SOURCE -> R.string.provider_axis_source
                        },
                    ),
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onBackground,
                )
                Text(
                    text = stringResource(
                        when (axis) {
                            ProviderAxis.UI -> R.string.provider_axis_ui_subtitle
                            ProviderAxis.RECOMMENDATION -> R.string.provider_axis_recommendation_subtitle
                            ProviderAxis.SOURCE -> R.string.provider_axis_source_subtitle
                        },
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outline)
        Column(
            modifier = Modifier
                .weight(1f, fill = false)
                .verticalScroll(rememberScrollState()),
        ) {
            MusicProvider.entries.forEach { provider ->
                val chosen = provider == selected
                // Apple is only offered when there is an Apple Music manifest
                // installed: without one there is no Apple catalogue to read,
                // so the axis could be pointed at nothing.
                val available = provider != MusicProvider.APPLE || appleAvailable
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(enabled = available) {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onSelect(provider)
                        }
                        .padding(horizontal = 22.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = provider.localizedLabel(),
                            style = MaterialTheme.typography.bodyLarge,
                            color = if (available) {
                                MaterialTheme.colorScheme.onBackground
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                        )
                        Text(
                            text = stringResource(
                                when (provider) {
                                    MusicProvider.YOUTUBE -> R.string.provider_youtube_subtitle
                                    MusicProvider.SPOTIFY -> R.string.provider_spotify_subtitle
                                    MusicProvider.APPLE -> R.string.provider_apple_subtitle
                                },
                            ),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (chosen) {
                        Spacer(Modifier.width(12.dp))
                        Icon(
                            Icons.Rounded.Check,
                            contentDescription = stringResource(R.string.selected),
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                }
            }
        }
    }
}

/** The provider's name, as the settings row shows it. */
@Composable
internal fun MusicProvider.localizedLabel(): String = stringResource(
    when (this) {
        MusicProvider.YOUTUBE -> R.string.home_provider_youtube
        MusicProvider.SPOTIFY -> R.string.spotify
        MusicProvider.APPLE -> R.string.provider_apple
    },
)
