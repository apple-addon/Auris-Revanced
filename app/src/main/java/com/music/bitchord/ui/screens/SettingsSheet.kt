package com.music.bitchord.ui.screens

import com.music.bitchord.ui.motion.titleFrom
import com.music.bitchord.ui.motion.rememberTitleWords
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.shape.CircleShape
import com.music.bitchord.ui.components.slidingPill
import com.music.bitchord.ui.components.pillPlace
import androidx.compose.ui.unit.sp
import com.music.bitchord.ui.components.from
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import com.music.bitchord.ui.components.centred
import com.music.bitchord.ui.components.LocalBigScreen
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.runtime.CompositionLocalProvider
import com.music.bitchord.ui.inOrder
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import android.content.Context
import android.content.Intent
import androidx.compose.ui.draw.drawBehind
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.ScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Tune
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import com.music.bitchord.ui.motion.ignoresEarlyTaps
import com.music.bitchord.ui.motion.pagePlace
import com.music.bitchord.ui.motion.pageZoom
import com.music.bitchord.ui.components.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalHapticFeedback
import com.music.bitchord.words.stringResource
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.music.bitchord.ui.components.AurisSlider
import com.music.bitchord.ui.components.MessageState
import com.music.bitchord.ui.components.SearchField
import com.music.bitchord.ui.performance.resolvePerformanceRefreshRate
import com.music.bitchord.ui.performance.supportedPerformanceRefreshRates
import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.R
import com.music.bitchord.data.stats.Backup
import com.music.bitchord.words.word
import com.music.bitchord.words.words
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.util.Locale

/**
 * Grouped settings, in the shape phones have taught people to expect: inset
 * cards of rows, a leading glyph per row, the current value on the right, and a
 * plain-language footer under any group whose effect isn't obvious from its
 * title. Anything with more than two choices opens a sheet rather than pushing
 * a row of chips into the layout.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    /** The window's width, for the gates that depend on it. */
    windowWidth: Dp,
    onAudioEditor: (com.music.bitchord.ui.audio.AudioEditorTarget) -> Unit,
    audioHubOpen: Boolean = false,
    onAudioHubOpenChange: (Boolean) -> Unit = {},
    /** Full-screen audio editor rendered over Settings without unmounting it. */
    editorOverlay: @Composable () -> Unit = {},
    onLyricsSources: () -> Unit,
    onTranslationLanguage: () -> Unit,
    onSources: () -> Unit,
    onAppLanguage: () -> Unit,
    onSupport: () -> Unit,
    contentPadding: PaddingValues,
    /** The profile card at the top of the index. */
    onOpenAccounts: () -> Unit = {},
    onOpenPlan: () -> Unit = {},
    /** The card of the newer version, once one was found by hand. */
    onShowUpdate: () -> Unit = {},
    modifier: Modifier = Modifier,
    /** The category this page is showing, or null for the category index. */
    category: String? = null,
    /** Opens a category's page. */
    onOpenCategory: (String) -> Unit = {},
    /** The back swipe over an open category, which leans that page alone. */
    categoryBack: com.music.bitchord.PageBackGesture? = null,
    /** Brings a Spotify playlist into the account's own playlists. */
    /** On a big screen: the page beside the list when it is none of the categories. */
    beside: SettingsBeside? = null,
    /** Whether Settings are open still, asked as this page goes: then another page has come over them. */
    stillOpen: () -> Boolean = { false },
) {
    // Back from a page that was opened over Settings and is not one of its own: the accounts, sources.
    val returns = remember { SettingsPlace.waits }
    androidx.compose.runtime.DisposableEffect(Unit) { onDispose { SettingsPlace.waits = stillOpen() } }
    if (!LocalBigScreen.current) {
        val pane = @Composable { SettingsPane(
            cameBack = returns,
            windowWidth = windowWidth,
            onAudioEditor = onAudioEditor,
            audioHubOpen = audioHubOpen,
            onAudioHubOpenChange = onAudioHubOpenChange,
            // Over the pane and not in it: the pane's shade, down for its scrolled list, lay over the page opened from it.
            editorOverlay = {},
            onLyricsSources = onLyricsSources,
            onTranslationLanguage = onTranslationLanguage,
            onSources = onSources,
            onAppLanguage = onAppLanguage,
            onSupport = onSupport,
            contentPadding = contentPadding,
            onOpenAccounts = onOpenAccounts,
            onOpenPlan = onOpenPlan,
            onShowUpdate = onShowUpdate,
            modifier = modifier,
            category = category,
            onOpenCategory = onOpenCategory,
            categoryBack = categoryBack,
        ) }
        // The same shape as `BigScreen.oneRow` on a phone: its head stands beside the buttons.
        val low = com.music.bitchord.ui.theme.isLowAndWide()
        FadingPane(Modifier.fillMaxSize(), fades = low) { pane() }
        editorOverlay()
        return
    }
    // On a big screen the list and what is chosen from it stand side by side.
    val chosen = category ?: SettingsPage.GENERAL.id
    val wide = com.music.bitchord.ui.components.windowWidth()
    val list = if (wide < 860.dp) 316.dp else 360.dp
    // Opened from one of them, the category is found again where it was left.
    val last = remember { arrayOfNulls<SettingsBeside>(1) }
    val back = remember(beside?.key) { last[0]?.title != null && last[0]?.key != beside?.key }
    androidx.compose.runtime.SideEffect { last[0] = beside }
    Box(modifier.fillMaxSize()) {
        Row(Modifier.fillMaxSize()) {
            FadingPane(Modifier.width(list)) { SettingsPane(
                windowWidth = windowWidth,
                onAudioEditor = onAudioEditor,
                audioHubOpen = audioHubOpen,
                onLyricsSources = onLyricsSources,
                onTranslationLanguage = onTranslationLanguage,
                onSources = onSources,
                onAppLanguage = onAppLanguage,
                onSupport = onSupport,
                onOpenAccounts = onOpenAccounts,
                onOpenPlan = onOpenPlan,
                onShowUpdate = onShowUpdate,
                onOpenCategory = onOpenCategory,
                categoryBack = categoryBack,
                onAudioHubOpenChange = {},
                contentPadding = contentPadding,
                modifier = Modifier.fillMaxSize(),
                category = null,
                cameBack = returns,
                chosen = beside?.mark ?: chosen,
            ) }
            Box(
                Modifier
                    .padding(top = com.music.bitchord.ui.components.topBarHeight())
                    .width(0.5.dp)
                    .fillMaxHeight()
                    .background(MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)),
            )
            SidePanes(beside, chosen, contentPadding, wide - list, Modifier.weight(1f)) { shown, padding ->
                SettingsPane(
                    windowWidth = windowWidth,
                    onAudioEditor = onAudioEditor,
                    audioHubOpen = audioHubOpen,
                    onLyricsSources = onLyricsSources,
                    onTranslationLanguage = onTranslationLanguage,
                    onSources = onSources,
                    onAppLanguage = onAppLanguage,
                    onSupport = onSupport,
                    onOpenAccounts = onOpenAccounts,
                    onOpenPlan = onOpenPlan,
                    onShowUpdate = onShowUpdate,
                    onOpenCategory = onOpenCategory,
                    categoryBack = null,
                    onAudioHubOpenChange = onAudioHubOpenChange,
                    contentPadding = padding,
                    category = shown,
                    beside = true,
                    cameBack = back,
                )
            }
        }
        editorOverlay()
    }
}

