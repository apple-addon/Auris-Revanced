package com.music.bitchord.ui.player

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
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
import androidx.compose.ui.unit.IntSize
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.music.bitchord.ui.graphics.argbPixels
import com.music.bitchord.ui.graphics.imageBitmapOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.max
import kotlin.math.min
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
    /**
     * Apple's `setReducedEffects`: the player itself (and its queue) runs
     * "reduced" — 72 at >= 420 dpi, 48 below, saturation x3.5. Only the
     * lyrics view runs the fine one — 24 / 16, x2.5. The coarse canvas is
     * what makes the main player one smooth wash of the cover's colour
     * rather than a map of its light and dark parts.
     */
    fun downscaleFor(densityDpi: Float, lyrics: Boolean = false): Float = when {
        lyrics -> if (densityDpi >= 420f) 24f else 16f
        else -> if (densityDpi >= 420f) 72f else 48f
    }

    fun saturationFor(lyrics: Boolean): Float = if (lyrics) 2.5f else 3.5f

    /**
     * One frame at [timeMs] for a [width] x [height] pixel surface. Pure CPU
     * work on a canvas of about 60x130 pixels; safe off the main thread.
     */
    fun frame(
        source: ImageBitmap,
        width: Int,
        height: Int,
        timeMs: Long,
        downscale: Float,
        saturation: Float = 3.5f,
        mesh: FloatArray? = null,
        /**
         * True: Apple's two scrims are painted into the pixels before the
         * blur, exactly as `m17252a` does — what the screen shows. False:
         * the 50 % black is left out for a later layer (the still frame the
         * ink judges against, which adds it itself).
         */
        scrimBaked: Boolean = false,
        /** Light mode's scrims, black 30 % and white 10 %, for night's 50 % and 5 %. */
        day: Boolean = false,
    ): ImageBitmap? {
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
            colorFilter = ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(saturation) })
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

        var pixels = out.argbPixels()
        if (mesh != null) pixels = warp(pixels, w, h, mesh)
        lift(pixels, scrimBaked, day)
        val blurred = gaussianBlur(pixels, w, h, BLUR_RADIUS)
        return imageBitmapOf(blurred, w, h)
    }

    /**
     * Apple's still backdrop for a phone too slow to turn the copies
     * (`EnumC13888v0` M1..M5): a 6x6 vertex grid in 0..1 units, row by row,
     * that `drawBitmapMesh(bitmap, 5, 5, ...)` stretches the canvas over.
     */
    val stillMeshes: List<FloatArray> = listOf(
        floatArrayOf(0.0f, 0.0f, 0.2f, 0.0f, 0.4f, 0.0f, 0.6f, 0.0f, 0.8f, 0.0f, 1.0f, 0.0f, 0.0f, 0.2f, -0.0933f, 0.4f, 0.4f, 0.2f, 0.6f, 0.2f, 0.3653f, 0.1335f, 1.0f, 0.2f, 0.0f, 0.4f, 0.4232f, 0.359f, 0.3429f, 0.5349f, 0.6f, 0.4f, 0.832f, 0.4148f, 1.0f, 0.4f, 0.0f, 0.6f, 0.2f, 0.6f, 0.2293f, 0.7775f, 0.7829f, 0.5595f, 0.6514f, 0.7302f, 1.0f, 0.6f, 0.0f, 0.8f, 0.2f, 0.8f, 0.28f, 0.9195f, 0.4773f, 0.8f, 0.8f, 0.8f, 1.0f, 0.8f, 0.0f, 1.0f, 0.6514f, 1.1073f, 0.4f, 1.0f, 1.0f, 1.0317f, 1.0f, 1.1302f, 1.0f, 1.0f),
        floatArrayOf(0.0f, 0.0f, 0.2f, 0.0f, 0.4f, 0.0f, 0.6f, 0.0f, 0.8f, 0.0f, 1.0f, 0.0f, 0.0f, 0.2f, 0.3265f, 0.3839f, 0.4f, 0.2f, 0.462f, 0.3424f, 0.683f, 0.2797f, 1.0f, 0.2f, 0.0f, 0.4f, 0.2f, 0.4f, 0.4f, 0.4f, 0.6f, 0.4903f, 0.6574f, 0.4903f, 1.1357f, 0.4f, -0.1173f, 0.4597f, 0.3771f, 0.4384f, 0.6415f, 0.5947f, 0.8254f, 0.6935f, 0.9334f, 0.5862f, 1.0f, 0.6f, -0.0437f, 0.6533f, 0.2f, 0.6618f, 0.683f, 0.7362f, 0.8139f, 0.833f, 0.9104f, 0.8085f, 1.0f, 0.8f, 0.0f, 1.0f, 0.2f, 1.0f, 0.4f, 1.0f, 0.6f, 1.0f, 0.8f, 1.0f, 1.0f, 1.0f),
        floatArrayOf(0.0f, 0.0f, 0.2f, 0.0f, 0.4f, 0.0f, 0.7465f, -0.0935f, 0.9702f, -0.0872f, 1.5935f, -0.0308f, -0.1675f, 0.2878f, 0.7185f, 0.3087f, 0.5952f, 0.0728f, 0.7823f, 0.0815f, 0.9318f, 0.301f, 1.1369f, 0.3756f, 0.0f, 0.4f, 0.3295f, 0.4607f, 0.7823f, 0.3087f, 0.7465f, 0.365f, 0.9514f, 0.4305f, 1.1514f, 0.4424f, 0.0f, 0.6f, 0.2f, 0.6f, 0.3295f, 0.4424f, 0.5703f, 0.5f, 0.7887f, 0.4847f, 1.0f, 0.6f, 0.0f, 0.8f, 0.2414f, 0.7926f, 0.0418f, 0.7303f, 0.5952f, 0.4688f, 0.9433f, 0.6929f, 1.0f, 0.8f, 0.0f, 1.0f, 0.2f, 1.0f, 0.4f, 1.0f, 0.6f, 1.0f, 0.8f, 1.0f, 1.0f, 1.0f),
        floatArrayOf(-0.1739f, -0.0461f, 0.0712f, -0.0699f, 0.4773f, -0.0551f, 0.5871f, -0.0342f, 0.8f, 0.0f, 1.0f, 0.0f, -0.1192f, 0.0943f, 0.1034f, 0.0661f, 0.3712f, 0.1801f, 0.6161f, 0.2997f, 0.8f, 0.2f, 1.0f, 0.2f, -0.2158f, 0.2997f, 0.1034f, 0.1515f, 0.3712f, 0.2244f, 0.6676f, 0.3435f, 0.8f, 0.3911f, 1.2928f, 0.4824f, 0.0f, 0.6f, 0.4225f, 0.5539f, 0.8283f, 0.5345f, 0.6676f, 0.4601f, 0.9739f, 0.4542f, 1.4767f, 0.5345f, 0.0f, 0.8f, 0.2f, 0.8f, 0.6512f, 0.8179f, 0.6f, 0.8f, 1.2928f, 0.7271f, 1.6892f, 0.9235f, 0.0f, 1.0f, 0.2f, 1.0f, 0.4f, 1.0f, 0.6f, 1.0f, 0.8f, 1.0f, 1.0f, 1.0f),
        floatArrayOf(-0.2351f, -0.0967f, 0.2135f, -0.1414f, 0.9221f, -0.0908f, 0.9221f, -0.0685f, 1.3027f, 0.0253f, 1.2351f, 0.1786f, -0.3768f, 0.1851f, 0.2f, 0.2f, 0.6615f, 0.3146f, 0.9543f, 0.0f, 0.6969f, 0.1911f, 1.0f, 0.2f, 0.0f, 0.4f, 0.2f, 0.4f, 0.0776f, 0.2318f, 0.6f, 0.4f, 0.6615f, 0.3851f, 1.0f, 0.4f, 0.0f, 0.6f, 0.1291f, 0.6f, 0.4f, 0.6f, 0.4f, 0.4304f, 0.4264f, 0.5792f, 1.2029f, 0.8188f, -0.1192f, 1.0f, 0.6f, 0.8f, 0.4264f, 0.8104f, 0.6f, 0.8f, 0.8f, 0.8f, 1.0f, 0.8f, 0.0f, 1.0f, 0.0776f, 1.0283f, 0.4f, 1.0f, 0.6f, 1.0f, 0.8f, 1.0f, 1.1868f, 1.0283f),
    )

    /**
     * `drawBitmapMesh` on the CPU: each cell of the uniform 5x5 texture grid
     * is two triangles mapped affinely onto [mesh]'s displaced vertices, as
     * Skia draws them. Apple draws the mesh over the canvas it reads, so a
     * pixel no triangle covers keeps what was there.
     */
    private fun warp(src: IntArray, w: Int, h: Int, mesh: FloatArray): IntArray {
        val out = src.copyOf()
        val cols = 5
        fun vx(r: Int, c: Int) = mesh[(r * (cols + 1) + c) * 2] * w
        fun vy(r: Int, c: Int) = mesh[(r * (cols + 1) + c) * 2 + 1] * h
        fun tx(c: Int) = c * w / cols.toFloat()
        fun ty(r: Int) = r * h / cols.toFloat()
        fun sample(x: Float, y: Float): Int {
            val sx = (x - 0.5f).coerceIn(0f, w - 1f)
            val sy = (y - 0.5f).coerceIn(0f, h - 1f)
            val x0 = sx.toInt(); val y0 = sy.toInt()
            val x1 = min(x0 + 1, w - 1); val y1 = min(y0 + 1, h - 1)
            val fx = sx - x0; val fy = sy - y0
            fun ch(p: Int, s: Int) = (p shr s) and 0xFF
            fun mix(s: Int): Int {
                val a = ch(src[y0 * w + x0], s) * (1 - fx) + ch(src[y0 * w + x1], s) * fx
                val b = ch(src[y1 * w + x0], s) * (1 - fx) + ch(src[y1 * w + x1], s) * fx
                return (a * (1 - fy) + b * fy).roundToInt().coerceIn(0, 255)
            }
            return (0xFF shl 24) or (mix(16) shl 16) or (mix(8) shl 8) or mix(0)
        }
        // One triangle: screen (ax..cy), texture (au..cv).
        fun triangle(
            ax: Float, ay: Float, bx: Float, by: Float, cx: Float, cy: Float,
            au: Float, av: Float, bu: Float, bv: Float, cu: Float, cv: Float,
        ) {
            val det = (by - cy) * (ax - cx) + (cx - bx) * (ay - cy)
            if (kotlin.math.abs(det) < 1e-6f) return
            val minX = kotlin.math.floor(minOf(ax, bx, cx)).toInt().coerceAtLeast(0)
            val maxX = kotlin.math.ceil(maxOf(ax, bx, cx)).toInt().coerceAtMost(w - 1)
            val minY = kotlin.math.floor(minOf(ay, by, cy)).toInt().coerceAtLeast(0)
            val maxY = kotlin.math.ceil(maxOf(ay, by, cy)).toInt().coerceAtMost(h - 1)
            for (y in minY..maxY) {
                val py = y + 0.5f
                for (x in minX..maxX) {
                    val px = x + 0.5f
                    val l1 = ((by - cy) * (px - cx) + (cx - bx) * (py - cy)) / det
                    val l2 = ((cy - ay) * (px - cx) + (ax - cx) * (py - cy)) / det
                    val l3 = 1f - l1 - l2
                    if (l1 < -1e-4f || l2 < -1e-4f || l3 < -1e-4f) continue
                    out[y * w + x] = sample(l1 * au + l2 * bu + l3 * cu, l1 * av + l2 * bv + l3 * cv)
                }
            }
        }
        for (r in 0 until cols) {
            for (c in 0 until cols) {
                triangle(
                    vx(r, c), vy(r, c), vx(r, c + 1), vy(r, c + 1), vx(r + 1, c), vy(r + 1, c),
                    tx(c), ty(r), tx(c + 1), ty(r), tx(c), ty(r + 1),
                )
                triangle(
                    vx(r, c + 1), vy(r, c + 1), vx(r + 1, c + 1), vy(r + 1, c + 1), vx(r + 1, c), vy(r + 1, c),
                    tx(c + 1), ty(r), tx(c + 1), ty(r + 1), tx(c), ty(r + 1),
                )
            }
        }
        return out
    }

    /**
     * Apple paints 50 % black and then 5 % white over the copies before the
     * blur: c * 0.5 * 0.95 + 0.05 * 255. The black is uniform, so it is
     * drawn after the blur as the backdrop's scrim (the same result, and the
     * ink can see it); what stays here is that pixel divided by the black:
     * c * 0.95 + 0.10 * 255.
     */
    internal fun lift(pixels: IntArray, scrimBaked: Boolean, day: Boolean = false) {
        // black_alpha_50 is 0x80 and white_alpha_5 is 0x0d: c * 127/255,
        // then * 242/255 + 13. Never above 134, so nothing can overflow.
        // Left unbaked, the same with the black divided out — which can pass
        // 255 and must be clamped: unclamped, a channel above 241 spilled
        // into its neighbour's bits and bright reds came out dark, which is
        // what turned Apple's orange-pink into cream and green.
        // By day they are black_alpha_30, 0x4d, and white_alpha_10, 0x1a.
        val black = if (day) 178f / 255f else 127f / 255f
        val white = if (day) 26f else 13f
        val keep = (if (scrimBaked) black else 1f) * (255f - white) / 255f
        val add = if (scrimBaked) white else if (day) white / black else 26f
        for (i in pixels.indices) {
            val p = pixels[i]
            val r = ((p shr 16 and 0xFF) * keep + add).roundToInt().coerceAtMost(255)
            val g = ((p shr 8 and 0xFF) * keep + add).roundToInt().coerceAtMost(255)
            val b = ((p and 0xFF) * keep + add).roundToInt().coerceAtMost(255)
            pixels[i] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
        }
    }

    /**
     * The Gaussian of Android's RenderScript Toolkit `blur(bitmap, 25)`:
     * sigma = 0.4 * radius + 0.6, 2 * radius + 1 taps, edges clamped, run
     * horizontally then vertically.
     */
    internal fun gaussianBlur(input: IntArray, w: Int, h: Int, radius: Int): IntArray {
        val sigma = 0.4f * radius + 0.6f
        val weights = FloatArray(radius * 2 + 1)
        var sum = 0f
        for (i in -radius..radius) {
            val v = kotlin.math.exp(-(i * i) / (2f * sigma * sigma))
            weights[i + radius] = v
            sum += v
        }
        for (i in weights.indices) weights[i] /= sum
        val mid = IntArray(input.size)
        val out = IntArray(input.size)
        convolve(input, mid, w, h, radius, weights, horizontal = true)
        convolve(mid, out, w, h, radius, weights, horizontal = false)
        return out
    }

    private fun convolve(
        src: IntArray,
        dst: IntArray,
        w: Int,
        h: Int,
        radius: Int,
        weights: FloatArray,
        horizontal: Boolean,
    ) {
        for (y in 0 until h) {
            for (x in 0 until w) {
                var r = 0f
                var g = 0f
                var b = 0f
                for (o in -radius..radius) {
                    val c = if (horizontal) {
                        src[y * w + (x + o).coerceIn(0, w - 1)]
                    } else {
                        src[(y + o).coerceIn(0, h - 1) * w + x]
                    }
                    val k = weights[o + radius]
                    r += (c shr 16 and 0xFF) * k
                    g += (c shr 8 and 0xFF) * k
                    b += (c and 0xFF) * k
                }
                dst[y * w + x] = (0xFF shl 24) or
                    (r.roundToInt().coerceIn(0, 255) shl 16) or
                    (g.roundToInt().coerceIn(0, 255) shl 8) or
                    b.roundToInt().coerceIn(0, 255)
            }
        }
    }

    internal const val BLUR_RADIUS = 25
}

