package com.music.bitchord.ui.screens

import com.music.bitchord.ui.motion.titleFrom
import com.music.bitchord.ui.motion.rememberTitleWords
import com.music.bitchord.words.word
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.draw.drawBehind
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Settings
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
import com.music.bitchord.words.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.music.bitchord.R
import com.music.bitchord.auth.AppAuth
import com.music.bitchord.data.AppUpdateChecker
import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.data.settings.withinPlan
import com.music.bitchord.data.support.SupportInbox
import com.music.bitchord.ui.components.AppNotice
import com.music.bitchord.ui.components.TopBarContentHeight
import com.music.bitchord.ui.components.WAY_BACK
import kotlinx.coroutines.launch

/**
 * The first page of Settings under its search field: a tile for each section, as Search has one for each kind of music. All
 * of it stands on one screen (2026-12-27, user). Beside a page, on a big screen, the sections are a list, with the open one
 * marked. Messages have no place of their own here since 2026-12-30: Support & Help has the inbox, and wears its count.
 */
@Composable
internal fun SettingsCategoryIndex(
    onOpen: (String) -> Unit,
    onOpenAudiophiles: () -> Unit,
    onSupport: () -> Unit,
    /** The page open beside the list on a big screen; null on a phone. */
    chosen: String? = null,
    /** The room at the page's own side: what is left decides how many tiles stand in a row. */
    side: Dp = 0.dp,
) {
    val unread by SupportInbox.unread.collectAsStateWithLifecycle()
    val session by AppAuth.session.collectAsStateWithLifecycle()
    LaunchedEffect(session?.subject) { if (session != null) SupportInbox.load() }
    if (chosen != null) return SectionList(chosen, unread, onOpen, onOpenAudiophiles, onSupport)
    val accent = MaterialTheme.colorScheme.primary
    val words = MaterialTheme.colorScheme.onBackground
    val metered by AppSettings.meteredConnection.collectAsStateWithLifecycle()
    val wifi by AppSettings.audioQualityWifi.collectAsStateWithLifecycle()
    val cellular by AppSettings.audioQualityCellular.collectAsStateWithLifecycle()
    val offline by AppSettings.offlineMode.collectAsStateWithLifecycle()
    com.music.bitchord.data.apple.PlanGate.access.collectAsStateWithLifecycle().value
    val quality = (if (metered == true) cellular else wifi).withinPlan()
    val engine by AppSettings.audioEngineMode.collectAsStateWithLifecycle()
    val crossfade by AppSettings.crossfadeMode.collectAsStateWithLifecycle()
    val synced by AppSettings.syncedLyrics.collectAsStateWithLifecycle()
    val theme by AppSettings.themeMode.collectAsStateWithLifecycle()
    val tiles: List<@Composable (Modifier, Int) -> Unit> = listOf(
        { place, turn ->
            SectionTile(
                SettingsHue.GENERAL, stringResource(R.string.settings_category_general),
                if (offline) stringResource(R.string.offline_mode) else quality.audioQualityLabel(), { onOpen(SettingsPage.GENERAL.id) }, place, turn = turn,
            ) { tint, up -> with(SectionPictures) { waves(tint, up, if (offline) 0 else if (quality == com.music.bitchord.data.settings.AudioQuality.LOW) 2 else 4) } }
        },
        { place, turn ->
            SectionTile(
                SettingsHue.SOUND, stringResource(R.string.settings_category_audiophiles),
                com.music.bitchord.ui.audio.audioText(if (engine == com.music.bitchord.data.settings.AudioEngineMode.PURE_BIT_PERFECT) "Bit Perfect" else "Equalizer"),
                onOpenAudiophiles, place, turn = turn,
            ) { _, up -> with(SectionPictures) { bands(up) } }
        },
        { place, turn ->
            SectionTile(
                SettingsHue.PLAYBACK, stringResource(R.string.settings_category_playback),
                stringResource(R.string.crossfade) + " \u00b7 " + crossfade.localizedLabel(), { onOpen(SettingsPage.PLAYBACK.id) }, place, turn = turn,
            ) { tint, up -> with(SectionPictures) { covers(tint, up) } }
        },
        { place, turn ->
            SectionTile(
                SettingsHue.PLAYER, stringResource(R.string.settings_category_now_playing),
                if (synced) stringResource(R.string.synced_lyrics) else com.music.bitchord.ui.audio.audioText("Player look"), { onOpen(SettingsPage.NOW_PLAYING.id) }, place, turn = turn,
            ) { tint, up -> with(SectionPictures) { player(tint, up) } }
        },
        { place, turn ->
            SectionTile(
                SettingsHue.APPEARANCE, stringResource(R.string.settings_category_appearance),
                stringResource(R.string.theme) + " \u00b7 " + theme.localizedLabel(), { onOpen(SettingsPage.APPEARANCE.id) }, place, turn = turn,
            ) { tint, up -> with(SectionPictures) { glass(tint, accent, words, up) } }
        },
        { place, turn ->
            SectionTile(
                SettingsHue.ADVANCED, stringResource(R.string.settings_category_advanced),
                com.music.bitchord.ui.audio.audioText("Backup & restore"), { onOpen(SettingsPage.ADVANCED.id) }, place, turn = turn,
            ) { tint, up -> with(SectionPictures) { sliders(tint, up) } }
        },
    )
    val room = com.music.bitchord.ui.theme.windowWidthDp() - side * 2
    val columns = if (room >= 560.dp) 3 else 2
    Column(Modifier.padding(start = GROUP_INSET, end = GROUP_INSET, top = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        tiles.chunked(columns).forEachIndexed { line, row ->
            InTurn {
                Row(Modifier.fillMaxWidth().height(androidx.compose.foundation.layout.IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    row.forEachIndexed { at, tile -> tile(Modifier.weight(1f).fillMaxHeight(), line * columns + at) }
                }
            }
        }
        InTurn { SupportStrip(unread, onSupport) }
    }
}

/** The way to help and to the inbox, under the sections: a line of its own, for it sets nothing. */
@Composable
private fun SupportStrip(unread: Int, onSupport: () -> Unit) {
    val tint = SettingsHue.SUPPORT.tint
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clip(androidx.compose.foundation.shape.RoundedCornerShape(20.dp))
            .background(cardGround())
            .clickable(role = androidx.compose.ui.semantics.Role.Button, onClick = onSupport)
            .heightIn(min = 52.dp)
            .padding(start = 14.dp, end = 12.dp, top = 6.dp, bottom = 6.dp),
    ) {
        Icon(Icons.Rounded.Forum, contentDescription = null, tint = tint, modifier = Modifier.size(ICON_SIZE))
        Spacer(Modifier.width(ICON_GAP))
        val words = rememberTitleWords()
        Text(
            stringResource(R.string.support_and_help), color = MaterialTheme.colorScheme.onBackground, fontSize = 16.sp, lineHeight = 20.sp,
            fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).titleFrom(words),
            onTextLayout = words.read,
        )
        if (unread > 0) {
            UnreadCount(unread)
            Spacer(Modifier.width(8.dp))
        }
        Chevron()
    }
}

