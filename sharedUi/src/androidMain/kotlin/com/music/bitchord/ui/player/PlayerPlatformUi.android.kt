package com.music.bitchord.ui.player

import kotlin.math.roundToInt
import androidx.compose.ui.node.currentValueOf
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.nativeCanvas
import android.os.Build
import android.os.SystemClock
import android.view.View
import android.window.OnBackInvokedCallback
import android.window.OnBackInvokedDispatcher
import androidx.activity.compose.BackHandler
import androidx.annotation.RequiresApi
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalView
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.ui.platform.LocalContext

internal actual fun uptimeMillis(): Long = SystemClock.uptimeMillis()

// RenderEffect, API 31+; `Modifier.blur` is a no-op below it.
internal actual val renderEffectBlurSupported: Boolean
    get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

@Composable
internal actual fun KeepScreenOn(enabled: Boolean) {
    val view = LocalView.current
    DisposableEffect(view, enabled) {
        view.keepScreenOn = enabled
        onDispose { view.keepScreenOn = false }
    }
}

@Composable
internal actual fun appLanguageTag(): String {
    val context = LocalContext.current
    return AppCompatDelegate.getApplicationLocales().get(0)?.toLanguageTag()
        ?.takeIf { it.isNotBlank() }
        ?: context.resources.configuration.locales.get(0).toLanguageTag()
}

/**
 * Back goes to [onBack] while [enabled], ahead of the sheet the player is drawn
 * in.
 *
 * The BackHandler can't do that on its own. The player is a ModalBottomSheet,
 * and from API 33 the sheet puts its own dismiss straight onto the window's
 * OnBackInvokedDispatcher at PRIORITY_DEFAULT — which is also where the dialog
 * dispatcher that every BackHandler feeds ends up, and at equal priority the
 * platform picks whichever registered last: the sheet's, every time. So on 33+
 * this outranks it with an overlay-priority callback for as long as [enabled]
 * holds, and only that long — otherwise the sheet keeps its own back handling
 * and its predictive-back shrink. Below 33 there is no window dispatcher to
 * outrank and the BackHandler is already the newest callback on the dialog's.
 *
 * Call order is priority order among these: a later call is the one back
 * reaches first while both are enabled.
 */
@Composable
actual fun PlayerBackHandler(enabled: Boolean, onBack: () -> Unit) {
    BackHandler(enabled = enabled, onBack = onBack)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        val view = LocalView.current
        DisposableEffect(view, enabled) {
            val callback = if (enabled) OverlayBack.register(view, onBack) else null
            onDispose { OverlayBack.unregister(view, callback) }
        }
    }
}

/**
 * A back callback that outranks whatever else the window has registered —
 * here, the sheet the player is drawn in. See the call site in
 * [NowPlayingScreen] for why it takes that.
 *
 * Everything that names an `android.window` type lives in this object so those
 * classes, which don't exist below API 33, are only ever *loaded* on a device
 * that has them: the callback comes back as [Any] rather than as the platform
 * interface for the same reason. Gating the calls on [Build.VERSION.SDK_INT]
 * is very likely enough by itself; this way it can't come down to how eagerly
 * a particular runtime resolves a reference it is never going to use.
 */
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private object OverlayBack {
    /** The registered callback, to hand back to [unregister]; null if it couldn't be. */
    fun register(view: View, onBack: () -> Unit): Any? {
        val dispatcher = view.findOnBackInvokedDispatcher() ?: return null
        val callback = OnBackInvokedCallback { onBack() }
        dispatcher.registerOnBackInvokedCallback(
            OnBackInvokedDispatcher.PRIORITY_OVERLAY,
            callback,
        )
        return callback
    }

    fun unregister(view: View, callback: Any?) {
        if (callback !is OnBackInvokedCallback) return
        view.findOnBackInvokedDispatcher()?.unregisterOnBackInvokedCallback(callback)
    }
}

/**
 * A touch drag is the only thing that can move this platform's drawer, and a
 * drag is also how the list inside it scrolls — so a finger that runs out of
 * list has to take the drawer with it. See [PlayerDrawer].
 */
