package com.music.bitchord.ui.components

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.SweepGradient
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.core.content.res.ResourcesCompat
import com.music.bitchord.R
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/**
 * The covers Apple makes for a listener's playlist: a drawing in four shades of the present cover's colours and
 * the playlist's name on it. Taken over one to one from Musicify v3 (its `c35`), in its 540 units; the ninth of
 * them, which moves, is left out.
 */
internal object PlaylistCovers {
    private const val SIDE = 540f

    /** Of the name on each design: black on the light ones. */
    private val inks = listOf(Color.BLACK, Color.WHITE, Color.BLACK, Color.WHITE, Color.BLACK, Color.WHITE, Color.BLACK, Color.WHITE)
    val count: Int get() = inks.size

    /** Apple's own four where there is no cover to take colours from. */
    private val plain = intArrayOf(0xFFF5F5F5.toInt(), 0xFFFF33BF.toInt(), 0xFFFA233B.toInt(), 0xFF990006.toInt())

    /**
     * Four shades, light to dark, in the hues of [from]; greys for a cover without colour. Musicify's own rule:
     * what counts as a colour, and the strength and light each of the four gets.
     */
    fun shades(from: List<Int>): IntArray {
        if (from.size < 4) return plain
        val colours = from.take(4).map { FloatArray(3).apply { Color.colorToHSV(it, this) } }
        val colourful = colours.any { (_, s, v) -> s > 0.03f && (s > 0.1f || v > 0.25f && v < 0.75f) && v > 0.06f }
        if (!colourful) return intArrayOf(grey(0.93f), grey(0.73f), grey(0.23f), grey(0.07f))
        val made = listOf(0.35f to 0.95f, 0.75f to 1f, 1f to 0.7f, 1f to 0.25f)
        return colours.sortedByDescending { it[2] }
            .mapIndexed { i, hsv -> Color.HSVToColor(floatArrayOf(hsv[0], made[i].first, made[i].second)) }
            .toIntArray()
    }

    private fun grey(light: Float) = Color.HSVToColor(floatArrayOf(0f, 0f, light))

    /** Design [which], [px] on a side, with [title] on it. */
    fun draw(context: Context, which: Int, c: IntArray, title: String, px: Int): Bitmap {
        val picture = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(picture)
        canvas.scale(px / SIDE, px / SIDE)
        when (which) {
            0 -> canvas.glow(c)
            1 -> canvas.eye(c)
            2 -> canvas.curtain(c)
            3 -> canvas.bars(c)
            4 -> canvas.fan(c)
            5 -> canvas.moon(c)
            6 -> canvas.ribbon(context, c)
            else -> canvas.windows(c)
        }
        canvas.name(context, title.trim(), inks[which.coerceIn(inks.indices)])
        return picture
    }

