package com.music.bitchord.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.music.bitchord.R
import com.music.bitchord.auth.AppAuth
import com.music.bitchord.auth.GoogleAccountSession
import com.music.bitchord.auth.clearSpotifyWebSession
import com.music.bitchord.data.apple.AppleFace
import com.music.bitchord.ui.components.AppleAccountAvatar
import com.music.bitchord.data.apple.AppleManifestLocator
import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.data.sources.SourceKind
import com.music.bitchord.data.sources.SourceRegistry
import com.music.bitchord.sharedui.resources.Res
import com.music.bitchord.sharedui.resources.spotify_logo
import com.music.bitchord.ui.MainViewModel
import com.music.bitchord.ui.components.thumbnailBorder
import org.jetbrains.compose.resources.painterResource as composePainterResource

/**
 * The Accounts page behind the profile menu.
 *
 * The old Account & social settings category is gone; everything about the
 * signed-in person lives here now:
 *
 *  - Apple Music's own account name and photo at the top, when the Apple
 *    addon is installed;
 *  - which provider was used to sign in to Appix (Google or Discord);
 *  - YouTube Music accounts inline: add, tap to switch, sign out beside each
 *    account, without the old Switch account popup or visiting YouTube's own
 *    page;
 *  - Spotify's connection row with its own account/connection state;
 *  - the Discord page, which is the same Rich Presence screen as before.
 */
