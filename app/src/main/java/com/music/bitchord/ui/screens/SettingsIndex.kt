package com.music.bitchord.ui.screens

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.draw.drawBehind
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.HelpOutline
import androidx.compose.material.icons.rounded.CardMembership
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.music.bitchord.R
import com.music.bitchord.auth.AppAuth
import com.music.bitchord.data.AppUpdateChecker
import com.music.bitchord.data.support.SupportInbox
import com.music.bitchord.ui.components.AppNotice
import kotlinx.coroutines.launch

/**
 * The first page of Settings under its search field: the settings in three short groups. Over the field stand
 * [SettingsHead]'s picture and doors, where a thumb reaches it (2026-12-28, user). All of it stands on one screen (2026-12-27, user): it was one block of eleven rows a finger
 * taller than the phone, so that every touch moved the title and folded the bars.
 */
@Composable
internal fun SettingsCategoryIndex(
    onOpen: (String) -> Unit,
    onOpenAudiophiles: () -> Unit,
    onOpenReplay: () -> Unit,
    onSupport: () -> Unit,
    /** The page open beside the list on a big screen; null on a phone. */
    chosen: String? = null,
) {
    // Beside a page there is a whole window's height for eight rows (2026-12-28, user: crammed).
    val beside = chosen != null
    val high = beside && com.music.bitchord.ui.theme.windowHeightDp() >= 820.dp
    val between = if (high) 16.dp else if (beside) 10.dp else 8.dp
    val row = if (high) 50.dp else 43.dp
    @Composable
    fun page(page: SettingsPage, icon: ImageVector) = IndexRow(icon, stringResource(page.titleRes), chosen == page.id, row) { onOpen(page.id) }
    InTurn {
        SettingsGroup(topSpacing = if (beside) between + 2.dp else 10.dp) {
            page(SettingsPage.GENERAL, Icons.Rounded.Settings)
            RowDivider()
            IndexRow(Icons.Rounded.GraphicEq, stringResource(R.string.settings_category_audiophiles), chosen == SettingsBeside.AUDIOPHILES, row, onOpenAudiophiles)
            RowDivider()
            page(SettingsPage.PLAYBACK, Icons.Rounded.PlayArrow)
        }
    }
    InTurn {
        SettingsGroup(topSpacing = between) {
            page(SettingsPage.APPEARANCE, Icons.Rounded.Palette)
            RowDivider()
            IndexRow(Icons.Rounded.BarChart, stringResource(R.string.replay), false, row, onOpenReplay)
            RowDivider()
            page(SettingsPage.STORAGE, Icons.Rounded.Storage)
        }
    }
    InTurn {
        SettingsGroup(topSpacing = between) {
            page(SettingsPage.ADVANCED, Icons.Rounded.Tune)
            RowDivider()
            IndexRow(Icons.AutoMirrored.Rounded.HelpOutline, stringResource(R.string.support_and_help), chosen == SettingsBeside.SUPPORT, row, onSupport)
        }
    }
}

/** Who is signed in and the three doors under their picture: what stands over the search field on the first page. */
@Composable
internal fun SettingsHead(onOpenAccounts: () -> Unit, onOpenPlan: () -> Unit, onOpenMessages: () -> Unit, chosen: String? = null, side: Dp = 0.dp) = Column {
    val unread by SupportInbox.unread.collectAsStateWithLifecycle()
    val session by AppAuth.session.collectAsStateWithLifecycle()
    LaunchedEffect(session?.subject) { if (session != null) SupportInbox.load() }
    val low = com.music.bitchord.ui.theme.windowHeightDp().let { it < 480.dp && it < com.music.bitchord.ui.theme.windowWidthDp() }
    // [side]: the room at the list's own side, in which the way back may stand.
    // Beside a page the way back has a row of its own over them, as wide as the list.
    InTurn {
        AccountFace(onOpenAccounts, beside = if (chosen != null) GROUP_INSET else if (low) maxOf(GROUP_INSET, 72.dp - side) else null, picture = if (chosen != null) 56.dp else 46.dp)
    }
    InTurn {
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth().padding(horizontal = GROUP_INSET).padding(top = if (chosen != null) 12.dp else 10.dp).height(IntrinsicSize.Min),
        ) {
            val tall = if (chosen != null) 56.dp else 52.dp
            Tile(Icons.Rounded.Person, stringResource(R.string.accounts), onOpenAccounts, chosen == SettingsBeside.ACCOUNTS, height = tall)
            Tile(Icons.Rounded.CardMembership, stringResource(R.string.my_plan), onOpenPlan, chosen == SettingsBeside.PLAN, height = tall)
            Tile(Icons.Rounded.Forum, stringResource(R.string.messages), onOpenMessages, chosen == SettingsBeside.MESSAGES, unread, tall)
        }
    }
}

