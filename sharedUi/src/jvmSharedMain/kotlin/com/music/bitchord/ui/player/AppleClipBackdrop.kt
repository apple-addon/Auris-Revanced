package com.music.bitchord.ui.player

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.music.bitchord.data.TransitionLog
import com.music.bitchord.data.canvas.CanvasArtwork
import com.music.bitchord.ui.graphics.argbPixels
import com.music.bitchord.ui.graphics.imageBitmapOf
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/*
 * What Apple Music 7.1 puts under a *playing* cover.
 *
 * Not the turning copies of [AppleMotionBackdrop]: that view is behind it and
 * fully covered (`view_motion_container.xml`). The bottom of the video itself
 * is read every 42 ms, blurred, scrimmed and laid under the picture as its own
 * reflection, running into one flat colour — the strip's mean — for the
 * controls (`jyf.m16079a`). A dark clip therefore stands on near-black, and a
 * flash in it lights the controls, whatever colours the still cover has.
 *
 * Apple draws the reflection over the video through a curved alpha mask. Here
 * the picture is drawn over the reflection and gives up that same alpha (see
 * [appleClipMask], used by the sleeve), which is the same picture.
 */

/** The strip after the blur and the scrims, and the flat colour under the controls. */
internal class ClipStrip(val image: ImageBitmap, val mean: Int)

internal object AppleClipStrip {
    /**
     * `jyf.m16079a` up to the shaders. [playerWidth], [heroHeight] and
     * [textureBottom] are pixels: the sleeve crops the frame to
     * [playerWidth] x [heroHeight], and Apple's strip is the last eighth of the
     * picture above [textureBottom].
     */
    fun build(frame: ImageBitmap, playerWidth: Float, heroHeight: Float, textureBottom: Float): ClipStrip? {
        if (playerWidth < 1f || heroHeight < 1f || textureBottom < 1f || frame.width < 1 || frame.height < 1) return null
        val made = pixels(frame.argbPixels(), frame.width, frame.height, playerWidth, heroHeight, textureBottom)
        return ClipStrip(imageBitmapOf(made.argb, made.width, made.height), made.mean)
    }

    internal class Pixels(val argb: IntArray, val width: Int, val height: Int, val mean: Int)

    internal fun pixels(
        src: IntArray,
        frameWidth: Int,
        frameHeight: Int,
        playerWidth: Float,
        heroHeight: Float,
        textureBottom: Float,
    ): Pixels {
        // The texture at an eighth across (rounded up to tens) and a sixteenth
        // down, of which the bottom eighth is kept.
        val w = max(ceil(playerWidth / 8f / 10f).toInt() * 10, 2)
        val h = max((max((textureBottom / 16f).roundToInt(), 2) / 8f).toInt(), 2)
        val cover = max(playerWidth / frameWidth, heroHeight / frameHeight)
        val left = (frameWidth - playerWidth / cover) / 2f
        val top = (frameHeight - heroHeight / cover) / 2f
        val pixels = IntArray(w * h)
        for (y in 0 until h) {
            val sy = top + textureBottom * (0.875f + 0.125f * (y + 0.5f) / h) / cover
            for (x in 0 until w) {
                val sx = left + playerWidth * (x + 0.5f) / w / cover
                pixels[y * w + x] = saturate(bilinear(src, frameWidth, frameHeight, sx, sy))
            }
        }
        val blurred = AppleMotionFrames.gaussianBlur(pixels, w, h, AppleMotionFrames.BLUR_RADIUS)
        for (i in blurred.indices) {
            val p = blurred[i]
            blurred[i] = argb(scrim(p shr 16 and 0xFF), scrim(p shr 8 and 0xFF), scrim(p and 0xFF))
        }
        return Pixels(blurred, w, h, flat(blurred, w, h))
    }

