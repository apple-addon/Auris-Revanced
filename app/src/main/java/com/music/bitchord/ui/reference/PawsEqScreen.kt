package com.music.bitchord.ui.reference

import kotlinx.coroutines.flow.first
import androidx.compose.ui.layout.layout
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.draw.drawBehind
import com.music.bitchord.ui.inOrder
import com.music.bitchord.words.stringResource
import com.music.bitchord.R
import com.music.bitchord.ui.uiText
import androidx.compose.ui.unit.Dp
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.CheckBoxOutlineBlank
import androidx.compose.material.icons.rounded.CheckBox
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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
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
import androidx.compose.runtime.SideEffect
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.zIndex
import androidx.compose.ui.window.DialogProperties
import com.music.bitchord.ui.motion.popZoom
import com.music.bitchord.ui.motion.PageZoom
import com.music.bitchord.ui.motion.landOn
import com.music.bitchord.ui.motion.letsTouchesThrough
import com.music.bitchord.ui.motion.pageZoom
import com.music.bitchord.playback.audio.EffectsCompare
import com.music.bitchord.ui.audio.audioText
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.roundToInt

/** Actions of the equalizer's ⋮ menu that need the host (files, sharing). */
enum class PawsEqMenuAction { SAVE_ASSIGN, RENAME, SHARE, EXPORT, IMPORT, RESTORE_DEFAULTS }

internal val PawsDialogColors get() = (if (PawsTheme.light) androidx.compose.material3.lightColorScheme() else darkColorScheme()).copy(
    primary = PawsColors.Accent,
    surface = pawsTone(Color(0xFF1E1E1E)),
    onSurface = pawsTone(Color.White),
    surfaceContainer = pawsTone(Color(0xFF242424)),
    background = pawsTone(Color.Black),
)

/**
 * Poweramp's equalizer, as one full-window page: four tabs (EQ, MSEB,
 * balance/tempo/volume, reverb), the fader bank or band cards, the response
 * strip that also scrolls them, the status line, and the pill row.
 *
 * Every control writes the same [PowerampEqState]/[MsebState] snapshots the
 * audio path already reads; nothing here processes sound itself.
 */
