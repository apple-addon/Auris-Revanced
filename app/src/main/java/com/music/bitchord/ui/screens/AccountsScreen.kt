package com.music.bitchord.ui.screens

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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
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
import org.jetbrains.compose.resources.painterResource as composePainterResource

/**
 * The Accounts page behind the profile card at the top of Settings: the app's
 * own sign-in, the addon dashboard, YouTube Music, Spotify and Discord's Rich
 * Presence, all in one list.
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
    onContact: () -> Unit,
    onSignOutApp: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current

    val session by AppAuth.session.collectAsStateWithLifecycle()
    // The dashboard is one tap away: its details are read now, so it opens filled.
    val dashboardToken = session?.sessionToken.orEmpty()
    LaunchedEffect(dashboardToken) {
        val dashboard = com.music.bitchord.data.apple.AppleAddonDashboard
        if (dashboardToken.isNotBlank() && dashboard.lastState() == null) {
            runCatching { dashboard.fetchState(dashboardToken) }
        }
    }
    val accounts by viewModel.googleAccounts.collectAsStateWithLifecycle()
    val activeAccountId by viewModel.activeAccountId.collectAsStateWithLifecycle()
    val activeProfileId by viewModel.activeProfileId.collectAsStateWithLifecycle()
    val discordToken by AppSettings.discordToken.collectAsStateWithLifecycle()
    val discordUsername by AppSettings.discordUsername.collectAsStateWithLifecycle()
    val discordRpcEnabled by AppSettings.discordRpcEnabled.collectAsStateWithLifecycle()
    val spotifyToken by AppSettings.spotifySpdcToken.collectAsStateWithLifecycle()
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

        // One list, with no headings between the services (2026-12-21, user).
        SettingsGroup(topSpacing = 10.dp, footer = stringResource(R.string.account_profiles_help)) {
            AppAccountRows(onOpenAddonDashboard = onOpenAddonDashboard, onSignOutApp = onSignOutApp)
            RowDivider()
            if (accounts.isEmpty()) {
                SettingsRow(
                    icon = Icons.Rounded.Person,
                    title = stringResource(R.string.youtube_music_account),
                    subtitle = stringResource(R.string.tap_to_sign_in_google),
                    onClick = onAddYoutubeAccount,
                )
            } else {
                accounts.forEachIndexed { index, account ->
                    if (index > 0) RowDivider()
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
            RowDivider()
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
                // For who knows what that is: Advanced > Show stats for nerds.
                if (AppSettings.showNerdStats.collectAsStateWithLifecycle().value) {
                    RowDivider()
                    SettingsRow(
                        icon = Icons.Rounded.Person,
                        title = stringResource(R.string.spotify_use_spdc_token),
                        onClick = onOpenSpotifyToken,
                    )
                }
            }
            RowDivider()
            DiscordConnectionRow(
                discordToken = discordToken,
                discordUsername = discordUsername,
                discordRpcEnabled = discordRpcEnabled,
                onClick = onOpenDiscord,
            )
        }

        Spacer(Modifier.height(26.dp))
        ContactMeButton(onContact, Modifier.padding(horizontal = 16.dp))
        Spacer(Modifier.height(24.dp))
    }
}

/** The signed-in person at the top of Settings; a tap opens their accounts. */
@Composable
internal fun ProfileCard(onOpen: () -> Unit) {
    val context = LocalContext.current
    val session by AppAuth.session.collectAsStateWithLifecycle()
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

    SettingsGroup(topSpacing = 10.dp) {
        AppleProfileHeader(
            name = appleFace?.name?.takeIf { it.isNotBlank() }
                ?: session?.name?.takeIf { it.isNotBlank() }
                ?: stringResource(R.string.accounts),
            subtitle = if (hasAppleAddon) {
                listOf(stringResource(R.string.provider_apple), appleFace?.handle.orEmpty())
                    .filter { it.isNotBlank() }
                    .joinToString(" - ")
            } else {
                session?.email.orEmpty()
            },
            onClick = onOpen,
        )
    }
}

/** How the person signed in to the app, and the addon dashboard. */
@Composable
private fun AppAccountRows(onOpenAddonDashboard: () -> Unit, onSignOutApp: () -> Unit) {
    val session by AppAuth.session.collectAsStateWithLifecycle()
    val providerLabel = when (session?.provider) {
        "discord" -> stringResource(R.string.discord)
        else -> stringResource(R.string.google)
    }
    val loginSubtitle = listOf(providerLabel, session?.email.orEmpty())
        .filter { it.isNotBlank() }
        .joinToString(" · ")
    SettingsRow(
        iconPainter = painterResource(
            if (session?.provider == "discord") R.drawable.ic_discord else R.drawable.google_logo,
        ),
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
}

@Composable
private fun AppleProfileHeader(name: String, subtitle: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            // As slim as the rows under it (user, 2026-12-22).
            .heightIn(min = 52.dp)
            .padding(horizontal = 16.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AppleAccountAvatar(size = 30.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = name,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (subtitle.isNotBlank()) Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Chevron()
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
        // Named in full: the sign-in row above can carry the same Discord mark.
        title = stringResource(R.string.discord) + " · " + stringResource(R.string.rich_presence),
        subtitle = when {
            discordToken.isBlank() -> stringResource(R.string.tap_to_sign_in_discord)
            !discordRpcEnabled -> stringResource(R.string.connected_presence_off)
            discordUsername.isNotBlank() -> stringResource(R.string.sharing_as, discordUsername)
            else -> stringResource(R.string.sharing_listens)
        },
        onClick = onClick,
    )
}