/** Whether Settings wait under another page: they come back where they were left, and not at their top (2026-12-29). */
internal object SettingsPlace {
    var waits = false
}

/**
 * A page that opens beside the list of Settings and is none of its categories: the accounts, the plan, messages, sources,
 * Audiophiles and help (2026-12-28, user: they still took the whole window).
 */
class SettingsBeside(
    val key: String,
    /** The row or the door in the list it belongs to; null for the open category's. */
    val mark: String? = null,
    /** Its name, when it was opened from another page beside the list and so has a way back to it. */
    val title: String? = null,
    val page: @Composable (PaddingValues) -> Unit,
) {
    companion object {
        const val AUDIOPHILES = "audiophiles"
        const val SUPPORT = "support"
        const val ACCOUNTS = "accounts"
        const val PLAN = "plan"
    }
}

/** What stands beside the list. The old page goes before the new one comes, so neither is seen through the other. */
@Composable
private fun SidePanes(
    beside: SettingsBeside?,
    chosen: String,
    bars: PaddingValues,
    width: Dp,
    modifier: Modifier,
    category: @Composable (String, PaddingValues) -> Unit,
) {
    val mode by AppSettings.effectiveMotionMode.collectAsStateWithLifecycle()
    val still = mode == com.music.bitchord.data.settings.MotionMode.OFF
    // A page on its way out is drawn as it was.
    val pages = remember { mutableMapOf<String, SettingsBeside>() }
    if (beside != null) pages[beside.key] = beside
    val top = com.music.bitchord.ui.components.topWindowInset() + com.music.bitchord.ui.components.topButtonsDrop()
    val dispatcher = androidx.activity.compose.LocalOnBackPressedDispatcherOwner.current
    androidx.compose.animation.AnimatedContent(
        targetState = beside?.key ?: (CATEGORY + chosen),
        transitionSpec = {
            if (still) {
                androidx.compose.animation.ContentTransform(androidx.compose.animation.EnterTransition.None, androidx.compose.animation.ExitTransition.None)
            } else {
                androidx.compose.animation.ContentTransform(
                    // It starts as the old page is all but gone, and quickly: with both held apart the place stood empty for a blink.
                    androidx.compose.animation.fadeIn(tween(200, delayMillis = 45, easing = androidx.compose.animation.core.LinearOutSlowInEasing)) +
                        androidx.compose.animation.slideInVertically(tween(300, delayMillis = 45, easing = androidx.compose.animation.core.LinearOutSlowInEasing)) { it / 40 },
                    androidx.compose.animation.fadeOut(tween(60)),
                )
            }
        },
        modifier = modifier.fillMaxSize().clipToBounds(),
        label = "settingsBeside",
    ) { key ->
        val page = pages[key]
        val pane = remember { com.music.bitchord.ui.components.SidePane().apply { title = page?.title } }
        val headed = pane.title != null
        val padding = remember(bars, width, top, headed) {
            bars.centred(width).from(if (headed) top + com.music.bitchord.ui.components.TopBarContentHeight + 4.dp else top)
        }
        androidx.compose.runtime.CompositionLocalProvider(
            com.music.bitchord.ui.components.LocalSidePane provides pane,
            com.music.bitchord.ui.components.LocalPageWidth provides width,
        ) {
            Box(Modifier.fillMaxSize()) {
                FadingPane(Modifier.fillMaxSize()) { if (page != null) page.page(padding) else category(key.removePrefix(CATEGORY), padding) }
                pane.title?.let { name -> SidePaneHead(name, top, com.music.bitchord.ui.components.sideOf(width)) { dispatcher?.onBackPressedDispatcher?.onBackPressed() } }
            }
        }
    }
}

private const val CATEGORY = "category:"

