package com.music.bitchord.ui.screens

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.dp
import com.music.bitchord.R
import com.music.bitchord.ui.components.ActionRow
import com.music.bitchord.ui.components.ActionRowStyle
import com.music.bitchord.ui.components.GlassActionMenu
import com.music.bitchord.ui.components.LocalActionRowStyle
import com.music.bitchord.ui.components.topBarHeight
import com.music.bitchord.ui.components.topWindowInset

/**
 * The menu behind the profile button at the top of every page: Settings and
 * Accounts. Providers is replaced by Accounts (2026-12-18, user) now that the
 * app has one Apple Music look and library.
 *
 * [button] is where the profile button is; [anchor] falls back to the same
 * top-right corner when something else asked for the menu.
 */
@Composable
internal fun MoreMenu(
    button: IntRect?,
    onSettings: () -> Unit,
    onAccounts: () -> Unit,
    onDismiss: () -> Unit,
) {
    val density = LocalDensity.current
    val top = topWindowInset()
    val bottom = topBarHeight()
    val windowWidth = LocalWindowInfo.current.containerSize.width
    val anchor = button ?: with(density) {
        IntRect(
            windowWidth - 60.dp.roundToPx(),
            top.roundToPx(),
            windowWidth - 12.dp.roundToPx(),
            bottom.roundToPx(),
        )
    }
    GlassActionMenu(
        anchor = anchor,
        onDismiss = onDismiss,
        menuWidth = 230.dp,
        overPage = true,
    ) {
        CompositionLocalProvider(LocalActionRowStyle provides ActionRowStyle.Menu) {
            ActionRow(Icons.Rounded.Settings, stringResource(R.string.settings), onClick = onSettings)
            ActionRow(Icons.Rounded.Person, stringResource(R.string.accounts), onClick = onAccounts)
        }
    }
}
