package com.music.bitchord.ui.player

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.music.bitchord.ui.graphics.argbPixels
import com.music.bitchord.ui.graphics.imageBitmapOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Apple Music's Now Playing background, built the way Apple's Android app
 * builds it (`LyricsBackgroundLayerView` in the Musicify V2 reference):
 *
 * - three copies of the whole cover, each scaled so its side is 1.3x the
 *   longer side of a canvas that is itself 1.3x the screen at 1/[downscale];
 * - each turning on its own clock — one turn in 120 s (backwards), 90 s and
 *   70 s — the second shifted up and left, the third down and swung round
 *   the middle of the screen;
 * - drawn with saturation x2.5, lifted by a 5 % white and blurred at radius
 *   25 (here a three-pass box of the same spread), then stretched back over
 *   the screen with the 1.3x margin cropped off.
 *
 * Apple's 50 % black goes on top as the backdrop's scrim, where the ink can
 * see it — see [FULL_BLUR_SCRIM_ALPHAS].
 *
 * The earlier backdrop was one still, centred copy: on a tall screen that is
 * only the middle third of the cover, so a sleeve with a dark centre (or
 * bright text in it) came out as a black screen with a glow. Three moving
 * copies carry every part of the cover through the screen, as Apple's does.
 */
internal object AppleMotionFrames {
    /** Apple: 24 at >= 420 dpi, 16 below. */
    fun downscaleFor(densityDpi: Float): Float = if (densityDpi >= 420f) 24f else 16f

    /**
     * One frame at [timeMs] for a [width] x [height] pixel surface. Pure CPU
     * work on a canvas of about 60x130 pixels; safe off the main thread.
     */
    fun frame(source: ImageBitmap, width: Int, height: Int, timeMs: Long, downscale: Float): ImageBitmap? {
        if (width <= 0 || height <= 0 || source.width < 1 || source.height < 1) return null
        val w = (width * 1.3f / downscale).roundToInt().coerceAtLeast(4)
        val h = (height * 1.3f / downscale).roundToInt().coerceAtLeast(4)
        val side = (max(w, h) * 1.3f).roundToInt().toFloat()
        val scale = side / source.height
        val baseX = -(side - w) / 2f
        val baseY = -(side - h) / 2f

        val out = ImageBitmap(w, h)
        val canvas = Canvas(out)
        val paint = Paint().apply {
            filterQuality = FilterQuality.Low
            colorFilter = ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(SATURATION) })
        }
        fun turn(periodMs: Long, sign: Float) = sign * 360f * (timeMs % periodMs) / periodMs

        // Android's Matrix is built with post-ops; a Canvas pre-concatenates,
        // so each layer's operations below run in the reverse order.
        fun layer(angle: Float, dx: Float, dy: Float, swing: Float) {
            canvas.save()
            if (swing != 0f) {
                canvas.translate(w / 2f, h / 2f)
                canvas.rotate(swing)
                canvas.translate(-w / 2f, -h / 2f)
            }
            canvas.translate(baseX + dx, baseY + dy)
            canvas.translate(side / 2f, side / 2f)
            canvas.rotate(angle)
            canvas.translate(-side / 2f, -side / 2f)
            canvas.scale(scale, scale)
            canvas.drawImage(source, Offset.Zero, paint)
            canvas.restore()
        }
        layer(turn(120_000L, -1f), 0f, 0f, 0f)
        layer(turn(90_000L, 1f), -0.95f * w, -0.7f * h, 0f)
        val third = turn(70_000L, 1f)
        layer(third, -0.5f * w, 0.7f * h, third)

        val pixels = out.argbPixels()
        lift(pixels)
        val blurred = boxBlur3(pixels, w, h, BLUR_BOX_RADIUS)
        return imageBitmapOf(blurred, w, h)
    }

    /** Apple's 5 % white, folded under the black scrim drawn later. */
    private fun lift(pixels: IntArray) {
        val keep = 1f - WHITE_LIFT
        val add = 255f * WHITE_LIFT
        for (i in pixels.indices) {
            val p = pixels[i]
            val r = ((p shr 16 and 0xFF) * keep + add).toInt()
            val g = ((p shr 8 and 0xFF) * keep + add).toInt()
            val b = ((p and 0xFF) * keep + add).toInt()
            pixels[i] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
        }
    }

    private fun boxBlur3(input: IntArray, w: Int, h: Int, radius: Int): IntArray {
        var a = input
        var b = IntArray(a.size)
        repeat(3) {
            pass(a, b, w, h, radius, horizontal = true)
            pass(b, a, w, h, radius, horizontal = false)
        }
        return a
    }

    private fun pass(src: IntArray, dst: IntArray, w: Int, h: Int, radius: Int, horizontal: Boolean) {
        val major = if (horizontal) w else h
        val minor = if (horizontal) h else w
        val window = radius * 2 + 1
        for (fixed in 0 until minor) {
            fun at(i: Int): Int {
                val p = i.coerceIn(0, major - 1)
                return if (horizontal) src[fixed * w + p] else src[p * w + fixed]
            }
            var r = 0
            var g = 0
            var bl = 0
            for (o in -radius..radius) {
                val c = at(o)
                r += c shr 16 and 0xFF; g += c shr 8 and 0xFF; bl += c and 0xFF
            }
            for (m in 0 until major) {
                val idx = if (horizontal) fixed * w + m else m * w + fixed
                dst[idx] = (0xFF shl 24) or ((r / window) shl 16) or ((g / window) shl 8) or (bl / window)
                val out = at(m - radius)
                val inn = at(m + radius + 1)
                r += (inn shr 16 and 0xFF) - (out shr 16 and 0xFF)
                g += (inn shr 8 and 0xFF) - (out shr 8 and 0xFF)
                bl += (inn and 0xFF) - (out and 0xFF)
            }
        }
    }

    private const val SATURATION = 2.5f
    // Apple's white scrim is 5 % over its 50 % black; under our black it is
    // doubled to land at the same lift.
    private const val WHITE_LIFT = 0.10f
    // Toolkit radius 25 is a Gaussian of sigma ~10.6; three box passes of
    // radius 10 have the same spread (variance r(r+1) = 110).
    private const val BLUR_BOX_RADIUS = 10
}