/** Over a page that was opened from another one beside the list: back to it, and what this one is. */
@Composable
private fun SidePaneHead(title: String, top: Dp, side: Dp, onBack: () -> Unit) {
    val page = MaterialTheme.colorScheme.background
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            // The rows go by under it.
            .background(androidx.compose.ui.graphics.Brush.verticalGradient(0f to page, 0.72f to page, 1f to page.copy(alpha = 0f)))
            .padding(top = top, start = side + GROUP_INSET, end = side + GROUP_INSET, bottom = 10.dp)
            .height(com.music.bitchord.ui.components.TopBarContentHeight),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(44.dp)
                .clip(androidx.compose.foundation.shape.CircleShape)
                .background(MaterialTheme.colorScheme.surfaceVariant)
                .clickable(role = androidx.compose.ui.semantics.Role.Button, onClick = onBack),
        ) {
            Icon(
                androidx.compose.material.icons.Icons.AutoMirrored.Rounded.ArrowBack,
                stringResource(R.string.back),
                tint = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.size(22.dp),
            )
        }
        Spacer(Modifier.width(14.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge.copy(fontSize = 22.sp),
            color = MaterialTheme.colorScheme.onBackground,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun SettingsPane(
    /** The window's width, for the gates that depend on it. */
    windowWidth: Dp,
    onAudioEditor: (com.music.bitchord.ui.audio.AudioEditorTarget) -> Unit,
    audioHubOpen: Boolean = false,
    onAudioHubOpenChange: (Boolean) -> Unit = {},
    /** Full-screen audio editor rendered over Settings without unmounting it. */
    editorOverlay: @Composable () -> Unit = {},
    onLyricsSources: () -> Unit,
    onTranslationLanguage: () -> Unit,
    onSources: () -> Unit,
    onAppLanguage: () -> Unit,
    onSupport: () -> Unit,
    contentPadding: PaddingValues,
    /** The profile card at the top of the index. */
    onOpenAccounts: () -> Unit = {},
    onOpenPlan: () -> Unit = {},
    /** The card of the newer version, once one was found by hand. */
    onShowUpdate: () -> Unit = {},
    modifier: Modifier = Modifier,
    /** The category this page is showing, or null for the category index. */
    category: String? = null,
    /** Opens a category's page. */
    onOpenCategory: (String) -> Unit = {},
    /** The back swipe over an open category, which leans that page alone. */
    categoryBack: com.music.bitchord.PageBackGesture? = null,
    /** Brings a Spotify playlist into the account's own playlists. */
    /** The category open beside this list, on a big screen. */
    chosen: String? = null,
    /** A category beside the list: it has neither a search field nor a way back of its own. */
    beside: Boolean = false,
    /** Back from a page that was opened from this one. */
    cameBack: Boolean = false,
) {
    // Opened over a page whose search box had the keyboard up (Search's ⋮
    // menu): that box took focus back as the menu closed and the keyboard
    // rose over Settings (2026-12-15, user). Settings starts with nothing
    // focused; cleared again after the menu's exit, which hands focus back late.
    val settingsFocus = androidx.compose.ui.platform.LocalFocusManager.current
    val settingsKeyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    LaunchedEffect(Unit) {
        repeat(3) {
            settingsFocus.clearFocus(force = true)
            settingsKeyboard?.hide()
            kotlinx.coroutines.delay(150)
        }
    }
    val context = LocalContext.current

    val performanceRefreshRate by AppSettings.performanceRefreshRate.collectAsStateWithLifecycle()
    val currentDisplay = LocalView.current.display
    val supportedRefreshRates = remember(currentDisplay) {
        currentDisplay.supportedPerformanceRefreshRates()
    }
    val selectedPerformanceRefreshRate = remember(currentDisplay, performanceRefreshRate) {
        currentDisplay.resolvePerformanceRefreshRate(performanceRefreshRate)
    }

    LaunchedEffect(selectedPerformanceRefreshRate, performanceRefreshRate) {
        if (selectedPerformanceRefreshRate != performanceRefreshRate) {
            AppSettings.setPerformanceRefreshRate(selectedPerformanceRefreshRate)
        }
    }

    // Filters the rows below — see [SettingsSearch]. Blank shows everything,
    // exactly as if the field weren't there.
    var searchQuery by remember { mutableStateOf("") }
    // Which sheet or dialog is open; see [SettingsSheets].
    val sheets = remember { SettingsSheets() }
    // What the last export or import did, shown on the row that did it rather
    // than as a toast: a backup is the one action here whose outcome nobody can
    // check by looking at the app afterwards. Held per direction, or an import's
    // result reports itself under the word "Export".
    var exportStatus by remember { mutableStateOf<String?>(null) }
    var importStatus by remember { mutableStateOf<String?>(null) }
    val backupScope = rememberCoroutineScope()

    val batterySettingsLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) {
        sheets.showPerformanceConfirmation = true
    }
    /**
     * Both halves go through the system document picker rather than a path of
     * this app's own choosing. That is what puts the file somewhere the user can
     * actually find it — Drive, Files, a folder they already back up — and it
     * means neither direction needs a storage permission, since the grant
     * arrives with the document they picked.
     */
    val exportPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json"),
    ) { target ->
        if (target == null) return@rememberLauncherForActivityResult
        backupScope.launch {
            exportStatus = Backup.exportTo(context, target).fold(
                onSuccess = { months ->
                    context.word(R.string.export_succeeded, context.countOfMonths(months))
                },
                onFailure = {
                    context.word(R.string.export_failed, it.message ?: context.word(R.string.unknown_error))
                },
            )
        }
    }
    val importPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { source ->
        if (source == null) return@rememberLauncherForActivityResult
        backupScope.launch {
            importStatus = Backup.importFrom(context, source).fold(
                onSuccess = {
                    context.word(R.string.import_succeeded, context.countOfMonths(it.months), it.from)
                },
                onFailure = {
                    context.word(R.string.import_failed, it.message ?: context.word(R.string.unknown_error))
                },
            )
        }
    }

    // The category this page is showing, or null for the index. On the index
    // with a query, the rows of every category are asked — that is what makes
    // the search reach across all of them.
    val currentPage = SettingsPage.forCategoryId(category)
    val searchActive = searchQuery.isNotBlank()
    // The hub belongs to the Audio category; leaving the category closes it.
    LaunchedEffect(currentPage) {
        if (currentPage != SettingsPage.GENERAL) onAudioHubOpenChange(false)
    }

    // Shared by every page, so a page entered while another slides away
    // still knows where it came from.
    val openedOn = remember { SettingsPage.forCategoryId(category)?.id ?: SETTINGS_INDEX_PAGE }
    val visited = remember { mutableSetOf<String>() }
    val shownPage = remember { arrayOfNulls<String>(1) }
    val motionMode by AppSettings.effectiveMotionMode.collectAsStateWithLifecycle()

    // A category opens over the index and goes back off it as every other
    // page of the app does (see PageZoom). It used to
    // swap in one frame: Back from a category put the whole index on screen
    // at once, which read as a jerk rather than a return (2026-12-12).
    androidx.compose.animation.AnimatedContent(
        targetState = category,
        transitionSpec = {
            com.music.bitchord.ui.motion.pageStack(back = targetState == null)
        },
        modifier = modifier.fillMaxWidth().then(if (beside) Modifier.clipToBounds() else Modifier),
        label = "settingsPage",
    ) { pageCategory ->
    val pageTransition = transition
    val pageTier = com.music.bitchord.ui.motion.LocalPageTier.current
    // Only the index has pages over it, so what goes to a category goes forward and what goes to the index goes back.
    val place = pageTransition.pagePlace(motionMode, pageTier) { category == null }
    androidx.compose.runtime.DisposableEffect(pageCategory) { onDispose { categoryBack?.left(pageCategory) } }
    if (pageTransition.targetState == androidx.compose.animation.EnterExitState.Visible) {
        androidx.compose.runtime.LaunchedEffect(Unit) {
            categoryBack?.reopened(pageCategory, com.music.bitchord.ui.motion.PageZoom.spring(motionMode, pageTier))
        }
    }
    val pageFill = MaterialTheme.colorScheme.background
    val openPage = SettingsPage.forCategoryId(pageCategory)
    // Made fresh on every pass rather than remembered: it tallies the rows
    // that answered to the query, and that tally has to start from zero each
    // time the query changes. One per page, so the page sliding away does not
    // count toward the one arriving.
    val acrossPages = openPage == null && searchActive
    val gathered = remember(searchQuery, acrossPages) {
        if (acrossPages) androidx.compose.runtime.mutableStateMapOf<Int, SettingsResult>() else null
    }
    val search = SettingsSearch(searchQuery, gathered)
    // A category's rows are composed on its own page, and on the index while a
    // search is reaching into every category.
    fun shows(category: SettingsCategory) =
        openPage?.categories?.contains(category) == true || (openPage == null && searchActive)

    // Which page is on screen, and therefore which list the scroll offset
    // belongs to. The index and each category are different lists, and an
    // offset that belonged to one of them means nothing in another.
    val scrollPage = openPage?.id ?: SETTINGS_INDEX_PAGE
    val indexShown = openPage == null
    // The page Settings opened on, for as long as Settings stays open. Opened
    // afresh from elsewhere in the app, that page starts at its top, as
    // Apple's does: the remembered offset left the large title half under
    // the status bar and the back button over the search field on every
    // open. Coming back to a page from inside Settings still finds the place
    // it was left.
    val firstVisit = remember(scrollPage) { visited.add(scrollPage) }
    // Going *into* a category from the index starts it at its top; only
    // coming back *out* to a page finds the place it was left (2026-12-12).
    // Subpages open over the category, which stays mounted, so returning from
    // one keeps its place without needing this.
    val enteredDeeper = remember(scrollPage) {
        val from = shownPage[0]
        from != null && from != scrollPage && scrollPage != SETTINGS_INDEX_PAGE
    }
    SideEffect { shownPage[0] = scrollPage }
    val scrollState = rememberSettingsScroll(
        scrollPage,
        searchQuery,
        fromTop = enteredDeeper || (firstVisit && scrollPage == openedOn && !cameBack),
    )
    TellPane { scrollState.value }
    // Whole at once where nothing slides, and where the page opens scrolled
    // down: its place can only be found again with every row above it there.
    if (indexShown && !beside) androidx.compose.runtime.DisposableEffect(scrollState) {
        SettingsHeadScroll.state = scrollState
        onDispose { if (SettingsHeadScroll.state === scrollState) SettingsHeadScroll.state = null }
    }
    val rowTurns = rememberRowTurns(
        scrollPage,
        whole = searchActive || scrollState.value > 0 ||
            motionMode == com.music.bitchord.data.settings.MotionMode.OFF,
    )
    com.music.bitchord.ui.motion.InnerTitlePage(
        place = { place.value },
        goes = pageCategory != null && category == null && pageTransition.targetState == androidx.compose.animation.EnterExitState.PostExit,
        tier = pageTier,
    ) { titleBox ->
    androidx.compose.runtime.CompositionLocalProvider(LocalRowTurns provides rowTurns) {
    val side = contentPadding.calculateLeftPadding(androidx.compose.ui.unit.LayoutDirection.Ltr)
    Column(
        modifier = titleBox
            .fillMaxSize()
            .pageZoom(
                pageTier,
                pull = { categoryBack?.pull(pageCategory) ?: 0f },
                leaving = { pageTransition.targetState != androidx.compose.animation.EnterExitState.Visible },
            ) { place.value }
            .ignoresEarlyTaps { place.value }
            // Opaque while it slides, or the page under it shows through
            // the gutters. Only then: at rest the root's own fill is the
            // floor, and a second one is overdraw on every frame.
            .drawBehind {
                if (pageTransition.isRunning || pageTransition.currentState != pageTransition.targetState) {
                    drawRect(pageFill)
                }
            }
            .verticalScroll(scrollState)
            .sectionLight(openPage?.hue?.tint)
            .padding(
                top = (
                    contentPadding.calculateTopPadding() -
                        if (indexShown && chosen == null) com.music.bitchord.ui.components.TopBarContentHeight + com.music.bitchord.ui.components.TopBarContentGap else 0.dp
                    ).coerceAtLeast(0.dp),
                bottom = contentPadding.calculateBottomPadding(),
                // On a tablet or a desktop the rows stand in the middle.
                start = side,
                end = side,
            ),
    ) {
        // The first page has its name beside the back button, with the pass under it.
        if (!indexShown) com.music.bitchord.ui.components.PageTitle(openPage?.let { stringResource(it.titleRes) } ?: stringResource(R.string.settings))
        // Under the listener's pass (2026-12-28, user). A search has the page to itself: they fold
        // away as the first letter comes, and the field stands where they began, beside the back button.
        if (indexShown) androidx.compose.animation.AnimatedVisibility(
            visible = !searchActive,
            enter = androidx.compose.animation.expandVertically(com.music.bitchord.ui.motion.MotionSpec.spring(motionMode, com.music.bitchord.ui.motion.MotionSpec.PageStiffness, 1f)) + androidx.compose.animation.fadeIn(),
            exit = androidx.compose.animation.shrinkVertically(com.music.bitchord.ui.motion.MotionSpec.spring(motionMode, com.music.bitchord.ui.motion.MotionSpec.PageStiffness, 1f)) + androidx.compose.animation.fadeOut(),
        ) { SettingsHead(onOpenAccounts, onOpenPlan, chosen, side) }
        // Only here: it reaches into every page, and on a page of its own three groups long it was one more box (2026-12-30).
        if (indexShown && !beside) {
            val aside by androidx.compose.animation.core.animateDpAsState(
                // In a wide window the button is far from it.
                if (searchActive && side <= 58.dp && chosen == null) 78.dp else GROUP_INSET,
                com.music.bitchord.ui.motion.MotionSpec.spring(motionMode, com.music.bitchord.ui.motion.MotionSpec.PageStiffness, 1f), label = "fieldAside",
            )
            SearchField(
                query = searchQuery,
                onQueryChange = { searchQuery = it },
                onSubmit = {},
                placeholder = stringResource(R.string.settings_search_hint),
                startsAsPicture = true,
                modifier = Modifier.padding(start = aside, end = GROUP_INSET, top = if (searchActive) 2.dp else if (chosen != null) 12.dp else 10.dp),
            )
        }

        if (openPage == null && !searchActive) {
            // The index: one row per category. Each opens a page of its own;
            // the search field above reaches into all of them at once.
            SettingsCategoryIndex(
                chosen = chosen,
                side = side,
                onOpen = onOpenCategory,
                onOpenAudiophiles = {
                    onAudioEditor(
                        com.music.bitchord.ui.audio.AudioEditorTarget.Page(
                            com.music.bitchord.ui.audiophile.AudiophileAudioPage.HOME,
                        ),
                    )
                },
                onSupport = onSupport,
            )
        }
        // The category pages show each row's title alone; the line under it
        // is for the pages one level down (2026-12-14, user: too much text).
        androidx.compose.runtime.CompositionLocalProvider(
            LocalShowRowSubtitles provides false,
            LocalSectionTint provides openPage?.hue?.tint,
            LocalSettingsHighlight provides searchQuery.trim(),
        ) {
        if (shows(SettingsCategory.AUDIO)) SettingsPlace(SettingsCategory.AUDIO) {
            AudioSettings(
                search = search,
                // The audio pages live under Audiophiles now; on General
                // they are only reached by a search from the index.
                showAudiophileRows = openPage == null,
                sheets = sheets,
                onSources = onSources,
                onAudioEditor = onAudioEditor,
            )
        }
        if (shows(SettingsCategory.DOWNLOADS)) SettingsPlace(SettingsCategory.DOWNLOADS) {
            DownloadsSettings(
                search = search,
                sheets = sheets,
            )
        }
        if (shows(SettingsCategory.APPEARANCE)) SettingsPlace(SettingsCategory.APPEARANCE) {
            AppearanceSettings(
                search = search,
                sheets = sheets,
                onAppLanguage = onAppLanguage,
            )
        }
        if (shows(SettingsCategory.PERFORMANCE)) SettingsPlace(SettingsCategory.PERFORMANCE) {
            PerformanceSettings(
                search = search,
                sheets = sheets,
                selectedPerformanceRefreshRate = selectedPerformanceRefreshRate,
                supportedRefreshRates = supportedRefreshRates,
            )
        }
        // The app icon closes the Appearance page.
        if (shows(SettingsCategory.APPEARANCE)) SettingsPlace(SettingsCategory.APPEARANCE) {
            AppIconSettings(search)
        }
        if (shows(SettingsCategory.PLAYBACK)) SettingsPlace(SettingsCategory.PLAYBACK) {
            PlaybackSettings(
                search = search,
                sheets = sheets,
            )
        }
        if (shows(SettingsCategory.NOW_PLAYING)) SettingsPlace(SettingsCategory.NOW_PLAYING) {
            NowPlayingSettings(
                search = search,
                sheets = sheets,
                windowWidth = windowWidth,
                onLyricsSources = onLyricsSources,
                onTranslationLanguage = onTranslationLanguage,
            )
        }
        if (shows(SettingsCategory.ADVANCED)) SettingsPlace(SettingsCategory.ADVANCED) {
            DataSettings(
                search = search,
                sheets = sheets,
                exportPicker = exportPicker,
                exportStatus = exportStatus,
                importStatus = importStatus,
            )
            CacheSettings(search = search, sheets = sheets)
            AdvancedSettings(
                search = search,
            )
        }
        }
        // Only for a search that found nothing. Without a query nothing has
        // been searched for, so nothing has missed — even on a page such as
        // Auris Pass, which has no searchable rows at all.
        //
        // Read after every group, Support included, so the answer covers all
        // of them. When it shows, no group drew a row, so it is the last thing
        // on the page.
        gathered?.let { SettingsSearchResults(it) }
        if (search.foundNothing) {
            MessageState(stringResource(R.string.settings_search_empty, searchQuery))
        }
        // The version line is the page's colophon, not a setting: it belongs to
        // the whole list, so it goes when the list is narrowed to a few rows.
        if (searchQuery.isBlank() && openPage == null) {
            InTurn { SettingsColophon(onShowUpdate) }
        }
    }
    }
    }
    }

    SettingsDialogs(
        sheets = sheets,
        importPicker = importPicker,
        batterySettingsLauncher = batterySettingsLauncher,
    )
    // Composed last so the editor sits above the hub dialog. Settings itself
    // stays mounted underneath: no page transition, no flash of the category.
    editorOverlay()
}


