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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.music.bitchord.R
import com.music.bitchord.data.apple.AppleManifestLocator
import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.data.settings.MusicProvider
import com.music.bitchord.data.settings.ProviderAxis

/**
 * What somebody might type looking for the provider settings: Apple Music
 * (the only look and library provider) and the Recommendation integration.
 */
internal val PROVIDER_SOURCE_KEYWORDS = arrayOf(
    "apple", "apple music", "provider", "catalogue", "look", "library", "search",
    "recommendation", "algorithm", "autoplay",
)

/**
 * The Providers category.
 *
 * Apple Music is the app's only UI look and library provider now. The
 * recommendation algorithm remains its own integration choice (Autoplay),
 * and the two Apple display switches stay here beside it. The old four-way
 * combination picker and the YouTube/Spotify/Spotify + Apple look options
 * are gone from the UI; the Services' search, metadata and playback
 * integrations remain untouched elsewhere.
 */
@Composable
internal fun ProviderSettings(
    search: SettingsSearch,
    sheets: SettingsSheets,
    @Suppress("UNUSED_PARAMETER") onSources: () -> Unit,
) {
    val axes by AppSettings.providerAxes.collectAsStateWithLifecycle()
    val applePlayerTheme by AppSettings.applePlayerTheme.collectAsStateWithLifecycle()
    val applePagePalette by AppSettings.applePagePalette.collectAsStateWithLifecycle()

    // The look switches are usable while the listener has the Auris Apple
    // addon; without one the Apple look is still the app's only look, and
    // there is simply no Apple catalogue to tint.
    val member by AppleManifestLocator.membership.collectAsStateWithLifecycle()
    val looksReady = member != AppleManifestLocator.Access.NONE

    SearchableSettingsGroup(
        search = search,
        category = SettingsCategory.PROVIDER,
        header = stringResource(R.string.provider_apple),
    ) {
        val appleTitle = stringResource(R.string.provider_apple)
        row(appleTitle, "apple music", "look", "library", "provider", "catalogue") {
            SettingsRow(
                icon = Icons.Rounded.LibraryMusic,
                title = appleTitle,
                subtitle = stringResource(R.string.provider_apple_subtitle),
                trailing = {
                    Icon(
                        Icons.Rounded.Check,
                        contentDescription = stringResource(R.string.selected),
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(22.dp),
                    )
                },
            )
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
 * The note under a missing Apple addon prompt, with "click here" as a link to
 * the website. Only those words react to a tap.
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
        buildAnnotatedString {
            val at = text.indexOf(link)
            if (at < 0) {
                append(text)
            } else {
                append(text.substring(0, at))
                pushLink(
                    LinkAnnotation.Clickable(
                        tag = "apple-addon",
                        styles = TextLinkStyles(
                            SpanStyle(
                                color = linkColor,
                                textDecoration = TextDecoration.Underline,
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

/** Beside a locked Apple option: opens Sources, where an addon is added. */
@Composable
internal fun AddAddonButton(onClick: () -> Unit, modifier: Modifier = Modifier) {
    Text(
        text = stringResource(R.string.provider_add_addon),
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurface,
        maxLines = 1,
        modifier = modifier
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.14f))
            .clickable(role = androidx.compose.ui.semantics.Role.Button, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 7.dp),
    )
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

/** The picker for one axis: the providers, and what each one owns. */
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
