package com.music.bitchord.ui.screens

import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.runtime.remember
import com.music.bitchord.ui.components.MenuAnchor
import com.music.bitchord.ui.components.AnchoredMenu
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.material.icons.automirrored.rounded.Logout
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
 * The Accounts page behind the profile card at the top of Settings: the plan, the app's own sign-in, YouTube Music,
 * Spotify and Discord's Rich Presence.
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
    // The plan stands at the head of this page: as it was last read, and read again behind it.
    val token = session?.sessionToken.orEmpty()
    var plan by remember(token) { mutableStateOf(com.music.bitchord.data.apple.AppleAddonDashboard.lastState()) }
    LaunchedEffect(token) {
        if (token.isNotBlank()) runCatching { com.music.bitchord.data.apple.AppleAddonDashboard.fetchState(token) }.onSuccess { plan = it }
    }
    val face by AppleFace.face.collectAsStateWithLifecycle()
    val accounts by viewModel.googleAccounts.collectAsStateWithLifecycle()
    val activeAccountId by viewModel.activeAccountId.collectAsStateWithLifecycle()
    val activeProfileId by viewModel.activeProfileId.collectAsStateWithLifecycle()
    val discordToken by AppSettings.discordToken.collectAsStateWithLifecycle()
    val discordUsername by AppSettings.discordUsername.collectAsStateWithLifecycle()
    val discordRpcEnabled by AppSettings.discordRpcEnabled.collectAsStateWithLifecycle()
    val spotifyToken by AppSettings.spotifySpdcToken.collectAsStateWithLifecycle()
    AccountsPage(
        name = face?.name?.takeIf { it.isNotBlank() } ?: session?.name?.takeIf { it.isNotBlank() } ?: stringResource(R.string.accounts),
        about = face?.handle?.takeIf { it.isNotBlank() }?.let { "@$it" }.orEmpty(),
        discordSignIn = session?.provider == "discord",
        email = session?.email.orEmpty(),
        plan = plan,
        youtube = {
            accounts.forEach { account ->
                GoogleAccountLine(
                    account = account,
                    activeAccountId = activeAccountId,
                    activeProfileId = activeProfileId,
                    onSelect = { profileId -> viewModel.selectProfile(account.accountId, profileId) },
                    onRemove = { viewModel.removeAccount(account.accountId) },
                )
                AccountDivider()
            }
            AccountLine(
                leading = { ServiceMark(Icons.Rounded.Add) },
                title = stringResource(R.string.add_youtube_account),
                onClick = onAddYoutubeAccount,
            )
        },
        spotifyConnected = spotifyToken.isNotBlank(),
        onSpotifySignOut = {
            clearSpotifyWebSession()
            AppSettings.setSpotifySpdcToken("")
        },
        // For who knows what that is: Advanced > Show stats for nerds.
        onSpotifyToken = onOpenSpotifyToken.takeIf { AppSettings.showNerdStats.collectAsStateWithLifecycle().value },
        discord = when {
            discordToken.isBlank() -> stringResource(R.string.not_connected)
            !discordRpcEnabled -> stringResource(R.string.connected)
            else -> discordUsername.ifBlank { stringResource(R.string.connected) }
        },
        contentPadding = contentPadding, onOpenPlan = onOpenAddonDashboard, onSignOut = onSignOutApp,
        onConnectSpotify = onConnectSpotify, onOpenDiscord = onOpenDiscord, modifier = modifier,
    )
}

/**
 * Who listens and on which plan first, in the plan's own colour; then a line for each account, what can be done with it
 * behind a tap (2026-12-27, user: a cluster of texts; 2026-12-28, user: improve it).
 */
