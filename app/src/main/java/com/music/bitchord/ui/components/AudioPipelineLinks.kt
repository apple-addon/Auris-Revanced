package com.music.bitchord.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.graphics.luminance
import com.music.bitchord.ui.motion.LocalPageTier
import com.music.bitchord.ui.motion.PageShade
import com.music.bitchord.ui.motion.pageZoom
import com.music.bitchord.ui.motion.rememberPagePlace
import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.ui.audiophile.AudiophileAudioPage
import com.music.bitchord.ui.motion.MotionSpec
import com.music.bitchord.ui.player.AndroidAudioOutputProcessing
import com.music.bitchord.ui.player.PlayerBackHandler
import com.music.bitchord.ui.player.ReferenceAudioEditor
import com.music.bitchord.ui.screens.AudiophileAudioScreen
import com.music.bitchord.ui.utils.containSheetGestures
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.materials.ExperimentalHazeMaterialsApi
import dev.chrisbanes.haze.materials.HazeMaterials

/** What an underlined line of the Audio Pipeline opens. The pipeline stays open underneath. */
internal enum class PipelineLink(val page: AudiophileAudioPage?) {
    OUTPUTS(AudiophileAudioPage.OUTPUTS),

    /** The settings of the device playing now: USB DAC, speaker, Bluetooth, wired. */
    DRIVER(AudiophileAudioPage.OUTPUT_PROFILE),
    BIT_PERFECT(AudiophileAudioPage.BIT_PERFECT),

    /** The hub's presets alone, on the pipeline's own glass. */
    EQ_PRESETS(null),
}

@Composable
internal fun PipelineLinkTarget(link: PipelineLink, hazeState: HazeState, onClose: () -> Unit) {
    val page = link.page
    if (page != null) PipelineSettingsPage(page, onClose) else PipelinePresets(hazeState, onClose)
}

/** One audio settings page, sliding in over the player and back off it to the pipeline. */
@Composable
private fun PipelineSettingsPage(page: AudiophileAudioPage, onClose: () -> Unit) {
    val motion by AppSettings.effectiveMotionMode.collectAsStateWithLifecycle()
    val tier = LocalPageTier.current
    val light = MaterialTheme.colorScheme.background.luminance() > 0.5f
    val place = rememberPagePlace()
    var leaving by remember { mutableStateOf(false) }
    var editor by remember { mutableStateOf<ReferenceAudioEditor?>(null) }
    // One asked for while the last is still closing is a new one.
    var editorTurn by remember { androidx.compose.runtime.mutableIntStateOf(0) }
    LaunchedEffect(leaving) {
        if (leaving) place.go(open = false, motion, tier) { onClose() } else place.go(open = true, motion, tier)
    }
    val backContext = androidx.compose.ui.platform.LocalContext.current
    val handedOn = remember { booleanArrayOf(false) }
    Dialog(
        onDismissRequest = {
            if (!leaving) {
                leaving = true
            } else if (!handedOn[0]) {
                // A second Back while it slides away: see handBackToApp.
                handedOn[0] = true
                onClose()
                handBackToApp(backContext)
            }
        },
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        val window = (LocalView.current.parent as? DialogWindowProvider)?.window
        SideEffect {
            window?.clearFlags(android.view.WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            window?.setWindowAnimations(0)
        }
        com.music.bitchord.ui.motion.WindowLetsTouchesThrough(leaving)
        PageShade(tier, light) { place.value - 1f }
        Surface(
            modifier = Modifier
                .fillMaxSize()
                .pageZoom(tier, leaving = { leaving }) { place.value },
            color = MaterialTheme.colorScheme.background,
        ) {
            AudiophileAudioScreen(
                contentPadding = PaddingValues(),
                initialPage = page,
                onExit = { leaving = true },
                onOpenPowerampEq = { editorTurn++; editor = ReferenceAudioEditor.POWERAMP },
                onOpenHibyMseb = { editorTurn++; editor = ReferenceAudioEditor.MSEB },
            )
        }
        editor?.let {
            androidx.compose.runtime.key(editorTurn) {
                AndroidAudioOutputProcessing(
                    initialEditor = it,
                    editorOnly = true,
                    onEditorDismiss = { editor = null },
                )
            }
        }
    }
}

@OptIn(ExperimentalHazeMaterialsApi::class)
@Composable
private fun PipelinePresets(hazeState: HazeState, onClose: () -> Unit) {
    // The pipeline underneath takes Back ahead of ordinary handlers, so the
    // presets have to ask the same way or one press closes both.
    PlayerBackHandler(enabled = true, onBack = onClose)
    val plain by AppSettings.reduceDynamicBlur.collectAsStateWithLifecycle()
    Box(Modifier.fillMaxSize().containSheetGestures()) {
        AndroidAudioOutputProcessing(
            editorOnly = true,
            onEditorDismiss = onClose,
            presetsGlass = if (plain) {
                Modifier.background(Color(0xFF121212))
            } else {
                Modifier
                    .liveMenuFrost(state = hazeState, style = HazeMaterials.regular(Color(0xFF141414)))
                    .background(Color(0xFF121212).copy(alpha = 0.9f))
            },
        )
    }
}
