package com.music.bitchord.ui.components

import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.MutableStateFlow
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.clickable
import com.music.bitchord.data.account.TurnQuestion
import com.music.bitchord.data.account.TurnKeeper
import com.music.bitchord.data.account.Turn
import com.music.bitchord.data.account.PlayingDevice
import kotlinx.coroutines.delay
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.music.bitchord.data.account.AccountDevice
import com.music.bitchord.data.account.Devices
import com.music.bitchord.data.account.Refusal
import com.music.bitchord.data.account.Refusals
import com.music.bitchord.data.account.SavedThings
import com.music.bitchord.ui.appText
import com.music.bitchord.ui.uiText
import dev.chrisbanes.haze.HazeState
import kotlinx.coroutines.launch

/** What the account asks the listener, one thing at a time, over whatever page is open. */
@Composable
internal fun AccountQuestions(hazeState: HazeState, onPlay: () -> Unit, onSupport: () -> Unit) {
    val refusal by Refusals.open.collectAsStateWithLifecycle()
    val turn by Turn.question.collectAsStateWithLifecycle()
    val devices by Devices.state.collectAsStateWithLifecycle()
    val saved by SavedThings.status.collectAsStateWithLifecycle()
    val overVideo by VideoWindows.open.collectAsStateWithLifecycle()
    val quiet = turn
    when {
        // A video's own window lies over this one and asks by itself.
        quiet != null && overVideo > 0 -> Unit
        // The video goes on where it is on screen; everything else through the music's own play.
        quiet != null -> TurnAsked(hazeState, quiet) { if (Turn.last != TurnKeeper.Source.VIDEO || !VideoSession.goOn()) onPlay() }
        refusal == Refusal.STOPPED -> StoppedAlert(hazeState, onSupport)
        devices.tooMany -> TooManyDevicesAlert(hazeState, devices)
        saved.foreign > 0 -> ForeignThingsAlert(hazeState, saved.foreign)
    }
}

/** The question for [quiet]. [goOn] starts here what was refused or stopped, once room is made for it. */
@Composable
private fun TurnAsked(hazeState: HazeState, quiet: TurnQuestion, goOn: () -> Unit) {
    when (quiet) {
        is TurnQuestion.Full -> ThreePlayingAlert(hazeState, quiet.playing, listed = quiet.again) { device ->
            Turn.playInstead(TurnKeeper.Instead.Device(device.id))
            goOn()
        }
        TurnQuestion.Elsewhere -> ElsewhereAlert(hazeState, maySwitch = Turn.isKnown) {
            Turn.playInstead(TurnKeeper.Instead.OtherPlace)
            goOn()
        }
        else -> StoppedForAlert(hazeState, quiet)
    }
}

/** Whether it is quiet here because of the account's other devices, and the listener is being asked about it. */
@Composable
internal fun turnAsked(): Boolean = Turn.question.collectAsStateWithLifecycle().value != null

/** How many windows of a video lie over the app's own one. */
internal object VideoWindows {
    private val _open = MutableStateFlow(0)
    val open: StateFlow<Int> = _open.asStateFlow()

    fun opened() = _open.update { it + 1 }
    fun closed() = _open.update { (it - 1).coerceAtLeast(0) }
}

/**
 * The same question inside a video's own window, which lies over the app's: a fourth device saw only a
 * black page with the sentence, and no way to the list (2026-12-26). Goes on with the video that is
 * there, or loads the one that was refused again ([onAgain]). Put away before any video came,
 * nothing is left to look at and the window closes ([onClose]).
 */
@Composable
internal fun VideoTurnAsked(onAgain: () -> Unit, onClose: () -> Unit) {
    DisposableEffect(Unit) {
        VideoWindows.opened()
        onDispose(VideoWindows::closed)
    }
    val turn by Turn.question.collectAsStateWithLifecycle()
    var asked by remember { mutableStateOf(false) }
    var chosen by remember { mutableStateOf(false) }
    val close by rememberUpdatedState(onClose)
    LaunchedEffect(turn != null) {
        if (turn != null) {
            asked = true
        } else if (asked) {
            if (!chosen && VideoSession.active.value == null) close()
            asked = false
            chosen = false
        }
    }
    val quiet = turn ?: return
    // No page to blur in here: a plain card, or the picture would shine through the words.
    CompositionLocalProvider(LocalPlainAlerts provides true) {
        TurnAsked(remember { HazeState() }, quiet) {
            chosen = true
            if (!VideoSession.goOn()) onAgain()
        }
    }
}