@Composable
internal fun AccountsPage(
    name: String,
    about: String,
    discordSignIn: Boolean,
    email: String,
    plan: com.music.bitchord.data.apple.AddonDashboardState?,
    youtube: @Composable () -> Unit,
    spotifyConnected: Boolean,
    onSpotifySignOut: () -> Unit,
    onSpotifyToken: (() -> Unit)?,
    discord: String,
    contentPadding: PaddingValues,
    onOpenPlan: () -> Unit,
    onSignOut: () -> Unit,
    onConnectSpotify: () -> Unit,
    onOpenDiscord: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(contentPadding),
    ) {
        com.music.bitchord.ui.components.PageTitle(stringResource(R.string.accounts))
        Spacer(Modifier.height(6.dp))
        AccountHero(name = name, about = about, state = plan, onOpenPlan = onOpenPlan)

        SettingsGroup(topSpacing = 12.dp) {
            AccountLine(
                leading = { ServiceMark(painterResource(if (discordSignIn) R.drawable.ic_discord else R.drawable.google_logo)) },
                title = stringResource(R.string.app_sign_in),
                value = email.ifBlank { stringResource(if (discordSignIn) R.string.discord else R.string.google) },
                menu = listOf(signOut(onSignOut)),
            )
            appleWord(plan)?.let { word ->
                AccountDivider()
                AccountLine(leading = { ServiceMark(Icons.Rounded.MusicNote) }, title = stringResource(R.string.provider_apple), value = word, onClick = onOpenPlan)
            }
        }

        SettingsGroup(header = stringResource(R.string.acc_other_services)) {
            youtube()
            AccountDivider()
            val spotifyMark: @Composable () -> Unit = { ServiceMark(composePainterResource(Res.drawable.spotify_logo)) }
            if (spotifyConnected) {
                AccountLine(
                    leading = spotifyMark,
                    title = stringResource(R.string.spotify),
                    value = stringResource(R.string.connected),
                    menu = listOf(signOut(onSpotifySignOut)),
                )
            } else {
                AccountLine(
                    leading = spotifyMark,
                    title = stringResource(R.string.spotify),
                    value = stringResource(R.string.not_connected),
                    onClick = onConnectSpotify,
                )
                if (onSpotifyToken != null) {
                    AccountDivider()
                    AccountLine(
                        leading = { ServiceMark(Icons.Rounded.Person) },
                        title = stringResource(R.string.spotify_use_spdc_token),
                        onClick = onSpotifyToken,
                    )
                }
            }
            AccountDivider()
            AccountLine(
                leading = { ServiceMark(ImageVector.vectorResource(R.drawable.ic_discord)) },
                title = stringResource(R.string.discord),
                value = discord,
                onClick = onOpenDiscord,
            )
        }
    }
}

/** Who is signed in, in the middle of Settings' first page: their picture, name and Apple Music handle. */
@Composable
internal fun AccountFace(onOpen: () -> Unit, beside: Dp? = null, picture: Dp = 46.dp) {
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
    // As it was last read: the page under "My plan" asks again.
    val plan = remember(session?.subject) { com.music.bitchord.data.apple.AppleAddonDashboard.lastState() }
    val ends = plan?.takeIf { it.active && it.expiry > 0L }?.let {
        stringResource(R.string.addon_expires_at, android.text.format.DateUtils.formatDateTime(context, it.expiry * 1000L, android.text.format.DateUtils.FORMAT_SHOW_DATE or android.text.format.DateUtils.FORMAT_ABBREV_MONTH))
    }
    val handle = appleFace?.handle?.takeIf { it.isNotBlank() }?.let { "@$it" } ?: session?.email.orEmpty().takeIf { appleFace == null }
    AccountHeader(
        name = appleFace?.name?.takeIf { it.isNotBlank() }
            ?: session?.name?.takeIf { it.isNotBlank() }
            ?: stringResource(R.string.accounts),
        about = listOfNotNull(handle, ends).filter { it.isNotBlank() }
            .ifEmpty { if (hasAppleAddon) listOf(stringResource(R.string.provider_apple)) else emptyList() },
        onClick = onOpen,
        beside = beside,
        picture = picture,
    )
}

/** Who listens, at the foot of a big screen's menu; the way to Settings, as the picture on the tabs is. */
@Composable
internal fun SideMenuListener(onOpen: () -> Unit) {
    val session by AppAuth.session.collectAsStateWithLifecycle()
    val face by AppleFace.face.collectAsStateWithLifecycle()
    val unread = com.music.bitchord.ui.components.accountUpkeep()
    com.music.bitchord.ui.bigscreen.SideMenuAccount(
        picture = {
            Box {
                com.music.bitchord.ui.components.AppleAccountAvatar(size = 34.dp)
                if (unread > 0) Box(Modifier.align(Alignment.TopEnd).offset(x = 6.dp, y = (-5).dp)) { UnreadCount(unread) }
            }
        },
        name = face?.name?.takeIf { it.isNotBlank() } ?: session?.name?.takeIf { it.isNotBlank() } ?: stringResource(R.string.accounts),
        about = stringResource(R.string.settings),
        onOpen = onOpen,
    )
}

