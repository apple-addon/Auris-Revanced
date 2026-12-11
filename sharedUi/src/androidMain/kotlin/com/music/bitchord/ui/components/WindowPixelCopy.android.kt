package com.music.bitchord.ui.components

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalView
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine

@Composable
internal actual fun rememberWindowPixelCopier(): suspend (Rect, ImageBitmap, List<Rect>) -> ImageBitmap? {
    val view = LocalView.current
    return remember(view) {
        copier@{ bounds: Rect, recorded: ImageBitmap, holes: List<Rect> ->
            if (holes.isEmpty()) return@copier null
            val window = view.context.findActivity()?.window ?: return@copier null
            // Window coordinates are the root view's; PixelCopy wants the
            // surface's, which differ by where the root sits on screen.
            val root = IntArray(2).also { view.rootView.getLocationInWindow(it) }
            val rect = android.graphics.Rect(
                bounds.left.toInt() - root[0],
                bounds.top.toInt() - root[1],
                bounds.right.toInt() - root[0],
                bounds.bottom.toInt() - root[1],
            )
            if (rect.width() <= 0 || rect.height() <= 0) return@copier null
            runCatching {
                val screen = Bitmap.createBitmap(rect.width(), rect.height(), Bitmap.Config.ARGB_8888)
                val copied = suspendCancellableCoroutine { cont ->
                    PixelCopy.request(window, rect, screen, { result ->
                        cont.resume(result == PixelCopy.SUCCESS)
                    }, Handler(Looper.getMainLooper()))
                }
                if (!copied) return@runCatching null
                // The recording may be a hardware bitmap, which a software
                // canvas cannot draw; a software copy of it can.
                val top = recorded.asAndroidBitmap().let {
                    if (it.config == Bitmap.Config.HARDWARE) it.copy(Bitmap.Config.ARGB_8888, false) else it
                }
                val out = Bitmap.createBitmap(top.width, top.height, Bitmap.Config.ARGB_8888)
                val sx = top.width / bounds.width
                val sy = top.height / bounds.height
                Canvas(out).apply {
                    // The screen only inside the video holes, mapped into the
                    // recording's own pixels; the recording over everything.
                    holes.forEach { hole ->
                        save()
                        clipRect(
                            (hole.left - bounds.left) * sx,
                            (hole.top - bounds.top) * sy,
                            (hole.right - bounds.left) * sx,
                            (hole.bottom - bounds.top) * sy,
                        )
                        drawBitmap(screen, null, android.graphics.Rect(0, 0, top.width, top.height), Paint(Paint.FILTER_BITMAP_FLAG))
                        restore()
                    }
                    drawBitmap(top, 0f, 0f, null)
                }
                out.asImageBitmap()
            }.getOrNull()
        }
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