@Composable
private fun SectionList(chosen: String, unread: Int, onOpen: (String) -> Unit, onOpenAudiophiles: () -> Unit, onSupport: () -> Unit) {
    val high = com.music.bitchord.ui.theme.windowHeightDp() >= 820.dp
    val between = if (high) 16.dp else 10.dp
    val row = if (high) 50.dp else 43.dp
    @Composable
    fun page(page: SettingsPage, icon: ImageVector) = IndexRow(icon, page.hue.tint, stringResource(page.titleRes), chosen == page.id, row, onClick = { onOpen(page.id) })
    InTurn {
        SettingsGroup(topSpacing = between + 2.dp) {
            page(SettingsPage.GENERAL, Icons.Rounded.Settings)
            RowDivider()
            IndexRow(Icons.Rounded.GraphicEq, SettingsHue.SOUND.tint, stringResource(R.string.settings_category_audiophiles), chosen == SettingsBeside.AUDIOPHILES, row, onClick = onOpenAudiophiles)
            RowDivider()
            page(SettingsPage.PLAYBACK, Icons.Rounded.PlayArrow)
            RowDivider()
            page(SettingsPage.NOW_PLAYING, Icons.Rounded.MusicNote)
            RowDivider()
            page(SettingsPage.APPEARANCE, Icons.Rounded.Palette)
            RowDivider()
            page(SettingsPage.ADVANCED, Icons.Rounded.Tune)
        }
    }
    InTurn {
        SettingsGroup(topSpacing = between) {
            IndexRow(Icons.Rounded.Forum, SettingsHue.SUPPORT.tint, stringResource(R.string.support_and_help), chosen == SettingsBeside.SUPPORT, row, unread, onSupport)
        }
    }
}