    /**
     * The flat colour: Apple resizes the strip to 2 x 2 and averages those
     * four. The Toolkit's `resize` reads 4 x 4 pixels at each of the four
     * points (a cubic, not an average of everything), so this does too.
     */
    internal fun flat(src: IntArray, w: Int, h: Int): Int {
        fun cubic(a: Float, b: Float, c: Float, d: Float, x: Float) =
            b + 0.5f * x * (c - a + x * (2f * a - 5f * b + 4f * c - d + x * (3f * (b - c) + d - a)))
        fun at(shift: Int, ox: Int, oy: Int): Int {
            val fx = (ox + 0.5f) * w / 2f - 0.5f
            val fy = (oy + 0.5f) * h / 2f - 0.5f
            val x0 = floor(fx).toInt()
            val y0 = floor(fy).toInt()
            fun px(x: Int, y: Int) =
                (src[y.coerceIn(0, h - 1) * w + x.coerceIn(0, w - 1)] shr shift and 0xFF).toFloat()
            fun row(y: Int) = cubic(px(x0 - 1, y), px(x0, y), px(x0 + 1, y), px(x0 + 2, y), fx - x0)
            return cubic(row(y0 - 1), row(y0), row(y0 + 1), row(y0 + 2), fy - y0).roundToInt().coerceIn(0, 255)
        }
        fun channel(shift: Int) = ((at(shift, 0, 0) + at(shift, 1, 0) + at(shift, 0, 1) + at(shift, 1, 1)) / 4f).roundToInt()
        return argb(channel(16), channel(8), channel(0))
    }

    /** `player_motion_color_overlay_black_scrim` (0x59, 35 %), then `_white_scrim` (0x0a, 4 %). */
    internal fun scrim(c: Int): Int =
        (c * (255 - 0x59) / 255f * (255 - 0x0a) / 255f + 0x0a).roundToInt().coerceIn(0, 255)

    /** Android's `ColorMatrix.setSaturation(1.4f)`. */
    internal fun saturate(p: Int): Int {
        val r = p shr 16 and 0xFF
        val g = p shr 8 and 0xFF
        val b = p and 0xFF
        val grey = (1f - SATURATION) * (0.213f * r + 0.715f * g + 0.072f * b)
        fun ch(c: Int) = (grey + SATURATION * c).roundToInt().coerceIn(0, 255)
        return argb(ch(r), ch(g), ch(b))
    }

    private fun bilinear(src: IntArray, w: Int, h: Int, x: Float, y: Float): Int {
        val sx = (x - 0.5f).coerceIn(0f, w - 1f)
        val sy = (y - 0.5f).coerceIn(0f, h - 1f)
        val x0 = sx.toInt()
        val y0 = sy.toInt()
        val x1 = min(x0 + 1, w - 1)
        val y1 = min(y0 + 1, h - 1)
        val fx = sx - x0
        val fy = sy - y0
        fun mix(shift: Int): Int {
            fun ch(px: Int, py: Int) = src[py * w + px] shr shift and 0xFF
            val a = ch(x0, y0) * (1 - fx) + ch(x1, y0) * fx
            val b = ch(x0, y1) * (1 - fx) + ch(x1, y1) * fx
            return (a * (1 - fy) + b * fy).roundToInt()
        }
        return argb(mix(16), mix(8), mix(0))
    }

    private fun argb(r: Int, g: Int, b: Int) = (0xFF shl 24) or (r shl 16) or (g shl 8) or b

    private const val SATURATION = 1.4f
}

/** Apple's video is 3:4 across the player; a shorter banner ends sooner. */
internal fun appleClipBottom(playerWidth: Float, heroHeight: Float): Float =
    min(heroHeight, playerWidth * 4f / 3f)

/**
 * What the reflection takes from the picture, as the alpha to erase: a curve
 * that starts [bandPx] above [textureBottom] at the sides, half that in the
 * middle, and is complete at the picture's bottom (`jyf.C6849b`).
 */
internal fun appleClipMask(width: Float, textureBottom: Float, bandPx: Float): Brush {
    val sag = bandPx / 2f
    val inner = width * width / 8f / sag + sag / 2f
    val outer = inner + sag
    return Brush.radialGradient(
        0f to Color.Transparent,
        inner / outer to Color.Transparent,
        1f to Color.Black,
        center = Offset(width / 2f, textureBottom - outer),
        radius = outer,
    )
}

/** `motion_legibility_gradient`: #171717 over the picture, faint at the top, 70 % by the player's bottom. */
internal fun appleClipLegibility(playerHeight: Float): Brush {
    val base = Color(0xFF171717)
    return Brush.verticalGradient(
        0f to base.copy(alpha = 0.7f * 0.2f),
        0.2f to base.copy(alpha = 0f),
        1f to base.copy(alpha = 0.7f),
        startY = 0f,
        endY = playerHeight,
    )
}

/** `player_motion_barrier_margin`: how far up the picture the reflection reaches. */
internal val APPLE_CLIP_BAND = 150.dp

