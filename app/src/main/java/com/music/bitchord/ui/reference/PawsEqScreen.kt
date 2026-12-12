package com.music.bitchord.ui.reference

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.roundToInt

/** Actions of the equalizer's ⋮ menu that need the host (files, sharing). */
enum class PawsEqMenuAction { SAVE_ASSIGN, RENAME, SHARE, EXPORT, IMPORT, RESTORE_DEFAULTS }

private val PawsDialogColors = darkColorScheme(
    primary = PawsColors.Green,
    surface = Color(0xFF1E1E1E),
    onSurface = Color.White,
    surfaceContainer = Color(0xFF242424),
    background = Color.Black,
)

/**
 * Poweramp's equalizer, as one full-window page: four tabs (EQ, MSEB,
 * balance/tempo/volume, reverb), the fader bank or band cards, the response
 * strip that also scrolls them, the status line, and the pill row.
 *
 * Every control writes the same [PowerampEqState]/[MsebState] snapshots the
 * audio path already reads; nothing here processes sound itself.
 */
@Composable
fun PawsEqScreen(
    state: PowerampEqState,
    mseb: MsebState,
    initialPage: PowerampEqPage,
    presetName: String,
    presets: List<AudioPreset>,
    selectedPresetId: String?,
    processing: PowerampProcessingState,
    openPresets: Boolean,
    onStateChange: (PowerampEqState) -> Unit,
    onMsebChange: (MsebState) -> Unit,
    onPresetSelected: (AudioPreset) -> Unit,
    onPresetAction: (ReferencePresetAction, AudioPreset?) -> Unit,
    onMenu: (PawsEqMenuAction) -> Unit,
    onMsebAction: (HiByPresetAction) -> Unit,
    onClose: () -> Unit,
    responsePreviewFor: (suspend (AudioPreset) -> List<PowerampEqBand>?)? = null,
) {
    val context = LocalContext.current
    var page by rememberSaveable { mutableStateOf(initialPage) }
    var presetsOpen by rememberSaveable { mutableStateOf(openPresets) }
    var locked by remember { mutableStateOf(PawsEqStore.isLocked(context)) }
    val model = state.normalized()

    Dialog(
        onDismissRequest = onClose,
        properties = DialogProperties(
            dismissOnBackPress = true,
            dismissOnClickOutside = false,
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
        ),
    ) {
        MaterialTheme(colorScheme = PawsDialogColors) {
            Column(
                Modifier
                    .fillMaxSize()
                    .background(PawsColors.Page)
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .padding(horizontal = 8.dp),
            ) {
                PawsTabBar(page = page, onPage = { page = it })
                Spacer(Modifier.height(10.dp))
                when (page) {
                    PowerampEqPage.EQUALIZER -> PawsEqualizerPage(
                        state = model,
                        presetName = presetName,
                        processing = processing,
                        locked = locked,
                        onStateChange = onStateChange,
                        onOpenPresets = { presetsOpen = true },
                        onLockChange = { locked = it; PawsEqStore.setLocked(context, it) },
                        onMenu = onMenu,
                    )
                    PowerampEqPage.MSEB -> PawsMsebPage(mseb, locked, onMsebChange, onMsebAction)
                    PowerampEqPage.PLAYBACK -> PawsPlaybackPage(model, locked, onStateChange)
                    PowerampEqPage.REVERB -> PawsReverbPage(model, locked, onStateChange)
                }
            }
            if (presetsOpen) {
                PawsPresetPopup(
                    presets = presets,
                    selectedPresetId = selectedPresetId,
                    responsePreviewFor = responsePreviewFor,
                    onSelect = { onPresetSelected(it); presetsOpen = false },
                    onAction = onPresetAction,
                    onDismiss = { presetsOpen = false },
                )
            }
        }
    }
}