/** How often a new frame is made while the copies turn: Apple's 42 ms. */
private const val FRAME_GAP_MS = 42L
private const val SLOW_FRAME_MS = 15L
private const val SLOW_FRAMES = 3
/** Frames built before the slow-frame rule starts counting (JIT warm-up). */
private const val WARMUP_FRAMES = 30

/** Apple's fade between two backdrops: a new song's, and the player's and the lyrics' versions of one. */
private val BACKDROP_FADE = tween<Float>(1000, easing = CubicBezierEasing(0f, 0f, 0.3f, 1f))

/** A built frame and the scale it was built at: drawn at another one it is a different picture. */
private class BackdropFrame(val image: ImageBitmap, val downscale: Float)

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
    lyrics: Boolean = false,
    /** Nothing turns while a playing cover's own backdrop hides this one. */
    covered: () -> Boolean = { false },
) {
    val reduceAnimation by PlayerSettings.reduceAnimation.collectAsStateWithLifecycle()
    val day = appleBackdropIsDay()
    val densityDpi = LocalDensity.current.density * 160f
    var size by remember { mutableStateOf(IntSize.Zero) }
    // Apple's song change: the old picture stays put and the new one fades
    // in over it for 1 s on (0, 0, 0.3, 1).
    val shown = remember { arrayOfNulls<BackdropFrame>(1) }
    var previous by remember { mutableStateOf<BackdropFrame?>(null) }
    // The player's coarse version and the lyrics' fine one. Opening the lyrics
    // fades the second in over the first, and closing them fades it out; both
    // keep turning meanwhile, so it can be reversed half way without a step.
    var plainFrame by remember(source) { mutableStateOf<BackdropFrame?>(null) }
    var lyricsFrame by remember(source) { mutableStateOf<BackdropFrame?>(null) }
    val lyricsShare = remember { Animatable(if (lyrics) 1f else 0f) }
    val ready = plainFrame != null || lyricsFrame != null
    val fadeIn = remember { Animatable(1f) }
    LaunchedEffect(source) {
        val last = shown[0]
        if (last != null) {
            previous = last
            fadeIn.snapTo(0f)
        }
    }
    LaunchedEffect(source, ready) {
        if (ready && fadeIn.value < 1f) {
            fadeIn.animateTo(1f, BACKDROP_FADE)
            previous = null
        }
    }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    // The copies' clock: runs only while frames are being made, so the
    // picture resumes where it paused.
    val clock = remember(source) { longArrayOf(0L) }
    // Set once this phone proved too slow for the turning copies; this song
    // then stays on its still mesh frame, as Apple's does.
    val still = remember(source) { booleanArrayOf(false) }
    val stillMesh = remember(source) { AppleMotionFrames.stillMeshes.random() }

    LaunchedEffect(source, size, reduceAnimation, densityDpi, lyrics, day) {
        if (size == IntSize.Zero) return@LaunchedEffect

        /** Builds and shows one version, and says how long the build alone took. */
        suspend fun build(forLyrics: Boolean, timeMs: Long, mesh: FloatArray? = null): Long {
            val downscale = AppleMotionFrames.downscaleFor(densityDpi, forLyrics)
            // Timed inside the worker, around the build alone — Apple's
            // jCurrentTimeMillis brackets only the bitmap work in onDraw,
            // not a thread hop or a recomposition.
            var took = 0L
            val image = withContext(Dispatchers.Default) {
                val begin = System.nanoTime()
                AppleMotionFrames.frame(
                    source, size.width, size.height, timeMs, downscale,
                    AppleMotionFrames.saturationFor(forLyrics), mesh, scrimBaked = true, day = day,
                ).also { took = (System.nanoTime() - begin) / 1_000_000L }
            }
            if (image != null) {
                val built = BackdropFrame(image, downscale)
                if (forLyrics) lyricsFrame = built else plainFrame = built
            }
            return took
        }

        if (still[0]) build(lyrics, 0L, stillMesh) else build(lyrics, clock[0])
        // Only now: the version being faded to has to be there, and be of this moment.
        val goal = if (lyrics) 1f else 0f
        if (lyricsShare.value != goal) launch { lyricsShare.animateTo(goal, BACKDROP_FADE) }
        if (reduceAnimation || still[0]) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            var slow = 0
            var made = 0
            while (!still[0]) {
                if (covered()) {
                    delay(FRAME_GAP_MS * 4)
                    continue
                }
                val started = System.nanoTime()
                val t = clock[0]
                val buildMs = build(lyrics, t)
                // The version on its way out turns along until it is gone.
                if (lyricsShare.isRunning) build(!lyrics, t)
                made++
                // Apple's rule: more than 3 frames in a row over 15 ms and
                // the copies stop, and one still frame is warped through a
                // random mesh instead (LyricsBackgroundLayerView, f47317T).
                // Apple's frames are native code; ours are JIT-compiled, so
                // the first frames, run interpreted, are not held against
                // the phone — counting them froze a fast phone on a warped
                // still the moment the player opened.
                slow = if (made > WARMUP_FRAMES && buildMs > SLOW_FRAME_MS) slow + 1 else 0
                if (slow > SLOW_FRAMES) {
                    println("AppleMotionBackdrop: frames over ${SLOW_FRAME_MS}ms, holding a still frame")
                    still[0] = true
                    build(lyrics, 0L, stillMesh)
                    return@repeatOnLifecycle
                }
                delay(FRAME_GAP_MS)
                // Apple starts the turn once the song's fade-in is over.
                if (fadeIn.value >= 1f) clock[0] += (System.nanoTime() - started) / 1_000_000L
            }
        }
    }

    Canvas(modifier.fillMaxSize().onSizeChanged { size = it }) {
        val base = alpha()
        val share = lyricsShare.value
        val fine = lyricsFrame.takeIf { share > 0f || plainFrame == null }
        val coarse = plainFrame.takeIf { share < 1f || lyricsFrame == null }
        // Until this song's first frame exists, the last one stays up.
        val under = previous ?: if (fine == null && coarse == null) shown[0] else null
        under?.let { drawAppleBackdropFrame(it.image, it.downscale, base, 0f) }
        val fade = base * fadeIn.value
        coarse?.let { drawAppleBackdropFrame(it.image, it.downscale, fade, 0f) }
        fine?.let { drawAppleBackdropFrame(it.image, it.downscale, if (coarse != null) fade * share else fade, 0f) }
        (if (share >= 0.5f) fine ?: coarse else coarse ?: fine)?.let { shown[0] = it }
    }
}
