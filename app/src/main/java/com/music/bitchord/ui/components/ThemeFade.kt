package com.music.bitchord.ui.components

import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import android.view.Window
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalView
import com.music.bitchord.data.settings.MotionMode
import com.music.bitchord.ui.motion.rememberMotionMode
import kotlin.coroutines.resume
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine

/**
 * Another theme or accent: the app as it looked a moment ago lies over the new one and fades. The page used to turn from
 * white to black in one picture while the bars took their time (2026-12-29).
 */
internal object ThemeFade {
    private var before: ImageBitmap? by mutableStateOf(null)

    /** Runs a change of colours softly; at once if there can be no picture of the app. */
    @Composable
    fun change(): (() -> Unit) -> Unit {
        val view = LocalView.current
        val scope = rememberCoroutineScope()
        val still = rememberMotionMode() == MotionMode.OFF
        return { apply ->
            val window = view.context.findActivity()?.window
            if (still || window == null || before != null) apply() else scope.launch {
                before = picture(window)
                apply()
            }
        }
    }

    /** Over everything the app draws. */
    @Composable
    fun Layer() {
        val picture = before ?: return
        val alpha = remember(picture) { Animatable(1f) }
        LaunchedEffect(picture) {
            // The new colours are drawn under it first, which takes a picture or two.
            repeat(2) { withFrameNanos { } }
            alpha.animateTo(0f, tween(280))
            before = null
        }
        Canvas(Modifier.fillMaxSize()) { drawImage(picture, alpha = alpha.value) }
    }

    private suspend fun picture(window: Window): ImageBitmap? = runCatching {
        val of = window.decorView
        val copy = Bitmap.createBitmap(of.width, of.height, Bitmap.Config.ARGB_8888)
        val done = suspendCancellableCoroutine { wait ->
            PixelCopy.request(window, copy, { wait.resume(it == PixelCopy.SUCCESS) }, Handler(Looper.getMainLooper()))
        }
        copy.takeIf { done }?.asImageBitmap()
    }.getOrNull()
}
