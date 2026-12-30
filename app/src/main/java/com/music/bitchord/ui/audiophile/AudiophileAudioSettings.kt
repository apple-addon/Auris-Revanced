package com.music.bitchord.ui.audiophile

import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.PhoneInTalk
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Equalizer
import androidx.compose.material.icons.rounded.MultilineChart
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.focus.onFocusChanged
import androidx.activity.compose.BackHandler
import androidx.compose.ui.draw.drawBehind
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.music.bitchord.ui.motion.popZoom
import com.music.bitchord.ui.motion.ignoresEarlyTaps
import com.music.bitchord.ui.motion.pagePlace
import com.music.bitchord.ui.motion.pageStack
import com.music.bitchord.ui.motion.pageZoom
import com.music.bitchord.ui.audio.AudioSettingsSearchIndex
import com.music.bitchord.ui.audio.audioText
import com.music.bitchord.ui.audio.components.AudioSettingNavRow
import com.music.bitchord.ui.audio.components.AudioSettingsGroupCard
import com.music.bitchord.ui.audio.components.AudioSettingsSearchField
import com.music.bitchord.ui.audio.components.AudioSettingsTopBar

/** Stateful-host entry point: persist both snapshots and handle exit when already at Audio home. */
@Composable
fun AudiophileAudioSettingsScreen(
    settings: AudiophileAudioState,
    audioInfo: AudioInfoState,
    uiState: AudiophileAudioUiState,
    launchRoot: AudiophileAudioPage = AudiophileAudioPage.HOME,
    onSettingsChange: (AudiophileAudioState) -> Unit,
    onUiStateChange: (AudiophileAudioUiState) -> Unit,
    onExit: () -> Unit,
    onResetEqualizerPresets: () -> Unit,
    onResetReverbPresets: () -> Unit,
    onOpenPowerampEq: () -> Unit = {},
    onOpenHibyMseb: () -> Unit = {},
    modifier: Modifier = Modifier,
    pagePadding: PaddingValues? = null,
) {
    // Back reads the page as it is now, not as it was at the last frame.
    // Two Backs in quick succession both arrived before the page they led to
    // was drawn, both worked out the same step from the same page, and the
    // second did nothing: Back seemed to stop working for a moment.
    // A plain holder, not state: nothing is drawn from it.
    val latest = remember { arrayOf(uiState) }
    latest[0] = uiState
    val trackedChange: (AudiophileAudioUiState) -> Unit = remember(onUiStateChange) {
        { next ->
            latest[0] = next
            onUiStateChange(next)
        }
    }
    val callbacks = remember(
        settings,
        uiState,
        launchRoot,
        trackedChange,
        onExit,
        onResetEqualizerPresets,
        onResetReverbPresets,
    ) {
        val reduced = audiophileReducerCallbacks(
            settings,
            uiState,
            launchRoot,
            onSettingsChange,
            trackedChange,
            onExit,
            onResetEqualizerPresets,
            onResetReverbPresets,
        )
        reduced.copy(
            navigation = reduced.navigation.copy(
                onBack = {
                    navigationCallbacks(latest[0], launchRoot, trackedChange, onExit).onBack()
                },
            ),
        )
    }
    AudiophileAudioSettingsScreen(
        settings = settings,
        audioInfo = audioInfo,
        uiState = uiState,
        callbacks = callbacks,
        onCloseToPlayer = onExit,
        onOpenPowerampEq = onOpenPowerampEq,
        onOpenHibyMseb = onOpenHibyMseb,
        modifier = modifier,
        pagePadding = pagePadding,
    )
}