@Composable
private fun PawsTabBar(page: PowerampEqPage, onPage: (PowerampEqPage) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .height(52.dp)
            .clip(CircleShape)
            .background(PawsColors.Bar),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PowerampEqPage.entries.forEach { entry ->
            Box(
                Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .clickable { onPage(entry) },
                contentAlignment = Alignment.Center,
            ) {
                PawsTabIcon(entry, selected = entry == page)
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Page 1: equalizer and tone
// ---------------------------------------------------------------------------

@Composable
private fun ColumnScope.PawsEqualizerPage(
    state: PowerampEqState,
    presetName: String,
    processing: PowerampProcessingState,
    locked: Boolean,
    onStateChange: (PowerampEqState) -> Unit,
    onOpenPresets: () -> Unit,
    onLockChange: (Boolean) -> Unit,
    onMenu: (PawsEqMenuAction) -> Unit,
) {
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    var editing by remember { mutableStateOf<PawsEdit?>(null) }
    // Settings › Equalizer › Equalizer Values / Tone Values.
    val eqSettings by androidx.compose.runtime.produceState(
        com.music.bitchord.data.settings.AppSettings.audiophileAudioState.value.equalizer,
    ) {
        com.music.bitchord.data.settings.AppSettings.audiophileAudioState.collect { value = it.equalizer }
    }
    // Sized from this screen, not from the phone the reference was filmed
    // on: the preamp panel and exactly eight bands fill the width, and the
    // tone knobs scale with it.
    val screenW = androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp.dp
    val preampW = (screenW * 0.135f).coerceIn(50.dp, 64.dp)
    val bandW = ((screenW - 16.dp - preampW - 8.dp) / 8).coerceIn(34.dp, 52.dp)
    val toneKnob = (screenW * 0.17f).coerceIn(56.dp, 80.dp)
    val channelBands = state.effectiveBands()
    val eqOn = state.equEnabled && !locked
    val maxDb = if (state.extendedRange) 50f else PowerampEqDefaults.MAX_DB

    fun setBand(index: Int, update: (PowerampEqBand) -> PowerampEqBand) =
        onStateChange(PowerampEqReducer.updateChannelBand(state, state.channelMode, index, update))

    Row(Modifier.weight(1f).fillMaxWidth()) {
        run {
            // Preamp in its own darker panel, fixed while the bands scroll.
            Column(
                Modifier
                    .width(preampW)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(26.dp))
                    .background(PawsColors.Panel)
                    .padding(vertical = 10.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                PawsFader(
                    value = state.preampDb,
                    range = -maxOf(15f, maxDb)..maxOf(15f, maxDb),
                    onValueChange = { onStateChange(PowerampEqReducer.setPreamp(state, it)) },
                    modifier = Modifier.weight(1f).width(preampW - 6.dp),
                    fillStart = 0.5f,
                    enabled = eqOn,
                    description = "Preamp",
                    onLongPress = { editing = PawsEdit.Preamp },
                )
                PawsCaption("Preamp", pawsDb(state.preampDb), onLongPress = { editing = PawsEdit.Preamp })
            }
        }
        LazyRow(
            state = listState,
            modifier = Modifier.weight(1f).fillMaxHeight(),
            contentPadding = PaddingValues(start = 4.dp, end = if (state.parametricMode) 4.dp else 0.dp),
            horizontalArrangement = Arrangement.spacedBy(if (state.parametricMode) 10.dp else 0.dp),
        ) {
            if (!state.parametricMode) {
                itemsIndexed(channelBands, key = { i, _ -> "g$i" }) { index, band ->
                    Column(
                        Modifier.width(bandW).fillMaxHeight().padding(vertical = 10.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        PawsFader(
                            value = band.gainDb,
                            range = -maxDb..maxDb,
                            onValueChange = { v -> setBand(index) { it.copy(gainDb = v) } },
                            modifier = Modifier.weight(1f).width(bandW),
                            enabled = eqOn,
                            description = "${pawsFrequencyLabel(band.frequencyHz)} band",
                            onLongPress = { editing = PawsEdit.Gain(index) },
                        )
                        PawsCaption(
                            pawsFrequencyLabel(band.frequencyHz),
                            pawsBandValue(band.gainDb, maxDb, eqSettings.eqValueLabels),
                            onLongPress = { editing = PawsEdit.Gain(index) },
                        )
                    }
                }
            } else {
                itemsIndexed(channelBands, key = { i, _ -> "p$i" }) { index, band ->
                    PawsBandCard(
                        index = index,
                        band = band,
                        channel = state.channelMode,
                        maxDb = maxDb,
                        enabled = eqOn,
                        canDelete = channelBands.size > PowerampEqDefaults.MIN_BAND_COUNT,
                        onBand = { update -> setBand(index, update) },
                        onChannel = {
                            val next = PowerampChannelMode.entries[(state.channelMode.ordinal + 1) % PowerampChannelMode.entries.size]
                            onStateChange(PowerampEqReducer.setChannelMode(state, next))
                        },
                        onDelete = { onStateChange(PowerampEqReducer.removeBand(state, index)) },
                        onEdit = { editing = it },
                    )
                }
                item(key = "add") {
                    Column(
                        Modifier.fillMaxHeight().padding(horizontal = 12.dp),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Row(
                            Modifier
                                .height(36.dp)
                                .clip(CircleShape)
                                .border(1.5.dp, PawsColors.Outline, CircleShape)
                                .clickable(enabled = eqOn && channelBands.size < PowerampEqDefaults.MAX_BAND_COUNT) {
                                    onStateChange(pawsAddParametricBand(state))
                                    scope.launch { listState.animateScrollToItem(channelBands.size) }
                                }
                                .padding(horizontal = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(Icons.Rounded.Add, null, tint = Color.White, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Add Band", style = PawsLabel.copy(fontSize = 15.sp))
                        }
                        Spacer(Modifier.height(14.dp))
                        Text("Long press value to edit", style = PawsValue.copy(fontSize = 12.sp))
                    }
                }
            }
        }
    }

    Spacer(Modifier.height(8.dp))
    PawsResponseStrip(state = state, bands = channelBands, maxDb = maxDb, listState = listState)
    Spacer(Modifier.height(10.dp))
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Text(
            pawsStatusLine(state, processing, locked),
            modifier = Modifier
                .clip(CircleShape)
                .background(PawsColors.Bar)
                .padding(horizontal = 14.dp, vertical = 4.dp),
            style = PawsLabel.copy(fontSize = 12.sp),
        )
    }
    Spacer(Modifier.height(10.dp))
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        PawsTogglePill("Equ", state.equEnabled, { onStateChange(state.copy(equEnabled = !state.equEnabled)) }, enabled = !locked)
        Spacer(Modifier.weight(0.25f))
        PawsOutlinePill(presetName.ifBlank { "Preset" }, onOpenPresets, Modifier.weight(1f), enabled = !locked)
        Spacer(Modifier.weight(0.25f))
        var menuOpen by remember { mutableStateOf(false) }
        Box {
            Box(
                Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .border(1.5.dp, PawsColors.Outline, CircleShape)
                    .clickable { menuOpen = true },
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Rounded.MoreVert, "More", tint = Color.White, modifier = Modifier.size(20.dp)) }
            PawsEqMenu(
                expanded = menuOpen,
                locked = locked,
                onDismiss = { menuOpen = false },
                onLock = { onLockChange(!locked) },
                onAction = onMenu,
            )
        }
    }
    Spacer(Modifier.height(8.dp))
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            PawsTogglePill("Tone", state.toneEnabled, { onStateChange(state.copy(toneEnabled = !state.toneEnabled)) }, enabled = !locked)
            PawsTogglePill("Limit", state.limiterEnabled, { onStateChange(state.copy(limiterEnabled = !state.limiterEnabled)) }, enabled = !locked)
        }
        Spacer(Modifier.width(14.dp))
        listOf("Bass" to state.bassGain, "Treble" to state.trebleGain).forEach { (label, value) ->
            val edit = if (label == "Bass") PawsEdit.Bass else PawsEdit.Treble
            PawsCaption(
                label,
                pawsToneValue(value, eqSettings.toneValueLabels),
                modifier = Modifier.padding(bottom = 26.dp),
                align = Alignment.Start,
                onLongPress = { editing = edit },
            )
            PawsKnob(
                value = value,
                range = 0f..1f,
                onValueChange = { v ->
                    onStateChange(if (label == "Bass") PowerampEqReducer.setBass(state, v) else PowerampEqReducer.setTreble(state, v))
                },
                modifier = Modifier.weight(1f),
                diameter = toneKnob,
                enabled = state.toneEnabled && !locked,
                description = label,
                valueText = "${(value * 100).roundToInt()}%",
                onLongPress = { editing = edit },
            )
        }
    }
    Spacer(Modifier.height(10.dp))

    editing?.let { edit ->
        PawsEditDialog(edit, state, maxDb, onStateChange) { editing = null }
    }
}

/** A parametric band added after the last one, an octave above it, flat. */
internal fun pawsAddParametricBand(state: PowerampEqState): PowerampEqState {
    val current = state.normalized()
    if (current.bands.size >= PowerampEqDefaults.MAX_BAND_COUNT) return current
    fun grow(list: List<PowerampEqBand>?): List<PowerampEqBand>? = list?.let {
        val last = it.maxOfOrNull { b -> b.frequencyHz } ?: 1000f
        it + PowerampEqBand(frequencyHz = (last * 2f).coerceAtMost(PowerampEqDefaults.MAX_FREQUENCY_HZ), q = 1f)
    }
    return current.copy(
        bands = grow(current.bands)!!,
        leftBands = grow(current.leftBands),
        rightBands = grow(current.rightBands),
    )
}

internal fun pawsStatusLine(state: PowerampEqState, processing: PowerampProcessingState, locked: Boolean): String {
    if (processing == PowerampProcessingState.SAVED_ONLY) return "BIT PERFECT · DSP BYPASSED"
    if (processing == PowerampProcessingState.UNAVAILABLE) return "SAVED ONLY · EQ NOT IN PATH"
    val parts = buildList {
        if (state.equEnabled) add("EQ " + (if (state.parametricMode) "PARAM " else "") + state.bands.size)
        if (state.toneEnabled) add("TON")
        if (state.limiterEnabled) add("LMT")
        if (state.reverb.enabled) add("RVB")
        if (state.tempo != 1f) add("TEMPO")
        if (state.monoEnabled) add("MONO")
        if (locked) add("LOCKED")
        if (processing == PowerampProcessingState.ARMED) add("ARMED")
    }
    return if (parts.isEmpty()) "DSP OFF" else parts.joinToString(" ")
}

@Composable
private fun PawsEqMenu(
    expanded: Boolean,
    locked: Boolean,
    onDismiss: () -> Unit,
    onLock: () -> Unit,
    onAction: (PawsEqMenuAction) -> Unit,
) {
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismiss,
        containerColor = Color(0xFF262626),
        shape = RoundedCornerShape(18.dp),
    ) {
        @Composable
        fun item(label: String, check: Boolean = false, enabled: Boolean = true, onClick: () -> Unit) {
            DropdownMenuItem(
                text = { Text(label, color = if (enabled) Color.White else PawsColors.TextOff, fontWeight = FontWeight.SemiBold) },
                trailingIcon = if (check) ({ Icon(Icons.Rounded.Check, null, tint = Color.White) }) else null,
                enabled = enabled,
                onClick = { onDismiss(); onClick() },
            )
        }
        item("Lock", check = locked, onClick = onLock)
        item("Save/Assign", enabled = !locked) { onAction(PawsEqMenuAction.SAVE_ASSIGN) }
        item("Rename", enabled = !locked) { onAction(PawsEqMenuAction.RENAME) }
        item("Share") { onAction(PawsEqMenuAction.SHARE) }
        item("Export") { onAction(PawsEqMenuAction.EXPORT) }
        item("Import", enabled = !locked) { onAction(PawsEqMenuAction.IMPORT) }
        item("Restore Defaults", enabled = !locked) { onAction(PawsEqMenuAction.RESTORE_DEFAULTS) }
    }
}

