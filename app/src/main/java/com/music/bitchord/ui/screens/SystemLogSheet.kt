package com.music.bitchord.ui.screens

import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import android.content.ClipData
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.music.bitchord.R
import com.music.bitchord.data.support.SupportInbox
import com.music.bitchord.diagnostics.LogFile
import com.music.bitchord.diagnostics.SystemLog
import com.music.bitchord.ui.components.AppNotice
import kotlinx.coroutines.launch

/**
 * The report for when something is wrong: copied, shared as a file, or sent to us. Its text is not shown
 * (2026-12-27, user): nobody reads it there. Links, tokens and addresses are blanked out before it leaves.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SystemLogSheet(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    var text by remember { mutableStateOf<String?>(null) }
    var sending by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        text = runCatching { SystemLog.build(context) }.getOrElse { "The report could not be built: ${it.message}" }
    }
    // The file lives as long as this box; what a killed app left behind goes at the next start.
    DisposableEffect(Unit) { onDispose { LogFile.clear(context) } }
    val title = stringResource(R.string.system_log_title)
    val shareLabel = stringResource(R.string.system_log_share)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        // Half open, a small phone or one on its side showed the first row and no sign of the others.
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.background,
    ) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.padding(horizontal = GROUP_INSET + 4.dp),
            )
            Text(
                text = stringResource(R.string.system_log_subtitle),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = GROUP_INSET + 4.dp).padding(top = 4.dp),
            )
            val report = text
            val working: (@Composable () -> Unit)? = if (report != null) null else {
                { CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp) }
            }
            SettingsGroup(topSpacing = 14.dp) {
                SettingsRow(
                    icon = Icons.Rounded.ContentCopy,
                    title = stringResource(R.string.system_log_copy),
                    enabled = report != null,
                    trailing = working,
                    onClick = {
                        report?.let { clipboard.setText(AnnotatedString(it.takeLast(COPY_LIMIT))) }
                        onDismiss()
                    },
                )
                RowDivider()
                SettingsRow(
                    icon = Icons.Rounded.Share,
                    title = shareLabel,
                    enabled = report != null,
                    onClick = { report?.let { context.shareLog(it, title, shareLabel) } },
                )
                RowDivider()
                SettingsRow(
                    icon = Icons.Rounded.Forum,
                    title = stringResource(R.string.system_log_share_dev),
                    enabled = report != null && !sending,
                    onClick = {
                        report?.let {
                            sending = true
                            scope.launch {
                                val sent = SupportInbox.sendLog(it)
                                AppNotice.say(
                                    context.getString(
                                        when (sent) {
                                            SupportInbox.LogSent.YES -> R.string.system_log_sent
                                            SupportInbox.LogSent.ENOUGH_TODAY -> R.string.system_log_enough_today
                                            SupportInbox.LogSent.NO -> R.string.system_log_not_sent
                                        },
                                    ),
                                )
                                sending = false
                                if (sent != SupportInbox.LogSent.NO) onDismiss()
                            }
                        }
                    },
                )
            }
        }
    }
}

/** More than this in one piece and Android closes the app: the clipboard is handed over whole, 1 MB at most. */
private const val COPY_LIMIT = 300_000

private fun Context.shareLog(text: String, subject: String, chooser: String) = runCatching {
    val uri = FileProvider.getUriForFile(this, "$packageName.fileprovider", LogFile.write(this, text))
    val send = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_SUBJECT, subject)
        putExtra(Intent.EXTRA_STREAM, uri)
        clipData = ClipData.newRawUri(null, uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    startActivity(Intent.createChooser(send, chooser))
}