    private fun Canvas.name(context: Context, title: String, ink: Int) {
        if (title.isEmpty()) return
        val long = title.length > 30
        val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ink
            textSize = if (long) 54f else 66f
            letterSpacing = -0.034f
            typeface = ResourcesCompat.getFont(context, R.font.sf_pro_display_semibold)
        }
        val width = (SIDE - 2 * 41f).toInt()
        val text = StaticLayout.Builder.obtain(title, 0, title.length, paint, width)
            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
            .setLineSpacing(if (long) -8f else -10f, 1f)
            .setMaxLines(if (long) 7 else 6)
            .setEllipsize(android.text.TextUtils.TruncateAt.END)
            .build()
        save()
        translate(41f, 34f)
        text.draw(this)
        restore()
    }

    // ---- pieces

    private fun shaded(shader: Shader) = Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG).apply { this.shader = shader }

    private fun line(
        x0: Float, y0: Float, x1: Float, y1: Float, colours: IntArray, stops: FloatArray? = null,
        tile: Shader.TileMode = Shader.TileMode.CLAMP,
    ) = shaded(LinearGradient(x0, y0, x1, y1, colours, stops, tile))

    private fun ring(x: Float, y: Float, radius: Float, colours: IntArray, stops: FloatArray? = null) =
        shaded(RadialGradient(x, y, radius, colours, stops, Shader.TileMode.CLAMP))

    private fun Canvas.all(paint: Paint) = drawRect(0f, 0f, SIDE, SIDE, paint)

    private fun clear(colour: Int, percent: Int = 0) = colour and 0x00FFFFFF or ((255 * percent / 100) shl 24)

    /** A gradient at [degrees] across the whole cover, as Apple's code lays it. */
    private fun slanted(degrees: Int, colours: IntArray, stops: FloatArray): LinearGradient {
        val across = hypot(SIDE, SIDE)
        val turn = degrees * PI.toFloat() / 180f
        val corner = acos(SIDE / across)
        val away = if ((degrees <= 90 || degrees >= 180) && (degrees <= 270 || degrees >= 360)) turn - corner else PI.toFloat() - turn - corner
        val half = abs(cos(away) * across) / 2f
        val x = cos(turn) * half
        val y = sin(turn) * half
        val middle = SIDE / 2f
        return LinearGradient(middle + x, middle - y, middle - x, middle + y, colours, stops, Shader.TileMode.CLAMP)
    }

    // ---- the eight

    private fun Canvas.glow(c: IntArray) {
        drawColor(c[0])
        val to = sin(3 * PI.toFloat() / 4) * SIDE
        all(line(SIDE, SIDE, -to, to, intArrayOf(c[3], c[0]), floatArrayOf(0.1f, 1f), Shader.TileMode.REPEAT))
        all(ring(SIDE, SIDE, SIDE, intArrayOf(c[3], c[3], 0), floatArrayOf(0f, 0.1f, 1f)))
        all(ring(0f, SIDE, SIDE, intArrayOf(c[1], 0, 0), floatArrayOf(0f, 0.9f, 1f)))
        all(ring(SIDE, 0f, SIDE, intArrayOf(c[1], 0, 0), floatArrayOf(0f, 0.9f, 1f)))
        all(ring(0f, 0f, SIDE, intArrayOf(c[0], 0)))
    }

    private fun Canvas.eye(c: IntArray) {
        val m = SIDE / 2f
        all(line(0f, 0f, SIDE, SIDE, intArrayOf(c[3], c[3], c[0], c[0]), floatArrayOf(0f, 0.25f, 0.75f, 1f)))
        save()
        rotate(-30f, m, m)
        // The sweep stands still while the oval it fills is turned.
        val sweep = SweepGradient(
            m, m,
            intArrayOf(
                c[2], c[2], c[3], c[3], c[0], c[0], c[3], c[3], c[2], c[2], c[3],
                clear(c[3], 80), clear(c[3], 50), clear(c[3], 50), clear(c[3], 80), c[3], c[2], c[2],
            ),
            floatArrayOf(0.0f, 0.02f, 0.08f, 0.14f, 0.31f, 0.34f, 0.41f, 0.43f, 0.48f, 0.53f, 0.57f, 0.62f, 0.81f, 0.84f, 0.91f, 0.93f, 0.98f, 1.0f),
        ).apply { setLocalMatrix(Matrix().apply { setRotate(30f, m, m) }) }
        drawOval(RectF(m - 793.8f / 2, m - 189f, m + 793.8f / 2, m + 189f), shaded(sweep))
        val pupil = RectF(m - 255.15f / 2, m - 120.15f / 2, m + 255.15f / 2, m + 120.15f / 2)
        drawOval(pupil, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = clear(c[3], 55)
            maskFilter = BlurMaskFilter(56f, BlurMaskFilter.Blur.NORMAL)
        })
        drawOval(pupil, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = c[0] })
        all(ring(m, 0f, m, intArrayOf(c[3], 0)))
        restore()
    }

    private fun Canvas.curtain(c: IntArray) {
        val m = SIDE / 2f
        drawRect(0f, 0f, m, SIDE, line(0f, 0f, 0f, SIDE, intArrayOf(c[0], c[0], c[1], c[2], c[1], c[1]), floatArrayOf(0f, 0.16f, 0.31f, 0.5f, 0.8f, 1f)))
        drawRect(m, 0f, SIDE, SIDE, line(0f, 0f, 0f, SIDE, intArrayOf(c[1], c[1], c[2], c[1], c[0], c[0]), floatArrayOf(0f, 0.2f, 0.5f, 0.69f, 0.84f, 1f)))
        drawRect(0f, 0f, SIDE, m, line(0f, 0f, 0f, m, intArrayOf(c[0], 0)))
    }

    private val barHeights = floatArrayOf(368.5f, 338.8f, 313.2f, 338.8f, 368.5f, 414.4f, 465.8f, 414.4f, 368.5f)
    private val barStops = floatArrayOf(0.5f, 0.49f, 0.45f, 0.49f, 0.59f, 0.59f, 0.64f, 0.59f, 0.59f)

    private fun Canvas.bars(c: IntArray) {
        drawColor(c[3])
        barHeights.forEachIndexed { i, high ->
            val top = SIDE - high
            drawRect(i * 60f, top, (i + 1) * 60f, SIDE, line(0f, SIDE, 0f, top, intArrayOf(c[0], c[1], 0), floatArrayOf(0f, barStops[i], 0.98f)))
        }
    }

    private fun Canvas.fan(c: IntArray) {
        val m = SIDE / 2f
        val sweep = SweepGradient(m, m, intArrayOf(c[0], c[2], c[3], c[0], c[2], c[3]), floatArrayOf(0f, 0.245f, 0.4987f, 0.4989f, 0.7499f, 0.99999f))
        sweep.setLocalMatrix(Matrix().apply { preRotate(-44.44f, m, m) })
        all(shaded(sweep))
        drawRect(0f, 0f, SIDE, m, line(0f, 0f, 0f, m, intArrayOf(c[0], 0)))
    }

    private fun Canvas.moon(c: IntArray) {
        val m = SIDE / 2f
        all(line(0f, 0f, 0f, SIDE, intArrayOf(c[3], c[0], c[1]), floatArrayOf(0f, 0.7f, 1f)))
        drawCircle(m, m, m, ring(m, m, 242f, intArrayOf(c[3], c[3], clear(c[3])), floatArrayOf(0f, 0.75f, 1f)))
        drawCircle(m, 318f, 205f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = c[3] })
        drawOval(RectF(0f, 150f, SIDE, 510f), ring(m, 330f, 180f, intArrayOf(c[0], c[0], clear(c[0])), floatArrayOf(0f, 0.35f, 1f)))
        drawCircle(m, 387.5f, 121.5f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = c[0] })
    }

    private fun Canvas.ribbon(context: Context, c: IntArray) {
        val m = SIDE / 2f
        all(shaded(slanted(111, intArrayOf(c[0], c[0], c[1], c[3]), floatArrayOf(0f, 0.19f, 0.69f, 1f))))
        val layer = saveLayer(0f, 0f, SIDE, SIDE, null)
        context.getDrawable(R.drawable.playlist_cover_ribbon)?.run {
            setBounds(0, 0, SIDE.toInt(), SIDE.toInt())
            draw(this@ribbon)
        }
        all(shaded(slanted(135, intArrayOf(c[0], c[0], c[1], c[3]), floatArrayOf(0f, 0.15f, 0.39f, 1f))).apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_IN) })
        restoreToCount(layer)
        drawRect(0f, 0f, SIDE, m, line(0f, 0f, 0f, m, intArrayOf(c[0], clear(c[1]))))
    }

    private fun Canvas.windows(c: IntArray) {
        all(line(SIDE, SIDE, 0f, 0f, intArrayOf(c[0], c[0], c[2], clear(c[3], 65), c[3]), floatArrayOf(0f, 0.2f, 0.5f, 0.75f, 1f)))
        all(line(0f, 0f, 0f, SIDE, intArrayOf(c[3], 0), floatArrayOf(0.04f, 0.5f)))
        val layer = saveLayer(0f, 0f, SIDE, SIDE, null)
        drawColor(c[3])
        val hole = Paint(Paint.ANTI_ALIAS_FLAG).apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR) }
        val part = SIDE / 6f
        for (x in 0..2) for (y in 0..2) drawCircle(part * (2 * x + 1), part * (2 * y + 1), part, hole)
        restoreToCount(layer)
    }
}
