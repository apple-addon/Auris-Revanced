package com.music.bitchord.ui.screens

import androidx.compose.ui.text.font.FontWeight
import androidx.compose.material3.HorizontalDivider
import androidx.compose.foundation.layout.Box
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

        // A card for each thing an account is for, still with no headings between them (2026-12-21, user):
        // the listener and their membership, YouTube Music, and what else is connected.
        SettingsGroup(topSpacing = 6.dp) {
            AccountFace()
            AccountDivider()
            AppAccountRows(onOpenAddonDashboard = onOpenAddonDashboard, onSignOutApp = onSignOutApp)
        }

        SettingsGroup(topSpacing = 22.dp, footer = stringResource(R.string.account_profiles_help)) {
            accounts.forEach { account ->
                GoogleAccountRows(
                    account = account,
                    activeAccountId = activeAccountId,
                    activeProfileId = activeProfileId,
                    onSelect = { profileId -> viewModel.selectProfile(account.accountId, profileId) },
                    onRemove = { viewModel.removeAccount(account.accountId) },
                )
                AccountDivider()
            }
            AccountRow(
                leading = { ServiceMark(Icons.Rounded.Add) },
                // It says whose: it stood among all the services and was taken for any of them.
                title = stringResource(R.string.add_youtube_account),
                subtitle = stringResource(R.string.tap_to_sign_in_google),
                onClick = onAddYoutubeAccount,
            )
        }

        SettingsGroup(topSpacing = 22.dp) {
            if (spotifyToken.isNotBlank()) {
                AccountRow(
                    leading = { ServiceMark(composePainterResource(Res.drawable.spotify_logo)) },
                    title = stringResource(R.string.spotify),
                    subtitle = stringResource(R.string.connected),
                    trailing = {
                        SignOut {
                            clearSpotifyWebSession()
                            AppSettings.setSpotifySpdcToken("")
                        }
                    },
                )
            } else {
                AccountRow(
                    leading = { ServiceMark(composePainterResource(Res.drawable.spotify_logo)) },
                    title = stringResource(R.string.spotify),
                    subtitle = stringResource(R.string.tap_to_connect),
                    onClick = onConnectSpotify,
                )
                // For who knows what that is: Advanced > Show stats for nerds.
                if (AppSettings.showNerdStats.collectAsStateWithLifecycle().value) {
                    AccountDivider()
                    AccountRow(
                        leading = { ServiceMark(Icons.Rounded.Person) },
                        title = stringResource(R.string.spotify_use_spdc_token),
                        onClick = onOpenSpotifyToken,
                    )
                }
            }
            AccountDivider()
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
    SettingsGroup(topSpacing = 12.dp) { AccountFace(onOpen) }
}

/** Who is signed in: their picture, name and Apple Music handle. With [onOpen] it leads to the accounts. */
@Composable
private fun AccountFace(onOpen: (() -> Unit)? = null) {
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
    AccountHeader(
        name = appleFace?.name?.takeIf { it.isNotBlank() }
            ?: session?.name?.takeIf { it.isNotBlank() }
            ?: stringResource(R.string.accounts),
        subtitle = if (hasAppleAddon) {
            listOf(stringResource(R.string.provider_apple), appleFace?.handle?.takeIf { it.isNotBlank() }?.let { "@$it" }.orEmpty())
                .filter { it.isNotBlank() }
                .joinToString(" · ")
        } else {
            session?.email.orEmpty()
        },
        onClick = onOpen,
    )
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
    AccountRow(
        leading = {
            ServiceMark(painterResource(if (session?.provider == "discord") R.drawable.ic_discord else R.drawable.google_logo))
        },
        title = stringResource(R.string.login_method),
        subtitle = loginSubtitle,
        trailing = { SignOut(onSignOutApp) },
    )
    AccountDivider()
    AccountRow(
        leading = { ServiceMark(Icons.Rounded.MusicNote) },
        title = stringResource(R.string.apple_addon_dashboard),
        subtitle = stringResource(R.string.apple_addon_dashboard_summary),
        onClick = onOpenAddonDashboard,
    )
}