/**
 * The curve under the faders: the real biquad response of the current bands.
 * The lighter window marks which bands are on screen; dragging the strip
 * scrolls the bank, as on the reference.
 */
/**
 * Poweramp's FrequencyResponseScroller, drawn as its code draws it.
 *
 * Graphic mode: one point per band, spread from the left edge to the right
 * edge, joined by cubics whose control points sit at each segment's middle
 * (so the line is flat at every band). The band's range spans the full
 * height. The line is 2 dp, coloured by a vertical gradient: red at the top,
 * #FFCC00, green #00FF00 at 0 dB, #01F4FF, blue at the bottom.
 *
 * Parametric mode: each band's own response (20 Hz..24 kHz at 48 kHz, ±15 dB
 * over the height), filled and outlined in its card colour.
 *
 * Bass and treble: shelves 30% of the width wide, rising from the bottom to
 * (dial × height), filled #28FFFFFF with a 1.5 dp #AAFFFFFF outline.
 *
 * The lighter window is the part of the bands on screen. A tap outside it
 * glides the bands there (350 ms); a drag moves them with the finger.
 */
@Composable
private fun PawsResponseStrip(
    state: PowerampEqState,
    bands: List<PowerampEqBand>,
    maxDb: Float,
    listState: androidx.compose.foundation.lazy.LazyListState,
) {
    val screenH = androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp
    val screenW = androidx.compose.ui.platform.LocalConfiguration.current.smallestScreenWidthDp
    // eq_frs_height for portrait phones, from Poweramp's dimens buckets.
    val stripHeight = when {
        screenW >= 380 && screenH >= 750 -> 64.dp
        screenW >= 360 && screenH >= 730 -> 60.dp
        screenW >= 360 && screenH >= 708 -> 54.dp
        screenW >= 360 && screenH >= 640 -> 48.dp
        else -> 30.dp
    }
    val corner = 16.dp
    val scope = rememberCoroutineScope()
    var pressed by remember { mutableStateOf(false) }

    // Scroll geometry of the band row: total content, viewport, offset (px).
    val geometry by remember {
        derivedStateOf {
            val info = listState.layoutInfo
            val items = info.visibleItemsInfo
            val viewport = (info.viewportEndOffset - info.viewportStartOffset).toFloat()
            if (items.isEmpty() || info.totalItemsCount == 0) {
                Triple(0f, viewport, 0f)
            } else {
                val itemSize = items.first().size.toFloat()
                val spacing = info.mainAxisItemSpacing.toFloat()
                val total = info.beforeContentPadding + info.afterContentPadding +
                    info.totalItemsCount * itemSize + (info.totalItemsCount - 1) * spacing
                val first = items.first()
                val offset = first.index * (itemSize + spacing) - first.offset
                Triple(total, viewport, offset.coerceAtLeast(0f))
            }
        }
    }
    val (contentTotal, contentVisible, contentOffset) = geometry

    val parametricResponses = remember(bands, state.parametricMode) {
        if (!state.parametricMode) emptyList()
        else {
            val freqs = FloatArray(200) { i -> (20.0 * Math.pow(24_000.0 / 20.0, i / 199.0)).toFloat() }
            bands.map { b -> b to PowerampEqResponse.bandsResponseDb(listOf(b.copy(enabled = true)), freqs) }
        }
    }

    Canvas(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp)
            .height(stripHeight)
            .clip(RoundedCornerShape(corner))
            .background(Color(0xFF212121))
            .pointerInput(Unit) {
                detectTapGestures(
                    onPress = {
                        pressed = true
                        tryAwaitRelease()
                        pressed = false
                    },
                    onTap = { pos ->
                        val (total, visible, offset) = geometry
                        if (total <= visible) return@detectTapGestures
                        val k = size.width / total
                        val left = offset * k
                        val right = left + visible * k
                        if (pos.x in left..right) return@detectTapGestures
                        var f = (pos.x / size.width).coerceIn(0f, 1f)
                        f = when {
                            f < 0.1f -> 0f
                            f > 0.9f -> 1f
                            else -> f
                        }
                        val target = f * (total - visible)
                        scope.launch {
                            listState.animateScrollBy(
                                target - offset,
                                androidx.compose.animation.core.tween(350, easing = androidx.compose.animation.core.FastOutSlowInEasing),
                            )
                        }
                    },
                )
            }
            .pointerInput(Unit) {
                detectHorizontalDragGestures(
                    onDragStart = { pressed = true },
                    onDragEnd = { pressed = false },
                    onDragCancel = { pressed = false },
                ) { change, dx ->
                    change.consume()
                    val (total, _, _) = geometry
                    if (total <= 0f) return@detectHorizontalDragGestures
                    listState.dispatchRawDelta(dx * total / size.width)
                }
            },
    ) {
        val w = size.width
        val h = size.height
        // The window over the bands on screen.
        if (contentTotal > contentVisible && contentTotal > 0f) {
            val k = w / contentTotal
            val left = contentOffset * k
            drawRoundRect(
                if (pressed) Color(0x33FFFFFF) else Color(0x11FFFFFF),
                topLeft = Offset(left, 0f),
                size = Size(contentVisible * k, h),
                cornerRadius = CornerRadius(corner.toPx()),
            )
        }
        // Back line at 0 dB.
        drawLine(Color(0xFF777777), Offset(0f, h / 2f), Offset(w, h / 2f), strokeWidth = 1f)

        // Bass and treble shelves.
        if (state.toneEnabled) {
            val g = 1.5.dp.toPx()
            val th = h - g
            val shelfW = 0.3f * w
            fun shelf(level: Float, fromLeft: Boolean) {
                if (level <= 0f) return
                val y0 = (1f - level.coerceIn(0f, 1f)) * th
                val x0 = if (fromLeft) 0f else w
                val xe = if (fromLeft) shelfW else w - shelfW
                val outline = Path().apply {
                    moveTo(x0, y0)
                    cubicTo(xe, y0, xe, th, xe, th)
                }
                val area = Path().apply {
                    addPath(outline)
                    lineTo(x0, th)
                    close()
                }
                translate(top = g / 2f) {
                    drawPath(area, Color(0x28FFFFFF))
                    drawPath(outline, Color(0xAAFFFFFF), style = Stroke(g))
                }
            }
            shelf(state.bassGain, fromLeft = true)
            shelf(state.trebleGain, fromLeft = false)
        }

        if (!state.equEnabled) return@Canvas
        if (!state.parametricMode) {
            val lw = 2.dp.toPx()
            val lh = h - lw
            val n = bands.size
            if (n >= 2) {
                val step = w / (n - 1)
                fun yOf(b: PowerampEqBand): Float {
                    val g = if (b.enabled) b.gainDb else 0f
                    return (1f - ((g / maxDb).coerceIn(-1f, 1f) + 1f) / 2f) * lh
                }
                val path = Path()
                var prevY = yOf(bands[0])
                path.moveTo(0f, prevY)
                var x = step
                for (i in 1 until n) {
                    val y = yOf(bands[i])
                    val mid = x - step / 2f
                    path.cubicTo(mid, prevY, mid, y, x, y)
                    prevY = y
                    x += step
                }
                translate(top = lw / 2f) {
                    drawPath(
                        path,
                        Brush.verticalGradient(
                            0f to Color(0xFFFF0000),
                            0.25f to Color(0xFFFFCC00),
                            0.5f to Color(0xFF00FF00),
                            0.75f to Color(0xFF01F4FF),
                            1f to Color(0xFF0000FF),
                            startY = 0f,
                            endY = lh,
                        ),
                        style = Stroke(lw),
                    )
                }
            }
        } else {
            val lw = 1.dp.toPx()
            val ph = h - lw
            val mid = ph / 2f
            val perDb = -(ph / 30f)
            parametricResponses.forEachIndexed { index, (band, values) ->
                if (!band.enabled) return@forEachIndexed
                val notch = band.shape == PowerampFilterShape.NOTCH
                val base = if (notch) ph else mid
                val path = Path().apply {
                    moveTo(-lw, base)
                    var last = mid
                    var drawing = true
                    values.forEachIndexed { i, db ->
                        val x = i.toFloat() / (values.size - 1) * w
                        when {
                            i == 0 -> { last = db * perDb + mid; lineTo(-lw, last) }
                            notch || kotlin.math.abs(db) > 0.08f -> { last = db * perDb + mid; lineTo(x, last); drawing = true }
                            drawing -> { lineTo(x, mid); last = mid; drawing = false }
                            else -> { moveTo(x, mid); last = mid }
                        }
                    }
                    lineTo(w + lw, last)
                    lineTo(w + lw, base)
                }
                val card = PawsColors.Cards[index % PawsColors.Cards.size]
                translate(top = lw / 2f) {
                    drawPath(path, pawsBandShade(card, 0.5f))
                    drawPath(path, pawsBandShade(card, 1f), style = Stroke(lw))
                }
            }
        }
    }
}