/** Where the first page of Settings stands while it is shown on a phone; the shade under its back button follows it. */
internal object SettingsHeadScroll {
    var state: ScrollState? by mutableStateOf(null)
}

/**
 * The scroll state of one settings page, kept per page and restored where
 * the listener left it.
 */
@Composable
private fun rememberSettingsScroll(scrollPage: String, searchQuery: String, fromTop: Boolean): ScrollState {
    val searchActive = searchQuery.isNotBlank()
    // Read before creating the state: initialising at zero and restoring after
    // first layout made every return from a subpage visibly jump from the top.
    val restoredOffset = remember(scrollPage) {
        if (fromTop) 0 else AppSettings.settingsScrollOffset(scrollPage)
    }
    // A fresh scroll state per page, already at its saved offset. ScrollState
    // clamps this to the measured range after layout, so short/changed pages
    // need no second scroll pass.
    val scrollState = rememberSaveable(scrollPage, saver = ScrollState.Saver) {
        // A filtered list is a different page shape; it starts at its top.
        ScrollState(if (searchQuery.isBlank()) restoredOffset else 0)
    }
    // Written out as the listener scrolls, so the place survives the app
    // being closed rather than only a page change. Debounced, because a drag
    // produces an offset every frame and none of them is worth a write.
    //
    // Not while a search is running: what is on screen then is a different
    // list, and its top is not a place in the page.
    LaunchedEffect(scrollState, scrollPage, searchActive) {
        if (searchActive) return@LaunchedEffect
        snapshotFlow { scrollState.value }
            .distinctUntilChanged()
            .debounce(SCROLL_SAVE_DEBOUNCE_MS)
            .collect { AppSettings.saveSettingsScrollOffset(scrollPage, it) }
    }
    // …and written out again the moment the page is left, so the last drag
    // before leaving is not lost to the debounce.
    DisposableEffect(scrollState, scrollPage, searchActive) {
        onDispose {
            if (!searchActive) AppSettings.saveSettingsScrollOffset(scrollPage, scrollState.value)
        }
    }
    // The query this page last acted on; null until its first composition,
    // and again after Activity recreation, when rememberSaveable has already
    // put the scroll position back.
    var lastQuery by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(searchQuery, scrollState, scrollPage) {
        val action = searchScrollFor(lastQuery, searchQuery)
        lastQuery = searchQuery
        when (action) {
            SearchScroll.STAY -> Unit
            // What is left after a keystroke is a different list, and the
            // offset the last one was scrolled to means nothing in it.
            SearchScroll.TOP -> scrollState.scrollTo(0)
            SearchScroll.RESTORE -> {
                // The page's own list is back, so its own place in it
                // applies. Not before that list has been laid out: until
                // then maxValue is still the filtered list's, often 0, and
                // clamping to it would land on the top (which the scroll
                // saver would then store). So wait a frame for the full
                // list's layout, and for a height to scroll in. A full list
                // that fits the screen never gets one, and stays at the top,
                // which is then the only place there is.
                val saved = AppSettings.settingsScrollOffset(scrollPage)
                if (saved > 0) {
                    withFrameNanos { }
                    snapshotFlow { scrollState.maxValue }.first { it > 0 }
                }
                scrollState.scrollTo(saved.coerceAtMost(scrollState.maxValue))
            }
        }
    }
    return scrollState
}

