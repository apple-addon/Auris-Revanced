package com.music.bitchord.ui.screens

import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import coil3.compose.AsyncImage
import com.music.bitchord.data.apple.AccountPlaylist
import com.music.bitchord.data.apple.AppleCatalogue
import com.music.bitchord.data.apple.AppleException
import com.music.bitchord.data.apple.AppleMissingException
import com.music.bitchord.data.apple.AppleSources
import com.music.bitchord.data.apple.ImportAccount
import com.music.bitchord.data.apple.ImportJob
import com.music.bitchord.data.apple.ImportLines
import com.music.bitchord.data.apple.ImportLists
import com.music.bitchord.data.apple.ImportSong
import com.music.bitchord.ui.components.AppleLargeTitle
import com.music.bitchord.ui.components.AppleSectionHeader
import com.music.bitchord.ui.components.PAGE_GUTTER
import com.music.bitchord.ui.uiText
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The addon takes files up to this size. */
private const val FILE_MAX_BYTES = 28_000_000L

/** How often a running import is asked how far it is, and one that is over. */
private const val WORKING_CHECK_MS = 2_000L
private const val RESTING_CHECK_MS = 20_000L

/**
 * "Bring your playlists": from another service into the listener's own Apple
 * Music library. The addon does the work, song by song, also after this page
 * is left or the phone is off; the page starts an import, shows how far each
 * one is, and asks about the songs that could be more than one recording.
 */