/**
 * Whether [canvas] stands on its own reflection. The full-screen cover always
 * does. The square card does while [cardFollows], the listener's switch for
 * giving it the full-screen cover's colours; off, it keeps the still cover's
 * turning copies, which can put orange under a cover that ends in black.
 */
internal fun clipOwnsBackdrop(canvas: CanvasArtwork?, banner: Boolean, cardFollows: Boolean): Boolean =
    canvas != null && (banner || cardFollows)

/** How often Apple reads the video back. */
internal const val APPLE_CLIP_REFRESH_MS = 42L

/** `ViewSwitcher`'s fade between two songs' containers. */
private const val CLIP_SWITCH_MS = 500

/**
 * The strips on screen. Held by the player so the sleeve can mask itself by
 * [share]; read in draw, never in composition.
 */
@Stable
internal class AppleClipState {
    var current by mutableStateOf<ClipStrip?>(null)
    var previous by mutableStateOf<ClipStrip?>(null)
    val fade = Animatable(1f)

    /**
     * The strip the ink is judged on: the clip's first, held. Followed frame by
     * frame, a light clip near the light/dark line flipped the ink as it played.
     */
    var held by mutableStateOf<ClipStrip?>(null)

    /** Whether any strip has been on screen since the player was made. */
    val shown get() = current != null || previous != null

    /** How far the reflection, rather than the turning cover, is under the picture. */
    fun share(): Float = when {
        current != null -> if (previous != null) 1f else fade.value
        previous != null -> 1f - fade.value
        else -> 0f
    }
}

/**
 * The last strip each clip was seen on, so a player opened again stands on its
 * clip's colours from the first frame. It used to start on the still cover's
 * (orange, or black under a cover that ends in black) and cut to the clip's
 * once the video had a frame, two seconds in.
 */
private val ClipStripMemory = LastUsed<ClipStrip>(24)

/** The [size] values used most recently, by key. */
internal class LastUsed<T : Any>(private val size: Int) {
    private val kept = object : LinkedHashMap<Any, T>(size, 0.75f, true) {
        override fun removeEldestEntry(eldest: Map.Entry<Any, T>) = this.size > this@LastUsed.size
    }

    @Synchronized fun get(key: Any?): T? = key?.let { kept[it] }

    @Synchronized fun put(key: Any, value: T) { kept[key] = value }
}

/** Keeps [state] on the clip's newest frame; null [clipKey] fades it away. */
@Composable
internal fun AppleClipStrips(
    state: AppleClipState,
    clipKey: Any?,
    frames: Flow<ImageBitmap?>,
    /** Stands in until the video has a frame, as Apple's preview frame does. */
    still: ImageBitmap?,
    playerWidth: () -> Float,
    heroHeight: () -> Float,
) {
    val stillNow by rememberUpdatedState(still)
    // A player that opens on its clip has nothing on screen to fade from: faded,
    // the still cover's colours showed through for the first half second.
    val opensOnClip = remember(state) { clipKey != null }
    // Known before the player's first frame, where the clip was seen before.
    remember(state) {
        ClipStripMemory.get(clipKey)?.let {
            state.current = it
            state.held = it
            TransitionLog.note { "clip colour ${TransitionLog.hex(it.mean)} remembered, there from the first frame" }
        }
        true
    }
    LaunchedEffect(state, clipKey, frames.takeIf { clipKey != null }) {
        fun CoroutineScope.switchTo(next: ClipStrip?) {
            val atOnce = opensOnClip && next != null && !state.shown
            TransitionLog.note {
                "clip colour ${state.current?.let { TransitionLog.hex(it.mean) } ?: "none"} > " +
                    "${next?.let { TransitionLog.hex(it.mean) } ?: "none"} " + if (atOnce) "at once" else "fades"
            }
            if (atOnce) {
                state.current = next
                return
            }
            state.previous = state.current ?: state.previous.takeIf { next == null }
            state.current = next
            if (next == null && state.previous == null) return
            launch {
                state.fade.snapTo(0f)
                state.fade.animateTo(1f, tween(CLIP_SWITCH_MS, easing = LinearEasing))
                state.previous = null
            }
        }
        if (clipKey == null) {
            state.held = null
            if (state.current != null || state.previous != null) switchTo(null)
            return@LaunchedEffect
        }
        val known = ClipStripMemory.get(clipKey)
        if (known != null && state.current !== known) {
            switchTo(known)
            state.held = known
        }
        var first = known == null
        var fromVideo = false
        val setting = snapshotFlow { Triple(stillNow, playerWidth(), heroHeight()) }
        combine(frames, setting) { frame, at -> frame to at }.conflate().collect { (frame, at) ->
            val (cover, width, hero) = at
            // The still only stands in until something of the video is known.
            if (frame == null && (known != null || fromVideo)) return@collect
            val source = frame ?: cover ?: return@collect
            val strip = withContext(Dispatchers.Default) {
                AppleClipStrip.build(source, width, hero, appleClipBottom(width, hero))
            } ?: return@collect
            // The video's first frame fades in over what stood in for it.
            val videoStarts = frame != null && !fromVideo
            if (first || videoStarts) {
                TransitionLog.note { "clip colour read from the " + if (frame != null) "video" else "still cover" }
                switchTo(strip)
                state.held = strip
            } else {
                state.current = strip
            }
            if (frame != null) {
                fromVideo = true
                ClipStripMemory.put(clipKey, strip)
            }
            first = false
        }
    }
}