/** Poweramp brightens a band's colour for the graph: saturation and value doubled. */
private fun pawsBandShade(colour: Color, alpha: Float): Color {
    val hsv = FloatArray(3)
    android.graphics.Color.colorToHSV(colour.toArgb(), hsv)
    hsv[1] = (hsv[1] * 2f).coerceAtMost(1f)
    hsv[2] = (hsv[2] * 2f).coerceAtMost(1f)
    return Color(android.graphics.Color.HSVToColor((alpha * 255f + 0.5f).toInt(), hsv))
}

@Composable
private fun PawsBandCard(
    index: Int,
    band: PowerampEqBand,
    channel: PowerampChannelMode,
    maxDb: Float,
    enabled: Boolean,
    canDelete: Boolean,
    onBand: ((PowerampEqBand) -> PowerampEqBand) -> Unit,
    onChannel: () -> Unit,
    onDelete: () -> Unit,
    onEdit: (PawsEdit) -> Unit,
) {
    val colour = PawsColors.Cards[index % PawsColors.Cards.size]
    val live = enabled && band.enabled
    var shapeMenu by remember { mutableStateOf(false) }
    Box(
        Modifier
            .width(224.dp)
            .fillMaxHeight()
            .clip(RoundedCornerShape(26.dp))
            .background(if (band.enabled) colour else colour.copy(alpha = 0.35f))
            .padding(10.dp),
    ) {
        Row(Modifier.fillMaxSize()) {
            Column(Modifier.width(48.dp).fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally) {
                PawsFader(
                    value = band.gainDb,
                    range = -maxDb..maxDb,
                    onValueChange = { v -> onBand { it.copy(gainDb = v) } },
                    modifier = Modifier.weight(1f).width(46.dp),
                    enabled = live,
                    description = "Band ${index + 1} gain",
                    onLongPress = { onEdit(PawsEdit.Gain(index)) },
                )
                PawsTag("Gain", pawsDb(band.gainDb), onLongPress = { onEdit(PawsEdit.Gain(index)) })
            }
            Column(
                Modifier.weight(1f).fillMaxHeight(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                Box(
                    Modifier
                        .width(92.dp)
                        .height(30.dp)
                        .clip(CircleShape)
                        .background(Color.Black)
                        .clickable(enabled = enabled, onClick = onChannel),
                    contentAlignment = Alignment.Center,
                ) { Text(channel.label, style = PawsLabel.copy(fontSize = 15.sp)) }
                Box {
                    Box(
                        Modifier
                            .width(92.dp)
                            .height(30.dp)
                            .clip(CircleShape)
                            .background(Color.Black)
                            .clickable(enabled = enabled) { shapeMenu = true },
                        contentAlignment = Alignment.Center,
                    ) { PawsShapeIcon(band.shape) }
                    DropdownMenu(shapeMenu, { shapeMenu = false }, containerColor = Color(0xFF262626)) {
                        PowerampFilterShape.entries.forEach { shape ->
                            DropdownMenuItem(
                                leadingIcon = { PawsShapeIcon(shape) },
                                text = { Text(shape.label, color = Color.White) },
                                trailingIcon = if (shape == band.shape) ({ Icon(Icons.Rounded.Check, null, tint = Color.White) }) else null,
                                onClick = { shapeMenu = false; onBand { it.copy(shape = shape) } },
                            )
                        }
                    }
                }
                PawsKnob(
                    value = band.q,
                    range = PowerampEqDefaults.MIN_Q..PowerampEqDefaults.MAX_Q,
                    onValueChange = { v -> onBand { it.copy(q = v) } },
                    diameter = 66.dp,
                    default = 1f,
                    logarithmic = true,
                    enabled = live,
                    description = "Band ${index + 1} Q",
                    valueText = String.format(Locale.US, "%.2f", band.q),
                    onLongPress = { onEdit(PawsEdit.Q(index)) },
                )
                PawsTag("Q", String.format(Locale.US, "%.2f", band.q), onLongPress = { onEdit(PawsEdit.Q(index)) })
                PawsKnob(
                    value = band.frequencyHz,
                    range = PowerampEqDefaults.MIN_FREQUENCY_HZ..PowerampEqDefaults.MAX_FREQUENCY_HZ,
                    onValueChange = { v -> onBand { it.copy(frequencyHz = v) } },
                    diameter = 66.dp,
                    default = 1000f,
                    logarithmic = true,
                    enabled = live,
                    description = "Band ${index + 1} frequency",
                    valueText = pawsFrequencyValue(band.frequencyHz),
                    onLongPress = { onEdit(PawsEdit.Frequency(index)) },
                )
                PawsTag("Freq", pawsFrequencyValue(band.frequencyHz), onLongPress = { onEdit(PawsEdit.Frequency(index)) })
            }
            Column(
                Modifier.width(30.dp).fillMaxHeight(),
                verticalArrangement = Arrangement.spacedBy(14.dp, Alignment.Bottom),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Icon(
                    Icons.Rounded.PowerSettingsNew,
                    contentDescription = if (band.enabled) "Turn band off" else "Turn band on",
                    tint = if (band.enabled) Color.White else Color(0x99000000),
                    modifier = Modifier.size(24.dp).clickable(enabled = enabled) { onBand { it.copy(enabled = !it.enabled) } },
                )
                Icon(
                    Icons.Rounded.Delete,
                    contentDescription = "Delete band",
                    tint = if (canDelete) Color(0xCC000000) else Color(0x44000000),
                    modifier = Modifier.size(24.dp).clickable(enabled = enabled && canDelete, onClick = onDelete),
                )
                Spacer(Modifier.height(40.dp))
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Typed values
// ---------------------------------------------------------------------------

private sealed interface PawsEdit {
    data object Preamp : PawsEdit
    data object Bass : PawsEdit
    data object Treble : PawsEdit
    data class Gain(val index: Int) : PawsEdit
    data class Q(val index: Int) : PawsEdit
    data class Frequency(val index: Int) : PawsEdit
}

@Composable
private fun PawsEditDialog(
    edit: PawsEdit,
    state: PowerampEqState,
    maxDb: Float,
    onStateChange: (PowerampEqState) -> Unit,
    onDismiss: () -> Unit,
) {
    val bands = state.effectiveBands()
    fun band(i: Int) = bands.getOrNull(i)
    fun setBand(i: Int, f: (PowerampEqBand) -> PowerampEqBand) =
        onStateChange(PowerampEqReducer.updateChannelBand(state, state.channelMode, i, f))
    when (edit) {
        PawsEdit.Preamp -> PawsValueDialog("Preamp (dB)", pawsDb(state.preampDb), "−24 to +24 dB", onDismiss) {
            onStateChange(PowerampEqReducer.setPreamp(state, it))
        }
        PawsEdit.Bass -> PawsValueDialog("Bass (%)", "${(state.bassGain * 100).roundToInt()}", "0 to 100%", onDismiss) {
            onStateChange(PowerampEqReducer.setBass(state, it / 100f))
        }
        PawsEdit.Treble -> PawsValueDialog("Treble (%)", "${(state.trebleGain * 100).roundToInt()}", "0 to 100%", onDismiss) {
            onStateChange(PowerampEqReducer.setTreble(state, it / 100f))
        }
        is PawsEdit.Gain -> band(edit.index)?.let { b ->
            PawsValueDialog("Gain (dB)", pawsDb(b.gainDb), "−${maxDb.toInt()} to +${maxDb.toInt()} dB", onDismiss) { v ->
                setBand(edit.index) { it.copy(gainDb = v) }
            }
        }
        is PawsEdit.Q -> band(edit.index)?.let { b ->
            PawsValueDialog("Q", String.format(Locale.US, "%.2f", b.q), "0.10 to 12", onDismiss) { v ->
                setBand(edit.index) { it.copy(q = v) }
            }
        }
        is PawsEdit.Frequency -> band(edit.index)?.let { b ->
            PawsValueDialog("Frequency (Hz)", b.frequencyHz.roundToInt().toString(), "20 to 20000 Hz (1.5k works)", onDismiss) { v ->
                setBand(edit.index) { it.copy(frequencyHz = v) }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Page 2: balance, stereo, tempo, volume
// ---------------------------------------------------------------------------

@Composable
private fun ColumnScope.PawsPlaybackPage(
    state: PowerampEqState,
    locked: Boolean,
    onStateChange: (PowerampEqState) -> Unit,
) {
    var lastTempo by rememberSaveable { mutableFloatStateOf(if (state.tempo != 1f) state.tempo else 1.1f) }
    var editing by remember { mutableStateOf<String?>(null) }
    val tempoOn = state.tempo != 1f
    val screenW = androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp.dp
    val small = (screenW * 0.27f).coerceIn(84.dp, 120.dp)
    val big = (screenW * 0.40f).coerceIn(120.dp, 170.dp)
    PawsFillColumn {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                PawsKnob(
                    value = state.balance, range = -1f..1f, default = 0f, bipolar = true,
                    onValueChange = { onStateChange(PowerampEqReducer.setBalance(state, it)) },
                    diameter = small, enabled = !locked, description = "Balance",
                    arcColour = Color(0xFF9CF06A),
                    onLongPress = { editing = "balance" },
                )
                PawsCaption("Balance", String.format(Locale.US, "%.2f", state.balance), onLongPress = { editing = "balance" })
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                PawsKnob(
                    value = state.stereoWidth, range = 0f..1f, default = 0f,
                    onValueChange = { onStateChange(PowerampEqReducer.setStereoWidth(state, it)) },
                    diameter = small, enabled = !locked, description = "Stereo Expand",
                    onLongPress = { editing = "stereo" },
                )
                PawsCaption("Stereo Expand", "${(state.stereoWidth * 100).roundToInt()}%", onLongPress = { editing = "stereo" })
            }
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.width(88.dp)) {
                PawsTogglePill("Tempo", tempoOn, {
                    if (tempoOn) {
                        lastTempo = state.tempo
                        onStateChange(PowerampEqReducer.setTempo(state, 1f))
                    } else {
                        onStateChange(PowerampEqReducer.setTempo(state, lastTempo))
                    }
                }, width = 84.dp, enabled = !locked)
            }
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                PawsKnob(
                    value = state.tempo.coerceIn(0.5f, 2f), range = 0.5f..2f, default = 1f,
                    logarithmic = true, bipolar = true,
                    onValueChange = { v ->
                        val snapped = (v * 100f).roundToInt() / 100f
                        onStateChange(PowerampEqReducer.setTempo(state, snapped))
                    },
                    diameter = small, enabled = !locked, description = "Tempo",
                    arcColour = Color(0xFF6AC8F0),
                    onLongPress = { editing = "tempo" },
                )
                Text(
                    String.format(Locale.US, "%.2fx", state.tempo),
                    style = PawsValue.copy(color = if (tempoOn) PawsColors.Text else PawsColors.TextOff),
                )
            }
            Column(Modifier.width(88.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                listOf(0.01f to Icons.Rounded.Add, -0.01f to Icons.Rounded.Remove).forEach { (step, icon) ->
                    Box(
                        Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .background(PawsColors.Bar)
                            .clickable(enabled = !locked) {
                                onStateChange(PowerampEqReducer.setTempo(state, ((state.tempo + step) * 100f).roundToInt() / 100f))
                            },
                        contentAlignment = Alignment.Center,
                    ) { Icon(icon, null, tint = PawsColors.TextDim) }
                }
            }
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            PawsTogglePill("Mono", state.monoEnabled, { onStateChange(state.copy(monoEnabled = !state.monoEnabled)) }, width = 84.dp, enabled = !locked)
            Spacer(Modifier.weight(1f))
            PawsOutlinePill("Reset", {
                onStateChange(state.copy(balance = 0f, stereoWidth = 0f, tempo = 1f, monoEnabled = false))
            }, enabled = !locked)
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
        PawsKnob(
            // No reset target: a double-tap must never jump to full volume.
            value = state.volume, range = 0f..1f, default = state.volume,
            onValueChange = { onStateChange(PowerampEqReducer.setVolume(state, it)) },
            diameter = big, enabled = !locked, description = "Volume",
            arcColour = PawsColors.Volume,
            onLongPress = { editing = "volume" },
        )
        PawsCaption("Volume", "${(state.volume * 100).roundToInt()}%", onLongPress = { editing = "volume" })
        }
    }
    when (editing) {
        "balance" -> PawsValueDialog("Balance", String.format(Locale.US, "%.2f", state.balance), "−1.00 (left) to 1.00 (right)", { editing = null }) {
            onStateChange(PowerampEqReducer.setBalance(state, it))
        }
        "stereo" -> PawsValueDialog("Stereo Expand (%)", "${(state.stereoWidth * 100).roundToInt()}", "0 to 100%", { editing = null }) {
            onStateChange(PowerampEqReducer.setStereoWidth(state, it / 100f))
        }
        "tempo" -> PawsValueDialog("Tempo", String.format(Locale.US, "%.2f", state.tempo), "0.50x to 3.00x", { editing = null }) {
            onStateChange(PowerampEqReducer.setTempo(state, it))
        }
        "volume" -> PawsValueDialog("Volume (%)", "${(state.volume * 100).roundToInt()}", "0 to 100%", { editing = null }) {
            onStateChange(PowerampEqReducer.setVolume(state, it / 100f))
        }
    }
}

// ---------------------------------------------------------------------------
// Page 3: reverb
// ---------------------------------------------------------------------------

@Composable
private fun ColumnScope.PawsReverbPage(
    state: PowerampEqState,
    locked: Boolean,
    onStateChange: (PowerampEqState) -> Unit,
) {
    val context = LocalContext.current
    val reverb = state.reverb
    var userNames by remember { mutableStateOf(PawsEqStore.reverbPresetNames(context)) }
    var menu by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<PowerampReverbKnob?>(null) }
    val on = reverb.enabled && !locked
    val presetLabel = PowerampReverbBuiltIns.ALL.firstOrNull { it.toState().normalized().copy(enabled = reverb.enabled) == reverb }?.name
        ?: userNames.firstOrNull { PawsEqStore.loadReverbPreset(context, it)?.copy(enabled = reverb.enabled) == reverb }
        ?: "Custom"
    val grid = listOf(
        PowerampReverbKnob.DAMP, PowerampReverbKnob.FILTER, PowerampReverbKnob.FADE,
        PowerampReverbKnob.PRE_DELAY, PowerampReverbKnob.PRE_DELAY_MIX, PowerampReverbKnob.SIZE,
    )
    val screenW = androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp.dp
    val knobD = (screenW * 0.235f).coerceIn(76.dp, 104.dp)
    val mixD = (screenW * 0.31f).coerceIn(96.dp, 136.dp)
    PawsFillColumn {
        grid.chunked(3).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                row.forEach { knob ->
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        val v = reverb.knobValue(knob)
                        PawsKnob(
                            value = v, range = 0f..1f, default = 0f,
                            onValueChange = { onStateChange(PowerampEqReducer.setReverbKnob(state, knob, it)) },
                            diameter = knobD, enabled = on, description = knob.label,
                            onLongPress = { editing = knob },
                        )
                        PawsCaption(knob.label, String.format(Locale.US, "%.2f", v), onLongPress = { editing = knob })
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            PawsTogglePill("Reverb", reverb.enabled, { onStateChange(PowerampEqReducer.setReverbEnabled(state, !reverb.enabled)) }, width = 96.dp, enabled = !locked)
            Spacer(Modifier.weight(1f))
            Box {
                PawsOutlinePill(presetLabel, { menu = true }, enabled = !locked)
                DropdownMenu(menu, { menu = false }, containerColor = Color(0xFF262626)) {
                    PowerampReverbBuiltIns.ALL.forEach { builtIn ->
                        DropdownMenuItem(
                            text = { Text(builtIn.name, color = Color.White) },
                            onClick = { menu = false; onStateChange(PowerampEqReducer.applyReverbBuiltIn(state, builtIn)) },
                        )
                    }
                    userNames.forEach { name ->
                        DropdownMenuItem(
                            text = { Text(name, color = Color.White) },
                            onClick = {
                                menu = false
                                PawsEqStore.loadReverbPreset(context, name)?.let { r ->
                                    onStateChange(PowerampEqReducer.updateReverb(state) { r })
                                }
                            },
                        )
                    }
                }
            }
            Spacer(Modifier.width(8.dp))
            PawsOutlinePill("Save", { saving = true }, enabled = !locked)
            Spacer(Modifier.width(8.dp))
            PawsOutlinePill("Reset", { onStateChange(PowerampEqReducer.resetReverb(state)) }, enabled = !locked)
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Spacer(Modifier.weight(0.6f))
            PawsCaption("Mix", String.format(Locale.US, "%.2f", reverb.mix), align = Alignment.Start, onLongPress = { editing = PowerampReverbKnob.MIX })
            Spacer(Modifier.width(18.dp))
            PawsKnob(
                value = reverb.mix, range = 0f..1f, default = 0f,
                onValueChange = { onStateChange(PowerampEqReducer.setReverbKnob(state, PowerampReverbKnob.MIX, it)) },
                diameter = mixD, enabled = on, description = "Mix", arcColour = PawsColors.Teal,
                onLongPress = { editing = PowerampReverbKnob.MIX },
            )
            Spacer(Modifier.weight(1f))
        }
    }
    editing?.let { knob ->
        PawsValueDialog(knob.label, String.format(Locale.US, "%.2f", reverb.knobValue(knob)), "0.00 to 1.00", { editing = null }) {
            onStateChange(PowerampEqReducer.setReverbKnob(state, knob, it))
        }
    }
    if (saving) {
        PawsNameDialog("Save reverb", "My room", { saving = false }) { name ->
            PawsEqStore.saveReverbPreset(context, name, reverb)
            userNames = PawsEqStore.reverbPresetNames(context)
        }
    }
}

@Composable
internal fun PawsNameDialog(title: String, initial: String, onDismiss: () -> Unit, onName: (String) -> Unit) {
    var name by remember(initial) { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Color(0xFF1E1E1E),
        titleContentColor = Color.White,
        title = { Text(title) },
        text = { OutlinedTextField(value = name, onValueChange = { name = it }, singleLine = true, label = { Text("Name") }) },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
        confirmButton = {
            TextButton(enabled = name.isNotBlank(), onClick = { onName(name.trim()); onDismiss() }) { Text("Save") }
        },
    )
}

// ---------------------------------------------------------------------------
// MSEB page
// ---------------------------------------------------------------------------

@Composable
private fun ColumnScope.PawsMsebPage(
    mseb: MsebState,
    locked: Boolean,
    onChange: (MsebState) -> Unit,
    onAction: (HiByPresetAction) -> Unit,
) {
    val model = mseb.normalized()
    val limit = MsebReducer.rangeLimit(model.range)
    val live = model.enabled && !locked
    var menu by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<Int?>(null) }
    Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())) {
        Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            PawsTogglePill("Character", model.enabled, { onChange(model.copy(enabled = !model.enabled)) }, width = 84.dp, enabled = !locked)
            Spacer(Modifier.weight(1f))
            Box {
                PawsOutlinePill(model.presetName.ifBlank { "Custom" }, { menu = true }, enabled = !locked)
                DropdownMenu(menu, { menu = false }, containerColor = Color(0xFF262626)) {
                    DropdownMenuItem(text = { Text("Neutral", color = Color.White) }, onClick = {
                        menu = false; onChange(MsebState(enabled = model.enabled, presetName = "Neutral", range = model.range))
                    })
                    DropdownMenuItem(text = { Text("Save", color = Color.White) }, onClick = { menu = false; onAction(HiByPresetAction.SAVE) })
                    DropdownMenuItem(text = { Text("Import", color = Color.White) }, onClick = { menu = false; onAction(HiByPresetAction.IMPORT) })
                    DropdownMenuItem(text = { Text("Share", color = Color.White) }, onClick = { menu = false; onAction(HiByPresetAction.SHARE) })
                }
            }
            Spacer(Modifier.width(8.dp))
            PawsOutlinePill("Reset", { onChange(MsebReducer.reset(model)) }, enabled = !locked)
        }
        Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Range", style = PawsValue)
            MsebReducer.SLIDE_RANGES.forEach { option ->
                val selected = MsebReducer.rangeLimit(model.range) == option.limit
                PawsTogglePill(option.label, selected, { onChange(MsebReducer.setRange(model, MsebReducer.preferenceFor(option))) }, width = 70.dp, enabled = !locked)
            }
        }
        PawsHSliderRow(
            label = "Preamp",
            value = model.preampDb,
            valueText = String.format(Locale.US, "%+.1f dB", model.preampDb),
            range = -12f..12f,
            ends = "−12 dB" to "+12 dB",
            enabled = live,
            step = 0.5f,
            onValue = { onChange(MsebReducer.setPreamp(model, it)) },
            onLongPress = { editing = -1 },
        )
        MsebControl.entries.forEachIndexed { index, control ->
            PawsHSliderRow(
                label = control.label,
                value = model.valueInRange(index),
                valueText = String.format(Locale.US, "%+d", model.values[index].roundToInt()),
                range = -limit..limit,
                ends = control.negativeEndpoint to control.positiveEndpoint,
                enabled = live,
                step = 1f,
                onValue = { onChange(MsebReducer.setValue(model, index, it.roundToInt().toFloat())) },
                onLongPress = { editing = index },
            )
        }
        Spacer(Modifier.height(16.dp))
    }
    editing?.let { index ->
        if (index < 0) {
            PawsValueDialog("Preamp (dB)", pawsDb(model.preampDb), "−45 to +45 dB", { editing = null }) {
                onChange(MsebReducer.setPreamp(model, it))
            }
        } else {
            PawsValueDialog(MsebControl.entries[index].label, model.values[index].roundToInt().toString(), "−${limit.toInt()} to +${limit.toInt()}", { editing = null }) {
                onChange(MsebReducer.setValue(model, index, it))
            }
        }
    }
}