/** How often a new frame is made while the copies turn: ~30 a second. */
private const val FRAME_GAP_MS = 33L

/**
 * Draws [source] as Apple's turning backdrop. Still at its first frame when
 * the user has asked for reduced motion, and paused whenever the app is not
 * in the foreground; the player panel is only composed while it is open, so
 * a closed player costs nothing.
 */
@Composable
internal fun AppleMotionBackdrop(
    source: ImageBitmap,
    modifier: Modifier = Modifier,
    alpha: () -> Float = { 1f },
) {
    val reduceAnimation by PlayerSettings.reduceAnimation.collectAsStateWithLifecycle()
    val densityDpi = LocalDensity.current.density * 160f
    val downscale = AppleMotionFrames.downscaleFor(densityDpi)
    var size by remember { mutableStateOf(IntSize.Zero) }
    var frame by remember(source) { mutableStateOf<ImageBitmap?>(null) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    // The copies' clock: runs only while frames are being made, so the
    // picture resumes where it paused.
    val clock = remember(source) { longArrayOf(0L) }

    LaunchedEffect(source, size, reduceAnimation, downscale) {
        if (size == IntSize.Zero) return@LaunchedEffect
        frame = withContext(Dispatchers.Default) {
            AppleMotionFrames.frame(source, size.width, size.height, clock[0], downscale)
        }
        if (reduceAnimation) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) {
                val started = System.nanoTime()
                val t = clock[0]
                frame = withContext(Dispatchers.Default) {
                    AppleMotionFrames.frame(source, size.width, size.height, t, downscale)
                } ?: frame
                delay(FRAME_GAP_MS)
                clock[0] += (System.nanoTime() - started) / 1_000_000L
            }
        }
    }

    Canvas(modifier.fillMaxSize().onSizeChanged { size = it }) {
        val image = frame ?: return@Canvas
        val dstW = (image.width * downscale).roundToInt()
        val dstH = (image.height * downscale).roundToInt()
        drawImage(
            image = image,
            srcOffset = IntOffset.Zero,
            srcSize = IntSize(image.width, image.height),
            dstOffset = IntOffset(((this.size.width - dstW) / 2f).roundToInt(), ((this.size.height - dstH) / 2f).roundToInt()),
            dstSize = IntSize(dstW, dstH),
            alpha = alpha(),
            filterQuality = FilterQuality.Low,
        )
    }
}