/** What a change of search query does to a settings page's scroll position. */
internal enum class SearchScroll { STAY, TOP, RESTORE }

/**
 * Blank, not empty, as everywhere else: a query of spaces filters nothing
 * (see [SettingsSearch]), so it neither scrolls the page to the top nor counts
 * as a search being cleared. [previous] is the query the page last acted on,
 * or null on its first composition.
 */
internal fun searchScrollFor(previous: String?, current: String): SearchScroll = when {
    // A filtered list: its top, whatever the last list was scrolled to.
    current.isNotBlank() -> SearchScroll.TOP
    // First composition, or blank to blank: nothing was filtered, so the
    // page is where it should be.
    previous == null || previous.isBlank() -> SearchScroll.STAY
    // A search was cleared: back to the page's own place.
    else -> SearchScroll.RESTORE
}


/**
 * The language the app itself is set to, or null for the system's.
 *
 * Remembered per configuration: on Android 13 and later the answer comes
 * from the system's LocaleManager, a call across processes, and a change of
 * app language always arrives as a new configuration.
 */
@Composable
internal fun rememberAppLocale(): Locale? {
    val configuration = LocalConfiguration.current
    return remember(configuration) { AppCompatDelegate.getApplicationLocales().get(0) }
}
/** "3 months of listening" — the unit a backup is actually measured in. */
private fun Context.countOfMonths(months: Int): String = if (months == 0) {
    word(R.string.no_listening_history)
} else {
    words(R.plurals.listening_month_count, months, months)
}