internal actual val drawerFollowsListScroll: Boolean get() = true

internal actual fun DrawScope.clipShiftedDown(
    left: Float,
    top: Float,
    right: Float,
    bottom: Float,
    dy: Float,
    block: DrawScope.() -> Unit,
) {
    clipRect(left = left, top = top, right = right, bottom = bottom) {
        translate(top = dy) { block() }
    }
}

internal actual fun DrawScope.drawAppleBackdropFrame(
    image: androidx.compose.ui.graphics.ImageBitmap,
    downscale: Float,
    alpha: Float,
    scrim: Float,
) {
    if (alpha <= 0.001f) return
    val bitmap = image.asAndroidBitmap()
    val w = bitmap.width.toFloat()
    val h = bitmap.height.toFloat()
    val shader = android.graphics.BitmapShader(
        bitmap,
        android.graphics.Shader.TileMode.MIRROR,
        android.graphics.Shader.TileMode.MIRROR,
    )
    // matrix4 in onDraw: setScale(f47320W) then preTranslate by the margin.
    shader.setLocalMatrix(
        android.graphics.Matrix().apply {
            setScale(downscale, downscale)
            preTranslate(-(w - w / 1.3f) / 2f, -(h - h / 1.3f) / 2f)
        },
    )
    val keep = 1f - scrim
    val paint = android.graphics.Paint(
        android.graphics.Paint.ANTI_ALIAS_FLAG or
            android.graphics.Paint.FILTER_BITMAP_FLAG or
            android.graphics.Paint.DITHER_FLAG,
    ).apply {
        this.shader = shader
        colorFilter = android.graphics.ColorMatrixColorFilter(
            android.graphics.ColorMatrix().apply { setScale(keep, keep, keep, 1f) },
        )
        this.alpha = (alpha * 255f).toInt().coerceIn(0, 255)
    }
    drawContext.canvas.nativeCanvas.drawRect(0f, 0f, size.width, size.height, paint)
}

actual fun androidx.compose.ui.Modifier.ownsEdgeTouches(): androidx.compose.ui.Modifier =
    if (android.os.Build.VERSION.SDK_INT >= 29) this then EdgeTouches else this

@androidx.annotation.RequiresApi(29)
private data object EdgeTouches : androidx.compose.ui.node.ModifierNodeElement<EdgeTouchesNode>() {
    override fun create() = EdgeTouchesNode()
    override fun update(node: EdgeTouchesNode) = Unit
}

@androidx.annotation.RequiresApi(29)
private class EdgeTouchesNode :
    androidx.compose.ui.Modifier.Node(),
    androidx.compose.ui.node.GlobalPositionAwareModifierNode,
    androidx.compose.ui.node.CompositionLocalConsumerModifierNode {
    private var view: android.view.View? = null
    private var now: android.graphics.Rect? = null
    private var told: android.graphics.Rect? = null
    private val tell = Runnable { if (now != told) tell(now) }

    override fun onGloballyPositioned(coordinates: androidx.compose.ui.layout.LayoutCoordinates) {
        val place = coordinates.findRootCoordinates().localBoundingBoxOf(coordinates)
        val rect = android.graphics.Rect(place.left.roundToInt(), place.top.roundToInt(), place.right.roundToInt(), place.bottom.roundToInt())
        if (rect == now) return
        now = rect
        val host = view ?: currentValueOf(androidx.compose.ui.platform.LocalView).also { view = it }
        host.removeCallbacks(tell)
        host.postDelayed(tell, STANDS_STILL_MS)
    }

    override fun onDetach() {
        view?.removeCallbacks(tell)
        if (told != null) tell(null)
        now = null
        view = null
    }

    private fun tell(rect: android.graphics.Rect?) {
        val host = view ?: return
        val all = host.systemGestureExclusionRects.toMutableList()
        told?.let(all::remove)
        if (rect != null && !rect.isEmpty) all += rect
        host.systemGestureExclusionRects = all
        told = rect
    }

    private companion object {
        const val STANDS_STILL_MS = 100L
    }
}