/** Why it is quiet here, in one sentence. */
internal fun wordsOf(why: TurnQuestion): String = when (why) {
    is TurnQuestion.Full -> appText("Three devices are playing on your network")
    is TurnQuestion.Over ->
        if (why.by.isEmpty()) appText("Another device is playing now") else appText("%1\$s is playing now", why.by)
    TurnQuestion.Elsewhere -> appText("Another device is playing")
    TurnQuestion.Moved -> appText("The song started playing on another device")
}

/**
 * Three devices play already. Under it the way to the list of them, where each can be stopped for
 * this one, which then goes on at once. [listed]: the one just chosen had stopped by itself, so the
 * list comes straight away.
 */
@Composable
internal fun ThreePlayingAlert(
    hazeState: HazeState,
    playing: List<PlayingDevice>,
    listed: Boolean = false,
    onStop: (PlayingDevice) -> Unit,
) {
    var open by remember { mutableStateOf(listed) }
    // Without a number of its own, on a link that was pasted in, a phone is not told who the three are.
    if (playing.isEmpty() && !open) {
        Question(
            hazeState = hazeState,
            title = uiText("Three devices are playing on your network"),
            body = "",
            onDismiss = Turn::putAway,
            actions = listOf(Choice(uiText("OK"), onClick = Turn::putAway)),
        )
        return
    }
    if (!open) {
        Question(
            hazeState = hazeState,
            title = uiText("Three devices are playing on your network"),
            body = "",
            onDismiss = Turn::putAway,
            actions = listOf(
                Choice(uiText("Show devices")) { open = true },
                Choice(uiText("Not now"), onClick = Turn::putAway),
            ),
        )
        return
    }
    // Somebody may stop by themselves, or begin, while the list is looked at.
    LaunchedEffect(Unit) {
        while (true) {
            Turn.look()
            delay(3_000)
        }
    }
    com.music.bitchord.ui.player.PlayerBackHandler(enabled = true, onBack = Turn::putAway)
    AlertScaffold(hazeState = hazeState, onDismiss = Turn::putAway) {
        QuestionText(uiText("Playing now"), uiText("Stop one of them to play here."))
        // Sideways with large text the three do not fit: they scroll, "Not now" stays.
        Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
            playing.forEach { device ->
                AlertRule()
                PlayingRow(device) { onStop(device) }
            }
        }
        AlertRule()
        AlertAction(label = uiText("Not now"), emphasised = false, onClick = Turn::putAway)
    }
}