@Composable
internal fun PlaylistImportScreen(
    /** The accounts this phone is signed in to, so their private lists can be read. */
    accounts: List<ImportAccount>,
    listState: LazyListState,
    contentPadding: PaddingValues,
    /** New playlists are in the library: whoever shows it should read it again. */
    onBrought: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val focus = LocalFocusManager.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val brought by rememberUpdatedState(onBrought)
    var jobs by remember { mutableStateOf<List<ImportJob>?>(null) }
    var problem by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var asked by remember { mutableIntStateOf(0) }
    var link by rememberSaveable { mutableStateOf("") }
    var checking by rememberSaveable { mutableStateOf<Long?>(null) }
    var picking by rememberSaveable { mutableStateOf<ImportAccount?>(null) }

    // While the page is in front; at once again after something was asked for.
    LaunchedEffect(asked) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) {
                val handle = AppleSources.handle()
                if (handle != null) {
                    AppleCatalogue.imports(handle.baseUrl).onSuccess { fresh ->
                        val was = jobs.orEmpty().filter { it.working }.mapTo(HashSet()) { it.id }
                        if (fresh.any { it.id in was && !it.working && it.found > 0 }) brought()
                        jobs = fresh
                    }.onFailure { if (jobs == null && it !is AppleMissingException) problem = it.forListener() }
                }
                delay(if (jobs.orEmpty().any { it.working }) WORKING_CHECK_MS else RESTING_CHECK_MS)
            }
        }
    }

    /** Runs one request, says why it could not be done, and reads the list again. */
    fun ask(then: () -> Unit = {}, what: suspend (baseUrl: String) -> Result<Unit>) {
        if (busy) return
        busy = true
        problem = null
        scope.launch {
            try {
                val handle = AppleSources.handle()
                val done = if (handle == null) Result.failure(IllegalStateException()) else what(handle.baseUrl)
                done.onSuccess { then() }.onFailure {
                    if (it is CancellationException) throw it
                    problem = it.forListener()
                }
            } finally {
                busy = false
                asked++
            }
        }
    }

    val chooseFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) ask { base ->
            val (name, bytes) = context.readForImport(uri)
            if (bytes == null) Result.failure(IllegalStateException("This file is larger than 28 MB"))
            else AppleCatalogue.importFile(base, name, bytes).map { }
        }
    }

    checking?.let { id ->
        BackHandler { checking = null }
        ImportCheckPage(id, contentPadding, onChosen = { asked++ }, modifier = modifier)
        return
    }
    picking?.let { account ->
        BackHandler { picking = null }
        AccountPickPage(
            account = account,
            busy = busy,
            contentPadding = contentPadding,
            onBring = { chosen ->
                ask(then = { picking = null }) { base ->
                    runCatching {
                        val lists = chosen.map { ImportLines(it.name, if (it.liked) "liked" else "", account.songs(it)) }
                            .filter { it.songs.isNotEmpty() }
                        val title = lists.singleOrNull()?.name ?: account.label
                        AppleCatalogue.importLists(base, ImportLists(account.source, title, lists)).getOrThrow()
                    }.map { }
                }
            },
            problem = problem,
            modifier = modifier,
        )
        return
    }

    val send = {
        val text = link.trim()
        focus.clearFocus()
        if (text.isNotEmpty()) ask(then = { link = "" }) { base -> AppleCatalogue.importLink(base, text).map { } }
    }
    LazyColumn(state = listState, modifier = modifier.fillMaxSize(), contentPadding = contentPadding) {
        item(key = "import:title") {
            AppleLargeTitle(uiText("Bring your playlists"), topPadding = 2.dp, bottomPadding = 8.dp, subPage = true)
        }
        item(key = "import:words") {
            Quiet(uiText("From Spotify, YouTube Music, Apple Music, JioSaavn or Deezer. Each song is found in Apple Music and put into your library."))
        }
        item(key = "import:link") {
            Column(Modifier.padding(horizontal = PAGE_GUTTER, vertical = 14.dp)) {
                OutlinedTextField(
                    value = link,
                    onValueChange = { link = it; problem = null },
                    modifier = Modifier.fillMaxWidth(),
                    placeholder = { Text(uiText("Paste a playlist link"), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    trailingIcon = {
                        if (link.isEmpty()) {
                            IconButton(onClick = { context.copiedText()?.let { link = it } }) {
                                Icon(Icons.Rounded.ContentPaste, contentDescription = uiText("Paste"))
                            }
                        } else {
                            IconButton(onClick = { link = "" }) {
                                Icon(Icons.Rounded.Close, contentDescription = uiText("Clear"))
                            }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                    keyboardActions = KeyboardActions(onGo = { send() }),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                        unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                        focusedBorderColor = MaterialTheme.colorScheme.primary,
                        unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
                    ),
                )
                problem?.let {
                    Text(
                        text = uiText(it),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(top = 8.dp, start = 4.dp, end = 4.dp),
                    )
                }
                Spacer(Modifier.height(10.dp))
                Button(
                    onClick = send,
                    enabled = !busy && link.isNotBlank(),
                    modifier = Modifier.fillMaxWidth().height(46.dp),
                    shape = CircleShape,
                ) {
                    if (busy) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                    else Text(uiText("Bring it over"))
                }
            }
        }
        item(key = "import:ways") {
            SettingsGroup(topSpacing = 0.dp) {
                accounts.forEach { account ->
                    SettingsRow(
                        icon = Icons.Rounded.LibraryMusic,
                        title = uiText("From your %1\$s account", account.label),
                        onClick = { problem = null; picking = account },
                        enabled = !busy,
                    )
                    RowDivider()
                }
                SettingsRow(
                    icon = Icons.Rounded.UploadFile,
                    title = uiText("Choose a file"),
                    value = "CSV, TXT, ZIP…",
                    onClick = { chooseFile.launch(arrayOf("*/*")) },
                    enabled = !busy,
                )
            }
        }
        val shown = jobs.orEmpty()
        if (shown.isNotEmpty()) {
            item(key = "import:heading") { AppleSectionHeader(uiText("Your imports")) }
            if (shown.any { it.working }) {
                item(key = "import:goes-on") {
                    Quiet(uiText("You can leave this page. The import goes on by itself."), Modifier.padding(bottom = 6.dp))
                }
            }
            items(shown, key = { "import:${it.id}" }) { job ->
                ImportCard(
                    job = job,
                    onCheck = { checking = job.id },
                    onStop = { ask { base -> AppleCatalogue.stopImport(base, job.id) } },
                    onForget = { ask { base -> AppleCatalogue.forgetImport(base, job.id) } },
                    modifier = Modifier.animateItem(),
                )
            }
        }
    }
}

@Composable
private fun Quiet(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier.fillMaxWidth().padding(horizontal = PAGE_GUTTER),
    )
}

/** [many] with the number in it, or [one] for a single one. */
@Composable
private fun counted(count: Int, one: String, many: String): String = if (count == 1) uiText(one) else uiText(many, count)

/** One import: whose list it is, how far it is, and what it still needs. */
@Composable
private fun ImportCard(
    job: ImportJob,
    onCheck: () -> Unit,
    onStop: () -> Unit,
    onForget: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier
            .padding(horizontal = PAGE_GUTTER, vertical = 6.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 6.dp),
    ) {
        Text(
            text = job.name,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onBackground,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        val settled = job.found + job.unsure + job.missing
        val line = when {
            job.state == "failed" -> uiText(job.note.ifBlank { "This import did not work." })
            job.total == 0 -> uiText("Reading the playlist…")
            job.working -> uiText("%1\$d of %2\$d songs looked up", settled, job.total)
            job.state == "stopped" -> uiText("Stopped after %1\$d songs", job.found)
            job.missing > 0 -> uiText("%1\$d songs in your library, %2\$d not in Apple Music", job.found, job.missing)
            else -> counted(job.found, "1 song in your library", "%1\$d songs in your library")
        }
        Text(
            text = if (job.lists.size > 1) "$line · " + uiText("%1\$d playlists", job.lists.size) else line,
            style = MaterialTheme.typography.bodyMedium,
            color = if (job.state == "failed") MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 2.dp),
        )
        if (job.working) {
            Spacer(Modifier.height(10.dp))
            val bar = Modifier.fillMaxWidth().padding(end = 8.dp).height(4.dp).clip(CircleShape)
            if (job.total == 0) LinearProgressIndicator(bar)
            else LinearProgressIndicator(progress = { settled.toFloat() / job.total }, modifier = bar)
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            if (job.unsure > 0) {
                TextButton(onClick = onCheck) { Text(counted(job.unsure, "Check 1 song", "Check %1\$d songs")) }
            } else if (job.missing > 0 && !job.working) {
                TextButton(onClick = onCheck) { Text(uiText("See what is missing")) }
            }
            if (job.working) TextButton(onClick = onStop) { Text(uiText("Stop")) }
            else TextButton(onClick = onForget) { Text(uiText("Remove from this list")) }
        }
    }
}

