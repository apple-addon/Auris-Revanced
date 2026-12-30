package com.music.bitchord.ui.components

import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.PixelCopy
import android.view.SurfaceView
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameMillis
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.music.bitchord.ui.motion.MotionSpec
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import java.lang.ref.WeakReference
import kotlin.math.roundToInt

/**
 * A video changes its size between two windows, each with a surface of its own: the page behind showed through while one was
 * gone and the other not there yet (S24, 2026-12-30). Now the picture it had is kept, travels to its new place there, and the
 * first window stays until the second one stands.
 */
internal object VideoHandOver {
    class Still(val picture: ImageBitmap, val from: Rect)

    /** The surface the video is on. */
    var surface: WeakReference<SurfaceView>? = null

    /** The picture on its way; null when nothing is. */
    var still by mutableStateOf<Still?>(null)

    /** The new window is drawn: the old one can go. */
    var stands by mutableStateOf(false)

    private val main = Handler(Looper.getMainLooper())
    private var under = false

    /** Keeps the picture there is now and does [then], at once when there is none to be had. */
    fun away(then: () -> Unit) {
        if (under) return
        val view = surface?.get()
        if (view == null || view.width < 8 || view.height < 8 || !view.isAttachedToWindow || !view.holder.surface.isValid) {
            still = null
            stands = false
            then()
            return
        }
        under = true
        // Half the size is plenty for a picture that moves for a quarter of a second.
        val scale = (720f / view.width).coerceAtMost(1f)
        val bitmap = Bitmap.createBitmap((view.width * scale).roundToInt(), (view.height * scale).roundToInt(), Bitmap.Config.ARGB_8888)
        val at = IntArray(2).also(view::getLocationInWindow)
        val from = Rect(Offset(at[0].toFloat(), at[1].toFloat()), Size(view.width.toFloat(), view.height.toFloat()))
        fun go(got: Boolean) {
            if (!under) return
            under = false
            still = if (got) Still(bitmap.asImageBitmap(), from) else null
            stands = false
            then()
        }
        try {
            PixelCopy.request(view, bitmap, { go(it == PixelCopy.SUCCESS) }, main)
        } catch (_: IllegalArgumentException) {
            go(false)
        }
        main.postDelayed({ go(false) }, LONGEST_LOOK_MS)
    }

    private const val LONGEST_LOOK_MS = 80L
}

/** Whether a window of the player is to be there: also a moment after its turn, until the next one is drawn over it. */
@Composable
internal fun lingers(here: Boolean): Boolean {
    var stays by remember { mutableStateOf(here) }
    LaunchedEffect(here) {
        if (here) {
            stays = true
        } else if (stays) {
            withTimeoutOrNull(LONGEST_STAY_MS) { snapshotFlow { VideoHandOver.stands }.first { it } }
            stays = false
        }
    }
    return here || stays
}

private const val LONGEST_STAY_MS = 400L

/** 0 while the picture sets out, 1 in its place; 1 from the start when none is on its way. */
@Composable
internal fun rememberStillTrip(): Animatable<Float, *> {
    val mode = com.music.bitchord.ui.motion.rememberMotionMode()
    val still = remember { VideoHandOver.still }
    val trip = remember { Animatable(if (still == null) 1f else 0f) }
    LaunchedEffect(Unit) {
        // Its first picture is drawn, and only then the other window goes.
        repeat(2) { withFrameNanos { } }
        VideoHandOver.stands = true
        if (still == null) return@LaunchedEffect
        trip.animateTo(1f, com.music.bitchord.ui.motion.frameSafe(MotionSpec.spring(mode, 420f, 1f, 0.001f)))
        // The new surface has had time for its first picture; the kept one lies over it until then.
        kotlinx.coroutines.delay(SURFACE_READY_MS)
        if (VideoHandOver.still === still) VideoHandOver.still = null
    }
    return trip
}

private const val SURFACE_READY_MS = 120L

/** The kept picture between its old place and [to], over the surface, which has nothing to show yet. */
@Composable
internal fun StillPicture(trip: () -> Float, to: () -> Rect?) {
    val still = remember { VideoHandOver.still } ?: return
    if (VideoHandOver.still !== still) return
    Canvas(Modifier.fillMaxSize()) {
        val end = to() ?: still.from
        val t = trip()
        drawRect(Color.Black, end.topLeft - Offset(1f, 1f), Size(end.width + 2f, end.height + 2f))
        val now = androidx.compose.ui.geometry.lerp(still.from, end, t)
        drawImage(
            still.picture,
            dstOffset = IntOffset(now.left.roundToInt(), now.top.roundToInt()),
            dstSize = IntSize(now.width.roundToInt().coerceAtLeast(1), now.height.roundToInt().coerceAtLeast(1)),
        )
    }
}

/**
 * The ring of a video that loads. It goes by the clock and not by when it was put there: asking, opening and filling up each had
 * a ring of its own, and every change of one began anew.
 */
@Composable
internal fun VideoRing(modifier: Modifier = Modifier) {
    var now by remember { mutableLongStateOf(SystemClock.uptimeMillis()) }
    LaunchedEffect(Unit) { while (true) withFrameMillis { now = SystemClock.uptimeMillis() } }
    val seen = remember { Animatable(if (SystemClock.uptimeMillis() - VideoRings.last < 400L) 1f else 0f) }
    LaunchedEffect(Unit) { if (seen.value < 1f) seen.animateTo(1f, tween(180, delayMillis = 120)) }
    Canvas(modifier.size(44.dp)) {
        VideoRings.last = now
        val stroke = 3.dp.toPx()
        drawArc(
            color = Color.White,
            startAngle = (now % TURN_MS) * 360f / TURN_MS - 90f,
            sweepAngle = 100f,
            useCenter = false,
            topLeft = Offset(stroke / 2f, stroke / 2f),
            size = Size(size.width - stroke, size.height - stroke),
            alpha = seen.value,
            style = Stroke(stroke, cap = StrokeCap.Round),
        )
    }
}

private object VideoRings {
    /** When one was last on the screen. */
    var last = 0L
}

private const val TURN_MS = 900L