@Composable
private fun AccountHeader(name: String, subtitle: String, onClick: (() -> Unit)?) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .heightIn(min = 84.dp)
            .padding(horizontal = ROW_INSET, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AppleAccountAvatar(size = 56.dp)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = name,
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (subtitle.isNotBlank()) Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 3.dp),
            )
        }
        if (onClick != null) Chevron()
    }
}

/** From a row's edge to its words, past the round mark; the lines between the rows begin there too. */
private val MARK_SIZE = 38.dp
private val MARK_GAP = 14.dp

@Composable
private fun AccountDivider() = HorizontalDivider(
    modifier = Modifier.padding(start = ROW_INSET + MARK_SIZE + MARK_GAP),
    thickness = 0.5.dp,
    color = MaterialTheme.colorScheme.outline,
)

/** A service's mark in a quiet circle, as large as the pictures of the accounts beside it. */
@Composable
private fun ServiceMark(content: @Composable () -> Unit) = Box(
    contentAlignment = Alignment.Center,
    modifier = Modifier.size(MARK_SIZE).clip(CircleShape).background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.1f)),
) { content() }

@Composable
private fun ServiceMark(icon: ImageVector) = ServiceMark {
    Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onBackground, modifier = Modifier.size(21.dp))
}

@Composable
private fun ServiceMark(painter: androidx.compose.ui.graphics.painter.Painter) = ServiceMark {
    Icon(painter, contentDescription = null, tint = MaterialTheme.colorScheme.onBackground, modifier = Modifier.size(20.dp))
}

@Composable
private fun SignOut(onClick: () -> Unit) = TextButton(onClick = onClick) {
    Text(text = stringResource(R.string.sign_out), color = MaterialTheme.colorScheme.error)
}

/** One line of the accounts: a round mark or picture, two lines of words, and what can be done with it. */
@Composable
private fun AccountRow(
    leading: @Composable () -> Unit,
    title: String,
    subtitle: String = "",
    onClick: (() -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .heightIn(min = 68.dp)
            .padding(start = ROW_INSET, end = if (trailing != null) 6.dp else ROW_INSET, top = 13.dp, bottom = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        leading()
        Spacer(Modifier.width(MARK_GAP))
        Column(Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (subtitle.isNotBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
        }
        Spacer(Modifier.width(8.dp))
        if (trailing != null) trailing() else if (onClick != null) Chevron()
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
    AccountRow(
        leading = {
            if (!primary?.avatar.isNullOrBlank()) {
                AsyncImage(
                    model = primary?.avatar,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.size(MARK_SIZE).clip(CircleShape),
                )
            } else {
                ServiceMark(Icons.Rounded.Person)
            }
        },
        title = account.name.ifBlank { primary?.name.orEmpty() }
            .ifBlank { account.email.ifBlank { stringResource(R.string.accounts) } },
        subtitle = listOf(stringResource(R.string.provider_youtube_name), account.email.ifBlank { primary?.handle.orEmpty() })
            // A line each: beside the tick and Sign out they broke in the middle.
            .filter { it.isNotBlank() }
            .joinToString("\n"),
        onClick = { primary?.let { onSelect(it.profileId) } },
        trailing = {
            if (active) {
                Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = stringResource(R.string.selected_account),
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp),
                )
            }
            SignOut(onRemove)
        },
    )
    if (account.profiles.size > 1) {
        AccountDivider()
        account.profiles.forEach { profile ->
            val selected = active && profile.profileId == activeProfileId
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onSelect(profile.profileId) }
                    .padding(start = ROW_INSET + MARK_SIZE + MARK_GAP, end = 16.dp, top = 11.dp, bottom = 11.dp),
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
    AccountRow(
        leading = { ServiceMark(ImageVector.vectorResource(R.drawable.ic_discord)) },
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