/** The most the equalizer's texts grow with the phone's text size. */
private const val PAWS_TEXT_MOST = 1.15f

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
    onRestore: (PawsHubSnapshot) -> Unit,
    onPresetSelected: (AudioPreset) -> Unit,
    onPresetAction: (ReferencePresetAction, AudioPreset?) -> Unit,
    onMenu: (PawsEqMenuAction) -> Unit,
    onMsebAction: (HiByPresetAction) -> Unit,
    onClose: () -> Unit,
    responsePreviewFor: (suspend (AudioPreset) -> List<PowerampEqBand>?)? = null,
    /** Opened from a page of the app's own window: drawn over it there, with no window of its own. */
    overApp: Boolean = false,
) {
    val context = LocalContext.current
    var page by rememberSaveable { mutableStateOf(initialPage) }
    var presetsOpen by rememberSaveable { mutableStateOf(openPresets) }
    var locked by remember { mutableStateOf(PawsEqStore.isLocked(context)) }
    val model = state.normalized()

    val history = remember { PawsEqHistory() }
    val snapshot = PawsHubSnapshot(model.copy(volume = 1f), mseb, presetName, selectedPresetId)
    LaunchedEffect(snapshot) { history.record(snapshot, android.os.SystemClock.uptimeMillis()) }
    val comparing by EffectsCompare.bypassed.collectAsState()
    DisposableEffect(Unit) {
        com.music.bitchord.playback.audio.QuickEffects.active = true
        onDispose {
            EffectsCompare.bypassed.value = false
            com.music.bitchord.playback.audio.QuickEffects.active = false
        }
    }
    LaunchedEffect(Unit) {
        while (true) {
            kotlinx.coroutines.delay(1_000)
            com.music.bitchord.playback.audio.QuickEffects.check()
        }
    }

    FollowAppThemeForPaws()
    // Opens and closes as a page does, with the app's own zoom, rather than the
    // dialog window's own fade, which no other page of Settings used
    // (2026-12-22, user).
    val pageSlide = remember { androidx.compose.animation.core.Animatable(1f) }
    val slideScope = rememberCoroutineScope()
    val motionMode by com.music.bitchord.data.settings.AppSettings.effectiveMotionMode.collectAsState()
    val slideOn = motionMode != com.music.bitchord.data.settings.MotionMode.OFF
    val pageTier = com.music.bitchord.ui.motion.LocalPageTier.current
    LaunchedEffect(Unit) {
        if (slideOn) {
            // The first frame makes the editor's window and nothing in it; the
            // rest follows a part a frame (PawsParts). Sliding from the first of them let the spring's
            // clock run through that wait, so the page showed up most of the
            // way in, stuck, then finished (2026-12-22, user). It waits off
            // screen until they are drawn, then slides the whole way.
            androidx.compose.runtime.withFrameNanos { }
            pageSlide.landOn(0f, PageZoom.opening(motionMode, pageTier), PageZoom.AT_REST)
        } else {
            pageSlide.snapTo(0f)
        }
    }
    var leaving by remember { mutableStateOf(false) }
    val leavingJob = remember { arrayOfNulls<kotlinx.coroutines.Job>(1) }
    val handedOn = remember { booleanArrayOf(false) }
    val back = remember { com.music.bitchord.ui.components.PageBack() }
    val leave: () -> Unit = {
        if (!leaving) {
            leaving = true
            back.leaving = true
            leavingJob[0] = slideScope.launch {
                if (slideOn) pageSlide.landOn(1f, PageZoom.opening(motionMode, pageTier), PageZoom.AT_REST)
                onClose()
            }
        } else if (!handedOn[0]) {
            // A second Back while it slides away: done now, and that Back
            // belongs to the page underneath — see handBackToApp.
            handedOn[0] = true
            leavingJob[0]?.cancel()
            back.letGo()
            onClose()
            com.music.bitchord.ui.components.handBackToApp(context)
        }
    }
    PawsWindow(overApp, back, leave) {
        // Faders and knobs stand side by side by the ten: with the phone's largest
        // text their numbers ran into each other. A little larger is all there is room for.
        val density = androidx.compose.ui.platform.LocalDensity.current
        androidx.compose.runtime.CompositionLocalProvider(
            androidx.compose.ui.platform.LocalDensity provides
                androidx.compose.ui.unit.Density(density.density, density.fontScale.coerceAtMost(PAWS_TEXT_MOST)),
        ) {
        MaterialTheme(colorScheme = PawsDialogColors, typography = MaterialTheme.typography) {
            val tools = remember { PawsBandTools() }
            remember(model.effectiveBands()) { tools.adopt(model.effectiveBands().size) }
            val opening = rememberPawsParts(Unit, whole = !slideOn)
            val keeper = remember { PawsPageKeeper(page, whole = !slideOn) }
            val shownPage by remember(page) { androidx.compose.runtime.derivedStateOf { keeper.shown(page) } }
            val carding = page == PowerampEqPage.EQUALIZER && model.parametricMode && !locked
            LaunchedEffect(carding) { if (!carding) { tools.stopSelecting(); tools.colourFor = null } }
            com.music.bitchord.ui.motion.LetWindowThrough(leaving)
            Box(
                Modifier
                    .fillMaxSize()
                    .pageZoom(pageTier, leaving = { leaving }, floor = PawsColors.Page) { pageSlide.value }
                    .pawsBackdrop(),
                contentAlignment = Alignment.TopCenter,
            ) {
            Column(
                Modifier
                    .widthIn(max = PAWS_ACROSS)
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .padding(horizontal = if (pawsLies()) 24.dp else 12.dp),
            ) {
                // Level with the buttons at the top of every other page.
                Spacer(Modifier.height(maxOf(0.dp, com.music.bitchord.ui.components.topButtonsDrop() - 2.dp)))
                Box(Modifier.fillMaxWidth().height(56.dp)) { PawsPart(opening, 1) { PawsHeader(
                    title = shownPage.label,
                    status = if (comparing) audioText(audioText("Effects off · release to return")) else pawsStatusLine(model, processing, locked) { audioText(context, it) },
                    canUndo = history.canUndo && !locked,
                    canCompare = processing == PowerampProcessingState.LIVE,
                    comparing = comparing,
                    onUndo = { history.undo(android.os.SystemClock.uptimeMillis())?.let(onRestore) },
                    onCompare = { EffectsCompare.bypassed.value = it },
                    onClose = leave,
                ) } }
                Spacer(Modifier.height(6.dp))
                PawsKeptPages(keeper, page, shownPage, resting = { pageSlide.value == 0f && !pageSlide.isRunning }) { one, parts ->
                    val away = one != shownPage
                    val now = heldWhile(away, model)
                    val lockedNow = heldWhile(away, locked)
                    when (one) {
                        PowerampEqPage.EQUALIZER -> PawsEqualizerPage(
                            parts = parts,
                            state = now,
                            presetName = heldWhile(away, presetName),
                            processing = heldWhile(away, processing),
                            locked = lockedNow,
                            onStateChange = onStateChange,
                            onOpenPresets = { presetsOpen = true },
                            onLockChange = { locked = it; PawsEqStore.setLocked(context, it) },
                            onMenu = onMenu,
                            tools = tools,
                        )
                        PowerampEqPage.MSEB -> PawsMsebPage(parts, heldWhile(away, mseb), lockedNow, onMsebChange, onMsebAction)
                        PowerampEqPage.PLAYBACK -> PawsPlaybackPage(now, lockedNow, onStateChange)
                        PowerampEqPage.REVERB -> PawsReverbPage(now, lockedNow, onStateChange)
                    }
                }
                Spacer(Modifier.height(8.dp))
                // Tabs at the bottom, in thumb reach (2026-12-15 redesign).
                Box(Modifier.fillMaxWidth().height(60.dp), contentAlignment = Alignment.Center) {
                    PawsPart(opening, 1) { PawsTabBar(page = page, onPage = { page = it }, modifier = Modifier.widthIn(max = PAWS_TABS)) }
                }
                Spacer(Modifier.height(8.dp))
            }
            Box(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
                PawsBandOverlays(tools, model, onStateChange)
            }
            }
            com.music.bitchord.ui.motion.KeepWhileLeaving(Unit.takeIf { presetsOpen }) {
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
}

/** What the editor is drawn in: the app's own window, or one of its own over the player's. */
@Composable
private fun PawsWindow(
    overApp: Boolean,
    back: com.music.bitchord.ui.components.PageBack,
    onBack: () -> Unit,
    content: @Composable () -> Unit,
) {
    if (overApp) {
        com.music.bitchord.ui.components.PageOverApp(back, onBack, content)
        return
    }
    Dialog(
        onDismissRequest = onBack,
        properties = DialogProperties(
            dismissOnBackPress = true,
            dismissOnClickOutside = false,
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
        ),
    ) {
        // The slide is the whole motion: no window fade on top of it, and no
        // dim over the page it slides across.
        val dialogView = androidx.compose.ui.platform.LocalView.current
        SideEffect {
            (dialogView.parent as? androidx.compose.ui.window.DialogWindowProvider)?.window?.let { window ->
                window.setWindowAnimations(0)
                window.setDimAmount(0f)
            }
        }
        content()
    }
}

/** Page name over the live DSP status; undo, hold-to-compare and close. */
@Composable
private fun PawsHeader(
    title: String,
    status: String,
    canUndo: Boolean,
    canCompare: Boolean,
    comparing: Boolean,
    onUndo: () -> Unit,
    onCompare: (Boolean) -> Unit,
    onClose: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().height(56.dp).padding(start = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            // A narrow phone gets a smaller title, not half of one.
            androidx.compose.foundation.text.BasicText(
                audioText(title),
                style = PawsLabel.copy(fontWeight = FontWeight.Bold),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                autoSize = androidx.compose.foundation.text.TextAutoSize.StepBased(minFontSize = 13.sp, maxFontSize = 22.sp, stepSize = 0.5.sp),
            )
            Text(
                status,
                style = PawsValue.copy(
                    fontSize = 12.sp,
                    color = if (comparing) PawsColors.Accent else PawsColors.TextDim,
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        PawsHeaderButton(enabled = canUndo, onClick = onUndo) {
            Icon(Icons.AutoMirrored.Rounded.Undo, audioText("Undo"), tint = pawsTone(Color.White), modifier = Modifier.size(20.dp))
        }
        val compareLabel = audioText("Hold to hear without effects")
        val latestCompare by androidx.compose.runtime.rememberUpdatedState(onCompare)
        Box(
            Modifier
                .size(width = 54.dp, height = 44.dp)
                .graphicsLayer { alpha = if (canCompare) 1f else 0.35f }
                .clip(CircleShape)
                .background(if (comparing) PawsColors.Accent else PawsColors.Bar)
                .border(0.5.dp, PawsColors.Edge, CircleShape)
                .semantics { contentDescription = compareLabel }
                .pointerInput(canCompare) {
                    if (!canCompare) return@pointerInput
                    detectTapGestures(onPress = {
                        try {
                            latestCompare(true)
                            tryAwaitRelease()
                        } finally {
                            latestCompare(false)
                        }
                    })
                },
            contentAlignment = Alignment.Center,
        ) { Text("A/B", style = PawsLabel) }
        PawsHeaderButton(enabled = true, onClick = onClose) {
            Icon(Icons.Rounded.Close, audioText("Close"), tint = pawsTone(Color.White), modifier = Modifier.size(20.dp))
        }
    }
}

@Composable
private fun PawsHeaderButton(enabled: Boolean, onClick: () -> Unit, content: @Composable () -> Unit) {
    Box(
        Modifier
            .size(44.dp)
            .graphicsLayer { alpha = if (enabled) 1f else 0.35f }
            .clip(CircleShape)
            .background(PawsColors.Bar)
            .border(0.5.dp, PawsColors.Edge, CircleShape)
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { content() }
}

/** The four pages, as a floating bar at the bottom: icon over a short name. */
@Composable
private fun PawsTabBar(page: PowerampEqPage, onPage: (PowerampEqPage) -> Unit, modifier: Modifier = Modifier) {
    // As the app's own bar: one pill, and a mark that slides to the chosen tab.
    val mode = com.music.bitchord.ui.motion.rememberMotionMode()
    val at = androidx.compose.animation.core.animateFloatAsState(
        page.ordinal.toFloat(),
        com.music.bitchord.ui.motion.MotionSpec.spring(mode, com.music.bitchord.ui.motion.MotionSpec.SnappyStiffness, 0.86f, 0.001f), label = "pawsTab",
    )
    // Red on the glass bar and the accent on the plain one, as the app's own.
    val chosen = if (com.music.bitchord.ui.components.LocalLiquidGlassEnabled.current) {
        com.music.bitchord.ui.theme.GlassTintTokens.selectedRedColor(!PawsTheme.light)
    } else {
        PawsColors.Accent
    }
    val mark = pawsTone(Color(0x24FFFFFF))
    Row(
        modifier
            .fillMaxWidth()
            .height(60.dp)
            .clip(CircleShape)
            .background(PawsColors.Bar)
            .border(0.5.dp, PawsColors.Edge, CircleShape)
            .drawBehind {
                val inset = 4.dp.toPx()
                val cell = (size.width - inset * 2) / PowerampEqPage.entries.size
                val x = inset + cell * at.value
                val left = if (layoutDirection == androidx.compose.ui.unit.LayoutDirection.Rtl) size.width - x - cell else x
                val tall = size.height - inset * 2
                drawRoundRect(mark, Offset(left, inset), Size(cell, tall), CornerRadius(tall / 2))
            }
            .padding(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PowerampEqPage.entries.forEach { entry ->
            val selected = entry == page
            Column(
                Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .clip(CircleShape)
                    .clickable { onPage(entry) },
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                PawsTabIcon(
                    entry,
                    selected = selected,
                    iconSize = 22.dp,
                    colour = if (selected) chosen else PawsColors.TextDim,
                )
                Spacer(Modifier.height(3.dp))
                Text(
                    audioText(pawsTabName(entry)),
                    style = PawsValue.copy(
                        fontSize = 11.sp,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                        color = if (selected) chosen else PawsColors.TextDim,
                    ),
                    maxLines = 1,
                )
            }
        }
    }
}

private fun pawsTabName(page: PowerampEqPage): String = when (page) {
    PowerampEqPage.EQUALIZER -> "EQ"
    PowerampEqPage.MSEB -> "Character"
    PowerampEqPage.PLAYBACK -> "Balance"
    PowerampEqPage.REVERB -> "Reverb"
}

/** What a group of controls stands on. */
@Composable
private fun Modifier.pawsPlate(): Modifier = clip(PAWS_PLATE).background(PawsColors.Panel).border(0.5.dp, PawsColors.Edge, PAWS_PLATE)

private val PAWS_PLATE = RoundedCornerShape(22.dp)

/** The most the page takes of a wide window, and its tabs. */
private val PAWS_ACROSS = 1180.dp
private val PAWS_TABS = 480.dp

/**
 * A tablet on its side, or a PC's window: the groups stand side by side and share the height (2026-12-28, user). A phone
 * on its side is lower than this and has its own arrangement.
 */
@Composable
private fun pawsLies(): Boolean {
    val across = com.music.bitchord.ui.theme.windowWidthDp()
    val tall = com.music.bitchord.ui.theme.windowHeightDp()
    return across > tall && across >= 760.dp && tall >= 520.dp
}

/** A phone on its side: as wide, but too low for groups over one another. */
@Composable
private fun pawsLow(): Boolean {
    val across = com.music.bitchord.ui.theme.windowWidthDp()
    val tall = com.music.bitchord.ui.theme.windowHeightDp()
    return across >= 640.dp && tall < 520.dp && across > tall
}

/** A tablet held upright: a phone's page with a tablet's width, whose faders and knobs fill it. */
@Composable
private fun pawsUprightWide(): Boolean {
    val across = com.music.bitchord.ui.theme.windowWidthDp()
    return across >= 600.dp && com.music.bitchord.ui.theme.windowHeightDp() >= maxOf(across, 900.dp)
}

/** [PawsSides] on a phone's side: one height for all, and it scrolls where even that is too much. */
@Composable
private fun ColumnScope.PawsLowSides(content: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit) {
    androidx.compose.foundation.layout.BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
        val room = maxHeight - 8.dp
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(bottom = 8.dp)) {
            Row(
                Modifier.fillMaxWidth().heightIn(min = room).height(androidx.compose.foundation.layout.IntrinsicSize.Max),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                content = content,
            )
        }
    }
}

/** The groups of a page side by side, all of one height. */
@Composable
private fun ColumnScope.PawsSides(content: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit) {
    Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
        Row(
            Modifier.fillMaxWidth().heightIn(max = PAWS_SIDES_MOST).fillMaxHeight().padding(vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            content = content,
        )
    }
}

private val PAWS_SIDES_MOST = 560.dp

/** A rounded group of controls. */
@Composable
private fun PawsPanel(
    modifier: Modifier = Modifier,
    arrangement: Arrangement.Vertical = Arrangement.Top,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier
            .fillMaxWidth()
            .pawsPlate()
            .padding(horizontal = 12.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = arrangement,
        content = content,
    )
}

/**
 * How much of a page is built: one more part in each frame, from its first.
 *
 * All the faders, knobs and rows used to be built in the frame the page started
 * to slide in: 143 to 183 ms on a budget phone, felt as a stick before the
 * slide (2026-12-23, user). A part a frame is there before the page has slid
 * far enough to show it.
 */
internal class PawsParts(whole: Boolean) {
    var built by androidx.compose.runtime.mutableIntStateOf(if (whole) ALL else 0)
        private set

    /** Lets the next part in; false once there is none left. */
    fun advance(): Boolean {
        if (built < ALL) built++
        return built < ALL
    }

    /** Every part that a page has is there. */
    val whole: Boolean get() = built >= NEEDED

    companion object {
        /** More parts than any page has. */
        const val ALL = 24

        /** The last part of the longest page, and a frame in which it is drawn. */
        const val NEEDED = 13
    }
}

/**
 * The editor's pages: each built once, and kept while the editor is open.
 *
 * A page was built anew at every change of tab, a part a frame, before the listener's eyes: the faders came one after the
 * other, and going to and fro between the tabs flickered (2026-12-30, user's film). Now the page one is on stays until the
 * other is whole, and the others are made ready while the first stands still.
 */
internal class PawsPageKeeper(first: PowerampEqPage, whole: Boolean) {
    private val parts = PowerampEqPage.entries.associateWith { PawsParts(whole) }
    val begun = androidx.compose.runtime.mutableStateListOf(first)
    private var last = first

    fun partsOf(page: PowerampEqPage): PawsParts = parts.getValue(page)

    /** The page to be seen when [wanted] is asked for: itself, once it is whole. */
    fun shown(wanted: PowerampEqPage): PowerampEqPage {
        if (wanted == last || (wanted in begun && partsOf(wanted).whole)) last = wanted
        return last
    }
}

/** [now], or what it was when its page was last seen: a page out of sight is not worked on. */
@Composable
private fun <T> heldWhile(away: Boolean, now: T): T {
    val held = remember { mutableListOf(now) }
    if (!away) held[0] = now
    return held[0]
}

@Composable
private fun ColumnScope.PawsKeptPages(
    keeper: PawsPageKeeper,
    wanted: PowerampEqPage,
    shown: PowerampEqPage,
    /** The editor stands still, its opening done. */
    resting: () -> Boolean,
    page: @Composable ColumnScope.(PowerampEqPage, PawsParts) -> Unit,
) {
    val touched = remember { mutableStateOf(false) }
    LaunchedEffect(wanted) { if (wanted !in keeper.begun) keeper.begun += wanted }
    LaunchedEffect(keeper) {
        androidx.compose.runtime.snapshotFlow { resting() }.first { it }
        for (next in PowerampEqPage.entries) {
            if (next !in keeper.begun) {
                // Never under a finger that turns something.
                kotlinx.coroutines.delay(PAWS_PAGE_PAUSE_MS)
                androidx.compose.runtime.snapshotFlow { touched.value }.first { !it }
                if (next !in keeper.begun) keeper.begun += next
            }
            androidx.compose.runtime.snapshotFlow { keeper.partsOf(next).whole }.first { it }
        }
    }
    Box(
        Modifier.weight(1f).fillMaxWidth().pointerInput(Unit) {
            awaitPointerEventScope {
                while (true) touched.value = awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Initial).changes.any { it.pressed }
            }
        },
    ) {
        for (one in PowerampEqPage.entries) if (one in keeper.begun) androidx.compose.runtime.key(one) {
            val parts = keeper.partsOf(one)
            BuildPawsParts(parts)
            Column(
                Modifier.fillMaxSize().layout { measurable, constraints ->
                    val whole = measurable.measure(constraints)
                    // Out of sight it is measured and ready, and neither drawn nor touched.
                    layout(whole.width, whole.height) { if (one == shown) whole.place(0, 0) }
                },
            ) { page(one, parts) }
        }
    }
}

/** Between one page made ready and the next. */
private const val PAWS_PAGE_PAUSE_MS = 120L

@Composable
private fun rememberPawsParts(page: Any, whole: Boolean): PawsParts {
    val parts = remember(page) { PawsParts(whole) }
    BuildPawsParts(parts)
    return parts
}

@Composable
private fun BuildPawsParts(parts: PawsParts) {
    LaunchedEffect(parts) {
        while (parts.built < PawsParts.ALL) {
            androidx.compose.runtime.withFrameNanos { }
            parts.advance()
        }
    }
}

/** The part band [index] comes in: two at a time, and those beyond the screen with the last. */
internal fun pawsBandPart(index: Int): Int = minOf(5 + index / 2, 11)

/** Draws [content] once part [turn] of the page is due, holding [room] for it until then. */
@Composable
private fun PawsPart(parts: PawsParts, turn: Int, room: Dp = 0.dp, content: @Composable () -> Unit) {
    val due by remember(parts, turn) { androidx.compose.runtime.derivedStateOf { parts.built >= turn } }
    if (due) content() else if (room > 0.dp) Spacer(Modifier.width(room))
}

// ---------------------------------------------------------------------------
// Page 1: equalizer and tone
// ---------------------------------------------------------------------------

@Composable
private fun ColumnScope.PawsEqualizerPage(
    parts: PawsParts,
    state: PowerampEqState,
    presetName: String,
    processing: PowerampProcessingState,
    locked: Boolean,
    onStateChange: (PowerampEqState) -> Unit,
    onOpenPresets: () -> Unit,
    onLockChange: (Boolean) -> Unit,
    onMenu: (PawsEqMenuAction) -> Unit,
    tools: PawsBandTools,
) {
    val listState = rememberLazyListState()
    PawsCarryScroll(tools, listState)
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
    val screenW = com.music.bitchord.ui.theme.windowWidthDp()
    // A phone on its side has no height for both: faders left, the rest right.
    val screenH = com.music.bitchord.ui.theme.windowHeightDp()
    val sideways = screenW > screenH && screenH < 520.dp
    val lies = pawsLies()
    val sideW = if (screenW < 1000.dp) 330.dp else 390.dp
    val bankW = if (lies) minOf(screenW, PAWS_ACROSS) - 24.dp - sideW - 14.dp - 10.dp else if (sideways) screenW - EQ_SIDE_WIDTH - 12.dp else screenW
    val preampW = if (lies) 68.dp else (screenW * 0.135f).coerceIn(50.dp, 60.dp)
    // Every band of a ten-band EQ at once; more than that scroll, eight in view.
    val inView = if (state.effectiveBands().size in 1..10) state.effectiveBands().size else 8
    val bandW = ((bankW - 24.dp - preampW - 8.dp) / inView).coerceIn(27.dp, if (lies || pawsUprightWide()) 78.dp else 52.dp)
    val tight = bandW < 36.dp
    val toneKnob = if (sideways) 56.dp else if (lies || pawsUprightWide()) 104.dp else (screenW * 0.215f).coerceIn(64.dp, 92.dp)
    val channelBands = state.effectiveBands()
    val eqOn = state.equEnabled && !locked
    val maxDb = if (state.extendedRange) 50f else PowerampEqDefaults.MAX_DB

    fun setBand(index: Int, update: (PowerampEqBand) -> PowerampEqBand) =
        onStateChange(PowerampEqReducer.updateChannelBand(state, state.channelMode, index, update))

    // The fader bank takes the free height but never more than its cap,
    // centred in it: tall faders were most of the page.
    val bankMax = if (lies || pawsUprightWide()) PAWS_SIDES_MOST else if (state.parametricMode) EQ_CARDS_MAX else EQ_BANK_MAX
    val bank: @Composable (Modifier) -> Unit = { bankModifier ->
    Box(bankModifier, contentAlignment = Alignment.Center) {
    Row(Modifier.fillMaxWidth().heightIn(max = bankMax).fillMaxHeight()) {
        run {
            // Preamp in its own darker panel, fixed while the bands scroll.
            Column(
                Modifier
                    .width(preampW)
                    .fillMaxHeight()
                    .pawsPlate()
                    .padding(vertical = if (lies) 14.dp else 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                PawsPart(parts, 4) { PawsFader(
                    value = state.preampDb,
                    range = -maxOf(15f, maxDb)..maxOf(15f, maxDb),
                    onValueChange = { onStateChange(PowerampEqReducer.setPreamp(state, it)) },
                    modifier = Modifier.weight(1f).width(preampW - 6.dp),
                    fillStart = 0.5f,
                    enabled = eqOn,
                    description = "Preamp",
                    onLongPress = { editing = PawsEdit.Preamp },
                )
                PawsCaption("Preamp", pawsDb(state.preampDb), compact = tight, onLongPress = { editing = PawsEdit.Preamp }) }
            }
        }
        if (lies) Spacer(Modifier.width(10.dp))
        LazyRow(
            state = listState,
            modifier = Modifier.weight(1f).fillMaxHeight().then(if (lies && !state.parametricMode) Modifier.pawsPlate() else Modifier),
            // Low to high from the left in Urdu too, as the curve below is drawn.
            reverseLayout = !state.parametricMode &&
                androidx.compose.ui.platform.LocalLayoutDirection.current == androidx.compose.ui.unit.LayoutDirection.Rtl,
            contentPadding = PaddingValues(start = 4.dp, end = if (state.parametricMode || lies) 4.dp else 0.dp),
            horizontalArrangement = Arrangement.spacedBy(if (state.parametricMode) 10.dp else 0.dp),
        ) {
            if (!state.parametricMode) {
                itemsIndexed(channelBands, key = { i, _ -> "g$i" }) { index, band ->
                    Column(
                        Modifier.width(bandW).fillMaxHeight().padding(vertical = if (lies) 14.dp else 8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        PawsPart(parts, pawsBandPart(index)) { PawsFader(
                            value = band.gainDb,
                            range = -maxDb..maxDb,
                            onValueChange = { v -> setBand(index) { it.copy(gainDb = v) } },
                            modifier = Modifier.weight(1f).width(bandW),
                            // From 0 dB, so only a boost or a cut draws a line.
                            fillStart = 0.5f,
                            enabled = eqOn,
                            description = audioText("%1\$s band", pawsFrequencyLabel(band.frequencyHz)),
                            onLongPress = { editing = PawsEdit.Gain(index) },
                        )
                        PawsCaption(
                            pawsFrequencyLabel(band.frequencyHz),
                            pawsBandValue(band.gainDb, maxDb, eqSettings.eqValueLabels),
                            compact = tight,
                            onLongPress = { editing = PawsEdit.Gain(index) },
                        ) }
                    }
                }
            } else {
                val places = tools.order ?: channelBands.indices.toList()
                items(places, key = { tools.ids[it] }) { index ->
                    val id = tools.ids[index]
                    val carried = tools.carried == id
                    // A card is most of the screen's width: one at a time.
                    PawsPart(parts, minOf(5 + index, 11), room = 160.dp) { PawsBandCard(
                        index = index,
                        band = channelBands[index],
                        channel = state.channelMode,
                        maxDb = maxDb,
                        enabled = eqOn,
                        knobMax = toneKnob,
                        canDelete = channelBands.size > PowerampEqReducer.minimumBands(state),
                        checked = tools.selected?.contains(id),
                        onBand = { update -> setBand(index, update) },
                        onChannel = {
                            val next = PowerampChannelMode.entries[(state.channelMode.ordinal + 1) % PowerampChannelMode.entries.size]
                            onStateChange(PowerampEqReducer.setChannelMode(state, next))
                        },
                        onDelete = {
                            tools.willRemove(setOf(index))
                            onStateChange(PowerampEqReducer.removeBand(state, index))
                        },
                        onEdit = { editing = it },
                        onLock = { onStateChange(PowerampEqReducer.setBandsLocked(state, setOf(index), !channelBands[index].locked)) },
                        onLockedTouch = { tools.notice = PAWS_LOCKED_NOTICE },
                        onColour = { tools.colourFor = id },
                        onCheck = { if (tools.selecting) tools.toggle(id) else tools.startSelecting(id) },
                        modifier = if (carried) {
                            Modifier
                                .zIndex(1f)
                                .graphicsLayer {
                                    val at = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.key == id }?.offset
                                    if (at != null) translationX = tools.carriedLeft - at
                                    scaleX = 1.02f
                                    scaleY = 1.02f
                                }
                        } else {
                            Modifier.animateItem(fadeInSpec = null, fadeOutSpec = null)
                        },
                        handle = {
                            PawsCarryHandle(
                                id, tools, listState,
                                onDropped = { order -> onStateChange(PowerampEqReducer.reorderBands(state, order)) },
                                modifier = Modifier.fillMaxWidth(),
                            )
                        },
                    ) }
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
                            Icon(Icons.Rounded.Add, null, tint = pawsTone(Color.White), modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(audioText("Add Band"), style = PawsLabel.copy(fontSize = 15.sp))
                        }
                        Spacer(Modifier.height(14.dp))
                        Text(audioText("Long press value to edit"), style = PawsValue.copy(fontSize = 12.sp))
                    }
                }
            }
        }
    }
    }
    }

    val pills: @Composable () -> Unit = {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        PawsTogglePill("EQ", state.equEnabled, { onStateChange(state.copy(equEnabled = !state.equEnabled)) }, enabled = !locked)
        Spacer(Modifier.weight(0.25f))
        PawsOutlinePill(audioText(presetName.ifBlank { "User preset" }), onOpenPresets, Modifier.weight(1f), enabled = !locked)
        Spacer(Modifier.weight(0.25f))
        var menuOpen by remember { mutableStateOf(false) }
        Box {
            Box(
                Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(PawsColors.Bar)
                    .clickable { menuOpen = true },
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Rounded.MoreVert, audioText("More"), tint = pawsTone(Color.White), modifier = Modifier.size(20.dp)) }
            PawsEqMenu(
                expanded = menuOpen,
                locked = locked,
                onDismiss = { menuOpen = false },
                onLock = { onLockChange(!locked) },
                onAction = onMenu,
            )
        }
    }
    }
    val toneSwitches: @Composable () -> Unit = {
            PawsTogglePill("Tone", state.toneEnabled, { onStateChange(state.copy(toneEnabled = !state.toneEnabled)) }, enabled = !locked)
            PawsTogglePill("Limiter", state.limiterEnabled, { onStateChange(state.copy(limiterEnabled = !state.limiterEnabled)) }, enabled = !locked)
    }
    val toneKnobs: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit = {
        listOf("Bass" to state.bassGain, "Treble" to state.trebleGain).forEach { (label, value) ->
            val edit = if (label == "Bass") PawsEdit.Bass else PawsEdit.Treble
            // Name and value under the knob, as on the other pages: beside it
            // they took the width the knob needs.
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                PawsKnob(
                    value = value,
                    range = 0f..1f,
                    onValueChange = { v ->
                        onStateChange(if (label == "Bass") PowerampEqReducer.setBass(state, v) else PowerampEqReducer.setTreble(state, v))
                    },
                    diameter = toneKnob,
                    enabled = state.toneEnabled && !locked,
                    description = label,
                    valueText = "${(value * 100).roundToInt()}%",
                    onLongPress = { editing = edit },
                )
                PawsCaption(label, pawsToneValue(value, eqSettings.toneValueLabels), onLongPress = { editing = edit })
            }
        }
    }
    val controls: @Composable () -> Unit = {
        PawsPart(parts, 2) {
            PawsResponseStrip(state = state, bands = channelBands, maxDb = maxDb, listState = listState)
            Spacer(Modifier.height(if (sideways) 6.dp else 12.dp))
            pills()
        }
        PawsPart(parts, 3) {
            Spacer(Modifier.height(if (sideways) 6.dp else 10.dp))
            Row(
                Modifier.fillMaxWidth().pawsPlate().padding(horizontal = 12.dp, vertical = if (sideways) 8.dp else 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) { toneSwitches() }
                Spacer(Modifier.width(8.dp))
                toneKnobs()
            }
        }
    }

    if (lies) {
        PawsSides {
            bank(Modifier.weight(1f).fillMaxHeight())
            Column(Modifier.width(sideW).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Box(Modifier.weight(0.62f).fillMaxWidth()) {
                    PawsPart(parts, 2) { PawsResponseStrip(state = state, bands = channelBands, maxDb = maxDb, listState = listState, modifier = Modifier.fillMaxHeight()) }
                }
                PawsPart(parts, 2) { pills() }
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    PawsPart(parts, 3) {
                        PawsPanel(Modifier.fillMaxHeight()) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) { toneSwitches() }
                            Row(Modifier.weight(1f).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, content = toneKnobs)
                        }
                    }
                }
            }
        }
    } else if (sideways) {
        Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            bank(Modifier.weight(1f).fillMaxHeight())
            Column(Modifier.width(EQ_SIDE_WIDTH).fillMaxHeight().verticalScroll(rememberScrollState())) { controls() }
        }
    } else {
        bank(Modifier.weight(1f).fillMaxWidth())
        Spacer(Modifier.height(8.dp))
        controls()
    }

    editing?.let { edit ->
        PawsEditDialog(edit, state, maxDb, onStateChange) { editing = null }
    }
}

