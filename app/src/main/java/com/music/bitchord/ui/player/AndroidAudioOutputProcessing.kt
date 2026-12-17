package com.music.bitchord.ui.player

import android.content.Intent
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.playback.AudioOutputStatus
import com.music.bitchord.playback.preset.AutoEqDatabase
import com.music.bitchord.playback.preset.AutoEqEntry
import com.music.bitchord.playback.preset.AutoEqPreset
import com.music.bitchord.playback.preset.MsebPreset
import com.music.bitchord.playback.preset.MsebV1Codec
import com.music.bitchord.playback.preset.PawsBandType
import com.music.bitchord.playback.preset.PeqBand as WirePeqBand
import com.music.bitchord.playback.preset.PeqPreset
import com.music.bitchord.playback.preset.PeqV1Codec
import com.music.bitchord.playback.reference.ReferenceEngineLoader
import com.music.bitchord.playback.reference.isNativeLoadFailure
import com.music.bitchord.ui.policy.ProviderAudioSurface
import com.music.bitchord.ui.policy.ProviderAudioTheme
import com.music.bitchord.ui.reference.AudioPreset
import com.music.bitchord.ui.reference.AudioPresetTag
import com.music.bitchord.ui.reference.PowerampEqBand
import com.music.bitchord.ui.reference.PowerampFilterShape
import com.music.bitchord.ui.reference.PowerampPresetIdentity
import com.music.bitchord.ui.reference.PowerampProcessingState
import com.music.bitchord.ui.reference.HiByMsebSurface
import com.music.bitchord.ui.reference.HiByPresetAction
import com.music.bitchord.ui.reference.MsebState
import com.music.bitchord.ui.reference.PowerampEqHub
import com.music.bitchord.ui.reference.PawsNameDialog
import com.music.bitchord.ui.reference.PawsBuiltInPresets
import com.music.bitchord.ui.reference.PawsEqStore
import com.music.bitchord.ui.reference.PawsEqMenuAction
import com.music.bitchord.ui.reference.PawsEqScreen
import com.music.bitchord.ui.reference.PawsPresetPopup
import com.music.bitchord.ui.reference.PowerampEqLauncherTile
import com.music.bitchord.ui.reference.PowerampEqState
import com.music.bitchord.ui.reference.PowerampEqPage
import com.music.bitchord.ui.reference.PowerampEqUiState
import com.music.bitchord.ui.reference.PowerampEqDefaults
import com.music.bitchord.ui.reference.PowerampFullScreenTheme
import com.music.bitchord.ui.reference.ReferenceFullScreenDialog
import com.music.bitchord.ui.reference.ReferencePresetAction
import com.music.bitchord.ui.reference.normalized
import java.util.LinkedHashMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The reference editors the Audio hub can open directly. */
enum class ReferenceAudioEditor { POWERAMP, MSEB }

private enum class OutputEditor { NONE, POWERAMP, MSEB }

/** Android-only launchers mounted by the shared output drawer; editors own full-window scrollers. */
@Composable
fun AndroidAudioOutputProcessing(
    initialEditor: ReferenceAudioEditor? = null,
    initialPowerampPage: PowerampEqPage = PowerampEqPage.EQUALIZER,
    editorOnly: Boolean = false,
    onEditorDismiss: (() -> Unit)? = null,
    /** Set to show the hub's preset list alone, on this surface, in place of an editor. */
    presetsGlass: Modifier? = null,
) {
    // Every way into the hub and Sound Character passes here.
    val member by com.music.bitchord.data.apple.AppleManifestLocator.membership.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { com.music.bitchord.data.apple.AppleManifestLocator.recheck() }
    if (member == com.music.bitchord.data.apple.AppleManifestLocator.Access.NONE) {
        if (editorOnly) com.music.bitchord.ui.reference.PawsLockedScreen(onClose = { onEditorDismiss?.invoke() })
    } else {
        AudioOutputProcessingContent(initialEditor, initialPowerampPage, editorOnly, onEditorDismiss, presetsGlass)
    }
}

