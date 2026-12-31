package com.music.bitchord.ui.screens

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.music.bitchord.R
import com.music.bitchord.auth.AppAuth
import com.music.bitchord.data.apple.AddonOffline
import com.music.bitchord.data.apple.AppleAddonDashboard
import com.music.bitchord.data.apple.RunningAutopay
import com.music.bitchord.ui.inOrder
import com.music.bitchord.words.stringResource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/** An autopay that runs: what is taken next and when, and the way out of it, on the plans and in the account. */
@Composable
internal fun AutopayCard(autopay: RunningAutopay, onStop: () -> Unit, modifier: Modifier = Modifier) = PlanCardPlain(modifier) {
    PlanHeading(stringResource(R.string.auto_on))
    if (autopay.failed) PlanSaying(stringResource(R.string.auto_failed), MaterialTheme.colorScheme.error, Modifier.padding(top = 4.dp))
    else if (autopay.next > 0 && autopay.total.isNotBlank()) {
        PlanSaying(stringResource(R.string.auto_next, autopay.total.inOrder(), longDay(autopay.next)), modifier = Modifier.padding(top = 4.dp))
    }
    PlanButton(stringResource(R.string.auto_stop), onStop, Modifier.fillMaxWidth().padding(top = 14.dp), quiet = true)
}

/** Asks first: the price they have is gone with it. [say] tells how it went; [onStopped] reads the account again. */
@Composable
internal fun StopAutopayQuestion(say: (String) -> Unit, onStopped: suspend () -> Unit = {}, onClose: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = { if (!busy) onClose() },
        title = { Text(stringResource(R.string.auto_stop_title)) },
        text = { Text(stringResource(R.string.auto_stop_text)) },
        confirmButton = {
            TextButton(
                enabled = !busy,
                onClick = {
                    busy = true
                    scope.launch {
                        try {
                            AddonOffline.reason(context)?.let { return@launch say(it) }
                            val token = AppAuth.session.value?.sessionToken.orEmpty()
                            val said = AppleAddonDashboard.stopAutopay(token)
                            if (said.isNotBlank()) say(said)
                            // Stopped is stopped, also when the account cannot be read again just now.
                            runCatching { AppleAddonDashboard.fetchState(token) }.onFailure { if (it is CancellationException) throw it }
                            onStopped()
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            say(AddonOffline.explain(context, e, R.string.plans_failed))
                        } finally {
                            busy = false
                            onClose()
                        }
                    }
                },
            ) { Text(stringResource(R.string.auto_stop), color = MaterialTheme.colorScheme.error) }
        },
        dismissButton = { TextButton(enabled = !busy, onClick = onClose) { Text(stringResource(R.string.cancel)) } },
    )
}
