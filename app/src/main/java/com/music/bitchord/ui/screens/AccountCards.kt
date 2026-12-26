package com.music.bitchord.ui.screens

import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.music.bitchord.data.account.Devices
import com.music.bitchord.data.account.SavedThings
import com.music.bitchord.ui.components.Switch
import com.music.bitchord.ui.components.lastUsed
import com.music.bitchord.ui.uiText
import kotlinx.coroutines.launch

/** The phones the account is used on, each with a way to take it off. */
@Composable
internal fun DevicesCard(state: Devices.State = Devices.state.collectAsStateWithLifecycle().value) {
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) { Devices.refresh() }
    // Nothing is known without an answer: no empty card.
    if (state.list.isEmpty()) return
    // Asked twice, as everywhere: the other phone is signed out at once.
    var sure by remember { mutableStateOf<String?>(null) }
    DashboardCard {
        CardTitle(
            uiText("Your devices"),
            uiText("%1\$s of %2\$s in use. Your account plays on one of them at a time.", state.list.size, state.limit),
        )
        state.list.sortedByDescending { it.here }.forEach { device ->
            Row(Modifier.fillMaxWidth().padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(device.name.ifBlank { uiText("Another player") }, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onBackground)
                    lastUsed(device).takeIf { it.isNotBlank() }?.let {
                        Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    // A player without the app has only the link: it is out until it asks again.
                    if (sure == device.id && device.name.isBlank()) {
                        Text(
                            uiText("It comes back when it plays again and a place is free. To shut it out for good, make a new link as well."),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                if (!device.here) {
                    TextButton(onClick = { if (sure == device.id) scope.launch { Devices.remove(device); sure = null } else sure = device.id }) {
                        Text(
                            if (sure == device.id) uiText("Tap again") else uiText("Remove"),
                            color = MaterialTheme.colorScheme.error,
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                }
            }
        }
    }
}

/** What follows the account to every phone, and when that was last done. */
@Composable
internal fun SavedThingsCard(status: SavedThings.Status = SavedThings.status.collectAsStateWithLifecycle().value) {
    val scope = rememberCoroutineScope()
    var sure by remember { mutableStateOf(false) }
    var said by remember { mutableStateOf<String?>(null) }
    DashboardCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).padding(end = 12.dp)) {
                CardTitle(
                    uiText("Your things on every phone"),
                    uiText("Playlists made in the app, favourites, pins, saved videos and stations, presets, settings and listening history."),
                )
            }
            val name = uiText("Your things on every phone")
            Switch(
                checked = status.on,
                onCheckedChange = { SavedThings.turn(it); said = null; sure = false },
                modifier = Modifier.semantics { contentDescription = name },
            )
        }
        Spacer(Modifier.height(10.dp))
        val state = when {
            said != null -> said.orEmpty()
            !status.on -> uiText("Off: nothing is saved with your account any more.")
            status.busy -> uiText("Saving…")
            status.failed -> uiText("Not saved yet. It is tried again by itself.")
            status.lastAt == 0L -> uiText("Not saved yet.")
            else -> com.music.bitchord.ui.timeAgo(java.time.Instant.ofEpochMilli(status.lastAt), LocalConfiguration.current.locales[0])
                ?.let { uiText("Saved %1\$s", it) } ?: uiText("Saved just now")
        }
        Text(state, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onBackground)
        if (status.on && status.lastAt != 0L) {
            Text(
                if (sure) uiText("Tap again to delete it on the server") else uiText("Delete what is saved on the server"),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.fillMaxWidth().clickable(role = androidx.compose.ui.semantics.Role.Button) {
                    if (!sure) sure = true else scope.launch {
                        val done = SavedThings.forgetOnServer()
                        sure = false
                        said = com.music.bitchord.ui.appText(if (done) "Deleted on the server. Everything is still on this phone." else "That did not work. Check your connection and try again.")
                    }
                }.padding(top = 14.dp, bottom = 6.dp),
            )
        }
    }
}

@Composable
private fun CardTitle(title: String, text: String) {
    Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onBackground)
    Spacer(Modifier.height(2.dp))
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}
