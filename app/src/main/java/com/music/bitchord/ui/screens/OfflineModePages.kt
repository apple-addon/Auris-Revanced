package com.music.bitchord.ui.screens

import com.music.bitchord.ui.components.besideMenuButton
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import com.music.bitchord.words.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.music.bitchord.R
import com.music.bitchord.ui.components.AlertAction
import com.music.bitchord.ui.components.AlertRule
import com.music.bitchord.ui.components.AlertScaffold
import com.music.bitchord.ui.components.AppleLargeTitle
import dev.chrisbanes.haze.HazeState

/**
 * Home, New, Radio and Search's genres while offline mode is on: nothing on
 * them can work, so they say why and offer the way out (user, 2026-12-19).
 */
@Composable
fun OfflineModePage(title: String, contentPadding: PaddingValues, onTurnOff: () -> Unit) {
    Box(Modifier.fillMaxSize().padding(contentPadding)) {
        AppleLargeTitle(title = title, modifier = Modifier.besideMenuButton(), topPadding = 0.dp)
        Column(
            modifier = Modifier.align(Alignment.Center).fillMaxWidth().padding(horizontal = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Icon(
                Icons.Rounded.CloudOff,
                contentDescription = null,
                modifier = Modifier.size(44.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                stringResource(R.string.offline_page_message),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onBackground,
                textAlign = TextAlign.Center,
            )
            Button(onClick = onTurnOff) {
                Text(stringResource(R.string.offline_page_turn_off), fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

/** Offline mode was asked off with no network to go back to. */
@Composable
fun OfflineConnectFirstAlert(hazeState: HazeState, onDismiss: () -> Unit) {
    androidx.activity.compose.BackHandler(onBack = onDismiss)
    // Pop-ups never dim the page behind them.
    AlertScaffold(hazeState = hazeState, onDismiss = onDismiss, scrim = Color.Transparent) {
        Text(
            stringResource(R.string.offline_connect_first),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 22.dp),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
        )
        AlertRule()
        AlertAction(label = stringResource(R.string.got_it), emphasised = true, onClick = onDismiss)
    }
}