/**
 * The reflection and the flat colour under it. [banner] is how far the picture
 * is out of its square card: the card hides where the reflection would start,
 * so behind a card the flat colour is the whole backdrop.
 */
@Composable
internal fun AppleClipBackdrop(
    state: AppleClipState,
    heroHeight: () -> Float,
    alpha: () -> Float,
    banner: () -> Float,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier.fillMaxSize()) {
        val shown = alpha()
        val hero = heroHeight()
        if (shown <= 0.001f || hero < 1f) return@Canvas
        val bottom = appleClipBottom(size.width, hero)
        val current = state.current
        val reflected = banner().coerceIn(0f, 1f)
        fun draw(strip: ClipStrip, strength: Float) {
            if (reflected < 1f) drawRect(Color(strip.mean), alpha = strength.coerceIn(0f, 1f))
            drawClipStrip(strip, bottom, strength * reflected)
        }
        state.previous?.let { draw(it, if (current != null) shown else shown * (1f - state.fade.value)) }
        current?.let { draw(it, shown * state.fade.value) }
    }
}

internal fun DrawScope.drawClipStrip(strip: ClipStrip, bottom: Float, alpha: Float) {
    if (alpha <= 0.001f) return
    // The strip a quarter wider than the player and as tall as Apple's blur
    // view, hung from the picture's bottom edge both ways: the reflection
    // below it, and above it what shows through the picture's mask.
    val tall = size.height - bottom + APPLE_CLIP_BAND.toPx()
    val dstSize = IntSize((size.width * 1.25f).roundToInt(), tall.roundToInt())
    val left = (-0.125f * size.width).roundToInt()
    val edge = bottom.roundToInt()
    fun half() = drawImage(
        image = strip.image,
        srcOffset = IntOffset.Zero,
        srcSize = IntSize(strip.image.width, strip.image.height),
        dstOffset = IntOffset(left, edge - dstSize.height),
        dstSize = dstSize,
        alpha = alpha,
        filterQuality = FilterQuality.Low,
    )
    half()
    // Above the picture's mask the strip is only seen while the picture is on
    // its way to or from its card, and its own top edge was a hard line across
    // the screen there. It comes out of the flat colour instead.
    val stripTop = (edge - dstSize.height).toFloat()
    val maskTop = bottom - APPLE_CLIP_BAND.toPx()
    if (maskTop > stripTop) {
        drawRect(
            brush = Brush.verticalGradient(
                0f to Color(strip.mean),
                1f to Color(strip.mean).copy(alpha = 0f),
                startY = stripTop,
                endY = maskTop,
            ),
            topLeft = Offset(0f, stripTop),
            size = Size(size.width, maskTop - stripTop),
            alpha = alpha,
        )
    }
    scale(1f, -1f, pivot = Offset(0f, edge.toFloat())) { half() }
    // `motion_color_gradient_overlay`: the mean, solid 40 % of the way down.
    val mean = Color(strip.mean)
    val below = size.height - bottom
    if (below <= 0f) return
    drawRect(
        brush = Brush.verticalGradient(
            0f to mean.copy(alpha = 0f),
            0.7f to mean.copy(alpha = 0.8f),
            0.9f to mean.copy(alpha = 0.95f),
            1f to mean,
            startY = bottom,
            endY = bottom + below * 0.4f,
        ),
        topLeft = Offset(0f, bottom),
        size = Size(size.width, below),
        alpha = alpha,
    )
}