@Composable
private fun AudioOutputProcessingContent(
    initialEditor: ReferenceAudioEditor?,
    initialPowerampPage: PowerampEqPage,
    editorOnly: Boolean,
    onEditorDismiss: (() -> Unit)?,
    presetsGlass: Modifier?,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val poweramp by AppSettings.powerampEqState.collectAsStateWithLifecycle()
    val powerampPresetName by AppSettings.powerampPresetName.collectAsStateWithLifecycle()
    val mseb by AppSettings.hibyMsebState.collectAsStateWithLifecycle()
    val engineMode by AppSettings.audioEngineMode.collectAsStateWithLifecycle()
    val bitPerfectMode = engineMode == com.music.bitchord.data.settings.AudioEngineMode.PURE_BIT_PERFECT
    val providerAxes by AppSettings.providerAxes.collectAsStateWithLifecycle()
    val engineStatus by ReferenceEngineLoader.status.collectAsStateWithLifecycle()
    val outputStatus by AudioOutputStatus.current.collectAsStateWithLifecycle()

    var editor by remember(initialEditor) {
        mutableStateOf(
            when (initialEditor) {
                ReferenceAudioEditor.POWERAMP -> OutputEditor.POWERAMP
                ReferenceAudioEditor.MSEB -> OutputEditor.MSEB
                null -> OutputEditor.NONE
            },
        )
    }
    var powerampUi by remember(initialPowerampPage) {
        mutableStateOf(PowerampEqUiState(page = initialPowerampPage))
    }
    fun closeEditor() {
        editor = OutputEditor.NONE
        onEditorDismiss?.invoke()
    }
    var powerampPresetId by remember { mutableStateOf("user") }
    var importTarget by remember { mutableStateOf(OutputEditor.NONE) }
    var renameMseb by remember { mutableStateOf(false) }
    var renamePoweramp by remember { mutableStateOf(false) }

    // Production AutoEq source: the packaged assets/auto_eq.db (17,703 rows,
    // user_version 1001), never a replacement DB. All rows are listed so every entry
    // stays reachable; search matches name OR meta because the row subtitle is meta.
    var autoEqDb by remember { mutableStateOf<AutoEqDatabase?>(null) }
    var autoEqPresets by remember { mutableStateOf<List<AudioPreset>>(emptyList()) }
    var autoEqStatus by remember { mutableStateOf<String?>(null) }

    // The exact Poweramp/MSEB/tone/reverb cascade is app-side on every PCM
    // route. It can be live while both native PAWS/HiBy stream statuses are
    // closed (USB CASCADE renders through usbdevfs). Read the sink's own DSP
    // state so the hub does not flip between "Live" and "Armed" on tabs while
    // the same audio is still being processed.
    val exactDspLive = outputStatus.dspAvailable && !outputStatus.dspBypassed
    val powerampProcessing = when {
        bitPerfectMode -> PowerampProcessingState.SAVED_ONLY
        engineStatus.pawsOutputActive || engineStatus.hibyOutputActive || exactDspLive ->
            PowerampProcessingState.LIVE
        engineStatus.paws.state.isNativeLoadFailure() ||
            engineStatus.hiby.state.isNativeLoadFailure() -> PowerampProcessingState.SAVED_ONLY
        else -> PowerampProcessingState.ARMED
    }
    val powerampProcessingDetail = when {
        bitPerfectMode ->
            "Bit-perfect bypasses DSP. EQ, tone, limiter, balance, stereo, tempo and reverb are stored but not processed."
        else -> when {
            engineStatus.paws.state.isNativeLoadFailure() ->
                "The DSP engine failed to load (${engineStatus.paws.detail}). The exact EQ, tone, sound character, reverb, compressor, limiter, balance, stereo and mono still run app-side."
            engineStatus.pawsOutputActive || exactDspLive ->
                "Exact app-side EQ, tone, sound character, reverb, compressor, limiter, balance, stereo and mono active."
            else ->
                "Exact EQ, tone, sound character and reverb are ready; processing starts with the first PCM buffer."
        }
    }

    // Lazy, bounded cache of decoded AutoEq band sets for real FR thumbnails. Browser rows
    // are metadata-only, so only visible rows decode — never all 17,703 rows at once.
    val autoEqPreviewCache = remember { LinkedHashMap<String, List<PowerampEqBand>>(64, 0.75f, true) }

    LaunchedEffect(Unit) {
        val loaded = withContext(Dispatchers.IO) {
            runCatching {
                val db = AutoEqDatabase.open(context)
                val entries = db.list(limit = AutoEqDatabase.LIST_ALL_LIMIT)
                if (entries.size != AutoEqDatabase.PACKAGED_ROWS) {
                    db.close()
                    error("AutoEq asset has ${entries.size} rows, expected ${AutoEqDatabase.PACKAGED_ROWS}")
                }
                db to entries
            }
        }
        loaded.onSuccess { (db, entries) ->
            autoEqDb = db
            autoEqPresets = entries.map { autoEqEntryToAudioPreset(it) }
            autoEqStatus = "${entries.size} presets from packaged auto_eq.db"
        }.onFailure {
            autoEqStatus = "AutoEq unavailable: ${it.message ?: "unknown error"}"
        }
    }
    DisposableEffect(Unit) {
        onDispose {
            runCatching { autoEqDb?.close() }
            autoEqDb = null
        }
    }

    // Decodes one AutoEq row for its browser thumbnail; the browser calls this only for a
    // visible row with no gain-point preview, so the full DB is never decoded up front.
    val autoEqPreviewLoader: (suspend (AudioPreset) -> List<PowerampEqBand>?)? =
        if (autoEqDb != null) {
            { preset ->
                val rowId = autoEqPresetRowId(preset.id)
                if (rowId == null) {
                    null
                } else {
                    autoEqPreviewCache[preset.id] ?: run {
                        val decoded = withContext(Dispatchers.IO) {
                            runCatching { autoEqDb?.get(rowId) }.getOrNull()
                        }
                        if (decoded == null) {
                            null
                        } else {
                            val bands = decoded.toPowerampPreviewBands()
                            while (autoEqPreviewCache.size >= AUTO_EQ_PREVIEW_CACHE_LIMIT) {
                                val eldest = autoEqPreviewCache.entries.firstOrNull() ?: break
                                autoEqPreviewCache.remove(eldest.key)
                            }
                            autoEqPreviewCache[preset.id] = bands
                            bands
                        }
                    }
                }
            }
        } else {
            null
        }

    fun toast(message: String) = Toast.makeText(context, message, Toast.LENGTH_SHORT).show()

    fun shareText(text: String, title: String) {
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, text)
            putExtra(Intent.EXTRA_TITLE, title)
        }
        // "Save to Files"/Drive targets read EXTRA_STREAM and ignore EXTRA_TEXT;
        // without a stream they created a zero-byte file. Share the same bytes
        // through the existing cache-only FileProvider as well.
        runCatching {
            val directory = java.io.File(context.cacheDir, "shared").apply { mkdirs() }
            val safeName = "auris-" + title.lowercase()
                .replace(Regex("[^a-z0-9]+"), "-")
                .trim('-')
                .ifBlank { "preset" } + ".txt"
            val file = java.io.File(directory, safeName)
            file.writeText(text)
            val uri = androidx.core.content.FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                file,
            )
            send.putExtra(Intent.EXTRA_STREAM, uri)
            send.clipData = android.content.ClipData.newUri(context.contentResolver, title, uri)
            send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }.onFailure { toast("Preset file could not be prepared: ${it.message ?: "I/O error"}") }
        runCatching { context.startActivity(Intent.createChooser(send, title)) }
            .onFailure { toast("No application can share this preset") }
    }

    fun sharePoweramp() = shareText(poweramp.toPeqPreset(powerampPresetName).let(PeqV1Codec::generateContent), "Share PEQ preset")
    fun shareMseb() = shareText(mseb.toWirePreset().let(MsebV1Codec::generateContent), "Share sound character preset")

    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val target = importTarget
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openInputStream(uri)?.use { input ->
                        input.readBytes().toString(Charsets.UTF_8)
                    } ?: error("The selected file cannot be opened")
                }
            }
            result.onSuccess { content ->
                runCatching {
                    when (target) {
                        OutputEditor.POWERAMP -> {
                            val imported = PeqV1Codec.decode(content)
                            AppSettings.setPowerampEqState(imported.toPowerampState(poweramp), imported.name.ifBlank { "Imported PEQ" })
                            powerampPresetId = "user"
                        }
                        OutputEditor.MSEB -> AppSettings.setHibyMsebState(MsebV1Codec.decode(content).toEditorState(mseb.enabled))
                        OutputEditor.NONE -> Unit
                    }
                }.onFailure { toast("Preset import failed: ${it.message ?: "unsupported data"}") }
            }.onFailure { toast("Preset import failed: ${it.message ?: "read error"}") }
        }
    }

    fun import(target: OutputEditor) {
        importTarget = target
        importLauncher.launch(arrayOf("text/plain", "application/octet-stream", "*/*"))
    }

    val flatPoweramp = AudioPreset(
        id = "flat",
        name = "Flat",
        tags = setOf(AudioPresetTag.BUILT_IN, AudioPresetTag.GRAPHIC),
        previewGainsDb = PowerampEqDefaults.bands.map { it.gainDb },
    )
    val userPoweramp = AudioPreset(
        id = "user",
        name = powerampPresetName,
        tags = setOf(AudioPresetTag.USER, if (poweramp.parametricMode) AudioPresetTag.PARAMETRIC else AudioPresetTag.GRAPHIC),
        previewGainsDb = poweramp.bands.map { it.gainDb },
    )
    // The hub's own reading of the path: bit-perfect is the one mode where the
    // controls are stored but not heard; everywhere else the exact app-side
    // chain runs, whatever the native hosts are doing.
    val pawsProcessing = when {
        bitPerfectMode -> PowerampProcessingState.SAVED_ONLY
        engineStatus.pawsOutputActive || engineStatus.hibyOutputActive || exactDspLive -> PowerampProcessingState.LIVE
        else -> PowerampProcessingState.ARMED
    }
    val systemVolume by PlayerPlatform.host.volume.level.collectAsStateWithLifecycle()
    var userPresetNames by remember { mutableStateOf(PawsEqStore.userPresetNames(context)) }
    var saveAsDialog by remember { mutableStateOf(false) }
    var renameUserPreset by remember { mutableStateOf<String?>(null) }
    var restoreDefaultsDialog by remember { mutableStateOf(false) }
    val pawsPresets = remember(userPresetNames, autoEqPresets, poweramp.parametricMode) {
        buildList {
            add(AudioPreset("mode:graphic", "Graphic", setOf(AudioPresetTag.USER, AudioPresetTag.GRAPHIC), subtitle = "Default Preset"))
            add(AudioPreset("mode:parametric", "Parametric", setOf(AudioPresetTag.USER, AudioPresetTag.PARAMETRIC), subtitle = "Default Preset"))
            userPresetNames.forEach { name ->
                val stored = PawsEqStore.loadUserPreset(context, name)
                add(
                    AudioPreset(
                        id = PawsEqStore.USER_ID_PREFIX + name,
                        name = name,
                        tags = setOf(
                            AudioPresetTag.USER,
                            if (stored?.parametricMode == true) AudioPresetTag.PARAMETRIC else AudioPresetTag.GRAPHIC,
                        ),
                        previewGainsDb = if (stored != null && !stored.parametricMode && stored.bands.size == 10) stored.bands.map { it.gainDb } else emptyList(),
                    ),
                )
            }
            PawsBuiltInPresets.ALL.forEach { builtIn ->
                add(AudioPreset(builtIn.id, builtIn.name, setOf(AudioPresetTag.BUILT_IN, AudioPresetTag.GRAPHIC), previewGainsDb = builtIn.gainsDb))
            }
            addAll(autoEqPresets)
        }
    }

    suspend fun presetState(preset: AudioPreset): PowerampEqState? = when {
        preset.id.startsWith(PawsEqStore.USER_ID_PREFIX) -> PawsEqStore.loadUserPreset(context, preset.name)
        preset.id.startsWith(PawsBuiltInPresets.ID_PREFIX) -> PawsBuiltInPresets.byId(preset.id)?.applyTo(poweramp)
        else -> autoEqPresetRowId(preset.id)?.let { rowId ->
            withContext(Dispatchers.IO) { runCatching { autoEqDb?.get(rowId) }.getOrNull() }?.toPowerampHubState(poweramp)
        }
    }

    fun applyPawsPreset(preset: AudioPreset, onApplied: () -> Unit = {}) {
        when {
            preset.id == "mode:graphic" -> {
                AppSettings.setPowerampEqState(poweramp.copy(parametricMode = false), "Graphic")
                powerampPresetId = preset.id
            }
            preset.id == "mode:parametric" -> {
                AppSettings.setPowerampEqState(poweramp.copy(parametricMode = true), "Parametric")
                powerampPresetId = preset.id
            }
            preset.id.startsWith(PawsEqStore.USER_ID_PREFIX) -> {
                val stored = PawsEqStore.loadUserPreset(context, preset.name)
                if (stored == null) toast("Preset could not be read") else {
                    AppSettings.setPowerampEqState(stored.copy(volume = poweramp.volume), preset.name)
                    powerampPresetId = preset.id
                }
            }
            preset.id.startsWith(PawsBuiltInPresets.ID_PREFIX) -> {
                PawsBuiltInPresets.byId(preset.id)?.let { builtIn ->
                    AppSettings.setPowerampEqState(builtIn.applyTo(poweramp), builtIn.name)
                    powerampPresetId = preset.id
                }
            }
            else -> {
                val rowId = autoEqPresetRowId(preset.id)
                val db = autoEqDb
                if (rowId == null || db == null) {
                    toast("AutoEq database is not open")
                } else {
                    scope.launch {
                        val loaded = withContext(Dispatchers.IO) { runCatching { db.get(rowId) }.getOrNull() }
                        if (loaded != null) {
                            AppSettings.setPowerampEqState(loaded.toPowerampHubState(poweramp), loaded.name)
                            powerampPresetId = preset.id
                            onApplied()
                        } else {
                            toast("AutoEq preset could not be decoded")
                        }
                    }
                }
            }
        }
    }

    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val content = poweramp.toPeqPreset(powerampPresetName).let(PeqV1Codec::generateContent)
        scope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openOutputStream(uri)?.use { it.write(content.toByteArray()) } ?: error("no stream")
                }.isSuccess
            }
            toast(if (ok) "Preset exported" else "Export failed")
        }
    }

    fun onPresetAction(action: ReferencePresetAction, preset: AudioPreset?) {
        when (action) {
            ReferencePresetAction.SHARE -> {
                if (preset == null || preset.id == powerampPresetId) sharePoweramp()
                else scope.launch {
                    presetState(preset)?.let { s ->
                        shareText(s.toPeqPreset(preset.name).let(PeqV1Codec::generateContent), "Share ${preset.name}")
                    }
                }
            }
            ReferencePresetAction.RENAME -> preset?.let { renameUserPreset = it.name }
            ReferencePresetAction.DELETE -> preset?.takeIf { it.id.startsWith(PawsEqStore.USER_ID_PREFIX) }?.let {
                PawsEqStore.deleteUserPreset(context, it.name)
                userPresetNames = PawsEqStore.userPresetNames(context)
            }
            ReferencePresetAction.SAVE, ReferencePresetAction.DUPLICATE -> saveAsDialog = true
            ReferencePresetAction.IMPORT -> import(OutputEditor.POWERAMP)
            ReferencePresetAction.RESET -> restoreDefaultsDialog = true
        }
    }

    val neutralMseb = AudioPreset("neutral", "Neutral", setOf(AudioPresetTag.BUILT_IN))
    val userMseb = AudioPreset("user", mseb.presetName, setOf(AudioPresetTag.USER))

    if (presetsGlass != null) {
        PawsPresetPopup(
            presets = pawsPresets,
            selectedPresetId = powerampPresetId.takeUnless { it == "user" }
                ?: pawsPresets.firstOrNull { it.name == powerampPresetName }?.id,
            responsePreviewFor = autoEqPreviewLoader,
            onSelect = { preset ->
                // Picking a preset is asking to hear it.
                fun finish() {
                    val now = AppSettings.powerampEqState.value
                    if (!now.equEnabled) AppSettings.setPowerampEqState(now.copy(equEnabled = true))
                    onEditorDismiss?.invoke()
                }
                // A headphone preset is read from the database first, and
                // closing the list would drop that read.
                val fromDatabase = autoEqPresetRowId(preset.id) != null
                applyPawsPreset(preset, onApplied = ::finish)
                if (!fromDatabase) finish()
            },
            onAction = ::onPresetAction,
            onDismiss = { onEditorDismiss?.invoke() },
            surface = presetsGlass,
        )
    } else ProviderAudioTheme(provider = providerAxes.ui, surface = ProviderAudioSurface.EQ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (!editorOnly) {
            PowerampEqLauncherTile(
                state = poweramp,
                selectedPresetName = if (powerampPresetId == PowerampPresetIdentity.FLAT_ID) {
                    PowerampPresetIdentity.FLAT_NAME
                } else {
                    powerampPresetName
                },
                onOpenHub = {
                    editor = OutputEditor.POWERAMP
                    powerampUi = powerampUi.copy(presetsVisible = false, contextPresetId = null)
                },
                onOpenPresets = {
                    editor = OutputEditor.POWERAMP
                    powerampUi = powerampUi.copy(presetsVisible = true)
                },
                processing = powerampProcessing,
            )
            ReferenceLauncherTile(
                title = "Sound Character",
                subtitle = "${mseb.presetName} · ${if (mseb.enabled) "On" else "Off"} · hold to share",
                onClick = { editor = OutputEditor.MSEB },
                onLongClick = ::shareMseb,
            )
            }

            when (editor) {
                OutputEditor.POWERAMP, OutputEditor.MSEB -> {
                    PawsEqScreen(
                        // The Volume knob is the listener's real level, the one
                        // the player bar and the hardware keys move — not the
                        // copy stored in the EQ snapshot, which goes stale.
                        state = poweramp.copy(volume = systemVolume),
                        mseb = mseb,
                        initialPage = if (editor == OutputEditor.MSEB) PowerampEqPage.MSEB else powerampUi.page,
                        presetName = powerampPresetName,
                        presets = pawsPresets,
                        selectedPresetId = powerampPresetId,
                        processing = pawsProcessing,
                        openPresets = powerampUi.presetsVisible,
                        onStateChange = { next ->
                            if (next.volume != systemVolume) {
                                // The dial is the listener's level: the system stream,
                                // and so the player bar, follow it. Nothing else moved.
                                PlayerPlatform.host.volume.set(next.volume)
                            } else {
                                val saved = next.copy(volume = poweramp.volume)
                                AppSettings.setPowerampEqState(saved)
                                // Auto Save: the selected user preset follows the edit.
                                if (AppSettings.audiophileAudioState.value.equalizer.autoSave &&
                                    powerampPresetName in userPresetNames
                                ) {
                                    PawsEqStore.saveUserPreset(context, powerampPresetName, AppSettings.powerampEqState.value)
                                }
                            }
                        },
                        onMsebChange = AppSettings::setHibyMsebState,
                        onRestore = { snapshot ->
                            AppSettings.setPowerampEqState(snapshot.eq.copy(volume = poweramp.volume), snapshot.presetName)
                            AppSettings.setHibyMsebState(snapshot.mseb)
                            powerampPresetId = snapshot.presetId ?: "user"
                            // Auto Save follows an undo as it follows an edit.
                            if (AppSettings.audiophileAudioState.value.equalizer.autoSave &&
                                snapshot.presetName in userPresetNames
                            ) {
                                PawsEqStore.saveUserPreset(context, snapshot.presetName, AppSettings.powerampEqState.value)
                            }
                        },
                        onPresetSelected = { applyPawsPreset(it) },
                        onPresetAction = ::onPresetAction,
                        onMenu = { action ->
                            when (action) {
                                PawsEqMenuAction.SAVE_ASSIGN -> saveAsDialog = true
                                PawsEqMenuAction.RENAME -> renamePoweramp = true
                                PawsEqMenuAction.SHARE -> sharePoweramp()
                                PawsEqMenuAction.EXPORT -> exportLauncher.launch(
                                    powerampPresetName.replace(Regex("[^A-Za-z0-9 _.-]+"), "_").ifBlank { "preset" } + ".txt",
                                )
                                PawsEqMenuAction.IMPORT -> import(OutputEditor.POWERAMP)
                                PawsEqMenuAction.RESTORE_DEFAULTS -> restoreDefaultsDialog = true
                            }
                        },
                        onMsebAction = { action ->
                            when (action) {
                                HiByPresetAction.SAVE -> {
                                    AppSettings.setHibyMsebState(mseb.copy(presetName = "User preset"))
                                    toast("Sound character preset saved")
                                }
                                HiByPresetAction.IMPORT -> import(OutputEditor.MSEB)
                                HiByPresetAction.SHARE -> shareMseb()
                            }
                        },
                        onClose = ::closeEditor,
                        responsePreviewFor = autoEqPreviewLoader,
                    )
                }
                OutputEditor.NONE -> Unit
            }
        }
    }

    if (saveAsDialog) {
        PawsNameDialog("Save/Assign preset", powerampPresetName.takeUnless { it == "Graphic" || it == "Parametric" } ?: "My preset", { saveAsDialog = false }) { name ->
            PawsEqStore.saveUserPreset(context, name, poweramp)
            userPresetNames = PawsEqStore.userPresetNames(context)
            AppSettings.setPowerampEqState(poweramp, name)
            powerampPresetId = PawsEqStore.USER_ID_PREFIX + name
            toast("Saved \"$name\"")
        }
    }
    renameUserPreset?.let { from ->
        PawsNameDialog("Rename preset", from, { renameUserPreset = null }) { to ->
            PawsEqStore.renameUserPreset(context, from, to)
            userPresetNames = PawsEqStore.userPresetNames(context)
            if (powerampPresetId == PawsEqStore.USER_ID_PREFIX + from) {
                AppSettings.setPowerampEqState(poweramp, to)
                powerampPresetId = PawsEqStore.USER_ID_PREFIX + to
            }
        }
    }
    if (restoreDefaultsDialog) {
        AlertDialog(
            onDismissRequest = { restoreDefaultsDialog = false },
            containerColor = androidx.compose.ui.graphics.Color(0xFF1E1E1E),
            title = { Text("Restore Defaults") },
            text = { Text("The equalizer returns to Flat: all band gains, preamp and tone are reset to zero.") },
            dismissButton = { TextButton(onClick = { restoreDefaultsDialog = false }) { Text("Cancel") } },
            confirmButton = {
                TextButton(onClick = {
                    restoreDefaultsDialog = false
                    AppSettings.setPowerampEqState(
                        poweramp.copy(
                            preampDb = 0f,
                            bands = if (poweramp.parametricMode) poweramp.bands.map { it.copy(gainDb = 0f) } else PowerampEqDefaults.bands,
                            leftBands = null,
                            rightBands = null,
                            bassGain = 0f,
                            trebleGain = 0f,
                        ),
                        PowerampPresetIdentity.FLAT_NAME,
                    )
                    powerampPresetId = PawsBuiltInPresets.ID_PREFIX + "Flat"
                }) { Text("Restore Defaults") }
            },
        )
    }

    if (renamePoweramp || renameMseb) {
        val initial = when {
            renamePoweramp -> powerampPresetName
            else -> mseb.presetName
        }
        var name by remember(initial) { mutableStateOf(initial) }
        AlertDialog(
            onDismissRequest = {
                renamePoweramp = false; renameMseb = false
            },
            title = { Text("Rename preset") },
            text = {
                OutlinedTextField(value = name, onValueChange = { name = it }, singleLine = true, label = { Text("Name") })
            },
            dismissButton = {
                TextButton(onClick = { renamePoweramp = false; renameMseb = false }) { Text("Cancel") }
            },
            confirmButton = {
                TextButton(onClick = {
                    val clean = name.trim()
                    if (clean.isNotEmpty()) {
                        when {
                            renamePoweramp -> {
                                if (powerampPresetId.startsWith(PawsEqStore.USER_ID_PREFIX)) {
                                    PawsEqStore.renameUserPreset(context, powerampPresetName, clean)
                                    userPresetNames = PawsEqStore.userPresetNames(context)
                                    powerampPresetId = PawsEqStore.USER_ID_PREFIX + clean
                                }
                                AppSettings.setPowerampEqState(poweramp, clean)
                            }
                            renameMseb -> AppSettings.setHibyMsebState(mseb.copy(presetName = clean))
                        }
                    }
                    renamePoweramp = false; renameMseb = false
                }) { Text("Save") }
            },
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ReferenceLauncherTile(
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    tuneIcon: Boolean = false,
) {
    Surface(
        modifier = Modifier.fillMaxWidth().heightIn(min = 68.dp).combinedClickable(
            onClick = onClick,
            onLongClick = onLongClick,
            onLongClickLabel = "Share $title preset",
        ),
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(
                imageVector = if (tuneIcon) Icons.Rounded.Tune else Icons.Rounded.GraphicEq,
                contentDescription = null,
                modifier = Modifier.size(28.dp),
                tint = MaterialTheme.colorScheme.primary,
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = "Open $title")
        }
    }
}

@Composable
private fun EditorStatus(text: String) {
    Text(
        text = text,
        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

private fun PowerampEqState.toPeqPreset(name: String) = PeqPreset(
    name = name,
    description = "Equalizer export. Balance, tempo, volume and reverb are not PEQ fields.",
    preampDb = preampDb.toDouble().coerceIn(-24.0, 24.0),
    bands = normalized().bands.map { band ->
        WirePeqBand(0, band.frequencyHz.toDouble(), band.enabled, band.gainDb.toDouble(), band.q.toDouble())
    },
)

private fun MsebState.toWirePreset() = MsebPreset(
    datalist = normalized().values.map { it.toInt().coerceIn(-100, 100) },
    range = range,
    result = normalized().values.map { it.toInt().coerceIn(-100, 100) },
    name = presetName,
)

private fun MsebPreset.toEditorState(enabled: Boolean) = MsebState(
    enabled = enabled,
    presetName = name?.takeIf { it.isNotBlank() } ?: "Imported sound character",
    // MSEB v1 deliberately has no preamp field; never invent one on import.
    preampDb = 0f,
    range = range,
    values = datalist.map { it.toFloat().coerceIn(-100f, 100f) },
).normalized()

private fun PeqPreset.toPowerampState(current: PowerampEqState) = current.copy(
    parametricMode = true,
    preampDb = preampDb.toFloat(),
    bands = bands.map { band ->
        PowerampEqBand(
            frequencyHz = band.frequencyHz.toFloat(),
            gainDb = band.gainDb.toFloat(),
            q = band.q.toFloat(),
            enabled = band.enabled,
        )
    },
).normalized()

/** Prefix marking a browser preset row that came from the packaged auto_eq.db. */
internal const val AUTO_EQ_PRESET_ID_PREFIX = "autoeq:"

/** Upper bound on decoded AutoEq thumbnail band sets kept in memory. */
private const val AUTO_EQ_PREVIEW_CACHE_LIMIT = 384

/**
 * Maps one AutoEq row to a browser preset. The row's meta becomes the subtitle, so the
 * browser's client-side query filter matches name OR meta; both graphic and parametric
 * rows are tagged and reachable through their filter chips.
 */
internal fun autoEqEntryToAudioPreset(entry: AutoEqEntry): AudioPreset = AudioPreset(
    id = AUTO_EQ_PRESET_ID_PREFIX + entry.id,
    name = entry.name,
    subtitle = entry.source,
    tags = setOf(
        AudioPresetTag.AUTO_EQ,
        if (entry.parametric) AudioPresetTag.PARAMETRIC else AudioPresetTag.GRAPHIC,
    ),
)

/** Extracts the auto_eq.db row id from a browser preset id, or null for non-AutoEq ids. */
internal fun autoEqPresetRowId(presetId: String): Long? =
    if (presetId.startsWith(AUTO_EQ_PRESET_ID_PREFIX)) {
        presetId.removePrefix(AUTO_EQ_PRESET_ID_PREFIX).toLongOrNull()
    } else {
        null
    }

/**
 * Applies a decoded AutoEq row to the Poweramp hub state. Parametric rows (10 regular
 * bands) map exactly; graphic rows carry 32 bands and the 10-band hub keeps the first
 * ten after normalization — the full row stays reachable in the browser and in the
 * packaged auto_eq.db itself.
 */
/**
 * Decoded AutoEq row -> display bands for the browser's real biquad FR thumbnail.
 * Graphic rows use the count-matched logarithmic peaking Q; parametric rows keep their
 * decoded Q and map shelf/peak filter types.
 */
internal fun AutoEqPreset.toPowerampPreviewBands(): List<PowerampEqBand> {
    val fallbackQ = PowerampEqDefaults.previewQ(regularBands.size)
    return regularBands.map { band ->
        PowerampEqBand(
            frequencyHz = band.frequencyHz.toFloat(),
            gainDb = band.gain,
            q = band.q ?: fallbackQ,
            enabled = band.enabled,
            shape = when (band.type) {
                PawsBandType.LOW_SHELF -> PowerampFilterShape.LOW_SHELF
                PawsBandType.HIGH_SHELF -> PowerampFilterShape.HIGH_SHELF
                else -> PowerampFilterShape.PEAK
            },
        )
    }
}

internal fun AutoEqPreset.toPowerampHubState(current: PowerampEqState): PowerampEqState = current.copy(
    parametricMode = parametric,
    preampDb = preamp,
    bands = regularBands.map { band ->
        PowerampEqBand(
            frequencyHz = band.frequencyHz.toFloat(),
            gainDb = band.gain,
            q = band.q ?: 1f,
            enabled = band.enabled,
        )
    },
).normalized()