/** Width of the column beside the faders on a phone held sideways. */
private val EQ_SIDE_WIDTH = 320.dp

/** Most height the fader bank (faders plus captions) may take. */
private val EQ_BANK_MAX = 330.dp

/** The same for parametric cards, which stack two knobs. */
private val EQ_CARDS_MAX = 420.dp

/** A parametric band added after the last one, an octave above it, flat. */
internal fun pawsAddParametricBand(state: PowerampEqState): PowerampEqState {
    val current = state.normalized()
    if (current.bands.size >= PowerampEqDefaults.MAX_BAND_COUNT) return current
    fun grow(list: List<PowerampEqBand>?): List<PowerampEqBand>? = list?.let {
        val last = it.maxOfOrNull { b -> b.frequencyHz } ?: 1000f
        it + PowerampEqBand(
            frequencyHz = (last * 2f).coerceAtMost(PowerampEqDefaults.MAX_FREQUENCY_HZ),
            q = 1f,
            colour = PawsBandColours.next(it),
        )
    }
    return current.copy(
        bands = grow(current.bands)!!,
        leftBands = grow(current.leftBands),
        rightBands = grow(current.rightBands),
    )
}

internal fun pawsStatusLine(
    state: PowerampEqState,
    processing: PowerampProcessingState,
    locked: Boolean,
    text: (String) -> String = { it },
): String {
    if (processing == PowerampProcessingState.SAVED_ONLY) return text("Bit Perfect · effects bypassed")
    if (processing == PowerampProcessingState.UNAVAILABLE) return text("Saved only · EQ not in the audio path")
    val parts = buildList {
        if (state.equEnabled) {
            val bands = text(if (state.parametricMode) "%1\$s-band parametric" else "%1\$s-band EQ")
            add(bands.replace("%1\$s", state.bands.size.toString()))
        }
        if (state.toneEnabled) add(text("Tone"))
        if (state.limiterEnabled) add(text("Limiter"))
        if (state.reverb.enabled) add(text("Reverb"))
        if (state.tempo != 1f) add(text("Tempo"))
        if (state.monoEnabled) add(text("Mono"))
        if (locked) add(text("Locked"))
        if (processing == PowerampProcessingState.ARMED) add(text("Ready"))
    }
    return if (parts.isEmpty()) text("Effects off") else parts.joinToString(" · ")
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
        containerColor = pawsTone(Color(0xFF262626)),
        shape = RoundedCornerShape(18.dp),
    ) {
        @Composable
        fun item(label: String, check: Boolean = false, enabled: Boolean = true, onClick: () -> Unit) {
            DropdownMenuItem(
                text = { Text(audioText(label), color = if (enabled) pawsTone(Color.White) else PawsColors.TextOff, fontWeight = FontWeight.SemiBold) },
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
 * height. The line has the app's own colour, and what it lifts or lowers is filled softly from the
 * middle line (Poweramp's own ran from red over green to blue; 2026-12-28, user).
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
    /** Given where the strip has the height of its place and not a phone's. */
    modifier: Modifier? = null,
) {
    val screenH = com.music.bitchord.ui.theme.windowHeightDp().value.toInt()
    val screenW = minOf(com.music.bitchord.ui.theme.windowWidthDp(), com.music.bitchord.ui.theme.windowHeightDp()).value.toInt()
    // eq_frs_height for portrait phones, from Poweramp's dimens buckets.
    val stripHeight = when {
        screenW >= 360 && screenH >= 730 -> 64.dp
        screenW >= 360 && screenH >= 640 -> 54.dp
        else -> 40.dp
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

    val gains = rememberPawsGains(bands.map { if (it.enabled) it.gainDb else 0f })
    Canvas(
        Modifier
            .fillMaxWidth()
            .then(modifier ?: Modifier.height(stripHeight))
            .clip(RoundedCornerShape(corner))
            .background(PawsColors.Panel)
            .border(0.5.dp, PawsColors.Edge, RoundedCornerShape(corner))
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
                if (pressed) pawsTone(Color(0x33FFFFFF)) else pawsTone(Color(0x11FFFFFF)),
                topLeft = Offset(left, 0f),
                size = Size(contentVisible * k, h),
                cornerRadius = CornerRadius(corner.toPx()),
            )
        }
        // Grid: quarter lines, tenths across, then the 0 dB line.
        listOf(0.25f, 0.75f).forEach { f ->
            drawLine(pawsTone(Color(0x14FFFFFF)), Offset(0f, h * f), Offset(w, h * f), strokeWidth = 1f)
        }
        for (i in 1..9) {
            val x = w * i / 10f
            drawLine(pawsTone(Color(0x0DFFFFFF)), Offset(x, 0f), Offset(x, h), strokeWidth = 1f)
        }
        drawLine(pawsTone(Color(0x4DFFFFFF)), Offset(0f, h / 2f), Offset(w, h / 2f), strokeWidth = 1f)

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
                    drawPath(area, pawsTone(Color(0x28FFFFFF)))
                    drawPath(outline, pawsTone(Color(0xAAFFFFFF)), style = Stroke(g))
                }
            }
            shelf(state.bassGain, fromLeft = true)
            shelf(state.trebleGain, fromLeft = false)
        }

        if (!state.equEnabled) return@Canvas
        if (!state.parametricMode) {
            val lw = 2.5.dp.toPx()
            val lh = h - lw
            val n = bands.size
            if (n >= 2) {
                val step = w / (n - 1)
                val shown = gains()
                fun yOf(band: Int): Float {
                    val g = shown[band]
                    return (1f - ((g / maxDb).coerceIn(-1f, 1f) + 1f) / 2f) * lh
                }
                val path = Path()
                var prevY = yOf(0)
                path.moveTo(0f, prevY)
                var x = step
                for (i in 1 until n) {
                    val y = yOf(i)
                    val mid = x - step / 2f
                    path.cubicTo(mid, prevY, mid, y, x, y)
                    prevY = y
                    x += step
                }
                val area = Path().apply {
                    addPath(path)
                    lineTo(w, lh / 2f)
                    lineTo(0f, lh / 2f)
                    close()
                }
                translate(top = lw / 2f) {
                    drawPath(
                        area,
                        Brush.verticalGradient(
                            0f to CURVE_COLOURS[0].copy(alpha = 0.42f),
                            0.25f to CURVE_COLOURS[1].copy(alpha = 0.26f),
                            0.5f to CURVE_COLOURS[2].copy(alpha = 0.08f),
                            0.75f to CURVE_COLOURS[3].copy(alpha = 0.26f),
                            1f to CURVE_COLOURS[4].copy(alpha = 0.42f),
                            startY = 0f,
                            endY = lh,
                        ),
                    )
                    drawPath(path, Brush.verticalGradient(CURVE_COLOURS, startY = 0f, endY = lh), style = Stroke(lw, cap = StrokeCap.Round))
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
                val card = pawsCardColour(band, index)
                translate(top = lw / 2f) {
                    drawPath(path, pawsBandShade(card, 0.5f))
                    drawPath(path, pawsBandShade(card, 1f), style = Stroke(lw))
                }
            }
        }
    }
}

