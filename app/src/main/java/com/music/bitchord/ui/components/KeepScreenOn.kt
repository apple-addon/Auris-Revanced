package com.music.bitchord.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalView

/**
 * The screen stays on while a video runs or loads, and only then: paused, the phone's own timeout
 * counts again. A film paused in bed used to keep it on until morning, and a video in the player's
 * page, never holding it, went dark in the middle.
 */
@Composable
internal fun KeepScreenOn(running: Boolean) {
    val view = LocalView.current
    DisposableEffect(view, running) {
        view.keepScreenOn = running
        onDispose { view.keepScreenOn = false }
    }
}