/** Whoever listens: what stands over the search field on the first page. */
@Composable
internal fun SettingsHead(onOpenAccounts: () -> Unit, onOpenPlan: () -> Unit, chosen: String? = null, side: Dp = 0.dp) = Column {
    val width = com.music.bitchord.ui.theme.windowWidthDp()
    val low = com.music.bitchord.ui.theme.windowHeightDp().let { it < 480.dp && it < width }
    // On a phone's side the card stands beside the way back, and beside a page the way back has a row of its own.
    if (!low && chosen == null) Box(Modifier.fillMaxWidth().height(TopBarContentHeight), contentAlignment = Alignment.CenterStart) {
        Text(
            text = stringResource(R.string.settings), style = MaterialTheme.typography.displayLarge, color = MaterialTheme.colorScheme.onBackground,
            maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(start = maxOf(20.dp, WAY_BACK - side), end = 20.dp),
        )
    }
    InTurn {
        AccountCard(
            onAccounts = onOpenAccounts, onPlan = onOpenPlan,
            // [side]: the room at the list's own side, in which the way back may stand.
            modifier = Modifier.padding(start = if (low && chosen == null) maxOf(GROUP_INSET, 72.dp - side) else GROUP_INSET, end = GROUP_INSET, top = if (low || chosen != null) 2.dp else 10.dp),
            wide = chosen == null && width - side * 2 >= 560.dp,
            chosen = when (chosen) {
                SettingsBeside.ACCOUNTS -> ListenerPart.WHO
                SettingsBeside.PLAN -> ListenerPart.PLAN
                else -> null
            },
        )
    }
}

/** How a row is marked whose page stands beside the list. */
@Composable
private fun chosenMark(chosen: Boolean) = androidx.compose.animation.animateColorAsState(
    MaterialTheme.colorScheme.onBackground.copy(alpha = if (chosen) 0.14f else 0f), androidx.compose.animation.core.tween(180), label = "indexMark",
)

@Composable
private fun IndexRow(icon: ImageVector, tint: androidx.compose.ui.graphics.Color, title: String, chosen: Boolean, height: Dp, unread: Int = 0, onClick: () -> Unit) {
    val mark by chosenMark(chosen)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .drawBehind { drawRect(mark) }
            .clickable(onClick = onClick)
            // Seven of these and the line under them stand on one screen of the S24, over the mini player.
            .heightIn(min = height)
            .padding(horizontal = ROW_INSET, vertical = 3.dp),
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(ICON_SIZE))
        Spacer(Modifier.width(ICON_GAP))
        Text(
            text = title,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onBackground,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (unread > 0) {
            UnreadCount(unread)
            Spacer(Modifier.width(8.dp))
        }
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
                AppNotice.say(context.word(R.string.update_checking))
                scope.launch {
                    val reached = AppUpdateChecker.check(context)
                    when {
                        AppUpdateChecker.available.value != null -> onShowUpdate()
                        reached -> AppNotice.say(context.word(R.string.up_to_date))
                        else -> AppNotice.say(context.word(R.string.update_not_checked))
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
