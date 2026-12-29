package com.music.bitchord.ui.screens

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.text.format.DateUtils
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.ui.res.painterResource
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.Email
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.Lightbulb
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import com.music.bitchord.words.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.music.bitchord.R
import com.music.bitchord.data.settings.AppIcon
import com.music.bitchord.auth.AppAuth
import com.music.bitchord.data.CrashLog
import com.music.bitchord.data.support.HelpTopic
import com.music.bitchord.data.support.HelpTopics
import com.music.bitchord.data.support.InboxMessage
import com.music.bitchord.data.support.SupportInbox
import com.music.bitchord.words.word
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The support pages' keys in `nav.settingsSubScreen`. Each carries the page it
 * was opened from after the colon, which is where Back returns to.
 */
internal object SupportPages {
    const val CONTACT = "support:"
    const val MESSAGE = "support_message:"
    const val HELP = "support_help:"
    const val FROM_SETTINGS = "settings"
    const val FROM_ACCOUNTS = "accounts"
    const val FROM_DASHBOARD = "addon_dashboard"
    /** Settings' own "Messages": back goes to Settings, not to a page nobody opened. */
    const val FROM_TOP = "top"

    fun isSupport(sub: String?): Boolean =
        sub != null && (sub.startsWith(CONTACT) || sub.startsWith(MESSAGE) || sub.startsWith(HELP))

    /** The inbox, opened from the contact page [sub]. */
    fun messageFrom(sub: String?): String = MESSAGE + sub?.substringAfter(':').orEmpty()

    /** Common fixes and FAQs, opened from the contact page [sub]. */
    fun helpFrom(sub: String?): String = HELP + sub?.substringAfter(':').orEmpty()

    /** What Back shows after [sub]; null is the Settings or Accounts page itself. */
    fun back(sub: String?): String? = when {
        sub == MESSAGE + FROM_TOP -> null
        sub?.startsWith(MESSAGE) == true || sub?.startsWith(HELP) == true -> CONTACT + sub.substringAfter(':')
        sub == CONTACT + FROM_DASHBOARD -> FROM_DASHBOARD
        else -> null
    }
}

private const val DISCORD_INVITE = "discord.gg/A2y4cAX6zK"
private const val SUPPORT_EMAIL = "appleaddon.utility@gmail.com"
private const val MESSAGE_LIMIT = 2000
private const val DRAFT_PREFS = "support"
private const val DRAFT_KEY = "draft"
private const val INBOX_REFRESH_MS = 15_000L

private fun Context.open(intent: Intent) {
    try {
        startActivity(intent)
    } catch (_: ActivityNotFoundException) {
        Toast.makeText(this, this.word(R.string.couldnt_open_link), Toast.LENGTH_SHORT).show()
    }
}

/** "Contact me", at the foot of Accounts and of the addon dashboard. */
@Composable
internal fun ContactMeButton(onClick: () -> Unit, modifier: Modifier = Modifier) {
    TextButton(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        modifier = modifier.fillMaxWidth().heightIn(min = 48.dp),
    ) { Text(stringResource(R.string.contact_me)) }
}

/** How many of our messages are waiting, as a small round count; nothing when none. */
@Composable
internal fun UnreadCount(count: Int) {
    if (count <= 0) return
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .heightIn(min = 22.dp)
            .widthIn(min = 22.dp)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.primary)
            .padding(horizontal = 6.dp),
    ) {
        Text(
            text = if (count > 99) "99+" else count.toString(),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onPrimary,
        )
    }
}