/**
 * The graphic curve's gains on their way to [target]. One band moving is a
 * finger on its fader and is drawn at once; several are a reset or a preset,
 * and the line travels with the faders.
 */
@Composable
private fun rememberPawsGains(target: List<Float>): () -> List<Float> {
    var shown by remember { mutableStateOf(target) }
    LaunchedEffect(target) {
        val from = shown
        if (from.size != target.size || from.indices.count { from[it] != target[it] } <= 1) {
            shown = target
        } else {
            androidx.compose.animation.core.animate(
                0f, 1f,
                animationSpec = androidx.compose.animation.core.tween(
                    PAWS_GLIDE_MS, easing = androidx.compose.animation.core.FastOutSlowInEasing,
                ),
            ) { t, _ -> shown = target.mapIndexed { i, to -> from[i] + (to - from[i]) * t } }
        }
    }
    return { if (shown.size == target.size) shown else target }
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
    /** The tone knobs' size: these are turned the same way and grow to it where the card has the height. */
    knobMax: androidx.compose.ui.unit.Dp,
    canDelete: Boolean,
    /** Null while nothing is being selected. */
    checked: Boolean?,
    onBand: ((PowerampEqBand) -> PowerampEqBand) -> Unit,
    onChannel: () -> Unit,
    onDelete: () -> Unit,
    onEdit: (PawsEdit) -> Unit,
    onLock: () -> Unit,
    onLockedTouch: () -> Unit,
    onColour: () -> Unit,
    onCheck: () -> Unit,
    modifier: Modifier,
    handle: @Composable () -> Unit,
) {
    val card = pawsCardColour(band, index)
    val colour by androidx.compose.animation.animateColorAsState(
        if (band.enabled) card else card.copy(alpha = 0.35f), label = "band card",
    )
    val ink = if (band.enabled) pawsCardInk(card) else pawsTone(Color(0xCCFFFFFF))
    val live = enabled && band.enabled
    val pillAlpha = if (band.locked) 0.45f else 1f
    var shapeMenu by remember { mutableStateOf(false) }
    val channelPill: @Composable () -> Unit = {
        Box(
            Modifier
                .width(CARD_PILL)
                .height(32.dp)
                .graphicsLayer { alpha = pillAlpha }
                .clip(CircleShape)
                .background(Color.Black)
                .clickable(enabled = enabled, onClick = onChannel),
            contentAlignment = Alignment.Center,
        ) { Text(channel.label, style = PawsLabel.copy(fontSize = 15.sp)) }
    }
    val shapePill: @Composable () -> Unit = {
        Box {
            Box(
                Modifier
                    .width(CARD_PILL)
                    .height(32.dp)
                    .graphicsLayer { alpha = pillAlpha }
                    .clip(CircleShape)
                    .background(Color.Black)
                    .clickable(enabled = enabled) { shapeMenu = true },
                contentAlignment = Alignment.Center,
            ) { PawsShapeIcon(band.shape) }
            DropdownMenu(shapeMenu, { shapeMenu = false }, containerColor = pawsTone(Color(0xFF262626))) {
                PowerampFilterShape.entries.forEach { shape ->
                    DropdownMenuItem(
                        leadingIcon = { PawsShapeIcon(shape) },
                        text = { Text(audioText(shape.label), color = Color.White) },
                        trailingIcon = if (shape == band.shape) ({ Icon(Icons.Rounded.Check, null, tint = Color.White) }) else null,
                        onClick = { shapeMenu = false; onBand { it.copy(shape = shape) } },
                    )
                }
            }
        }
    }
    val qKnob: @Composable (androidx.compose.ui.unit.Dp) -> Unit = { knob ->
        PawsKnob(
            value = band.q,
            range = PowerampEqDefaults.MIN_Q..PowerampEqDefaults.MAX_Q,
            onValueChange = { v -> onBand { it.copy(q = v) } },
            diameter = knob,
            default = 1f,
            curve = PAWS_Q_CURVE,
            enabled = live,
            description = audioText("Band %1\$s Q", index + 1),
            valueText = String.format(Locale.US, "%.2f", band.q),
            onLongPress = { onEdit(PawsEdit.Q(index)) },
        )
        PawsTag("Q", String.format(Locale.US, "%.2f", band.q), onLongPress = { onEdit(PawsEdit.Q(index)) })
    }
    val frequencyKnob: @Composable (androidx.compose.ui.unit.Dp) -> Unit = { knob ->
        PawsKnob(
            value = band.frequencyHz,
            range = PowerampEqDefaults.MIN_FREQUENCY_HZ..PowerampEqDefaults.MAX_FREQUENCY_HZ,
            onValueChange = { v -> onBand { it.copy(frequencyHz = v) } },
            diameter = knob,
            default = 1000f,
            curve = PAWS_FREQUENCY_CURVE,
            enabled = live,
            description = audioText("Band %1\$s frequency", index + 1),
            valueText = pawsFrequencyValue(band.frequencyHz),
            onLongPress = { onEdit(PawsEdit.Frequency(index)) },
        )
        PawsTag("Freq", pawsFrequencyValue(band.frequencyHz), onLongPress = { onEdit(PawsEdit.Frequency(index)) })
    }
    BoxWithConstraints(modifier.fillMaxHeight()) {
        // The knobs stand over each other where there is height for both, and
        // beside each other on a phone held sideways or in a split screen.
        val stacked = maxHeight >= CARD_STACK_MIN
        // What the pills, the two tags, the slack round the knobs and the card's own edge leave.
        val knob = if (stacked) ((maxHeight - 172.dp) / 2).coerceIn(60.dp, knobMax) else (maxHeight - 150.dp).coerceIn(52.dp, knobMax)
        Box(
            Modifier
                .width(if (stacked) CARD_WIDTH else 336.dp)
                .fillMaxHeight()
                .clip(RoundedCornerShape(26.dp))
                .background(colour)
                .padding(10.dp),
        ) {
            Row(Modifier.fillMaxSize()) {
                Box(Modifier.weight(1f).fillMaxHeight()) {
                    Row(Modifier.fillMaxSize()) {
                        Column(Modifier.width(48.dp).fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally) {
                            PawsFader(
                                value = band.gainDb,
                                range = -maxDb..maxDb,
                                onValueChange = { v -> onBand { it.copy(gainDb = v) } },
                                modifier = Modifier.weight(1f).width(46.dp),
                                enabled = live,
                                description = audioText("Band %1\$s gain", index + 1),
                                onLongPress = { onEdit(PawsEdit.Gain(index)) },
                            )
                            PawsTag("Gain", pawsDb(band.gainDb), onLongPress = { onEdit(PawsEdit.Gain(index)) })
                        }
                        Column(
                            Modifier.weight(1f).fillMaxHeight(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                channelPill()
                                shapePill()
                            }
                            if (stacked) {
                                qKnob(knob)
                                frequencyKnob(knob)
                            } else {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                                    Column(horizontalAlignment = Alignment.CenterHorizontally) { qKnob(knob) }
                                    Column(horizontalAlignment = Alignment.CenterHorizontally) { frequencyKnob(knob) }
                                }
                            }
                        }
                    }
                    if (band.locked) PawsLockShield(onLockedTouch, Modifier.matchParentSize())
                    androidx.compose.animation.AnimatedVisibility(
                        visible = checked != null,
                        modifier = Modifier.align(Alignment.BottomCenter),
                        enter = androidx.compose.animation.fadeIn(),
                        exit = androidx.compose.animation.fadeOut(),
                    ) { handle() }
                }
                Column(
                    Modifier.width(34.dp).fillMaxHeight(),
                    verticalArrangement = Arrangement.Bottom,
                    horizontalAlignment = Alignment.End,
                ) {
                    @Composable
                    fun tool(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, on: Boolean, onClick: () -> Unit) {
                        Box(
                            Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .clickable(enabled = on, onClick = onClick),
                            contentAlignment = Alignment.Center,
                        ) { Icon(icon, audioText(label), tint = if (on) ink else ink.copy(alpha = 0.3f), modifier = Modifier.size(21.dp)) }
                    }
                    tool(Icons.Rounded.PowerSettingsNew, if (band.enabled) "Turn band off" else "Turn band on", enabled && !band.locked) {
                        onBand { it.copy(enabled = !it.enabled) }
                    }
                    tool(
                        if (band.locked) Icons.Rounded.Lock else Icons.Rounded.LockOpen,
                        if (band.locked) "Unlock band" else "Lock band", enabled, onLock,
                    )
                    tool(Icons.Rounded.Palette, "Band colour", enabled, onColour)
                    if (checked == null) {
                        tool(Icons.Rounded.Delete, "Delete band", enabled && canDelete && !band.locked, onDelete)
                        tool(Icons.Rounded.Edit, "Select bands", enabled, onCheck)
                    } else {
                        tool(
                            if (checked) Icons.Rounded.CheckBox else Icons.Rounded.CheckBoxOutlineBlank,
                            if (checked) "Selected" else "Not selected", enabled, onCheck,
                        )
                    }
                }
            }
        }
    }
}