/** One MSEB axis: label and value, a centre-zero green track, −/+ steps, the two ends named. */
@Composable
private fun PawsHSliderRow(
    label: String,
    value: Float,
    valueText: String,
    range: ClosedFloatingPointRange<Float>,
    ends: Pair<String, String>,
    enabled: Boolean,
    step: Float,
    onValue: (Float) -> Unit,
    onLongPress: () -> Unit,
) {
    val latest by androidx.compose.runtime.rememberUpdatedState(value)
    val latestOn by androidx.compose.runtime.rememberUpdatedState(onValue)
    val span = range.endInclusive - range.start
    Column(Modifier.fillMaxWidth().padding(top = 14.dp).graphicsLayer { alpha = if (enabled) 1f else 0.45f }) {
        Row(
            Modifier.fillMaxWidth().pointerInput(Unit) { detectTapGestures(onLongPress = { onLongPress() }) },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(label, style = PawsLabel, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(valueText, style = PawsValue)
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            PawsStepButton(Icons.Rounded.Remove, enabled) { onValue((value - step).coerceIn(range.start, range.endInclusive)) }
            Canvas(
                Modifier
                    .weight(1f)
                    .height(36.dp)
                    .padding(horizontal = 10.dp)
                    .pointerInput(range) {
                        detectTapGestures(onDoubleTap = { if (enabled) latestOn(0f) })
                    }
                    .pointerInput(range) {
                        var current = 0f
                        detectHorizontalDragGestures(onDragStart = { current = latest }) { change, dx ->
                            if (!enabled) return@detectHorizontalDragGestures
                            change.consume()
                            current = (current + dx / size.width * span).coerceIn(range.start, range.endInclusive)
                            latestOn(current)
                        }
                    },
            ) {
                val mid = size.height / 2f
                val zeroX = size.width * ((0f - range.start) / span)
                val x = size.width * ((value - range.start) / span).coerceIn(0f, 1f)
                drawLine(PawsColors.Track, Offset(0f, mid), Offset(size.width, mid), strokeWidth = 3.dp.toPx(), cap = StrokeCap.Round)
                drawLine(PawsColors.Green.copy(alpha = 0.35f), Offset(zeroX, mid), Offset(x, mid), strokeWidth = 7.dp.toPx())
                drawLine(PawsColors.Green, Offset(zeroX, mid), Offset(x, mid), strokeWidth = 3.dp.toPx())
                drawLine(PawsColors.Tick, Offset(zeroX, mid - 9.dp.toPx()), Offset(zeroX, mid + 9.dp.toPx()), strokeWidth = 1.dp.toPx())
                val w = 30.dp.toPx()
                val h = 22.dp.toPx()
                drawRoundRect(PawsColors.Thumb, Offset(x - w / 2f, mid - h / 2f), Size(w, h), CornerRadius(h / 2f))
                drawRoundRect(PawsColors.ThumbEdge, Offset(x - w / 2f, mid - h / 2f), Size(w, h), CornerRadius(h / 2f), style = Stroke(1.dp.toPx()))
                drawLine(Color(0xFFDADADA), Offset(x, mid - h * 0.25f), Offset(x, mid + h * 0.25f), strokeWidth = 2.5.dp.toPx(), cap = StrokeCap.Round)
            }
            PawsStepButton(Icons.Rounded.Add, enabled) { onValue((value + step).coerceIn(range.start, range.endInclusive)) }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 46.dp)) {
            Text(ends.first, style = PawsValue.copy(fontSize = 11.sp, color = PawsColors.TextOff), modifier = Modifier.weight(1f))
            Text(ends.second, style = PawsValue.copy(fontSize = 11.sp, color = PawsColors.TextOff))
        }
    }
}