/** Fixes, the inbox and the ways to reach us: the one page Settings, Accounts and the dashboard all open. */
@Composable
internal fun SupportScreen(contentPadding: PaddingValues, onWriteMessage: () -> Unit, onOpenHelp: () -> Unit) {
    val context = LocalContext.current
    val session by AppAuth.session.collectAsState()
    val unread by SupportInbox.unread.collectAsState()
    LaunchedEffect(session?.subject) { if (session != null) SupportInbox.load() }
    SupportPage(stringResource(R.string.support_and_help), contentPadding) {
        SettingsGroup {
            SettingsRow(
                icon = Icons.Rounded.Lightbulb,
                title = stringResource(R.string.help_title),
                subtitle = stringResource(R.string.help_summary),
                onClick = onOpenHelp,
                trailing = { Chevron() },
            )
            RowDivider()
            SettingsRow(
                icon = ImageVector.vectorResource(R.drawable.ic_discord),
                title = stringResource(R.string.contact_via_discord),
                subtitle = DISCORD_INVITE,
                onClick = { context.open(Intent(Intent.ACTION_VIEW, Uri.parse("https://$DISCORD_INVITE"))) },
                trailing = { Chevron() },
            )
            RowDivider()
            SettingsRow(
                icon = Icons.Rounded.Email,
                title = stringResource(R.string.contact_via_gmail),
                subtitle = SUPPORT_EMAIL,
                onClick = { context.open(Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:$SUPPORT_EMAIL"))) },
                trailing = { Chevron() },
            )
            RowDivider()
            SettingsRow(
                icon = Icons.Rounded.Forum,
                title = stringResource(R.string.contact_directly),
                subtitle = stringResource(R.string.contact_directly_summary),
                onClick = onWriteMessage,
                trailing = {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        UnreadCount(unread)
                        Chevron()
                    }
                },
            )
            // Only after a crash, and only sent when tapped.
            val scope = rememberCoroutineScope()
            var crash by remember { mutableStateOf<String?>(null) }
            var sending by remember { mutableStateOf(false) }
            LaunchedEffect(Unit) { crash = withContext(Dispatchers.IO) { CrashLog.latestToSend(context) } }
            crash?.let { report ->
                RowDivider()
                SettingsRow(
                    icon = Icons.Rounded.BugReport,
                    title = stringResource(R.string.support_crash_send),
                    subtitle = stringResource(R.string.support_crash_summary),
                    onClick = {
                        if (!sending) {
                            sending = true
                            scope.launch {
                                val sent = SupportInbox.send(report, crash = true)
                                if (sent) {
                                    withContext(Dispatchers.IO) { CrashLog.clear(context) }
                                    crash = null
                                }
                                sending = false
                                Toast.makeText(
                                    context,
                                    if (sent) R.string.support_crash_sent else R.string.support_message_failed,
                                    Toast.LENGTH_LONG,
                                ).show()
                            }
                        }
                    },
                    trailing = { Chevron() },
                )
            }
        }
    }
}

/**
 * Your inbox: one conversation with us, the member's messages on the right and
 * ours on the left. What the member sends is final. The draft outlives the page.
 */
@Composable
internal fun SupportMessageScreen(contentPadding: PaddingValues) {
    val context = LocalContext.current
    val prefs = remember(context) { context.getSharedPreferences(DRAFT_PREFS, Context.MODE_PRIVATE) }
    var draft by remember { mutableStateOf(prefs.getString(DRAFT_KEY, "").orEmpty()) }
    val session by AppAuth.session.collectAsState()
    val scope = rememberCoroutineScope()
    var sending by remember { mutableStateOf(false) }
    var messages by remember { mutableStateOf<List<InboxMessage>?>(null) }
    var loadFailed by remember { mutableStateOf(false) }
    val list = rememberLazyListState()
    suspend fun refresh() {
        val found = SupportInbox.load()
        loadFailed = found == null
        if (found != null) {
            val grew = found.size != messages?.size
            messages = found
            if (grew && found.isNotEmpty()) list.animateScrollToItem(found.size - 1)
            if (SupportInbox.unread.value > 0) SupportInbox.seen()
        }
    }
    LaunchedEffect(session?.subject) {
        messages = null
        loadFailed = false
        // Our answers arrive while the page is open.
        while (session != null && isActive) {
            refresh()
            delay(INBOX_REFRESH_MS)
        }
    }
    // The keyboard takes the room the player and the bar left below the page.
    val keyboard = WindowInsets.ime.asPaddingValues().calculateBottomPadding()
    val bottom = maxOf(contentPadding.calculateBottomPadding(), keyboard)
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(
                top = contentPadding.calculateTopPadding(), bottom = bottom,
                start = contentPadding.calculateLeftPadding(androidx.compose.ui.unit.LayoutDirection.Ltr),
                end = contentPadding.calculateRightPadding(androidx.compose.ui.unit.LayoutDirection.Ltr),
            ),
    ) {
        com.music.bitchord.ui.components.PageTitle(stringResource(R.string.messages))
        val shown = messages
        Box(Modifier.weight(1f).fillMaxWidth()) {
            if (shown.isNullOrEmpty()) {
                Text(
                    text = when {
                        session == null -> stringResource(R.string.support_message_sign_in)
                        loadFailed -> stringResource(R.string.support_messages_failed)
                        shown == null -> "\u2026"
                        else -> stringResource(R.string.support_inbox_empty)
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.align(Alignment.Center).padding(32.dp),
                )
            } else {
                LazyColumn(
                    state = list,
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    itemsIndexed(shown, key = { _, m -> (if (m.fromMe) "m" else "o") + m.id }) { index, message ->
                        val before = shown.getOrNull(index - 1)
                        if (before == null || !sameDay(before.sentAt, message.sentAt)) {
                            DayChip(message.sentAt)
                        }
                        Bubble(message)
                    }
                }
            }
        }
        Row(
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 6.dp, bottom = 10.dp),
        ) {
            OutlinedTextField(
                value = draft,
                onValueChange = {
                    draft = it.take(MESSAGE_LIMIT)
                    prefs.edit().putString(DRAFT_KEY, draft).apply()
                },
                placeholder = { Text(stringResource(R.string.support_message_hint)) },
                minLines = 1,
                maxLines = 5,
                shape = RoundedCornerShape(24.dp),
                modifier = Modifier.weight(1f),
            )
            FilledIconButton(
                onClick = {
                    if (session == null) {
                        Toast.makeText(context, context.word(R.string.support_message_sign_in), Toast.LENGTH_LONG).show()
                        return@FilledIconButton
                    }
                    val text = draft.trim()
                    sending = true
                    scope.launch {
                        val sent = SupportInbox.send(text)
                        if (sent) {
                            // The draft goes only once the server has the message.
                            if (draft.trim() == text) {
                                draft = ""
                                prefs.edit().remove(DRAFT_KEY).apply()
                            }
                            refresh()
                        } else {
                            Toast.makeText(context, context.word(R.string.support_message_failed), Toast.LENGTH_LONG).show()
                        }
                        sending = false
                    }
                },
                enabled = draft.isNotBlank() && !sending,
                modifier = Modifier.size(52.dp),
            ) {
                Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = stringResource(R.string.support_message_send))
            }
        }
    }
}

