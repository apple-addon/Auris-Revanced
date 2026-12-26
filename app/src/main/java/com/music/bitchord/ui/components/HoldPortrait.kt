package com.music.bitchord.ui.components

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ActivityInfo
import android.os.Handler
import android.os.Looper
import androidx.compose.ui.platform.LocalContext
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalConfiguration

/** A screen at least this wide on its short side has room for an upright card either way round. */
private const val TABLET_DP = 600

/** Turning builds the page again: its old copy leaves a moment after the new one has come. */
private const val LET_GO_MS = 400L

private val main by lazy { Handler(Looper.getMainLooper()) }
private var holders = 0

/**
 * Keeps a phone upright while this is on screen: for a card drawn to a fixed upright shape, of
 * which a phone on its side shows a strip nobody can read. The phone's own setting is back as soon
 * as it closes. Tablets turn as they like.
 */
@Composable
fun HoldPortrait() {
    val activity = LocalContext.current.findActivity() ?: return
    if (LocalConfiguration.current.smallestScreenWidthDp >= TABLET_DP) return
    DisposableEffect(activity) {
        holders++
        activity.turnTo(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT)
        onDispose {
            holders--
            main.postDelayed({ if (holders == 0) activity.turnTo(ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED) }, LET_GO_MS)
        }
    }
}

private fun Activity.turnTo(orientation: Int) {
    if (requestedOrientation != orientation) requestedOrientation = orientation
}

/** The activity a composable is drawn in, through whatever wraps its context. */
internal tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