@Composable
fun AccountsScreen(
    viewModel: MainViewModel,
    contentPadding: PaddingValues,
    onOpenDiscord: () -> Unit,
    onAddYoutubeAccount: () -> Unit,
    onConnectSpotify: () -> Unit,
    onOpenSpotifyToken: () -> Unit,
    onOpenAddonDashboard: () -> Unit,
    onSignOutApp: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current

    val session by AppAuth.session.collectAsStateWithLifecycle()
    val accounts by viewModel.googleAccounts.collectAsStateWithLifecycle()
    val activeAccountId by viewModel.activeAccountId.collectAsStateWithLifecycle()
    val activeProfileId by viewModel.activeProfileId.collectAsStateWithLifecycle()
    val discordToken by AppSettings.discordToken.collectAsStateWithLifecycle()
    val discordUsername by AppSettings.discordUsername.collectAsStateWithLifecycle()
    val discordRpcEnabled by AppSettings.discordRpcEnabled.collectAsStateWithLifecycle()
    val spotifyToken by AppSettings.spotifySpdcToken.collectAsStateWithLifecycle()
    val appleFace by AppleFace.face.collectAsStateWithLifecycle()
    val appleInstalled by AppleManifestLocator.installed.collectAsStateWithLifecycle()
    val appleAccess by AppleManifestLocator.access.collectAsStateWithLifecycle()
    val configs by SourceRegistry.configs.collectAsStateWithLifecycle()
    val hasAppleAddon = appleInstalled == true || configs.any {
        it.kind == SourceKind.ADDON && it.enabled && AppleManifestLocator.isOwnHost(it.baseUrl)
    }
    LaunchedEffect(hasAppleAddon, appleAccess) {
        AppleFace.load(context)
        // Retry after the addon finishes verifying: an early refresh that ran
        // before the manifest was ready used to leave the card on its fallback.
        if (hasAppleAddon) AppleFace.refresh(context)
    }

    val providerLabel = when (session?.provider) {
        "discord" -> stringResource(R.string.discord)
        else -> stringResource(R.string.google)
    }
    val isDiscordLogin = session?.provider == "discord"

    Column(
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(contentPadding),
    ) {
        Text(
            text = stringResource(R.string.accounts),
            style = MaterialTheme.typography.displayLarge,
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 14.dp),
        )

        if (hasAppleAddon) {
            SettingsGroup {
                AppleProfileHeader(
                    name = appleFace?.name?.takeIf { it.isNotBlank() }
                        ?: session?.name?.takeIf { it.isNotBlank() }
                        ?: stringResource(R.string.provider_apple),
                )
            }
        }

        SettingsGroup(header = stringResource(R.string.accounts)) {
            val loginSubtitle = listOf(providerLabel, session?.email.orEmpty())
                .filter { it.isNotBlank() }
                .joinToString(" · ")
            SettingsRow(
                icon = Icons.Rounded.Person,
                title = stringResource(R.string.login_method),
                subtitle = loginSubtitle,
                trailing = {
                    TextButton(onClick = onSignOutApp) {
                        Text(
                            text = stringResource(R.string.sign_out),
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                },
            )
            RowDivider()
            SettingsRow(
                icon = Icons.Rounded.MusicNote,
                title = stringResource(R.string.apple_addon_dashboard),
                subtitle = stringResource(R.string.apple_addon_dashboard_summary),
                onClick = onOpenAddonDashboard,
            )
            if (isDiscordLogin) {
                RowDivider()
                DiscordConnectionRow(
                    discordToken = discordToken,
                    discordUsername = discordUsername,
                    discordRpcEnabled = discordRpcEnabled,
                    onClick = onOpenDiscord,
                )
            }
        }

        SettingsGroup(
            header = stringResource(R.string.home_provider_youtube),
            footer = stringResource(R.string.account_profiles_help),
        ) {
            if (accounts.isEmpty()) {
                SettingsRow(
                    icon = Icons.Rounded.Person,
                    title = stringResource(R.string.youtube_music_account),
                    subtitle = stringResource(R.string.tap_to_sign_in_google),
                    onClick = onAddYoutubeAccount,
                )
            } else {
                accounts.forEach { account ->
                    GoogleAccountRows(
                        account = account,
                        activeAccountId = activeAccountId,
                        activeProfileId = activeProfileId,
                        onSelect = { profileId ->
                            viewModel.selectProfile(account.accountId, profileId)
                        },
                        onRemove = { viewModel.removeAccount(account.accountId) },
                    )
                }
            }
            RowDivider()
            SettingsRow(
                icon = Icons.Rounded.Add,
                title = stringResource(R.string.add_account),
                onClick = onAddYoutubeAccount,
            )
        }

        SettingsGroup(header = stringResource(R.string.spotify)) {
            if (spotifyToken.isNotBlank()) {
                SettingsRow(
                    iconPainter = composePainterResource(Res.drawable.spotify_logo),
                    title = stringResource(R.string.spotify),
                    subtitle = stringResource(R.string.connected),
                    trailing = {
                        TextButton(onClick = {
                            clearSpotifyWebSession()
                            AppSettings.setSpotifySpdcToken("")
                        }) {
                            Text(
                                text = stringResource(R.string.sign_out),
                                color = MaterialTheme.colorScheme.error,
                            )
                        }
                    },
                )
            } else {
                SettingsRow(
                    iconPainter = composePainterResource(Res.drawable.spotify_logo),
                    title = stringResource(R.string.spotify),
                    subtitle = stringResource(R.string.tap_to_connect),
                    onClick = onConnectSpotify,
                )
                RowDivider()
                SettingsRow(
                    icon = Icons.Rounded.Person,
                    title = stringResource(R.string.spotify_use_spdc_token),
                    onClick = onOpenSpotifyToken,
                )
            }
        }

        if (!isDiscordLogin) {
            SettingsGroup(header = stringResource(R.string.rich_presence)) {
                DiscordConnectionRow(
                    discordToken = discordToken,
                    discordUsername = discordUsername,
                    discordRpcEnabled = discordRpcEnabled,
                    onClick = onOpenDiscord,
                )
            }
        }

        SettingsGroup {
            DestructiveRow(
                label = stringResource(R.string.sign_out),
                onClick = onSignOutApp,
            )
        }

        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun AppleProfileHeader(name: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AppleAccountAvatar(size = 52.dp)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = name,
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = stringResource(R.string.provider_apple),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun GoogleAccountRows(
    account: GoogleAccountSession,
    activeAccountId: String?,
    activeProfileId: String?,
    onSelect: (String) -> Unit,
    onRemove: () -> Unit,
) {
    val active = account.accountId == activeAccountId
    val primary = account.profiles.firstOrNull { it.profileId == activeProfileId }
        ?: account.profiles.firstOrNull()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 54.dp)
            .clickable {
                primary?.let { onSelect(it.profileId) }
            }
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (!primary?.avatar.isNullOrBlank()) {
            AsyncImage(
                model = primary?.avatar,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.size(38.dp).clip(CircleShape),
            )
        } else {
            Icon(
                imageVector = Icons.Rounded.Person,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(38.dp),
            )
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = account.name.ifBlank { primary?.name.orEmpty() }
                    .ifBlank { account.email.ifBlank { stringResource(R.string.accounts) } },
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            val sub = account.email.ifBlank { primary?.handle.orEmpty() }
            if (sub.isNotBlank()) {
                Text(
                    text = sub,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (active) {
            Icon(
                imageVector = Icons.Rounded.Check,
                contentDescription = stringResource(R.string.selected_account),
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp),
            )
            Spacer(Modifier.width(6.dp))
        }
        TextButton(onClick = onRemove) {
            Text(
                text = stringResource(R.string.sign_out),
                color = MaterialTheme.colorScheme.error,
            )
        }
    }
    if (account.profiles.size > 1) {
        RowDivider()
        account.profiles.forEach { profile ->
            val selected = active && profile.profileId == activeProfileId
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onSelect(profile.profileId) }
                    .padding(start = 70.dp, end = 16.dp, top = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        text = profile.name.ifBlank { stringResource(R.string.personal) },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onBackground,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (profile.handle.isNotBlank()) {
                        Text(
                            text = profile.handle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                if (selected) {
                    Icon(
                        imageVector = Icons.Rounded.Check,
                        contentDescription = stringResource(R.string.selected),
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }
    }
    RowDivider()
}

@Composable
private fun DiscordConnectionRow(
    discordToken: String,
    discordUsername: String,
    discordRpcEnabled: Boolean,
    onClick: () -> Unit,
) {
    SettingsRow(
        icon = ImageVector.vectorResource(R.drawable.ic_discord),
        title = stringResource(R.string.discord),
        subtitle = when {
            discordToken.isBlank() -> stringResource(R.string.tap_to_sign_in_discord)
            !discordRpcEnabled -> stringResource(R.string.connected_presence_off)
            discordUsername.isNotBlank() -> stringResource(R.string.sharing_as, discordUsername)
            else -> stringResource(R.string.sharing_listens)
        },
        onClick = onClick,
    )
}