// Read off Poweramp's own knobs: 1.50 points straight up, 124 Hz at about a
// seventh of the turn.
private const val PAWS_Q_CURVE = 0.324f
private const val PAWS_FREQUENCY_CURVE = 0.375f
private val CARD_WIDTH = 248.dp
private val CARD_PILL = 68.dp

/** Card height from which its two knobs fit over each other. */
private val CARD_STACK_MIN = 310.dp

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
            PawsValueDialog("Gain (dB)", pawsDb(b.gainDb), audioText("−%1\$s to +%2\$s dB", maxDb.toInt(), maxDb.toInt()), onDismiss) { v ->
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
    // The phone rounds a volume to its nearest step. While the knob is being
    // turned it stays under the finger, and rests on the real step after.
    var turning by remember { mutableStateOf<Float?>(null) }
    var volumeHeld by remember { mutableStateOf(false) }
    LaunchedEffect(turning, volumeHeld) {
        if (turning != null && !volumeHeld) {
            kotlinx.coroutines.delay(700)
            turning = null
        }
    }
    val screenW = com.music.bitchord.ui.theme.windowWidthDp()
    val lies = pawsLies()
    val low = pawsLow()
    val small = if (low) 72.dp else if (lies || pawsUprightWide()) 128.dp else (screenW * 0.23f).coerceIn(76.dp, 100.dp)
    val big = if (low) 108.dp else if (lies || pawsUprightWide()) 196.dp else (screenW * 0.32f).coerceIn(104.dp, 140.dp)
    val sides: @Composable ColumnScope.() -> Unit = {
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
    }
    val tempo: @Composable ColumnScope.() -> Unit = {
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
                            .size(40.dp)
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
    }
    val switches: @Composable () -> Unit = {
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            PawsTogglePill("Mono", state.monoEnabled, { onStateChange(state.copy(monoEnabled = !state.monoEnabled)) }, width = 84.dp, enabled = !locked)
            Spacer(Modifier.weight(1f))
            PawsOutlinePill("Reset", {
                onStateChange(state.copy(balance = 0f, stereoWidth = 0f, tempo = 1f, monoEnabled = false))
            }, enabled = !locked)
        }
    }
    val volume: @Composable ColumnScope.() -> Unit = {
        PawsKnob(
            // No reset target: a double-tap must never jump to full volume.
            // The turn is the number under it: half a turn is 50%. Typing a
            // value is on the caption only: a finger resting on the knob
            // between two turns must not open the box.
            value = turning ?: state.volume, range = 0f..1f,
            default = turning ?: state.volume,
            onValueChange = { turn ->
                turning = turn
                onStateChange(PowerampEqReducer.setVolume(state, turn))
            },
            diameter = big, enabled = !locked, description = "Volume",
            arcColour = PawsColors.Volume,
            onHeld = { volumeHeld = it },
        )
        PawsCaption("Volume", "${((turning ?: state.volume) * 100).roundToInt()}%", onLongPress = { editing = "volume" })
    }
    if (lies) PawsSides {
        Column(Modifier.weight(1.2f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            PawsPanel(Modifier.weight(1f), Arrangement.Center, sides)
            PawsPanel(Modifier.weight(1f), Arrangement.Center, tempo)
        }
        Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            PawsPanel(Modifier.weight(1f), Arrangement.Center, volume)
            switches()
        }
    } else if (low) PawsLowSides {
        Column(Modifier.weight(1.25f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            PawsPanel(Modifier.weight(1f), Arrangement.Center, sides)
            switches()
        }
        PawsPanel(Modifier.weight(1.15f).fillMaxHeight(), Arrangement.Center, tempo)
        PawsPanel(Modifier.weight(0.75f).fillMaxHeight(), Arrangement.Center, volume)
    } else PawsFillColumn {
        PawsPanel(content = sides)
        PawsPanel(content = tempo)
        switches()
        PawsPanel(content = volume)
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
    val screenW = com.music.bitchord.ui.theme.windowWidthDp()
    val lies = pawsLies()
    val low = pawsLow()
    val knobD = if (low) 60.dp else if (lies || pawsUprightWide()) 112.dp else (screenW * 0.20f).coerceIn(68.dp, 88.dp)
    val mixD = if (low) 96.dp else if (lies || pawsUprightWide()) 184.dp else (screenW * 0.27f).coerceIn(88.dp, 116.dp)
    val room: @Composable ColumnScope.() -> Unit = {
        grid.chunked(3).forEachIndexed { rowIndex, row ->
            if (rowIndex > 0) Spacer(Modifier.height(if (lies || pawsUprightWide()) 24.dp else if (low) 2.dp else 6.dp))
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
    }
    val pills: @Composable () -> Unit = {
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            PawsTogglePill("Reverb", reverb.enabled, { onStateChange(PowerampEqReducer.setReverbEnabled(state, !reverb.enabled)) }, width = 84.dp, enabled = !locked)
            Spacer(Modifier.width(8.dp))
            Box(Modifier.weight(1f)) {
                PawsOutlinePill(presetLabel, { menu = true }, Modifier.fillMaxWidth(), enabled = !locked)
                DropdownMenu(menu, { menu = false }, containerColor = pawsTone(Color(0xFF262626))) {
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
    }
    val mixCaption: @Composable () -> Unit = {
        PawsCaption("Mix", String.format(Locale.US, "%.2f", reverb.mix), onLongPress = { editing = PowerampReverbKnob.MIX })
    }
    val mixKnob: @Composable () -> Unit = {
            PawsKnob(
                value = reverb.mix, range = 0f..1f, default = 0f,
                onValueChange = { onStateChange(PowerampEqReducer.setReverbKnob(state, PowerampReverbKnob.MIX, it)) },
                diameter = mixD, enabled = on, description = "Mix", arcColour = PawsColors.Teal,
                onLongPress = { editing = PowerampReverbKnob.MIX },
            )
    }
    if (lies) PawsSides {
        PawsPanel(Modifier.weight(1.5f).fillMaxHeight(), Arrangement.Center, room)
        Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            pills()
            PawsPanel(Modifier.weight(1f), Arrangement.Center) {
                mixKnob()
                mixCaption()
            }
        }
    } else if (low) PawsLowSides {
        PawsPanel(Modifier.weight(1.2f).fillMaxHeight(), Arrangement.Center, room)
        Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            pills()
            PawsPanel(Modifier.weight(1f), Arrangement.Center) {
                mixKnob()
                mixCaption()
            }
        }
    } else PawsFillColumn {
        PawsPanel(content = room)
        pills()
        PawsPanel {
            mixKnob()
            mixCaption()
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
        containerColor = pawsTone(Color(0xFF1E1E1E)),
        titleContentColor = pawsTone(Color.White),
        title = { Text(audioText(title)) },
        text = { OutlinedTextField(value = name, onValueChange = { name = it }, singleLine = true, label = { Text(audioText("Name")) }) },
        dismissButton = { TextButton(onClick = onDismiss) { Text(audioText("Cancel")) } },
        confirmButton = {
            TextButton(enabled = name.isNotBlank(), onClick = { onName(name.trim()); onDismiss() }) { Text(audioText("Save")) }
        },
    )
}

// ---------------------------------------------------------------------------
// MSEB page
// ---------------------------------------------------------------------------

@Composable
private fun ColumnScope.PawsMsebPage(
    parts: PawsParts,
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
    val lies = pawsLies() || pawsLow()
    val ranges: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit = {
            Text(audioText("Range"), style = PawsValue)
            MsebReducer.SLIDE_RANGES.forEach { option ->
                val selected = MsebReducer.rangeLimit(model.range) == option.limit
                PawsTogglePill(option.label, selected, { onChange(MsebReducer.setRange(model, MsebReducer.preferenceFor(option))) }, if (lies) Modifier else Modifier.weight(1f), width = if (pawsLow()) 60.dp else if (lies) 76.dp else 64.dp, enabled = !locked)
            }
    }
    Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())) {
        PawsPart(parts, 2) { Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            PawsTogglePill("Character", model.enabled, { onChange(model.copy(enabled = !model.enabled)) }, width = 104.dp, enabled = !locked)
            Spacer(Modifier.width(8.dp))
            Box(Modifier.weight(1f)) {
                PawsOutlinePill(model.presetName.ifBlank { "Custom" }, { menu = true }, Modifier.fillMaxWidth(), enabled = !locked)
                DropdownMenu(menu, { menu = false }, containerColor = pawsTone(Color(0xFF262626))) {
                    DropdownMenuItem(text = { Text(audioText("Neutral"), color = Color.White) }, onClick = {
                        menu = false; onChange(MsebState(enabled = model.enabled, presetName = "Neutral", range = model.range))
                    })
                    DropdownMenuItem(text = { Text(audioText("Save"), color = Color.White) }, onClick = { menu = false; onAction(HiByPresetAction.SAVE) })
                    DropdownMenuItem(text = { Text(audioText("Import"), color = Color.White) }, onClick = { menu = false; onAction(HiByPresetAction.IMPORT) })
                    DropdownMenuItem(text = { Text(audioText("Share"), color = Color.White) }, onClick = { menu = false; onAction(HiByPresetAction.SHARE) })
                }
            }
            Spacer(Modifier.width(8.dp))
            PawsOutlinePill("Reset", { onChange(MsebReducer.reset(model)) }, enabled = !locked)
            if (lies) {
                Spacer(Modifier.width(if (pawsLow()) 10.dp else 24.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(if (pawsLow()) 5.dp else 8.dp), verticalAlignment = Alignment.CenterVertically, content = ranges)
            }
        } }
        if (!lies) Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically, content = ranges)
        Spacer(Modifier.height(10.dp))
        val preamp: @Composable () -> Unit = {
        PawsPart(parts, 3) { PawsHSliderRow(
            label = "Preamp",
            value = model.preampDb,
            valueText = String.format(Locale.US, "%+.1f dB", model.preampDb),
            range = -12f..12f,
            ends = "−12 dB" to "+12 dB",
            enabled = live,
            step = 0.5f,
            onValue = { onChange(MsebReducer.setPreamp(model, it)) },
            onLongPress = { editing = -1 },
        ) }
        }
        val axis: @Composable (Int) -> Unit = { index ->
            val control = MsebControl.entries[index]
            PawsPart(parts, 3 + index / 2) { PawsHSliderRow(
                label = control.label,
                value = model.valueInRange(index),
                valueText = String.format(Locale.US, "%+d", model.values[index].roundToInt()),
                range = -limit..limit,
                ends = audioText(control.negativeEndpoint) to audioText(control.positiveEndpoint),
                enabled = live,
                step = 1f,
                onValue = { onChange(MsebReducer.setValue(model, index, it.roundToInt().toFloat())) },
                onLongPress = { editing = index },
            ) }
        }
        val plate = Modifier.pawsPlate().padding(start = 10.dp, end = 10.dp, bottom = 12.dp)
        val half = MsebControl.entries.size / 2
        if (lies) Row(Modifier.fillMaxWidth().height(androidx.compose.foundation.layout.IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Column(Modifier.weight(1f).fillMaxHeight().then(plate)) { preamp(); repeat(half) { axis(it) } }
            Column(Modifier.weight(1f).fillMaxHeight().then(plate)) { for (index in half until MsebControl.entries.size) axis(index) }
        } else Column(Modifier.fillMaxWidth().then(plate)) {
            preamp()
            MsebControl.entries.indices.forEach { axis(it) }
        }
        Spacer(Modifier.height(12.dp))
    }
    editing?.let { index ->
        if (index < 0) {
            PawsValueDialog("Preamp (dB)", pawsDb(model.preampDb), "−45 to +45 dB", { editing = null }) {
                onChange(MsebReducer.setPreamp(model, it))
            }
        } else {
            PawsValueDialog(MsebControl.entries[index].label, model.values[index].roundToInt().toString(), audioText("−%1\$s to +%2\$s", limit.toInt(), limit.toInt()), { editing = null }) {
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
    var held by remember { mutableStateOf(false) }
    val shown = rememberPawsGlide(((value - range.start) / span).coerceIn(0f, 1f), held)
    Column(Modifier.fillMaxWidth().padding(top = 12.dp).graphicsLayer { alpha = if (enabled) 1f else 0.45f }) {
        Row(
            Modifier.fillMaxWidth().pointerInput(Unit) { detectTapGestures(onLongPress = { onLongPress() }) },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(audioText(label), style = PawsLabel, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(valueText.inOrder(), style = PawsValue)
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            PawsStepButton(Icons.Rounded.Remove, enabled) { onValue((value - step).coerceIn(range.start, range.endInclusive)) }
            Canvas(
                Modifier
                    .weight(1f)
                    .height(32.dp)
                    .padding(horizontal = 10.dp)
                    .pointerInput(range) {
                        detectTapGestures(onDoubleTap = { if (enabled) latestOn(0f) })
                    }
                    .pointerInput(range) {
                        var current = 0f
                        detectHorizontalDragGestures(
                            onDragStart = { current = latest; held = true },
                            onDragEnd = { held = false },
                            onDragCancel = { held = false },
                        ) { change, dx ->
                            if (!enabled) return@detectHorizontalDragGestures
                            change.consume()
                            current = (current + dx / size.width * span).coerceIn(range.start, range.endInclusive)
                            latestOn(current)
                        }
                    },
            ) {
                val mid = size.height / 2f
                val zeroX = size.width * ((0f - range.start) / span)
                val x = size.width * shown()
                drawLine(PawsColors.Rail, Offset(0f, mid), Offset(size.width, mid), strokeWidth = 4.dp.toPx(), cap = StrokeCap.Round)
                drawLine(PawsColors.Accent, Offset(zeroX, mid), Offset(x, mid), strokeWidth = 4.dp.toPx())
                drawLine(PawsColors.Tick, Offset(zeroX, mid - 7.dp.toPx()), Offset(zeroX, mid + 7.dp.toPx()), strokeWidth = 1.dp.toPx())
                val w = 26.dp.toPx()
                val h = 18.dp.toPx()
                drawRoundRect(Color.Black.copy(alpha = if (PawsTheme.light) 0.08f else 0.25f), Offset(x - w / 2f - 1.dp.toPx(), mid - h / 2f + 1.dp.toPx()), Size(w + 2.dp.toPx(), h + 2.dp.toPx()), CornerRadius(h / 2f + 1.dp.toPx()))
                drawRoundRect(Brush.verticalGradient(listOf(PawsColors.KnobTop, PawsColors.KnobFoot), mid - h / 2f, mid + h / 2f), Offset(x - w / 2f, mid - h / 2f), Size(w, h), CornerRadius(h / 2f))
                drawRoundRect(PawsColors.Edge, Offset(x - w / 2f, mid - h / 2f), Size(w, h), CornerRadius(h / 2f), style = Stroke(1.dp.toPx()))
                drawLine(pawsTone(Color(0xFFDADADA)), Offset(x, mid - h * 0.25f), Offset(x, mid + h * 0.25f), strokeWidth = 2.5.dp.toPx(), cap = StrokeCap.Round)
            }
            PawsStepButton(Icons.Rounded.Add, enabled) { onValue((value + step).coerceIn(range.start, range.endInclusive)) }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 42.dp)) {
            Text(audioText(ends.first).inOrder(), style = PawsValue.copy(fontSize = 11.sp, color = PawsColors.TextOff), modifier = Modifier.weight(1f))
            Text(audioText(ends.second).inOrder(), style = PawsValue.copy(fontSize = 11.sp, color = PawsColors.TextOff))
        }
    }
}

@Composable
private fun PawsStepButton(icon: androidx.compose.ui.graphics.vector.ImageVector, enabled: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.size(32.dp).clip(CircleShape).background(PawsColors.Bar).clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, null, tint = PawsColors.TextDim, modifier = Modifier.size(16.dp)) }
}

// ---------------------------------------------------------------------------
// Presets popup
// ---------------------------------------------------------------------------

/**
 * Poweramp's floating preset list: search, filter chips, grouped rows each
 * with its curve. Opens with every preset shown; a chip narrows the list.
 */
@Composable
internal fun PawsPresetPopup(
    presets: List<AudioPreset>,
    selectedPresetId: String?,
    responsePreviewFor: (suspend (AudioPreset) -> List<PowerampEqBand>?)?,
    onSelect: (AudioPreset) -> Unit,
    onAction: (ReferencePresetAction, AudioPreset?) -> Unit,
    onDismiss: () -> Unit,
    surface: Modifier = Modifier.background(pawsTone(Color(0xFF262626))),
) {
    var query by rememberSaveable { mutableStateOf("") }
    var filter by rememberSaveable { mutableStateOf<PowerampPresetFilter?>(null) }
    val presence = com.music.bitchord.ui.motion.LocalOverlayPresence.current
    val pop = com.music.bitchord.ui.motion.rememberPopMotion()
    val popTier = com.music.bitchord.ui.motion.LocalPageTier.current
    BackHandler(enabled = presence?.leaving != true, onBack = onDismiss)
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
            .letsTouchesThrough { presence?.leaving == true }
            .pointerInput(Unit) { detectTapGestures { onDismiss() } },
    ) {
        Column(
            Modifier
                .statusBarsPadding()
                .padding(start = 12.dp, end = 12.dp, top = 70.dp, bottom = 90.dp)
                .popZoom(popTier) { pop.value }
                .align(Alignment.TopCenter)
                .widthIn(max = 620.dp)
                .fillMaxWidth()
                .clip(RoundedCornerShape(22.dp))
                .then(surface)
                .pointerInput(Unit) { detectTapGestures { } }
                .padding(12.dp),
        ) {
            Row(
                Modifier.fillMaxWidth().height(44.dp).clip(CircleShape).background(pawsTone(Color(0xFF1A1A1A))).padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Rounded.Search, null, tint = pawsTone(Color.White), modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(10.dp))
                androidx.compose.foundation.text.BasicTextField(
                    value = query,
                    onValueChange = { query = it },
                    singleLine = true,
                    textStyle = PawsLabel.copy(fontWeight = FontWeight.Medium, fontSize = 16.sp),
                    cursorBrush = androidx.compose.ui.graphics.SolidColor(Color.White),
                    modifier = Modifier.weight(1f),
                    decorationBox = { inner ->
                        if (query.isEmpty()) Text(audioText("Search"), style = PawsValue.copy(fontSize = 16.sp))
                        inner()
                    },
                )
                Icon(
                    Icons.Rounded.Close,
                    stringResource(R.string.close),
                    tint = pawsTone(Color.White),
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
                            .background(if (selected) pawsTone(Color(0xFF4A4A4A)) else Color.Transparent)
                            .border(1.dp, pawsTone(Color(0xFF5A5A5A)), CircleShape)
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
                        Text(if (reset) "× " + audioText("Reset filters") else audioText(chip.label), style = PawsLabel.copy(fontSize = 13.sp))
                    }
                }
            }
            androidx.compose.foundation.lazy.LazyColumn(Modifier.fillMaxWidth()) {
                groups.forEach { group ->
                    item(key = "h_${group.title}") {
                        Text(audioText(group.title), style = PawsValue.copy(fontSize = 13.sp), modifier = Modifier.padding(top = 10.dp, bottom = 4.dp))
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
                    item(key = "empty") { Text(uiText("No presets match."), style = PawsValue, modifier = Modifier.padding(20.dp)) }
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
                .background(if (selected) pawsTone(Color(0xFF333333)) else Color.Transparent)
                .pointerInput(preset.id) { detectTapGestures(onTap = { onSelect() }, onLongPress = { menu = true }) }
                .padding(vertical = 8.dp, horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val curve = remember(bands) { bands?.let { PowerampEqResponse.previewResponseDb(it) } }
            Canvas(Modifier.width(60.dp).height(26.dp)) {
                val mid = size.height / 2f
                drawLine(pawsTone(Color(0xFF444444)), Offset(0f, mid), Offset(size.width, mid), strokeWidth = 1.dp.toPx())
                curve?.let { values ->
                    val p = Path()
                    values.forEachIndexed { i, db ->
                        val x = i.toFloat() / (values.size - 1) * size.width
                        val y = mid - (db / 15f).coerceIn(-1f, 1f) * size.height * 0.45f
                        if (i == 0) p.moveTo(x, y) else p.lineTo(x, y)
                    }
                    drawPath(p, PawsColors.Accent, style = Stroke(1.8.dp.toPx(), cap = StrokeCap.Round))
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
                (preset.subtitle?.let { text -> audioText(text) } ?: preset.deviceName)?.let {
                    Text(it, style = PawsValue.copy(fontSize = 11.sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            if (selected) Icon(Icons.Rounded.Check, null, tint = pawsTone(Color.White), modifier = Modifier.size(20.dp))
        }
        DropdownMenu(menu, { menu = false }, containerColor = pawsTone(Color(0xFF303030))) {
            DropdownMenuItem(text = { Text(audioText("Apply"), color = Color.White) }, onClick = { menu = false; onSelect() })
            DropdownMenuItem(text = { Text(audioText("Share"), color = Color.White) }, onClick = { menu = false; onAction(ReferencePresetAction.SHARE) })
            if (user) {
                DropdownMenuItem(text = { Text(audioText("Rename"), color = Color.White) }, onClick = { menu = false; onAction(ReferencePresetAction.RENAME) })
                DropdownMenuItem(text = { Text(audioText("Delete"), color = Color.White) }, onClick = { menu = false; onAction(ReferencePresetAction.DELETE) })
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
            verticalArrangement = PawsEvenly,
            content = content,
        )
    }
}

/** As much room between the groups as there is, and never none. */
private val PawsEvenly = object : Arrangement.Vertical {
    override val spacing = 10.dp
    override fun androidx.compose.ui.unit.Density.arrange(totalSize: Int, sizes: IntArray, outPositions: IntArray) {
        val gap = ((totalSize - sizes.sum()).toFloat() / (sizes.size + 1)).coerceAtMost(64.dp.toPx())
        var at = (totalSize - sizes.sum() - gap * (sizes.size - 1)) / 2f
        sizes.forEachIndexed { index, size ->
            outPositions[index] = at.roundToInt()
            at += size + gap
        }
    }
}

/**
 * The curve's colours from the loudest to the softest: red, yellow, green, light blue, blue, as the sliders beside it
 * have them. One plain accent colour had taken their place for a day (2026-12-28, user: bring them back).
 */
private val CURVE_COLOURS = listOf(Color(0xFFFF0000), Color(0xFFFFCC00), Color(0xFF00FF00), Color(0xFF01F4FF), Color(0xFF0000FF))