@Composable
private fun PawsStepButton(icon: androidx.compose.ui.graphics.vector.ImageVector, enabled: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.size(36.dp).clip(CircleShape).background(PawsColors.Bar).clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, null, tint = PawsColors.TextDim, modifier = Modifier.size(18.dp)) }
}

// ---------------------------------------------------------------------------
// Presets popup
// ---------------------------------------------------------------------------

/**
 * Poweramp's floating preset list: search, filter chips, grouped rows each
 * with its curve. Opens with every preset shown; a chip narrows the list.
 */
@Composable
private fun PawsPresetPopup(
    presets: List<AudioPreset>,
    selectedPresetId: String?,
    responsePreviewFor: (suspend (AudioPreset) -> List<PowerampEqBand>?)?,
    onSelect: (AudioPreset) -> Unit,
    onAction: (ReferencePresetAction, AudioPreset?) -> Unit,
    onDismiss: () -> Unit,
) {
    var query by rememberSaveable { mutableStateOf("") }
    var filter by rememberSaveable { mutableStateOf<PowerampPresetFilter?>(null) }
    BackHandler(onBack = onDismiss)
    val visible = remember(presets, query, filter) {
        val f = filter
        if (f == null) {
            val needle = query.trim()
            presets.filter {
                needle.isEmpty() || it.name.contains(needle, true) ||
                    it.subtitle?.contains(needle, true) == true || it.deviceName?.contains(needle, true) == true
            }
        } else {
            filterAudioPresets(presets, query, f)
        }
    }
    val groups = remember(visible) { groupAudioPresets(visible) }
    val previews = remember { androidx.compose.runtime.mutableStateMapOf<String, List<PowerampEqBand>>() }
    Box(
        Modifier
            .fillMaxSize()
            .background(Color(0x99000000))
            .pointerInput(Unit) { detectTapGestures { onDismiss() } },
    ) {
        Column(
            Modifier
                .statusBarsPadding()
                .padding(start = 12.dp, end = 12.dp, top = 70.dp, bottom = 90.dp)
                .fillMaxWidth()
                .clip(RoundedCornerShape(22.dp))
                .background(Color(0xFF262626))
                .pointerInput(Unit) { detectTapGestures { } }
                .padding(12.dp),
        ) {
            Row(
                Modifier.fillMaxWidth().height(44.dp).clip(CircleShape).background(Color(0xFF1A1A1A)).padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Rounded.Search, null, tint = Color.White, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(10.dp))
                androidx.compose.foundation.text.BasicTextField(
                    value = query,
                    onValueChange = { query = it },
                    singleLine = true,
                    textStyle = PawsLabel.copy(fontWeight = FontWeight.Medium, fontSize = 16.sp),
                    cursorBrush = androidx.compose.ui.graphics.SolidColor(Color.White),
                    modifier = Modifier.weight(1f),
                    decorationBox = { inner ->
                        if (query.isEmpty()) Text("Search", style = PawsValue.copy(fontSize = 16.sp))
                        inner()
                    },
                )
                Icon(
                    Icons.Rounded.Close,
                    "Close",
                    tint = Color.White,
                    modifier = Modifier.size(22.dp).clickable { if (query.isEmpty()) onDismiss() else query = "" },
                )
            }
            androidx.compose.foundation.layout.FlowRow(
                Modifier.fillMaxWidth().padding(vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                PowerampPresetFilter.entries.forEach { chip ->
                    val reset = chip == PowerampPresetFilter.RESET
                    val selected = !reset && filter == chip
                    Box(
                        Modifier
                            .height(30.dp)
                            .clip(CircleShape)
                            .background(if (selected) Color(0xFF4A4A4A) else Color.Transparent)
                            .border(1.dp, Color(0xFF5A5A5A), CircleShape)
                            .clickable {
                                filter = when {
                                    reset -> null
                                    selected -> null
                                    else -> chip
                                }
                                if (reset) query = ""
                            }
                            .padding(horizontal = 12.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(if (reset) "× Reset filters" else chip.label, style = PawsLabel.copy(fontSize = 13.sp))
                    }
                }
            }
            androidx.compose.foundation.lazy.LazyColumn(Modifier.fillMaxWidth()) {
                groups.forEach { group ->
                    item(key = "h_${group.title}") {
                        Text(group.title, style = PawsValue.copy(fontSize = 13.sp), modifier = Modifier.padding(top = 10.dp, bottom = 4.dp))
                    }
                    items(group.presets, key = { "${group.title}:${it.id}" }) { preset ->
                        PawsPresetRow(
                            preset = preset,
                            selected = preset.id == selectedPresetId,
                            bands = previews[preset.id]
                                ?: preset.previewGainsDb.takeIf { it.isNotEmpty() }?.let { PowerampEqDefaults.previewBands(it) },
                            load = responsePreviewFor,
                            onLoaded = { previews[preset.id] = it },
                            onSelect = { onSelect(preset) },
                            onAction = { onAction(it, preset) },
                        )
                    }
                }
                if (visible.isEmpty()) {
                    item(key = "empty") { Text("No presets match.", style = PawsValue, modifier = Modifier.padding(20.dp)) }
                }
            }
        }
    }
}

@Composable
private fun PawsPresetRow(
    preset: AudioPreset,
    selected: Boolean,
    bands: List<PowerampEqBand>?,
    load: (suspend (AudioPreset) -> List<PowerampEqBand>?)?,
    onLoaded: (List<PowerampEqBand>) -> Unit,
    onSelect: () -> Unit,
    onAction: (ReferencePresetAction) -> Unit,
) {
    LaunchedEffect(preset.id, bands == null) {
        if (bands == null && load != null) load(preset)?.let(onLoaded)
    }
    var menu by remember { mutableStateOf(false) }
    val user = AudioPresetTag.USER in preset.tags && preset.id.startsWith(PawsEqStore.USER_ID_PREFIX)
    Box {
        Row(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(if (selected) Color(0xFF333333) else Color.Transparent)
                .pointerInput(preset.id) { detectTapGestures(onTap = { onSelect() }, onLongPress = { menu = true }) }
                .padding(vertical = 8.dp, horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val curve = remember(bands) { bands?.let { PowerampEqResponse.previewResponseDb(it) } }
            Canvas(Modifier.width(60.dp).height(26.dp)) {
                val mid = size.height / 2f
                drawLine(Color(0xFF444444), Offset(0f, mid), Offset(size.width, mid), strokeWidth = 1.dp.toPx())
                curve?.let { values ->
                    val p = Path()
                    values.forEachIndexed { i, db ->
                        val x = i.toFloat() / (values.size - 1) * size.width
                        val y = mid - (db / 15f).coerceIn(-1f, 1f) * size.height * 0.45f
                        if (i == 0) p.moveTo(x, y) else p.lineTo(x, y)
                    }
                    drawPath(p, PawsColors.Green, style = Stroke(1.8.dp.toPx(), cap = StrokeCap.Round))
                }
            }
            Spacer(Modifier.width(12.dp))
            Text(
                if (AudioPresetTag.PARAMETRIC in preset.tags) "⫶" else "ǁ",
                style = PawsValue.copy(color = Color.White),
            )
            Spacer(Modifier.width(6.dp))
            Column(Modifier.weight(1f)) {
                Text(preset.name, style = PawsLabel.copy(fontSize = 15.sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                (preset.subtitle ?: preset.deviceName)?.let {
                    Text(it, style = PawsValue.copy(fontSize = 11.sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            if (selected) Icon(Icons.Rounded.Check, null, tint = Color.White, modifier = Modifier.size(20.dp))
        }
        DropdownMenu(menu, { menu = false }, containerColor = Color(0xFF303030)) {
            DropdownMenuItem(text = { Text("Apply", color = Color.White) }, onClick = { menu = false; onSelect() })
            DropdownMenuItem(text = { Text("Share", color = Color.White) }, onClick = { menu = false; onAction(ReferencePresetAction.SHARE) })
            if (user) {
                DropdownMenuItem(text = { Text("Rename", color = Color.White) }, onClick = { menu = false; onAction(ReferencePresetAction.RENAME) })
                DropdownMenuItem(text = { Text("Delete", color = Color.White) }, onClick = { menu = false; onAction(ReferencePresetAction.DELETE) })
            }
        }
    }
}

/**
 * A page that fills the height between the tabs and the bottom: its rows
 * spread evenly, and it scrolls only when the screen is too short for them.
 */
@Composable
private fun ColumnScope.PawsFillColumn(content: @Composable ColumnScope.() -> Unit) {
    androidx.compose.foundation.layout.BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
        val minHeight = maxHeight
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .heightIn(min = minHeight)
                .padding(bottom = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceEvenly,
            content = content,
        )
    }
}