/** The songs of one import that need the listener: which recording is it? */
@Composable
private fun ImportCheckPage(
    id: Long,
    contentPadding: PaddingValues,
    onChosen: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scope = rememberCoroutineScope()
    var job by remember(id) { mutableStateOf<ImportJob?>(null) }
    var settled by remember(id) { mutableStateOf(emptySet<Pair<Int, Int>>()) }
    var problem by remember(id) { mutableStateOf<String?>(null) }
    var round by remember(id) { mutableIntStateOf(0) }
    LaunchedEffect(id, round) {
        val handle = AppleSources.handle() ?: return@LaunchedEffect
        AppleCatalogue.import(handle.baseUrl, id).onSuccess { job = it; settled = emptySet() }.onFailure { problem = it.forListener() }
    }
    val open = job?.open.orEmpty().filter { (it.list to it.pos) !in settled }
    val unsure = open.filter { it.state == "unsure" }
    val missing = open.filter { it.state == "missing" }
    // A hundred at a time: the next ones come when these are done.
    LaunchedEffect(unsure.isEmpty(), settled) {
        if (unsure.isEmpty() && settled.isNotEmpty() && (job?.unsure ?: 0) > settled.size) round++
    }

    fun choose(song: ImportSong, choice: String) {
        settled = settled + (song.list to song.pos)
        scope.launch {
            val handle = AppleSources.handle() ?: return@launch
            AppleCatalogue.chooseImport(handle.baseUrl, id, song.list, song.pos, choice)
                .onSuccess { onChosen() }
                .onFailure {
                    if (it is CancellationException) throw it
                    problem = it.forListener()
                    settled = settled - (song.list to song.pos)
                }
        }
    }
    LazyColumn(state = rememberLazyListState(), modifier = modifier.fillMaxSize(), contentPadding = contentPadding) {
        item(key = "check:title") {
            AppleLargeTitle(job?.name ?: uiText("Bring your playlists"), topPadding = 2.dp, bottomPadding = 8.dp, subPage = true)
        }
        problem?.let { item(key = "check:problem") { Quiet(uiText(it), Modifier.padding(bottom = 10.dp)) } }
        when {
            job == null && problem == null -> item(key = "check:wait") {
                Row(Modifier.fillMaxWidth().padding(24.dp), horizontalArrangement = Arrangement.Center) { CircularProgressIndicator(Modifier.size(26.dp)) }
            }
            job != null && open.isEmpty() -> item(key = "check:done") { Quiet(uiText("Nothing left to check.")) }
        }
        if (unsure.isNotEmpty()) item(key = "check:hint") { Quiet(uiText("Which one is it? Tap the right song.")) }
        items(unsure, key = { "check:${it.list}:${it.pos}" }) { song ->
            Column(Modifier.animateItem().padding(top = 16.dp)) {
                Text(
                    text = "${song.title} · ${song.artist}",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = PAGE_GUTTER, vertical = 4.dp),
                )
                song.choices.forEach { choice ->
                    PickRow(
                        title = choice.name,
                        line = listOf(choice.artist, choice.album).filter { it.isNotBlank() }.joinToString(" · "),
                        art = choice.art.replace("{w}", "120").replace("{h}", "120").replace("{f}", "jpg").replace("{c}", "bb"),
                        onClick = { choose(song, choice.id) },
                    )
                }
                TextButton(onClick = { choose(song, "") }, modifier = Modifier.padding(start = PAGE_GUTTER - 12.dp)) {
                    Text(uiText("None of these"))
                }
            }
        }
        if (missing.isNotEmpty()) {
            item(key = "check:missing") { AppleSectionHeader(uiText("Not in Apple Music")) }
            items(missing, key = { "missing:${it.list}:${it.pos}" }) { song ->
                PickRow(title = song.title, line = song.artist, art = null, onClick = null)
            }
        }
    }
}