/** One of the three doors under the picture. */
@Composable
private fun RowScope.Tile(icon: ImageVector, label: String, onClick: () -> Unit, chosen: Boolean = false, unread: Int = 0, height: Dp) {
    val mark by chosenMark(chosen)
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(3.dp, Alignment.CenterVertically),
        modifier = Modifier
            .weight(1f)
            .fillMaxHeight()
            .clip(GroupShape)
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .drawBehind { drawRect(mark) }
            .clickable(onClick = onClick)
            .heightIn(min = height)
            .padding(horizontal = 6.dp, vertical = 5.dp),
    ) {
        Box {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onBackground, modifier = Modifier.size(21.dp))
            if (unread > 0) Box(Modifier.align(Alignment.TopEnd).offset(x = 14.dp, y = (-6).dp)) { UnreadCount(unread) }
        }
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp),
            color = MaterialTheme.colorScheme.onBackground,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** How a row or a door is marked whose page stands beside the list. */
@Composable
private fun chosenMark(chosen: Boolean) = androidx.compose.animation.animateColorAsState(
    MaterialTheme.colorScheme.onBackground.copy(alpha = if (chosen) 0.14f else 0f), androidx.compose.animation.core.tween(180), label = "indexMark",
)

@Composable
private fun IndexRow(icon: ImageVector, title: String, chosen: Boolean, height: Dp, onClick: () -> Unit) {
    val mark by chosenMark(chosen)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .drawBehind { drawRect(mark) }
            .clickable(onClick = onClick)
            // Eight of these and the line under them stand on one screen of the S24, over the mini player.
            .heightIn(min = height)
            .padding(horizontal = ROW_INSET, vertical = 3.dp),
    ) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onBackground, modifier = Modifier.size(ICON_SIZE))
        Spacer(Modifier.width(ICON_GAP))
        Text(
            text = title,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onBackground,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Chevron()
    }
}

/** The line under the groups. The version looks for a newer one; About tells what Appix is. */
@Composable
internal fun SettingsColophon(onShowUpdate: () -> Unit) {
    val context = LocalContext.current
    val version = remember(context) {
        runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull() ?: "1.0"
    }
    val scope = rememberCoroutineScope()
    var asking by remember { mutableStateOf(false) }
    var about by rememberSaveable { mutableStateOf(false) }
    AboutAppix(
        version = version,
        onVersion = {
            if (!asking) {
                asking = true
                AppNotice.say(context.getString(R.string.update_checking))
                scope.launch {
                    val reached = AppUpdateChecker.check(context)
                    when {
                        AppUpdateChecker.available.value != null -> onShowUpdate()
                        reached -> AppNotice.say(context.getString(R.string.up_to_date))
                        else -> AppNotice.say(context.getString(R.string.update_not_checked))
                    }
                    asking = false
                }
            }
        },
        onAbout = { about = true },
    )
    AppleNotesSheet(
        open = about,
        onOpen = { about = it },
        title = "Appix",
        // The owner's own words, the same everywhere (2026-12-26).
        text = listOf(R.string.about_appix_what, R.string.about_appix_who, R.string.about_appix_account)
            .map { stringResource(it) }.joinToString("\n\n"),
    )
}

@Composable
internal fun AboutAppix(version: String, onVersion: () -> Unit, onAbout: () -> Unit) {
    val style = MaterialTheme.typography.labelSmall.copy(fontSize = 12.sp, fontWeight = FontWeight.Medium, textAlign = TextAlign.Center)
    @Composable
    fun word(text: String, onClick: () -> Unit) = Text(
        text = text,
        style = style,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.clip(GroupShape).clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 10.dp),
    )
    Row(
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
    ) {
        word("Appix $version", onVersion)
        Text("\u00b7", style = style, color = MaterialTheme.colorScheme.onSurfaceVariant)
        word(stringResource(R.string.about_appix), onAbout)
    }
}