/** Fully explicit-callback entry point for hosts with their own persistence or navigation. */
@Composable
fun AudiophileAudioSettingsScreen(
    settings: AudiophileAudioState,
    audioInfo: AudioInfoState,
    uiState: AudiophileAudioUiState,
    callbacks: AudiophileAudioCallbacks,
    onCloseToPlayer: () -> Unit = callbacks.navigation.onBack,
    onOpenPowerampEq: () -> Unit = {},
    onOpenHibyMseb: () -> Unit = {},
    modifier: Modifier = Modifier,
    /** Set when shown as a page of Settings: see [AudiophilePageChrome]. */
    pagePadding: PaddingValues? = null,
) {
    var searchOpen by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    // Whether the field should hold the keyboard. Not its focus itself: the
    // old field gives focus up as it leaves, before the new one asks again.
    val searchWanted = remember { booleanArrayOf(false) }
    val pageStates = rememberSaveableStateHolder()
    val pageTrail = remember { mutableListOf<String>() }
    // Hardware back follows the same stack as the top-bar arrow: close the
    // search first, then child -> launch root -> Settings.
    BackHandler {
        if (searchOpen || searchQuery.isNotEmpty()) {
            searchOpen = false
            searchWanted[0] = false
            searchQuery = ""
        } else {
            callbacks.navigation.onBack()
        }
    }
    val route = settings.outputRouteOrDefault(uiState.selectedRouteId)
    // A route with no persisted profile still opens: device pages are always
    // editable, even while the hardware is disconnected.
    val profile = route?.outputProfileOrDefault(uiState.selectedProfileId)
    val title = when (uiState.page) {
        AudiophileAudioPage.HOME -> "Audiophiles"
        AudiophileAudioPage.AUDIO_INFO -> "Audio Info"
        AudiophileAudioPage.AUDIO_FOCUS -> "Calls & Interruptions"
        AudiophileAudioPage.EQUALIZER -> "Equalizer Settings"
        AudiophileAudioPage.RESAMPLER -> "Resampler & Dither"
        AudiophileAudioPage.DIRECT_VOLUME_CONTROL -> "Volume Control (DVC)"
        AudiophileAudioPage.OUTPUTS -> "Audio Outputs"
        AudiophileAudioPage.OUTPUT_ROUTE -> when {
            route == null -> "Audio Outputs"
            route.id == AudioOutputRouteId.USB_EXCLUSIVE &&
                settings.outputDriver == com.music.bitchord.playback.audio.drivers.OutputDriver.USB_SYSTEM_BIT_PERFECT ->
                settings.outputDriver.label
            else -> route.id.label
        }
        AudiophileAudioPage.OUTPUT_PROFILE -> profile?.name ?: "Output Device"
        AudiophileAudioPage.OUTPUT_ADVANCED_TWEAKS -> "Advanced Tweaks"
        AudiophileAudioPage.BIT_PERFECT -> "Bit Perfect"
        AudiophileAudioPage.ADVANCED_TWEAKS -> "Advanced Tweaks"
    }
    com.music.bitchord.ui.motion.KeepWhileLeaving(Unit.takeIf { uiState.page == AudiophileAudioPage.AUDIO_INFO }) {
        AudioInfoDialog(
            info = audioInfo,
            onDismiss = callbacks.navigation.onBack,
        )
    }
    // The card opens over the page it was asked for on, which stays where it is behind it.
    val underInfo = remember { arrayOf(AudiophileAudioPage.HOME) }
    if (uiState.page != AudiophileAudioPage.AUDIO_INFO) underInfo[0] = uiState.page
    @Suppress("NAME_SHADOWING")
    val uiState = if (uiState.page == AudiophileAudioPage.AUDIO_INFO) uiState.copy(page = underInfo[0]) else uiState
    val names = remember { HashMap<AudiophileAudioPage, String>() }
    if (uiState.page != AudiophileAudioPage.AUDIO_INFO) names[uiState.page] = title
    val pane = com.music.bitchord.ui.components.LocalSidePane.current
    if (pane != null) {
        val name = audioText(title).takeIf { uiState.page != AudiophileAudioPage.HOME }
        androidx.compose.runtime.SideEffect { pane.title = name }
    }
    // As a page of Settings: the app's own bar carries Back, and the title
    // and search field open each page's list, as on the other categories.
    val searchFocus = remember { androidx.compose.ui.focus.FocusRequester() }
    val searchContext = androidx.compose.ui.platform.LocalContext.current
    val searchFound = if (pagePadding != null && searchQuery.isNotBlank()) {
        AudioSettingsSearchIndex.search(searchQuery) { audioText(searchContext, it) }
    } else {
        null
    }
    val pageChrome = pagePadding?.let { padding ->
        AudiophilePageChrome(
            padding = padding,
            results = searchFound?.let { found ->
                {
                    if (found.isEmpty()) {
                        item(key = "audiophile-search-empty") {
                            Text(
                                text = audioText("No audio settings match \"%1\$s\".", searchQuery),
                                modifier = Modifier.padding(horizontal = 20.dp, vertical = 24.dp),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    } else {
                        found.forEach { entry ->
                            item(key = "audiophile-search:" + entry.title + entry.subtitle) {
                                AudioSettingNavRow(
                                    title = entry.title,
                                    subtitle = entry.subtitle,
                                    onClick = {
                                        searchWanted[0] = false
                                        searchQuery = ""
                                        entry.route?.let(callbacks.navigation.onOpenOutputRoute)
                                            ?: entry.page?.let(callbacks.navigation.onOpenPage)
                                    },
                                )
                            }
                        }
                    }
                }
            },
        ) {
            // Beside the list of Settings the list has both.
            // The page that goes keeps its own name and its field until it is gone: with the next one's it jumped as it left.
            val here = LocalShownAudiophilePage.current ?: uiState.page
            if (pane == null) Column {
                com.music.bitchord.ui.components.PageTitle(audioText(names[here] ?: title))
                // On its first page alone, as in Settings; what is looked for stays there while it is typed.
                if (here == AudiophileAudioPage.HOME || searchQuery.isNotEmpty()) com.music.bitchord.ui.components.SearchField(
                    query = searchQuery,
                    onQueryChange = { searchQuery = it },
                    onSubmit = {},
                    focusRequester = searchFocus,
                    placeholder = com.music.bitchord.words.stringResource(com.music.bitchord.R.string.settings_search_hint),
                    modifier = Modifier
                        .padding(start = 20.dp, end = 20.dp, bottom = 4.dp)
                        .onFocusChanged { if (it.hasFocus) searchWanted[0] = true },
                )
            }
            // Results and the page are two lists, so the field is made anew
            // when one replaces the other: typing carries on in the new one.
            LaunchedEffect(Unit) {
                if (searchWanted[0]) runCatching { searchFocus.requestFocus() }
            }
        }
    }
    Scaffold(
        modifier = modifier,
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = if (pageChrome != null) {
            androidx.compose.foundation.layout.WindowInsets(0, 0, 0, 0)
        } else {
            androidx.compose.material3.ScaffoldDefaults.contentWindowInsets
        },
        topBar = {
            if (pageChrome == null) AudioSettingsTopBar(
                title = audioText(if (searchOpen) "Search Audio" else title),
                onBack = callbacks.navigation.onBack,
                onSearchClick = {
                    searchOpen = !searchOpen
                    if (!searchOpen) searchQuery = ""
                },
                onCloseToPlayer = onCloseToPlayer,
            )
        },
    ) { contentPadding ->
        androidx.compose.runtime.CompositionLocalProvider(LocalAudiophilePageChrome provides pageChrome) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(contentPadding)
                .then(if (pageChrome == null) Modifier.navigationBarsPadding() else Modifier),
        ) {
            if (searchOpen) {
                AudioSettingsSearchField(
                    query = searchQuery,
                    onQueryChange = { searchQuery = it },
                    onClose = { searchOpen = false },
                )
                AudioSettingsSearchResults(
                    query = searchQuery,
                    onOpenPage = {
                        searchOpen = false
                        searchQuery = ""
                        callbacks.navigation.onOpenPage(it)
                    },
                    onOpenRoute = {
                        searchOpen = false
                        searchQuery = ""
                        callbacks.navigation.onOpenOutputRoute(it)
                    },
                )
                return@Column
            }
            Box(modifier = Modifier.fillMaxSize()) {
                // Each page keeps its own saved state (its scroll position, mostly)
                // while a child is open, so Back lands where the list was left
                // instead of at the top. Device pages are keyed by the device too.
                val pageKey = when (uiState.page) {
                    AudiophileAudioPage.OUTPUT_ROUTE,
                    AudiophileAudioPage.OUTPUT_PROFILE,
                    AudiophileAudioPage.OUTPUT_ADVANCED_TWEAKS,
                    -> "${uiState.page.name}:${route?.id?.name.orEmpty()}:${profile?.id.orEmpty()}"
                    else -> uiState.page.name
                }
                // Back finds the place it left; going *into* a page starts it
                // at its top (2026-12-12). The holder kept every page's state,
                // so a page opened a second time came back mid-list. Back is
                // a return to the page before the current one; anything else
                // is a move forward, and forgets what that page had saved.
                val forward = remember(pageKey) {
                    val back = pageTrail.size > 1 && pageTrail[pageTrail.size - 2] == pageKey
                    if (back) {
                        pageTrail.removeAt(pageTrail.size - 1)
                    } else if (pageTrail.lastOrNull() != pageKey) {
                        pageTrail.add(pageKey)
                    }
                    !back
                }
                if (forward) {
                    // Before the provider below composes it: nothing of an
                    // earlier visit is restored.
                    remember(pageKey) { pageStates.removeState(pageKey) }
                }
                // Each page opens over the one before and goes back off it as
                // Settings' categories and every other page of the app do. It used to swap in a single frame both ways.
                val motionMode by com.music.bitchord.data.settings.AppSettings.effectiveMotionMode
                    .collectAsStateWithLifecycle()
                val pageForward = remember { booleanArrayOf(true) }
                val pageTier = com.music.bitchord.ui.motion.LocalPageTier.current
                pageForward[0] = forward
                val pageFill = MaterialTheme.colorScheme.background
                androidx.compose.animation.AnimatedContent(
                    targetState = pageKey,
                    transitionSpec = com.music.bitchord.latestTransitionSpec {
                        pageStack(back = !pageForward[0])
                    },
                    modifier = Modifier.fillMaxSize(),
                    label = "audiophilePage",
                ) { shownKey ->
                val shownPage = runCatching { AudiophileAudioPage.valueOf(shownKey.substringBefore(':')) }
                    .getOrDefault(uiState.page)
                val slideTransition = transition
                val place = slideTransition.pagePlace(motionMode, pageTier) { !pageForward[0] }
                com.music.bitchord.ui.motion.InnerTitlePage(
                    place = { place.value },
                    goes = slideTransition.targetState == androidx.compose.animation.EnterExitState.PostExit && !pageForward[0],
                    tier = pageTier,
                ) { titleBox ->
                Box(
                    titleBox
                        .fillMaxSize()
                        .pageZoom(pageTier, leaving = { slideTransition.targetState != androidx.compose.animation.EnterExitState.Visible }) { place.value }
                        .ignoresEarlyTaps { place.value }
                        // Opaque while it moves, or the page under it shows
                        // through its gutters; at rest the scaffold fills.
                        .drawBehind {
                            if (slideTransition.isRunning ||
                                slideTransition.currentState != slideTransition.targetState
                            ) {
                                drawRect(pageFill)
                            }
                        },
                ) {
                androidx.compose.runtime.CompositionLocalProvider(LocalShownAudiophilePage provides shownPage) {
                pageStates.SaveableStateProvider(shownKey) {
                when (shownPage) {
                    AudiophileAudioPage.HOME -> AudiophileHomePage(
                        navigation = callbacks.navigation,
                        onOpenPowerampEq = onOpenPowerampEq,
                        onOpenHibyMseb = onOpenHibyMseb,
                    )
                    AudiophileAudioPage.AUDIO_INFO -> Unit
                    AudiophileAudioPage.AUDIO_FOCUS -> AudioFocusSettingsPage(
                        settings = settings.audioFocus,
                        callbacks = callbacks.audioFocus,
                    )
                    AudiophileAudioPage.EQUALIZER -> EqualizerSettingsPage(
                        settings = settings.equalizer,
                        callbacks = callbacks.equalizer,
                    )
                    AudiophileAudioPage.RESAMPLER -> ResamplerSettingsPage(
                        settings = settings.resampler,
                        callbacks = callbacks.resampler,
                    )
                    AudiophileAudioPage.DIRECT_VOLUME_CONTROL -> DirectVolumeControlSettingsPage(
                        settings = settings.directVolumeControl,
                        callbacks = callbacks.directVolumeControl,
                    )
                    AudiophileAudioPage.OUTPUTS -> AudioOutputsSettingsPage(
                        settings = settings,
                        navigation = callbacks.navigation,
                        callbacks = callbacks.outputs,
                    )
                    AudiophileAudioPage.OUTPUT_ROUTE -> if (route != null) {
                        AudioOutputRouteSettingsPage(
                            route = route,
                            selectedDriver = settings.outputDriver,
                            namedDeviceName = uiState.namedDeviceName,
                            navigation = callbacks.navigation,
                            callbacks = callbacks.outputs,
                        )
                    } else {
                        AudioOutputsSettingsPage(
                            settings = settings,
                            navigation = callbacks.navigation,
                            callbacks = callbacks.outputs,
                        )
                    }
                    AudiophileAudioPage.OUTPUT_PROFILE -> when {
                        route != null && profile != null -> OutputDeviceProfileSettingsPage(
                            routeId = route.id,
                            profile = profile,
                            selectedDriver = settings.outputDriver,
                            advancedTweaks = settings.advancedTweaks,
                            advancedCallbacks = callbacks.advancedTweaks,
                            callbacks = callbacks.outputs,
                            bitPerfect = settings.bitPerfect,
                            bitPerfectCallbacks = callbacks.bitPerfect,
                        )
                        route != null -> AudioOutputRouteSettingsPage(
                            route = route,
                            selectedDriver = settings.outputDriver,
                            namedDeviceName = uiState.namedDeviceName,
                            navigation = callbacks.navigation,
                            callbacks = callbacks.outputs,
                        )
                        else -> AudioOutputsSettingsPage(
                            settings = settings,
                            navigation = callbacks.navigation,
                            callbacks = callbacks.outputs,
                        )
                    }
                    AudiophileAudioPage.OUTPUT_ADVANCED_TWEAKS -> AudioOutputsAdvancedSettingsPage(
                        settings = settings.advancedTweaks,
                        callbacks = callbacks.advancedTweaks,
                        outputsCallbacks = callbacks.outputs,
                    )
                    AudiophileAudioPage.BIT_PERFECT -> BitPerfectSettingsPage(
                        settings = settings.bitPerfect,
                        info = audioInfo,
                        callbacks = callbacks.bitPerfect,
                    )
                    AudiophileAudioPage.ADVANCED_TWEAKS -> AdvancedTweaksSettingsPage(
                        settings = settings.advancedTweaks,
                        callbacks = callbacks.advancedTweaks,
                    )
                }
                }
                }
                }
                }
                }
            }
        }
        }
    }
}