/** One of the three, with its player when that is not Appix, and "Stop" at the end of the row. */
@Composable
private fun PlayingRow(device: PlayingDevice, onStop: () -> Unit) {
    val stop = uiText("Stop")
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clickable(onClickLabel = stop, role = Role.Button, onClick = onStop)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(
                text = device.name.ifEmpty { uiText("Another player") } + if (device.nth > 1) " ${device.nth}" else "",
                style = MaterialTheme.typography.bodyLarge.copy(fontSize = 15.sp, lineHeight = 19.sp),
                color = MaterialTheme.colorScheme.onSurface,
            )
            if (device.app.isNotEmpty() && device.app != "Appix" && device.name != device.app) {
                Text(
                    text = device.app,
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp, lineHeight = 15.sp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Text(
            text = stop,
            style = MaterialTheme.typography.bodyLarge.copy(fontSize = 15.sp, fontWeight = FontWeight.W600),
            color = MaterialTheme.colorScheme.error,
            maxLines = 1,
        )
    }
}

/** Stopped from another device of the account, which plays now. */
@Composable
internal fun StoppedForAlert(hazeState: HazeState, why: TurnQuestion) = Question(
    hazeState = hazeState,
    // Read while drawing, so that it follows the app's language like the rest of the page.
    title = when {
        why == TurnQuestion.Moved -> uiText("The song started playing on another device")
        why is TurnQuestion.Over && why.by.isNotEmpty() -> uiText("%1\$s is playing now", why.by)
        else -> uiText("Another device is playing now")
    },
    body = "",
    onDismiss = Turn::putAway,
    actions = listOf(Choice(uiText("OK"), onClick = Turn::putAway)),
)

/** The account plays on another network, where nothing may play beside this. [onSwitch] stops it there and goes on here. */
@Composable
internal fun ElsewhereAlert(hazeState: HazeState, maySwitch: Boolean = true, onSwitch: () -> Unit) = Question(
    hazeState = hazeState,
    title = uiText("Another device is playing"),
    body = "",
    onDismiss = Turn::putAway,
    // With a link alone, signed in to another account, the server lets nobody be stopped from here.
    actions = if (maySwitch) {
        listOf(Choice(uiText("Switch"), onClick = onSwitch), Choice(uiText("Not now"), onClick = Turn::putAway))
    } else {
        listOf(Choice(uiText("OK"), onClick = Turn::putAway))
    },
)

@Composable
internal fun StoppedAlert(hazeState: HazeState, onSupport: () -> Unit) = Question(
    hazeState = hazeState,
    title = uiText("Your place has been stopped"),
    body = uiText("Your place has been stopped because your link was used in many places. Please write to us."),
    onDismiss = Refusals::putAway,
    actions = listOf(
        Choice(uiText("Support & Help")) {
            Refusals.putAway()
            onSupport()
        },
        Choice(uiText("Not now"), onClick = Refusals::putAway),
    ),
)

@Composable
internal fun TooManyDevicesAlert(hazeState: HazeState, state: Devices.State) {
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    Question(
        hazeState = hazeState,
        title = uiText("Already on %1\$s devices", state.limit),
        body = uiText("Remove one of them to use your account on this phone.") + "\n\n" +
            state.list.filterNot { it.here }.map { listOf(it.name.ifBlank { uiText("Another player") }, lastUsed(it)).filter(String::isNotBlank).joinToString(": ") }.joinToString("\n"),
        onDismiss = Devices::later,
        actions = state.list.filterNot { it.here }.map { device ->
            Choice(uiText("Remove %1\$s", device.name.ifBlank { uiText("Another player") }), destructive = true, enabled = !busy) {
                busy = true
                scope.launch {
                    Devices.remove(device)
                    busy = false
                }
            }
        } + Choice(uiText("Not now"), onClick = Devices::later),
    )
}

@Composable
internal fun ForeignThingsAlert(hazeState: HazeState, count: Int) {
    // It cannot be brought back, so it is asked once more.
    var sure by remember { mutableStateOf(false) }
    Question(
        hazeState = hazeState,
        title = uiText("Things of another account"),
        body = uiText("%1\$s things on this phone belong to the account that was signed in before and were never saved. What should happen to them?", count),
        onDismiss = SavedThings::askLater,
        actions = listOf(
            Choice(uiText("Add them to this account")) { SavedThings.settleForeign(keep = true) },
            Choice(if (sure) uiText("Tap again to delete them for good") else uiText("Delete them from this phone"), destructive = true) {
                if (sure) SavedThings.settleForeign(keep = false) else sure = true
            },
            Choice(uiText("Ask me later"), onClick = SavedThings::askLater),
        ),
    )
}

/** "Today", "Yesterday" or the date a device was last used. */
@Composable
internal fun lastUsed(device: AccountDevice): String {
    if (device.here) return uiText("This device")
    val seconds = if (device.last > 100_000_000_000L) device.last / 1_000 else device.last
    if (seconds <= 0) return ""
    val zone = java.time.ZoneId.systemDefault()
    val day = java.time.Instant.ofEpochSecond(seconds).atZone(zone).toLocalDate()
    val today = java.time.LocalDate.now(zone)
    return when (day) {
        today -> uiText("Last used today")
        today.minusDays(1) -> uiText("Last used yesterday")
        else -> uiText(
            "Last used %1\$s",
            day.format(java.time.format.DateTimeFormatter.ofLocalizedDate(java.time.format.FormatStyle.MEDIUM).withLocale(androidx.compose.ui.platform.LocalConfiguration.current.locales[0])),
        )
    }
}

internal class Choice(
    val label: String,
    val destructive: Boolean = false,
    val enabled: Boolean = true,
    val onClick: () -> Unit,
)

@Composable
private fun QuestionText(title: String, body: String) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 19.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.bodyLarge.copy(fontSize = 17.sp, fontWeight = FontWeight.W600),
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
        )
        if (body.isNotEmpty()) {
            Text(
                text = body,
                modifier = Modifier.padding(top = 6.dp),
                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp, lineHeight = 18.sp),
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
private fun Question(hazeState: HazeState, title: String, body: String, onDismiss: () -> Unit, actions: List<Choice>) {
    com.music.bitchord.ui.player.PlayerBackHandler(enabled = true, onBack = onDismiss)
    AlertScaffold(hazeState = hazeState, onDismiss = onDismiss) {
        QuestionText(title, body)
        actions.forEachIndexed { index, action ->
            AlertRule()
            AlertAction(
                label = action.label,
                emphasised = index == 0 && !action.destructive,
                destructive = action.destructive,
                enabled = action.enabled,
                onClick = action.onClick,
            )
        }
    }
}
