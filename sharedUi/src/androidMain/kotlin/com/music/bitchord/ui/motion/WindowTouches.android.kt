package com.music.bitchord.ui.motion

import android.content.Context
import android.view.WindowManager
import android.view.WindowManager.LayoutParams
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalView

@Composable
actual fun WindowLetsTouchesThrough(through: Boolean) {
    val view = LocalView.current
    DisposableEffect(view, through) {
        val root = view.rootView
        val params = root.layoutParams as? LayoutParams
        if (params != null && params.type != LayoutParams.TYPE_BASE_APPLICATION && root.isAttachedToWindow) {
            val flags = if (through) {
                params.flags or LayoutParams.FLAG_NOT_TOUCHABLE
            } else {
                params.flags and LayoutParams.FLAG_NOT_TOUCHABLE.inv()
            }
            if (flags != params.flags) {
                params.flags = flags
                (view.context.getSystemService(Context.WINDOW_SERVICE) as WindowManager).updateViewLayout(root, params)
            }
        }
        onDispose { }
    }
}