@Composable
private fun AudioSettingsSearchResults(
    query: String,
    onOpenPage: (AudiophileAudioPage) -> Unit,
    onOpenRoute: (AudioOutputRouteId) -> Unit,
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val results = AudioSettingsSearchIndex.search(query) { audioText(context, it) }
    AudiophilePageList(modifier = Modifier.fillMaxSize()) {
        if (results.isEmpty()) {
            item {
                Text(
                    text = audioText("No audio settings match \"%1\$s\".", query),
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 24.dp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            results.forEach { entry ->
                item(key = entry.title + entry.subtitle) {
                    AudioSettingNavRow(
                        title = entry.title,
                        subtitle = entry.subtitle,
                        onClick = {
                            entry.route?.let(onOpenRoute)
                                ?: entry.page?.let(onOpenPage)
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun AudioInfoDialog(
    info: AudioInfoState,
    onDismiss: () -> Unit,
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        // Pop-ups never dim the page behind them (the app's rule): the
        // window's own dim greyed the whole of Audiophiles (2026-12-22, user).
        val dialogView = androidx.compose.ui.platform.LocalView.current
        androidx.compose.runtime.SideEffect {
            (dialogView.parent as? androidx.compose.ui.window.DialogWindowProvider)?.window?.let {
                it.setDimAmount(0f)
                // The card has a way in and out of its own.
                it.setWindowAnimations(0)
            }
        }
        val pop = com.music.bitchord.ui.motion.rememberPopMotion()
        val popTier = com.music.bitchord.ui.motion.LocalPageTier.current
        Surface(
            modifier = Modifier
                .popZoom(popTier) { pop.value }
                .fillMaxWidth()
                .padding(horizontal = 18.dp)
                .heightIn(max = 680.dp),
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 20.dp, end = 8.dp, top = 12.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Info,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                    )
                    Text(
                        text = audioText(audioText("Audio Info")),
                        modifier = Modifier
                            .weight(1f)
                            .padding(start = 10.dp),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold,
                    )
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Rounded.Close, contentDescription = audioText("Close Audio Info"))
                    }
                }
                AudioInfoPage(
                    info = info,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                )
            }
        }
    }
}

/** The page that is drawn; two are while one opens over the other. */
private val LocalShownAudiophilePage = androidx.compose.runtime.staticCompositionLocalOf<AudiophileAudioPage?> { null }

@Composable
internal fun AudiophileHomePage(
    navigation: AudiophileNavigationCallbacks,
    onOpenPowerampEq: () -> Unit = {},
    onOpenHibyMseb: () -> Unit = {},
) {
    // The equalizer first: under the outputs it lay behind the small player on a phone (2026-12-30).
    AudiophilePageList(modifier = Modifier.fillMaxSize()) {
        item {
            AudioSettingsGroupCard(header = "Sound") {
                AudioSettingNavRow(
                    title = "Equalizer",
                    leadingIcon = androidx.compose.material.icons.Icons.Rounded.Equalizer,
                    subtitle = "EQ presets and bands, bass & treble, compressor, reverb, AutoEQ",
                    onClick = onOpenPowerampEq,
                    showChevron = false,
                )
                AudioSettingNavRow(
                    title = "Sound Character",
                    leadingIcon = androidx.compose.material.icons.Icons.Rounded.Tune,
                    subtitle = "Shape the sound by character (warmth, air, bass) and spatial effects",
                    onClick = onOpenHibyMseb,
                    showChevron = false,
                )
            }
        }
        item {
            AudioSettingsGroupCard(header = "Output") {
                AudioSettingNavRow(
                    title = "Audio Outputs",
                    leadingIcon = androidx.compose.material.icons.Icons.Rounded.Headphones,
                    subtitle = "USB DAC, wired, Bluetooth, speaker and Chromecast, each with its own profile; DSD output",
                    onClick = navigation.onOpenOutputs,
                    showChevron = false,
                )
                AudioSettingNavRow(
                    title = "Bit Perfect",
                    leadingIcon = androidx.compose.material.icons.Icons.Rounded.Verified,
                    subtitle = "Bit Perfect mode, 64-bit pipeline, sample rate, DSD",
                    onClick = navigation.onOpenBitPerfect,
                    showChevron = false,
                )
                AudioSettingNavRow(
                    title = "Volume Control (DVC)",
                    leadingIcon = androidx.compose.material.icons.Icons.AutoMirrored.Rounded.VolumeUp,
                    subtitle = "DAC hardware volume, Bluetooth absolute volume, headroom",
                    onClick = navigation.onOpenDirectVolumeControl,
                    showChevron = false,
                )
                AudioSettingNavRow(
                    title = "Resampler & Dither",
                    leadingIcon = androidx.compose.material.icons.Icons.Rounded.MultilineChart,
                    subtitle = "Output sample rate, SoX filter, dither",
                    onClick = navigation.onOpenResampler,
                    showChevron = false,
                )
            }
        }
        item {
            AudioSettingsGroupCard(header = "Playback") {
                AudioSettingNavRow(
                    title = "Calls & Interruptions",
                    leadingIcon = androidx.compose.material.icons.Icons.Rounded.PhoneInTalk,
                    subtitle = "Pause or lower the music for calls, notifications and navigation",
                    onClick = navigation.onOpenAudioFocus,
                    showChevron = false,
                )
            }
        }
        item {
            AudioSettingsGroupCard(header = "Info & advanced") {
                AudioSettingNavRow(
                    title = "Audio Info",
                    leadingIcon = androidx.compose.material.icons.Icons.Rounded.Info,
                    subtitle = "What is playing and how: source, processing and output, live. " +
                        "Also a long-press on the player's quality badge",
                    onClick = navigation.onOpenAudioInfo,
                    showChevron = false,
                )
                AudioSettingNavRow(
                    title = "Advanced Tweaks",
                    leadingIcon = androidx.compose.material.icons.Icons.Rounded.Build,
                    subtitle = "Volume steps, MusicFX, thread priority, preset resets",
                    onClick = navigation.onOpenAdvancedTweaks,
                    showChevron = false,
                )
            }
        }
    }
}

@Composable
fun AudioInfoPage(
    info: AudioInfoState,
    modifier: Modifier = Modifier,
) {
    AudiophilePageList(modifier = modifier.fillMaxSize()) {
        item {
            AudiophileSection(title = info.trackTitle) {
                if (info.badges.isNotEmpty()) AudiophileBadges(info.badges)
            }
        }
        if (info.source.isNotEmpty()) {
            item { AudioInfoSection("Source", info.source) }
        }
        if (info.processing.isNotEmpty()) {
            item { AudioInfoSection("Processing", info.processing) }
        }
        if (info.output.isNotEmpty()) {
            item { AudioInfoSection("Output", info.output) }
        }
    }
}

@Composable
private fun AudioInfoSection(title: String, entries: List<AudioInfoEntry>) {
    AudiophileSection(title = title) {
        entries.forEach { entry -> AudiophileValueRow(label = entry.label, value = entry.value) }
    }
}