/** The listener's own playlists on [account], to tick. */
@Composable
private fun AccountPickPage(
    account: ImportAccount,
    busy: Boolean,
    contentPadding: PaddingValues,
    onBring: (List<AccountPlaylist>) -> Unit,
    problem: String?,
    modifier: Modifier = Modifier,
) {
    var lists by remember { mutableStateOf<List<AccountPlaylist>?>(null) }
    var failed by remember { mutableStateOf(false) }
    var ticked by remember { mutableStateOf(emptySet<String>()) }
    LaunchedEffect(account) {
        runCatching { withContext(Dispatchers.IO) { account.playlists() } }
            .onSuccess { lists = it }
            .onFailure { if (it is CancellationException) throw it else failed = true }
    }
    val all = lists.orEmpty()
    LazyColumn(state = rememberLazyListState(), modifier = modifier.fillMaxSize(), contentPadding = contentPadding) {
        item(key = "pick:title") { AppleLargeTitle(account.label, topPadding = 2.dp, bottomPadding = 8.dp, subPage = true) }
        when {
            failed -> item(key = "pick:failed") { Quiet(uiText("Your playlists there could not be read. Sign in to it again under Accounts.")) }
            lists == null -> item(key = "pick:wait") {
                Row(Modifier.fillMaxWidth().padding(24.dp), horizontalArrangement = Arrangement.Center) { CircularProgressIndicator(Modifier.size(26.dp)) }
            }
            else -> item(key = "pick:bring") {
                Column(Modifier.padding(horizontal = PAGE_GUTTER)) {
                    problem?.let { Text(uiText(it), color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(bottom = 8.dp)) }
                    Button(
                        onClick = { onBring(all.filter { it.id in ticked }) },
                        enabled = !busy && ticked.isNotEmpty(),
                        modifier = Modifier.fillMaxWidth().height(46.dp),
                        shape = CircleShape,
                    ) {
                        if (busy) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                        else Text(if (ticked.isEmpty()) uiText("Bring it over") else counted(ticked.size, "Bring 1 playlist", "Bring %1\$d playlists"))
                    }
                    TextButton(onClick = { ticked = if (ticked.size == all.size) emptySet() else all.mapTo(HashSet()) { it.id } }) {
                        Text(uiText("Select all"))
                    }
                }
            }
        }
        items(all, key = { "pick:${it.id}" }) { list ->
            PickRow(
                title = list.name,
                line = null,
                art = list.imageUrl,
                ticked = list.id in ticked,
                onClick = { ticked = if (list.id in ticked) ticked - list.id else ticked + list.id },
            )
        }
    }
}

@Composable
private fun PickRow(title: String, line: String?, art: String?, onClick: (() -> Unit)?, ticked: Boolean = false) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .heightIn(min = 60.dp)
            .padding(horizontal = PAGE_GUTTER, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (art != null) {
            AsyncImage(
                model = art,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.size(48.dp).clip(RoundedCornerShape(6.dp)).background(MaterialTheme.colorScheme.surfaceVariant),
            )
            Spacer(Modifier.width(12.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onBackground, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (!line.isNullOrBlank()) {
                Text(line, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        if (ticked) Icon(Icons.Rounded.Check, contentDescription = uiText("Picked"), tint = MaterialTheme.colorScheme.primary)
    }
}

/** The addon's own words, which are written for people; anything technical becomes a plain sentence. */
private fun Throwable.forListener(): String =
    message?.takeIf { it.isNotBlank() && this is AppleException && !it.startsWith("Apple Music request failed") }
        ?: (this as? IllegalStateException)?.message?.takeIf { it.startsWith("This file") }
        ?: "Apple Music did not answer."

/** The text last copied on the phone, when it is one. */
private fun Context.copiedText(): String? =
    getSystemService(ClipboardManager::class.java)?.primaryClip?.takeIf { it.itemCount > 0 }
        ?.getItemAt(0)?.coerceToText(this)?.toString()?.trim()?.takeIf { it.isNotEmpty() }

/** A chosen file's name and content; null content for one the addon would refuse. */
private suspend fun Context.readForImport(uri: Uri): Pair<String, ByteArray?> = withContext(Dispatchers.IO) {
    var name = uri.lastPathSegment.orEmpty()
    var size = 0L
    contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { row ->
        if (row.moveToFirst()) {
            row.getString(0)?.let { name = it }
            size = row.getLong(1)
        }
    }
    if (size > FILE_MAX_BYTES) return@withContext name to null
    name to contentResolver.openInputStream(uri)?.use { it.readBytes() }?.takeIf { it.size <= FILE_MAX_BYTES }
}
