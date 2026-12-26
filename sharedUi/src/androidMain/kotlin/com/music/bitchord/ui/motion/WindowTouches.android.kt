package com.music.bitchord.ui.motion

import android.content.Context
import android.view.View
import android.view.WindowManager
import android.view.WindowManager.LayoutParams
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalView

@Composable
internal actual fun currentWindow(): Any? = LocalView.current

@Composable
actual fun LetWindowThrough(through: Boolean) {
    val view = LocalView.current
    DisposableEffect(view, through) {
        if (through) view.touchable(false)
        // However it ends: what stays of the window can be touched.
        onDispose { if (through) view.touchable(true) }
    }
}

private fun View.touchable(can: Boolean) {
    val root = rootView
    val params = root.layoutParams as? LayoutParams ?: return
    if (params.type == LayoutParams.TYPE_BASE_APPLICATION || !root.isAttachedToWindow) return
    val flags = if (can) params.flags and LayoutParams.FLAG_NOT_TOUCHABLE.inv() else params.flags or LayoutParams.FLAG_NOT_TOUCHABLE
    if (flags == params.flags) return
    params.flags = flags
    runCatching { (context.getSystemService(Context.WINDOW_SERVICE) as WindowManager).updateViewLayout(root, params) }
}