@Composable
private fun AccountHeader(name: String, about: List<String>, onClick: () -> Unit, beside: Dp? = null, picture: Dp = 46.dp) {
    // At the head of a big screen's list they stand in one row, and the whole list has room under them. On a phone's
    // side too, beside the way back: there picture over name left room for one row of the settings (2026-12-28).
    if (beside != null) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(if (picture > 50.dp) 14.dp else 12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = beside, end = 16.dp)
                .clip(GroupShape)
                .clickable(onClick = onClick)
                .padding(horizontal = 6.dp, vertical = 2.dp),
        ) {
            AppleAccountAvatar(size = picture)
            Column(Modifier.weight(1f)) {
                Text(
                    text = name,
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold, fontSize = if (picture > 50.dp) 20.sp else 18.sp),
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                for (part in about) Text(
                    text = part,
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = if (picture > 50.dp) 13.5.sp else 12.5.sp, lineHeight = if (picture > 50.dp) 18.sp else 16.sp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        return
    }
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 60.dp)
            .padding(top = 8.dp)
            .clip(GroupShape)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 2.dp),
    ) {
        AppleAccountAvatar(size = 52.dp)
        Text(
            text = name,
            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold),
            color = MaterialTheme.colorScheme.onBackground,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 6.dp),
        )
        if (about.isNotEmpty()) BoxWithConstraints(contentAlignment = Alignment.Center) {
            val style = MaterialTheme.typography.bodyMedium
            val room = rememberTextMeasurer()
                .measure(aboutOnOneLine(about), style, maxLines = 1, softWrap = false).size.width <= constraints.maxWidth
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                for (part in aboutLines(about, room, LocalLayoutDirection.current == LayoutDirection.Rtl)) Text(
                    text = part,
                    style = style,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

private fun aboutOnOneLine(about: List<String>): String = about.joinToString(" · ")

/**
 * Side by side where there is room: on a narrower phone the date a plan ends was cut off. In Urdu always a line
 * each: beside the address, which is read the other way, the day of the date changed its place.
 */
internal fun aboutLines(about: List<String>, room: Boolean, rtl: Boolean): List<String> =
    if (room && !rtl) listOf(aboutOnOneLine(about)) else about

/** From a row's edge to its words, past the round mark; the lines between the rows begin there too. */
private val MARK_SIZE = 34.dp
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
    Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onBackground, modifier = Modifier.size(19.dp))
}

@Composable
private fun ServiceMark(painter: androidx.compose.ui.graphics.painter.Painter) = ServiceMark {
    Icon(painter, contentDescription = null, tint = MaterialTheme.colorScheme.onBackground, modifier = Modifier.size(18.dp))
}

@Composable
private fun signOut(onClick: () -> Unit) = AnchoredMenu.Option(
    label = stringResource(R.string.sign_out),
    icon = Icons.AutoMirrored.Rounded.Logout,
    onClick = onClick,
)

/**
 * One line of the accounts: whose it is, how it stands, and behind a tap either where it leads or a small
 * [menu] of what can be done with it.
 */
@Composable
private fun AccountLine(
    leading: @Composable () -> Unit,
    title: String,
    value: String = "",
    selected: Boolean = false,
    menu: List<AnchoredMenu.Option> = emptyList(),
    onClick: () -> Unit = {},
) = MenuAnchor(menu) { open ->
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { if (menu.isEmpty()) onClick() else open() }
            .heightIn(min = 60.dp)
            .padding(horizontal = ROW_INSET, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        leading()
        Spacer(Modifier.width(MARK_GAP))
        Text(
            text = title,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onBackground,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.End,
            modifier = Modifier.weight(1f).padding(start = 14.dp, end = 6.dp),
        )
        if (selected) Icon(
            imageVector = Icons.Rounded.Check,
            contentDescription = stringResource(R.string.selected_account),
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(20.dp),
        ) else Chevron()
    }
}

@Composable
private fun GoogleAccountLine(
    account: GoogleAccountSession,
    activeAccountId: String?,
    activeProfileId: String?,
    onSelect: (String) -> Unit,
    onRemove: () -> Unit,
) {
    val active = account.accountId == activeAccountId
    val shown = account.profiles.firstOrNull { it.profileId == activeProfileId } ?: account.profiles.firstOrNull()
    val personal = stringResource(R.string.personal)
    val useThis = stringResource(R.string.use_account)
    val profiles = when {
        // A Google account can have several faces on YouTube, each with its own library.
        account.profiles.size > 1 -> account.profiles.map { profile ->
            AnchoredMenu.Option(
                label = profile.name.ifBlank { personal },
                icon = Icons.Rounded.Person,
                selected = active && profile.profileId == activeProfileId,
            ) { onSelect(profile.profileId) }
        }
        !active && shown != null -> listOf(AnchoredMenu.Option(useThis, Icons.Rounded.Check) { onSelect(shown.profileId) })
        else -> emptyList()
    }
    AccountLine(
        leading = {
            if (!shown?.avatar.isNullOrBlank()) {
                AsyncImage(
                    model = shown?.avatar,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.size(MARK_SIZE).clip(CircleShape),
                )
            } else {
                ServiceMark(Icons.Rounded.Person)
            }
        },
        title = stringResource(R.string.provider_youtube_name),
        value = account.name.ifBlank { shown?.name.orEmpty() }.ifBlank { account.email.ifBlank { shown?.handle.orEmpty() } },
        selected = active,
        menu = profiles + signOut(onRemove),
    )
}
