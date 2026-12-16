package com.music.bitchord.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.music.bitchord.R
import com.music.bitchord.data.apple.AppleManifestLocator
import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.data.settings.ProviderCombination
import com.music.bitchord.ui.components.ActionRow
import com.music.bitchord.ui.components.ActionRowStyle
import com.music.bitchord.ui.components.GlassActionMenu
import com.music.bitchord.ui.components.LocalActionRowStyle
import com.music.bitchord.ui.components.topBarHeight
import com.music.bitchord.ui.components.topWindowInset
import dev.chrisbanes.haze.HazeState
import kotlinx.coroutines.launch

/**
 * The menu behind the three dots at the top of every page, in the glass a held
 * playlist's menu is made of and over the same blurred page: Settings and
 * Providers. Providers turns the same glass into the four combinations, which
 * used to come up in a sheet of their own from the bottom (2026-12-15, user).
 *
 * [button] is where the three dots are; null when something else asked for the
 * combinations, and the menu hangs from the same corner all the same.
 */
@Composable
internal fun MoreMenu(
    button: IntRect?,
    providers: Boolean,
    hazeState: HazeState,
    onSettings: () -> Unit,
    onProviders: () -> Unit,
    /** Opens Sources, where an addon is added. */
    onAddAddon: () -> Unit,
    onDismiss: () -> Unit,
) {
    val density = LocalDensity.current
    val top = topWindowInset()
    val bottom = topBarHeight()
    val windowWidth = LocalWindowInfo.current.containerSize.width
    val anchor = button ?: with(density) {
        IntRect(windowWidth - 60.dp.roundToPx(), top.roundToPx(), windowWidth - 12.dp.roundToPx(), bottom.roundToPx())
    }
    GlassActionMenu(
        anchor = anchor,
        onDismiss = onDismiss,
        menuWidth = if (providers) 300.dp else 230.dp,
        blurBehind = hazeState,
    ) {
        if (providers) {
            ProviderCombinationRows(onAddAddon, onDismiss)
        } else {
            CompositionLocalProvider(LocalActionRowStyle provides ActionRowStyle.Menu) {
                ActionRow(Icons.Rounded.Settings, stringResource(R.string.settings), onClick = onSettings)
                ActionRow(Icons.Rounded.Tune, stringResource(R.string.settings_category_provider), onClick = onProviders)
            }
        }
    }
}

/** The four combinations, the one in use ticked; choosing another restarts the app into it. */
@Composable
private fun ProviderCombinationRows(onAddAddon: () -> Unit, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val axes by AppSettings.providerAxes.collectAsStateWithLifecycle()
    val current = ProviderCombination.of(axes)
    val appleAccess by AppleManifestLocator.access.collectAsStateWithLifecycle()
    val appleAvailable = appleAccess != AppleManifestLocator.Access.NONE
    val scope = rememberCoroutineScope()
    Column(Modifier.verticalScroll(rememberScrollState())) {
        ProviderCombination.entries.forEach { option ->
            val available = !option.usesApple || appleAvailable
            Row(
                Modifier
                    .fillMaxWidth()
                    // A locked one does nothing itself: only its note's link and
                    // its Add addon button do (2026-12-16, user).
                    .clickable(enabled = available) {
                        when {
                            option == current -> onDismiss()
                            // Stays open if the server refuses: the row then
                            // says what is missing.
                            else -> scope.launch {
                                applyProviderCombination(context, option)
                                if (AppSettings.providerCombination == option) onDismiss()
                            }
                        }
                    }
                    .heightIn(min = 46.dp)
                    .padding(horizontal = 18.dp, vertical = 11.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = option.localizedLabel(),
                            style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = if (available) 1f else 0.45f),
                            modifier = Modifier.weight(1f),
                        )
                        if (!available) {
                            Spacer(Modifier.width(10.dp))
                            AddAddonButton(onAddAddon)
                        }
                    }
                    if (!available) AppleAddonNeededNote(Modifier.padding(top = 3.dp))
                }
                if (option == current) {
                    Spacer(Modifier.width(12.dp))
                    Icon(
                        Icons.Rounded.Check,
                        contentDescription = stringResource(R.string.selected),
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }
    }
}