/**
 * The page key for the settings index — the list of categories, as opposed to
 * any one category's own page.
 */
private const val SETTINGS_INDEX_PAGE = "index"

/**
 * How long a scroll has to be still before its offset is written down.
 *
 * A drag produces an offset on every frame; none of them is worth a write, and
 * the one that matters — where the listener stopped — is the last.
 */
private const val SCROLL_SAVE_DEBOUNCE_MS = 400L

// ---- Building blocks --------------------------------------------------------

internal val GroupShape = RoundedCornerShape(18.dp)
internal val GROUP_INSET = 16.dp
internal val ROW_INSET = 16.dp
internal val ICON_SIZE = 22.dp
internal val ICON_GAP = 14.dp

/** Where a row's text starts — dividers are inset to match, as on iOS. */
internal val TEXT_INSET = ROW_INSET + ICON_SIZE + ICON_GAP

/**
 * What is typed into the field under the Settings title, and whether anything
 * on the screen has answered to it.
 *
 * A blank query matches everything, so the screen with the field untouched is
 * the screen as it was before there was a field. Rows ask [matches] as they
 * are composed; the empty state at the foot of the list reads [anyMatch] after
 * every group has had its turn, which is why this is made fresh on each pass
 * rather than remembered.
 *
 * [anyMatch] answers only while a query is typed. With a blank one it is true
 * once any group has drawn a row, and still false on a page that draws none,
 * such as Auris Pass, so the empty state asks [foundNothing] instead.
 */
internal class SettingsSearch(
    query: String,
    /**
     * Where the groups that answered are gathered when the search reaches
     * across every page: drawn together at the end, best match first, rather
     * than each where its page would put it. Null on a page of its own.
     */
    val results: androidx.compose.runtime.snapshots.SnapshotStateMap<Int, SettingsResult>? = null,
) {
    // Trimmed, because a trailing space is a typo rather than a search for
    // something ending in one — and on a phone keyboard it is one keystroke
    // away from every word typed.
    val needle = query.trim()

    /**
     * How well a row answers, lower is better: its title starting with the
     * words, a word of its title starting with them, its title holding them,
     * another of its words holding them, and last only its group's name.
     */
    fun score(header: String?, keywords: Array<out String?>): Int {
        if (needle.isEmpty()) return 0
        val title = keywords.firstOrNull { !it.isNullOrBlank() }.orEmpty()
        return when {
            title.startsWith(needle, ignoreCase = true) -> 0
            title.split(' ', '-', '/', '(').any { it.startsWith(needle, ignoreCase = true) } -> 1
            title.contains(needle, ignoreCase = true) -> 2
            keywords.any { it?.contains(needle, ignoreCase = true) == true } -> 3
            else -> 4
        }
    }

    var anyMatch = false
        private set

    fun matches(vararg keywords: String?): Boolean {
        val hit = needle.isEmpty() ||
            keywords.any { it?.contains(needle, ignoreCase = true) == true }
        if (hit) anyMatch = true
        return hit
    }

    /**
     * Whether a typed query found nothing: what the empty state asks. False
     * for a blank query, however few rows the page drew.
     */
    val foundNothing: Boolean
        get() = needle.isNotEmpty() && !anyMatch
}

/** Collects the rows of one group that survived the search. */
internal class SettingsGroupScope(
    private val search: SettingsSearch,
    private val header: String?,
    /** Draws the group again; see [drawn]. */
    private val redraw: () -> Unit = {},
) {
    class Entry(val divided: Boolean, val score: Int, val content: @Composable () -> Unit)

    val entries = mutableListOf<Entry>()

    /**
     * True once the group has taken its rows. The rows can be collected again
     * on their own, when a setting they depend on changes (Crossfade's length
     * is there only in Manual); the group must then be drawn again too, or the
     * row came and went only when the page was reopened.
     */
    var drawn = false

    /**
     * One searchable setting. [keywords] is everything somebody might type
     * looking for it: its title at least, plus whatever its subtitle or the
     * controls under it say that the title doesn't — "Spotify", say, for the
     * canvas link that lives under Animated cover art.
     *
     * [divided] is false for the rows drawn as part of the row above them
     * rather than as settings in their own right, so they keep hugging their
     * parent when both survive the filter.
     */
    fun row(
        vararg keywords: String?,
        divided: Boolean = true,
        content: @Composable () -> Unit,
    ) {
        if (drawn) {
            redraw()
            return
        }
        // The header counts for every row beneath it: searching "playback"
        // should turn up the playback group entire, not nothing at all.
        if (search.matches(header, *keywords)) entries += Entry(divided, search.score(header, keywords), content)
    }
}

/**
 * A [SettingsGroup] whose rows are filtered by the search field, and which
 * takes itself off the screen when none of them are left. Dividers fall
 * between the rows that survived rather than around the gaps left by the ones
 * that didn't, so a filtered card is indistinguishable from a hand-written one.
 */
@Composable
internal fun SearchableSettingsGroup(
    search: SettingsSearch,
    /** The category these rows belong to; its title is the group's header. */
    category: SettingsCategory? = null,
    header: String? = null,
    footer: String? = null,
    topSpacing: Dp = 26.dp,
    content: @Composable SettingsGroupScope.() -> Unit,
) {
    val resolvedHeader = header?.let { com.music.bitchord.ui.audio.audioText(it) } ?: category?.let { stringResource(it.titleRes) }
    val group = androidx.compose.runtime.currentRecomposeScope
    val scope = SettingsGroupScope(search, resolvedHeader, redraw = group::invalidate)
    scope.content()
    scope.drawn = true
    val results = search.results
    if (results != null) {
        // Reaching across every page: handed to the list at the end instead
        // of drawn here. Keyed by this call, so a group drawn again (a switch
        // in it flipped) replaces its own answer rather than adding a second.
        val key = androidx.compose.runtime.currentCompositeKeyHash
        if (scope.entries.isEmpty()) {
            results.remove(key)
        } else {
            val place = LocalSettingsPlace.current
            results[key] = SettingsResult(
                place = listOfNotNull(place, resolvedHeader?.takeUnless { it.equals(place, ignoreCase = true) })
                    .joinToString(" › "),
                score = scope.entries.minOf { it.score },
                order = results[key]?.order ?: results.size,
                entries = scope.entries.toList(),
            )
        }
        return
    }
    if (scope.entries.isEmpty()) return
    InTurn {
        SettingsGroup(header = resolvedHeader, footer = footer, topSpacing = topSpacing) {
            SettingsEntries(scope.entries)
        }
    }
}

