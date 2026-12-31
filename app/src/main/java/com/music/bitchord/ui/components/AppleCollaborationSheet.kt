package com.music.bitchord.ui.components

import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import com.music.bitchord.ui.openOutside
import com.music.bitchord.ui.uiText
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.music.bitchord.ui.AppleCollaborationUi

/**
 * Apple Music playlist collaboration.
 *
 * The status is real — read from Apple with the account's own tokens — and so
 * is enabling it. The one thing the addon cannot do is accept Apple's
 * collaboration terms on the account's behalf: Apple requires its own signed
 * client for that. Until the account owner has done it once in Apple Music,
 * the sheet says so and offers a check-again, rather than pretending a toggle
 * worked.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppleCollaborationSheet(
    state: AppleCollaborationUi,
    onDismiss: () -> Unit,
    onCheckAgain: () -> Unit,
    onEnable: (openInvitation: Boolean) -> Unit,
) {
    val context = LocalContext.current
    var openInvitation by remember(state.playlistId) { mutableStateOf(true) }

    GlassPopup(onDismissRequest = onDismiss) {
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = PAGE_GUTTER)
                .padding(bottom = 28.dp),
        ) {
            Text(
                text = uiText("Collaborate"),
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
            )
            val playlist = state.status?.playlist
            val profile = state.status?.profile
            val subtitle = listOfNotNull(
                profile?.handle?.takeIf { it.isNotBlank() }?.let { "@$it" },
                playlist?.title?.takeIf { it.isNotBlank() },
            ).joinToString("  ·  ")
            if (subtitle.isNotBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
            Spacer(Modifier.height(16.dp))

            when {
                state.status == null && state.checking -> LoadingLine(uiText("Checking collaboration…"))

                state.status == null -> {
                    ErrorBanner(
                        state.error ?: uiText("Apple Music did not answer."),
                    )
                    Spacer(Modifier.height(12.dp))
                    // Under each other where long words leave no room beside each other.
                    androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = onCheckAgain) { Text(uiText("Check again")) }
                        TextButton(onClick = onDismiss) { Text(uiText("Close")) }
                    }
                }

                else -> {
                    val status = state.status
                    state.error?.let {
                        ErrorBanner(it)
                        Spacer(Modifier.height(12.dp))
                    }
                    if (state.checking) {
                        LinearProgressIndicator(Modifier.fillMaxWidth())
                        Spacer(Modifier.height(12.dp))
                    }
                    // A 409 from enabling says the same thing the profile read
                    // does. Treating the message as the gate as well means the
                    // account that lost the privilege between the read and the
                    // write still gets the instruction, not a dead button.
                    val needsFriends = status.needsAppleFriends ||
                        state.error?.contains("Apple Music Friends", ignoreCase = true) == true
                    when {
                        status.playlist.hasCollaboration -> Enabled(
                            invitationURL = status.playlist.invitationURL,
                            onShare = { url ->
                                shareInvitation(context, url, status.playlist.title)
                            },
                        )

                        needsFriends -> FriendsGate(
                            profileURL = status.profile.url,
                            busy = state.busy,
                            onCheckAgain = onCheckAgain,
                        )

                        !status.canCollaborate -> Text(
                            text = uiText("Collaboration works only on your own playlists that you can edit."),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )

                        else -> Enable(
                            openInvitation = openInvitation,
                            onOpenInvitationChange = { openInvitation = it },
                            approvalRequired = status.playlist.approvalRequired,
                            enabling = state.enabling,
                            onEnable = { onEnable(openInvitation) },
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                    TextButton(
                        onClick = onDismiss,
                        modifier = Modifier.align(Alignment.End),
                    ) { Text(uiText("Close")) }
                }
            }
        }
    }
}

@Composable
private fun LoadingLine(message: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
        Spacer(Modifier.width(12.dp))
        Text(
            text = message,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun ErrorBanner(message: String) {
    Surface(
        color = MaterialTheme.colorScheme.errorContainer,
        shape = RoundedCornerShape(12.dp),
    ) {
        Text(
            text = message,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onErrorContainer,
            modifier = Modifier.padding(12.dp),
        )
    }
}

@Composable
private fun FriendsGate(
    profileURL: String?,
    busy: Boolean,
    onCheckAgain: () -> Unit,
) {
    val context = LocalContext.current
    Text(
        text = uiText("Apple Music Friends is off for this account."),
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.SemiBold,
    )
    Spacer(Modifier.height(6.dp))
    Text(
        text = uiText("Apple asks you to accept its terms once in its own app. Open Apple Music, accept them, then come back and check again."),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Spacer(Modifier.height(16.dp))
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Button(
            onClick = {
                openLink(context, profileURL?.takeIf { it.isNotBlank() } ?: APPLE_MUSIC)
            },
        ) { Text(uiText("Open Apple Music")) }
        OutlinedButton(onClick = onCheckAgain, enabled = !busy) { Text(uiText("Check again")) }
    }
}

@Composable
private fun Enabled(
    invitationURL: String?,
    onShare: (String) -> Unit,
) {
    Text(
        text = uiText("Collaboration is on."),
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.SemiBold,
    )
    Spacer(Modifier.height(6.dp))
    Text(
        text = uiText("The people you invited can add songs to this playlist."),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Spacer(Modifier.height(16.dp))
    if (invitationURL.isNullOrBlank()) {
        Text(
            text = uiText("There is no invitation link here. Open Apple Music to invite people or to see who has joined."),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    } else {
        Text(
            text = uiText("Invitation link"),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(4.dp))
        SelectionContainer {
            Text(
                text = invitationURL,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
        Spacer(Modifier.height(12.dp))
        Button(onClick = { onShare(invitationURL) }) { Text(uiText("Share invitation")) }
    }
}

@Composable
private fun Enable(
    openInvitation: Boolean,
    onOpenInvitationChange: (Boolean) -> Unit,
    approvalRequired: Boolean,
    enabling: Boolean,
    onEnable: () -> Unit,
) {
    Text(
        text = uiText("Let other people add songs to this playlist."),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Spacer(Modifier.height(12.dp))
    Row(
        modifier = Modifier
            .fillMaxWidth()
            // One switch for a screen reader, named by its row.
            .toggleable(openInvitation, enabled = !enabling, role = androidx.compose.ui.semantics.Role.Switch, onValueChange = onOpenInvitationChange)
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                text = uiText("Anyone with the link can join"),
                style = MaterialTheme.typography.bodyLarge,
            )
            Text(
                text = if (openInvitation) {
                    uiText("The invitation link works for anyone you send it to.")
                } else {
                    uiText("Only people you invite from Apple Music can join.")
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.width(12.dp))
        Switch(
            checked = openInvitation,
            onCheckedChange = null,
            enabled = !enabling,
        )
    }
    if (approvalRequired) {
        Text(
            text = uiText("You will approve each collaborator before they can add songs."),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 4.dp),
        )
    }
    Spacer(Modifier.height(16.dp))
    Row(verticalAlignment = Alignment.CenterVertically) {
        Button(onClick = onEnable, enabled = !enabling) {
            Text(if (enabling) uiText("Turning on…") else uiText("Turn on collaboration"))
        }
        if (enabling) {
            Spacer(Modifier.width(12.dp))
            CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
        }
    }
}

private const val APPLE_MUSIC = "https://music.apple.com"

private fun openLink(context: Context, url: String) = context.openOutside(url)

private fun shareInvitation(context: Context, url: String, title: String) {
    val send = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_SUBJECT, title)
        putExtra(Intent.EXTRA_TEXT, url)
    }
    runCatching {
        context.startActivity(Intent.createChooser(send, uiText(context, "Share invitation")))
    }
}