private fun sameDay(a: Long, b: Long): Boolean {
    val day = 86_400_000L
    val offset = java.util.TimeZone.getDefault().getOffset(a)
    return (a + offset) / day == (b + java.util.TimeZone.getDefault().getOffset(b)) / day
}

@Composable
private fun DayChip(at: Long) {
    val context = LocalContext.current
    Text(
        text = DateUtils.formatDateTime(
            context, at,
            DateUtils.FORMAT_SHOW_WEEKDAY or DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_NO_YEAR,
        ),
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth().padding(top = 14.dp, bottom = 10.dp),
    )
}

/** The member's on the right, ours on the left beside our picture, like any chat. */
@Composable
private fun Bubble(message: InboxMessage) {
    val mine = message.fromMe
    Row(
        horizontalArrangement = if (mine) Arrangement.End else Arrangement.Start,
        verticalAlignment = Alignment.Bottom,
        modifier = Modifier.fillMaxWidth(),
    ) {
        if (!mine) {
            AppIconPicture(
                AppIcon.BLACK_RED,
                CircleShape,
                Modifier.size(30.dp),
                contentDescription = stringResource(R.string.app_name),
            )
            Spacer(Modifier.width(8.dp))
        }
        Column(
            horizontalAlignment = if (mine) Alignment.End else Alignment.Start,
            modifier = Modifier.weight(1f, fill = false).widthIn(max = 290.dp),
        ) {
            Text(
                text = message.text,
                style = MaterialTheme.typography.bodyLarge,
                color = if (mine) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                modifier = Modifier
                    .clip(RoundedCornerShape(22.dp))
                    .background(if (mine) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHigh)
                    .padding(horizontal = 16.dp, vertical = 11.dp),
            )
            if (message.editedAt > 0) {
                Text(
                    text = stringResource(R.string.support_inbox_edited),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 2.dp),
                )
            }
        }
        if (mine) Spacer(Modifier.width(4.dp))
    }
}

/** Common fixes and FAQs, written on the server and kept for offline use. */
@Composable
internal fun HelpScreen(contentPadding: PaddingValues) {
    val context = LocalContext.current
    var topics by remember { mutableStateOf(HelpTopics.saved(context)) }
    var offline by remember { mutableStateOf(false) }
    var loaded by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        val fresh = HelpTopics.refresh(context)
        if (fresh != null) topics = fresh
        offline = fresh == null
        loaded = true
    }
    SupportPage(stringResource(R.string.help_title), contentPadding) {
        val shown = topics
        if (offline && shown != null) {
            Text(
                text = stringResource(R.string.help_offline),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
            )
        }
        if (shown.isNullOrEmpty() && !loaded) {
            CircularProgressIndicator(
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                strokeWidth = 2.dp,
                modifier = Modifier.padding(20.dp).size(22.dp),
            )
        } else if (shown.isNullOrEmpty()) {
            Text(
                text = when {
                    shown == null -> stringResource(R.string.addon_offline)
                    else -> stringResource(R.string.help_empty)
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(20.dp),
            )
        } else {
            SettingsGroup {
                shown.forEachIndexed { index, topic ->
                    if (index > 0) RowDivider()
                    HelpRow(topic)
                }
            }
        }
    }
}

@Composable
private fun HelpRow(topic: HelpTopic) {
    var open by rememberSaveable(topic.id) { mutableStateOf(false) }
    val turn by animateFloatAsState(if (open) 180f else 0f, label = "help")
    Column(
        Modifier
            .fillMaxWidth()
            .clickable { open = !open }
            .padding(horizontal = 16.dp, vertical = 14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = topic.title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
            )
            Icon(
                Icons.Rounded.ExpandMore,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.rotate(turn),
            )
        }
        AnimatedVisibility(open) {
            Text(
                text = topic.text,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 8.dp),
            )
        }
    }
}

@Composable
private fun SupportPage(title: String, contentPadding: PaddingValues, content: @Composable () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .verticalScroll(rememberScrollState())
            .padding(contentPadding),
    ) {
        com.music.bitchord.ui.components.PageTitle(title)
        content()
        Spacer(Modifier.height(24.dp))
    }
}