/** One group's rows that answered a search across every page, and where they live. */
internal class SettingsResult(
    val place: String,
    val score: Int,
    val order: Int,
    val entries: List<SettingsGroupScope.Entry>,
)

/** The page a group belongs to, named over its results when a search reaches across every page. */
internal val LocalSettingsPlace = androidx.compose.runtime.staticCompositionLocalOf<String?> { null }

/** The words being searched for, marked in each row's title. */
internal val LocalSettingsHighlight = androidx.compose.runtime.staticCompositionLocalOf { "" }

@Composable
internal fun SettingsPlace(category: SettingsCategory, content: @Composable () -> Unit) {
    val page = SettingsPage.entries.firstOrNull { category in it.categories }
    androidx.compose.runtime.CompositionLocalProvider(
        LocalSettingsPlace provides stringResource(page?.titleRes ?: category.titleRes),
        content = content,
    )
}

/**
 * A search across every page: the groups that answered, best first, each
 * under the page and group it lives in, with what each row does written
 * under it. A group keeps all its rows together, so a slider stays under its
 * switch.
 */
@Composable
internal fun SettingsSearchResults(results: Map<Int, SettingsResult>) {
    androidx.compose.runtime.CompositionLocalProvider(LocalShowRowSubtitles provides true) {
        results.values.sortedWith(compareBy({ it.score }, { it.order })).forEach { result ->
            SettingsGroup(header = result.place.ifBlank { null }) { SettingsEntries(result.entries) }
        }
    }
}

@Composable
private fun SettingsEntries(entries: List<SettingsGroupScope.Entry>) {
    run {
        entries.forEachIndexed { index, entry ->
            InTurn {
                when {
                    index > 0 && entry.divided -> RowDivider()
                    // An undivided row is drawn tight to the top because something
                    // it belongs to is usually above it. Filtered down to itself it
                    // has nothing to sit under, so it is given that room back.
                    index == 0 && !entry.divided -> Spacer(Modifier.height(10.dp))
                }
                entry.content()
            }
        }
    }
}

/** The glyph shown beside a category on the index. */
private val SettingsCategory.icon: ImageVector
    get() = when (this) {
        SettingsCategory.AUDIO -> Icons.Rounded.GraphicEq
        SettingsCategory.PLAYBACK -> Icons.Rounded.PlayArrow
        SettingsCategory.DOWNLOADS -> Icons.Rounded.Download
        SettingsCategory.NOW_PLAYING -> Icons.Rounded.MusicNote
        SettingsCategory.APPEARANCE -> Icons.Rounded.Palette
        SettingsCategory.PERFORMANCE -> Icons.Rounded.Speed
        SettingsCategory.LANGUAGE -> Icons.Rounded.Language
        SettingsCategory.ADVANCED -> Icons.Rounded.Tune
    }

/**
 * One inset card of rows, with an uppercase header above and an optional
 * plain-language [footer] below. Rows are separated by [RowDivider].
 */
@Composable
internal fun SettingsGroup(    header: String? = null,
    footer: String? = null,
    /** Room above the card, where there is no [header] to provide it. */
    topSpacing: Dp = 26.dp,
    content: @Composable () -> Unit,
) {
    if (header != null) {
        Text(
            text = header,
            // As the app names its shelves, a size smaller: small capitals in grey were read last (2026-12-30).
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.padding(
                start = GROUP_INSET + 4.dp,
                end = GROUP_INSET,
                top = 24.dp,
                bottom = 9.dp,
            ),
        )
    } else {
        Spacer(Modifier.height(topSpacing))
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = GROUP_INSET)
            .clip(GroupShape)
            .background(cardGround()),
    ) {
        content()
    }
    if (footer != null) {
        Text(
            text = footer,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(
                start = GROUP_INSET + 4.dp,
                end = GROUP_INSET + 4.dp,
                top = 8.dp,
            ),
        )
    }
}

@Composable
internal fun RowDivider() {
    HorizontalDivider(
        modifier = Modifier.padding(start = TEXT_INSET),
        thickness = 0.5.dp,
        color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.12f),
    )
}

/**
 * The standard row: glyph, title, optional subtitle, and on the right either
 * [trailing] (a switch, say) or the current [value] followed by a chevron.
 *
 * [iconPainter] is for the handful of rows whose glyph is a drawable rather
 * than a Material icon — the Dolby double-D, which is a mark and not something
 * to approximate with the nearest speaker outline. Exactly one of it and [icon]
 * is expected; the painter wins where both are given.
 */
@Composable
internal fun SettingsRow(
    icon: ImageVector? = null,
    title: String,
    subtitle: String? = null,
    subtitleContent: (@Composable () -> Unit)? = null,
    value: String? = null,
    badge: String? = null,
    enabled: Boolean = true,
    iconPainter: Painter? = null,
    onClick: (() -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
    /**
     * How many lines the title may take before it is cut short. Two: a
     * long title wraps rather than losing its end ("Don't repeat songs in
     * current se…", and more of them at large font sizes).
     */
    titleMaxLines: Int = 2,
) {
    // With large text both do not fit beside each other: the value goes under its title.
    val textScale = LocalDensity.current.fontScale
    val valueBelow = trailing == null &&
        (textScale >= LARGE_TEXT || androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp / textScale < NARROW_PAGE ||
            // Nor do a long title and a long value, in whatever language.
            (value != null && value.length > 8 && title.length + value.length > LONG_ROW && androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp < 600))
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (onClick != null && enabled) Modifier.clickable(onClick = onClick) else Modifier)
            .alpha(if (enabled) 1f else 0.45f)
            .heightIn(min = 52.dp)
            // Tighter where the description line is hidden: a lone title in
            // the full-height row read as gaps (2026-12-14, user).
            .padding(
                horizontal = ROW_INSET,
                // Two lines of large letters reached the edges of the card.
                vertical = if (LocalShowRowSubtitles.current) 12.dp else if (textScale >= LARGE_TEXT || valueBelow) 9.dp else 4.dp,
            ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (iconPainter != null) {
            Icon(
                painter = iconPainter,
                contentDescription = null,
                tint = LocalSectionTint.current ?: MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.size(ICON_SIZE),
            )
        } else if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = LocalSectionTint.current ?: MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.size(ICON_SIZE),
            )
        }
        Spacer(Modifier.width(ICON_GAP))
        Column(Modifier.weight(1f)) {
            WithBadge(badge) {
                val words = rememberTitleWords()
                Text(
                    text = marked(title, LocalSettingsHighlight.current, MaterialTheme.colorScheme.primary),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = titleMaxLines,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.titleFrom(words),
                    onTextLayout = words.read,
                )
            }
            if (value != null && valueBelow) {
                Text(
                    text = value.inOrder(),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            val showSubtitle = LocalShowRowSubtitles.current
            if (showSubtitle && subtitleContent != null) {
                subtitleContent()
            } else if (showSubtitle && subtitle != null) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 5,
                )
            }
        }
        Spacer(Modifier.width(12.dp))
        if (trailing != null) {
            CompositionLocalProvider(LocalRowTitle provides title, content = trailing)
        } else if (value != null || onClick != null) {
            if (value != null && !valueBelow) {
                Text(
                    text = value.inOrder(),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
                if (onClick != null) Spacer(Modifier.width(4.dp))
            }
            // Only where a tap leads somewhere.
            if (onClick != null) Chevron()
        }
    }
}

