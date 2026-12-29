package com.music.bitchord

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import com.music.bitchord.words.stringResource
import com.music.bitchord.data.model.DetailPage
import com.music.bitchord.ui.audiophile.AudiophileAudioPage
import com.music.bitchord.ui.screens.AudiophileAudioScreen
import com.music.bitchord.ui.screens.PlanPayment
import com.music.bitchord.ui.screens.SettingsBeside
import com.music.bitchord.ui.screens.SupportPages
import com.music.bitchord.ui.uiText

/*
 * On a big screen everything Settings leads to opens beside its list and not over the whole window (2026-12-28, user).
 * What is open is still said by the same few values of [RootNav], so a tablet that is turned upright shows the very
 * same page as a phone does.
 */

/** Audiophiles, by the name it has here: it is no page of the root's. */
internal const val AUDIO_HUB = "audiophile"

/** The root's pages, as [rootPageKey] names them, that belong to Settings. */
private val OF_SETTINGS = setOf(
    "accounts", "addon_dashboard", "addon_plans", "discord", "sources", "support", "support_message", "support_help",
)

/** [rootPageKey] where Settings may stand in two [panes]: what is open beside the list is no page of its own there. */
internal fun rootPageKey(nav: RootNav, sheets: RootSheets, detail: DetailPage?, panes: Boolean): String {
    val key = rootPageKey(nav, sheets, detail)
    return if (panes && nav.showSettings && key in OF_SETTINGS) "settings" else key
}

/** The hub's part of what is open: itself, or the hub an editor was opened from. */
internal fun audioHubOf(sub: String?): String? = if (sub?.startsWith("audiophile:") == true) sub else referenceEditorReturn(sub)

internal fun audioHubPage(sub: String?): AudiophileAudioPage =
    AudiophileAudioPage.entries.firstOrNull { it.name == sub?.substringAfter("audiophile:", "") } ?: AudiophileAudioPage.HOME

/** What is open beside the list, by name; null for a category. */
internal fun settingsBesideName(nav: RootNav, sheets: RootSheets): String? =
    rootPageKey(nav, sheets, null).takeIf { it in OF_SETTINGS } ?: AUDIO_HUB.takeIf { audioHubOf(nav.settingsSubScreen) != null }

/** It was opened from another page beside the list, and Back leads there. */
internal fun settingsBesideNested(name: String, nav: RootNav): Boolean = when (name) {
    "accounts", AUDIO_HUB -> false
    "support" -> nav.settingsSubScreen == SupportPages.CONTACT + SupportPages.FROM_DASHBOARD
    "support_message" -> nav.settingsSubScreen != SupportPages.MESSAGE + SupportPages.FROM_TOP
    "addon_dashboard" -> !nav.planFromSettings
    else -> true
}

/** The row or the door of the list it is reached by; null for the open category's row. */
internal fun settingsBesideMark(name: String, nav: RootNav): String? {
    val account = if (nav.planFromSettings) SettingsBeside.PLAN else SettingsBeside.ACCOUNTS
    return when (name) {
        "accounts", "discord" -> SettingsBeside.ACCOUNTS
        "addon_dashboard", "addon_plans" -> account
        AUDIO_HUB -> SettingsBeside.AUDIOPHILES
        "support", "support_message", "support_help" -> when (nav.settingsSubScreen?.substringAfter(':')) {
            SupportPages.FROM_TOP -> SettingsBeside.MESSAGES
            SupportPages.FROM_DASHBOARD -> account
            SupportPages.FROM_ACCOUNTS -> SettingsBeside.ACCOUNTS
            else -> SettingsBeside.SUPPORT
        }
        else -> null
    }
}

/** What stands beside the list. Settings on their way out keep what they were left with. */
@Composable
internal fun settingsBeside(nav: RootNav, sheets: RootSheets, page: @Composable (String, PaddingValues) -> Unit): SettingsBeside? {
    val held = remember { arrayOfNulls<SettingsBeside>(1) }
    if (!nav.showSettings) return held[0]
    val name = settingsBesideName(nav, sheets)
    val beside = name?.let {
        val mark = settingsBesideMark(it, nav)
        SettingsBeside(
            key = "$it:$mark",
            mark = mark,
            title = if (settingsBesideNested(it, nav)) besideTitle(it) else null,
        ) { padding -> page(it, padding) }
    }
    held[0] = beside
    return beside
}

@Composable
private fun besideTitle(name: String): String = when (name) {
    "sources" -> stringResource(R.string.sources)
    "discord" -> stringResource(R.string.discord)
    "addon_dashboard" -> stringResource(R.string.my_plan)
    "addon_plans" -> uiText("Plans")
    "support_message" -> stringResource(R.string.contact_directly)
    "support_help" -> stringResource(R.string.help_title)
    else -> stringResource(R.string.support_and_help)
}

/** Closes what is open over or beside the list and opens the next. A payment that is running is asked first. */
internal fun RootNav.turnTo(sheets: RootSheets, open: () -> Unit) = PlanPayment.leaving {
    showAccounts = false
    showSources = false
    settingsSubScreen = null
    planFromSettings = false
    sheets.showDiscord = false
    open()
}

internal fun RootNav.leaveSettings(sheets: RootSheets) = turnTo(sheets) { showSettings = false }

/** Audiophiles as a page of Settings, under the app's bars, over the window or beside the list. */
@Composable
internal fun SettingsAudioHub(nav: RootNav, page: AudiophileAudioPage, contentPadding: PaddingValues, onExit: () -> Unit) = AudiophileAudioScreen(
    // The lists scroll under the app's bars, so they take the root list padding as every category does.
    contentPadding = contentPadding,
    inPage = true,
    initialPage = page,
    onExit = onExit,
    // Opened from the hub, so Back comes back to it.
    onOpenPowerampEq = {
        nav.editorTurn++
        nav.settingsSubScreen = "reference:POWERAMP:EQUALIZER$REFERENCE_FROM_HUB"
    },
    onOpenHibyMseb = {
        nav.editorTurn++
        nav.settingsSubScreen = "reference:MSEB$REFERENCE_FROM_HUB"
    },
)
