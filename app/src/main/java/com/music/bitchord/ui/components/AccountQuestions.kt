package com.music.bitchord.ui.components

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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.LaunchedEffect
import android.os.SystemClock
import androidx.activity.compose.BackHandler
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
    // The video goes on where it is on screen; everything else through the music's own play.
    val goOn = { if (Turn.last != TurnKeeper.Source.VIDEO || !VideoSession.goOn()) onPlay() }
    val quiet = turn
    when {
        quiet is TurnQuestion.Full -> ThreePlayingAlert(hazeState, quiet.playing, listed = quiet.again) { device ->
            Turn.stopInstead(device.id)
            goOn()
        }
        quiet is TurnQuestion.Over -> StoppedForAlert(hazeState, quiet)
        quiet is TurnQuestion.Elsewhere -> OtherPlaceAlert(hazeState, on = quiet.on, onPlay = goOn)
        refusal == Refusal.STOPPED -> StoppedAlert(hazeState, onSupport)
        devices.tooMany -> TooManyDevicesAlert(hazeState, devices)
        saved.foreign > 0 -> ForeignThingsAlert(hazeState, saved.foreign)
    }
}

/** Why it is quiet here, in one sentence. */
internal fun wordsOf(why: TurnQuestion): String = when (why) {
    is TurnQuestion.Full -> appText("Three devices are playing on your network")
    is TurnQuestion.Over ->
        if (why.by.isEmpty()) appText("Another device is playing now") else appText("%1\$s is playing now", why.by)
    is TurnQuestion.Elsewhere ->
        if (why.on.isEmpty()) appText("Your account is playing in another place.") else appText("Your account is playing on %1\$s, in another place.", why.on)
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
    BackHandler(onBack = Turn::putAway)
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
internal fun StoppedForAlert(hazeState: HazeState, why: TurnQuestion.Over) = Question(
    hazeState = hazeState,
    // Read while drawing, so that it follows the app's language like the rest of the page.
    title = if (why.by.isEmpty()) uiText("Another device is playing now") else uiText("%1\$s is playing now", why.by),
    body = "",
    onDismiss = Turn::putAway,
    actions = listOf(Choice(uiText("OK"), onClick = Turn::putAway)),
)

@Composable
internal fun OtherPlaceAlert(hazeState: HazeState, wait: Int = 0, on: String = "", onPlay: () -> Unit) {
    val scope = rememberCoroutineScope()
    // Seconds until the account may be moved here once more, counted down on the button.
    var left by remember { mutableIntStateOf(wait) }
    LaunchedEffect(left > 0) {
        val until = SystemClock.elapsedRealtime() + left * 1_000L
        while (left > 0) {
            delay(200)
            left = ((until - SystemClock.elapsedRealtime() + 999) / 1_000).toInt().coerceAtLeast(0)
        }
    }
    var busy by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf<String?>(null) }
    Question(
        hazeState = hazeState,
        title = uiText("Playing in another place"),
        body = when {
            left > 0 -> uiText("It was moved a moment ago. Wait a little, then it can play here.")
            note != null -> note.orEmpty()
            on.isNotEmpty() -> uiText("Your account is playing on %1\$s right now, on another network. It can play in one place at a time.", on)
            else -> uiText("Your account is playing on another network right now. It can play in one place at a time.")
        },
        onDismiss = Turn::putAway,
        actions = listOf(
            Choice(if (left > 0) uiText("Play here in %1\$s", countdown(left)) else uiText("Play here"), enabled = !busy && left == 0) {
                busy = true
                scope.launch {
                    when (val moved = Refusals.playHere()) {
                        Refusals.Here -> onPlay()
                        is Refusals.Wait -> {
                            note = null
                            left = moved.seconds
                        }
                        Refusals.Failed -> note = appText("That did not work. Check your connection and try again.")
                    }
                    busy = false
                }
            },
            Choice(uiText("Not now"), onClick = Turn::putAway),
        ),
    )
}

/** 279 is "4:39". */
internal fun countdown(seconds: Int): String = String.format(java.util.Locale.ROOT, "%d:%02d", seconds / 60, seconds % 60)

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
    if (device.here) return uiText("This phone")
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
    BackHandler(onBack = onDismiss)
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