/**
 * A toggle that reads as part of the option above it rather than a setting
 * of its own: no icon, no divider, and pulled up close against its parent
 * instead of getting the same breathing room a full [SettingsRow] gets.
 */
@Composable
internal fun SettingsSubRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    badge: String? = null,
    subtitle: String? = null,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            // Under its parent's title, where the divider above it starts too.
            .padding(start = TEXT_INSET, end = ROW_INSET, top = 0.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            WithBadge(badge) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (subtitle != null && LocalShowRowSubtitles.current) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 5,
                )
            }
        }
        CompositionLocalProvider(LocalRowTitle provides title) {
            SettingsSwitch(
                checked = checked,
                onCheckedChange = onCheckedChange,
            )
        }
    }
}

/** Marks the connection whose ceiling is actually in force right now. */
/** [title] with its badge beside it, or under it where the line is too short for both. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WithBadge(badge: String?, title: @Composable () -> Unit) {
    if (badge == null) return title()
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        title()
        Badge(badge)
    }
}

/** The font size, against the usual one, from which a setting's value stands under its title. */
private const val LARGE_TEXT = 1.3f

/** Width of a page, in dp of normal text, under which a title and its value need a line each. */
private const val NARROW_PAGE = 300f

/** Letters of a title and its value that still stand beside each other on a phone. */
private const val LONG_ROW = 36

@Composable
internal fun Badge(text: String) {
    Text(
        text = text.uppercase(Locale.getDefault()),
        maxLines = 1,
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier
            .clip(RoundedCornerShape(5.dp))
            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.16f))
            .padding(horizontal = 6.dp, vertical = 2.dp),
    )
}

@Composable
internal fun Chevron() {
    Icon(
        com.music.bitchord.ui.icons.BitChordIcons.ChevronRight,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
        modifier = Modifier.size(20.dp),
    )
}

/**
 * The switch on every settings row: Material's, with the track and its border
 * in the accent colour. One function rather than the same four lines at every
 * row, which kept a copy of the colour call in each row's bytecode.
 */
@Composable
internal fun SettingsSwitch(
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    enabled: Boolean = true,
) {
    val row = LocalRowTitle.current
    Switch(
        checked = checked,
        onCheckedChange = onCheckedChange,
        enabled = enabled,
        // A screen reader stops at the switch by itself: "Skip silence, on", not only "on".
        modifier = if (row == null) Modifier else Modifier.semantics { contentDescription = row },
    )
}

/** The title of the setting a switch belongs to. */
private val LocalRowTitle = androidx.compose.runtime.compositionLocalOf<String?> { null }

/** A continuous setting: label and current value on one line, track beneath. */
@Composable
internal fun SliderRow(
    icon: ImageVector,
    title: String,
    value: String,
    sliderValue: Float,
    onSliderValue: (Float) -> Unit,
    valueRange: ClosedFloatingPointRange<Float>,
    steps: Int,
    subtitle: String? = null,
    /** Dimmed while what it turns is off; it can still be set for later. */
    active: Boolean = true,
) {
    Column(Modifier.alpha(if (active) 1f else 0.45f).padding(start = ROW_INSET, end = ROW_INSET, top = 12.dp, bottom = 4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = LocalSectionTint.current ?: MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.size(ICON_SIZE),
            )
            Spacer(Modifier.width(ICON_GAP))
            Column(Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onBackground,
                )
                if (subtitle != null && LocalShowRowSubtitles.current) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Spacer(Modifier.width(12.dp))
            Text(
                text = value.inOrder(),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        AurisSlider(
            value = sliderValue,
            onValueChange = onSliderValue,
            valueRange = valueRange,
            steps = steps,
            modifier = Modifier.padding(start = ICON_SIZE + ICON_GAP),
        )
    }
}

/** Sign out: centered, accent-coloured, no glyph — the shape of a real one. */
@Composable
internal fun DestructiveRow(
    label: String,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled, onClick = onClick)
            .padding(vertical = 15.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.error,
        )
    }
}

/** Sliding pill selector, for the handful of settings with two or three states. */
@Composable
internal fun SegmentedControl(
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val haptics = LocalHapticFeedback.current
    val places = remember { com.music.bitchord.ui.components.PillPlaces() }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.onBackground.copy(alpha = 0.10f))
            // Enough of a margin for the track to read as a track. At 2dp the
            // selected pill sat all but flush against the container's own edge,
            // so the two rounded rectangles merged into one shape and the
            // control stopped looking like something with a position in it.
            .slidingPill(places, selectedIndex, MaterialTheme.colorScheme.onBackground, MaterialTheme.colorScheme.background, corner = 40.dp)
            .padding(4.dp)
            // All as tall as the one whose words take two lines: the pill was half the row's height beside it (2026-12-29).
            .height(IntrinsicSize.Min),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        options.forEachIndexed { index, label ->
            val chosen = index == selectedIndex
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .pillPlace(places, index)
                    .clip(CircleShape)
                    .clickable(enabled = enabled) {
                        if (!chosen) {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onSelect(index)
                        }
                    }
                    .padding(vertical = 9.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = label.inOrder(),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    // Four segments on a phone leave ~85dp each. "Now Playing"
                    // on one line was clipped to "Now" and the rest of the word
                    // simply vanished — the label has to be allowed to wrap.
                    maxLines = 2,
                    textAlign = TextAlign.Center,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 2.dp),
                )
            }
        }
    }
}

/** Whether [SettingsRow] and [SliderRow] draw their subtitle line. */
internal val LocalShowRowSubtitles = androidx.compose.runtime.staticCompositionLocalOf { true }

/** [text] with every place it holds [words] in [colour], semi-bold: what a search found. */
internal fun marked(text: String, words: String, colour: androidx.compose.ui.graphics.Color): androidx.compose.ui.text.AnnotatedString =
    androidx.compose.ui.text.buildAnnotatedString {
        append(text)
        if (words.isBlank()) return@buildAnnotatedString
        var from = 0
        while (true) {
            val at = text.indexOf(words, from, ignoreCase = true)
            if (at < 0) break
            addStyle(
                androidx.compose.ui.text.SpanStyle(color = colour, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold),
                at,
                at + words.length,
            )
            from = at + words.length
        }
    }
