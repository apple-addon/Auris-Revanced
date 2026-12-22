package com.music.bitchord.ui.components

import android.graphics.Matrix
import android.graphics.RadialGradient
import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.unit.IntSize
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sqrt

/*
 * Apple Music 7.1's artist header, ported from `c51` (m4625b, m4627d, m4634k):
 * the picture, still or playing, its own reflection under it drawn twice as
 * tall, and one progressive blur over the join, run live on the GPU so it is
 * always on the same video frame as the picture. Only artist pages have it:
 * album and playlist headers end in a plain fade.
 *
 * All lengths are pixels. The picture is [f] tall.
 */
internal object HeaderReflectionGeometry {
    /** Where the page's colour starts to come in, and where it is solid: 0.25 and 0.65 of twice the picture. */
    const val FADE_FROM = 0.5f
    const val SOLID = 1.3f

    /** How much of the blur there is by distance, 1 being two pictures from the middle of the page's top edge (`xz0`). */
    val STOPS = floatArrayOf(0f, 0.4f, 0.5f, 0.75f, 1f)
    val STRENGTH = floatArrayOf(0f, 0f, 0.0625f, 0.4f, 0.625f)
    const val BLUR_DP = 339.2f

    /** The shader's own limit on a radius. */
    private const val MAX_RADIUS = 150f

    /** Where the blurred part starts: the circle at 0.4 where it meets the page's sides. */
    fun top(width: Float, f: Float): Float {
        val r = 2f * f * 0.4f
        val side = width / 4f
        return sqrt((r * r - side * side).coerceAtLeast(0f))
    }

    fun strength(at: Float): Float {
        for (i in 1 until STOPS.size) {
            if (at <= STOPS[i]) {
                val t = (at - STOPS[i - 1]) / (STOPS[i] - STOPS[i - 1])
                return STRENGTH[i - 1] + (STRENGTH[i] - STRENGTH[i - 1]) * t
            }
        }
        return STRENGTH.last()
    }

    /** `m4631h`: the size the blur is worked out at, so its widest radius stays within the shader's limit. */
    fun inputScale(width: Float, f: Float, density: Float): Float {
        val widest = strength(hypot(width / 4f, f * SOLID) / (2f * f)) * BLUR_DP * density
        return if (widest <= MAX_RADIUS) 1f else (MAX_RADIUS / widest).coerceIn(0.5f, 1f)
    }
}

/** Whether this phone can draw the live reflection; elsewhere the picture ends in a plain fade, as v3 does. */
internal val headerReflectionSupported: Boolean get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU

/** Draws the header's picture and keeps it in [layer] for [HeaderReflection] to draw again. */
internal fun Modifier.recordHeaderPicture(layer: GraphicsLayer): Modifier = drawWithContent {
    layer.record { this@drawWithContent.drawContent() }
    drawLayer(layer)
}

/** Fills the header from [HeaderReflectionGeometry.top] down, over the picture recorded in [picture], [f] tall. */
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
@Composable
internal fun HeaderReflection(picture: GraphicsLayer, f: Float, modifier: Modifier = Modifier) {
    val blurred = rememberGraphicsLayer()
    val effects = remember { HeaderBlurEffect() }
    Canvas(modifier) {
        val top = HeaderReflectionGeometry.top(size.width, f)
        val s = HeaderReflectionGeometry.inputScale(size.width, f, density)
        val small = IntSize((size.width * s).roundToInt(), (size.height * s).roundToInt())
        if (small.width < 1 || small.height < 1 || f < 1f) return@Canvas
        blurred.clip = true
        blurred.renderEffect = effects.of(small, top * s, 2f * f * s, HeaderReflectionGeometry.BLUR_DP * density * s)
            .asComposeRenderEffect()
        blurred.record(size = small) {
            scale(s, s, pivot = Offset.Zero) {
                translate(top = -top) {
                    drawLayer(picture)
                    // Twice as tall as the picture, from 8 px inside its edge, and
                    // overlapping it by a pixel.
                    translate(top = f - 1f + 2f * f - 16f) {
                        scale(1f, -2f, pivot = Offset.Zero) { drawLayer(picture) }
                    }
                }
            }
        }
        scale(size.width / small.width, size.height / small.height, pivot = Offset.Zero) { drawLayer(blurred) }
    }
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private class HeaderBlurEffect {
    private var key: List<Any>? = null
    private var effect: RenderEffect? = null

    fun of(size: IntSize, top: Float, reach: Float, radius: Float): RenderEffect {
        val wanted = listOf<Any>(size, top, reach, radius)
        effect?.takeIf { key == wanted }?.let { return it }
        // A circle around the middle of the page's top edge, twice as wide as it is tall.
        val mask = RadialGradient(
            size.width / 4f, -top, reach.coerceAtLeast(1f),
            IntArray(HeaderReflectionGeometry.STRENGTH.size) {
                (HeaderReflectionGeometry.STRENGTH[it] * 255f).roundToInt() shl 24
            },
            HeaderReflectionGeometry.STOPS,
            Shader.TileMode.CLAMP,
        ).apply { setLocalMatrix(Matrix().apply { setScale(2f, 1f) }) }
        fun pass(shader: String) = RenderEffect.createRuntimeShaderEffect(
            RuntimeShader(shader).apply {
                setFloatUniform("blurRadius", radius)
                setFloatUniform("crop", 0f, 0f, size.width.toFloat(), size.height.toFloat())
                setInputShader("mask", mask)
            },
            "content",
        )
        return RenderEffect.createChainEffect(pass(BLUR_DOWN), pass(BLUR_ACROSS)).also {
            key = wanted
            effect = it
        }
    }
}

private val BLUR_DOWN = progressiveBlur("vec2(0.0, i + weightH / weight)", "vec2(0.0, r)")
private val BLUR_ACROSS = progressiveBlur("vec2(i + weightH / weight, 0.0)", "vec2(r, 0.0)")

/** Haze's progressive blur, the shader v3 ships (`w39`): a Gaussian whose radius follows the mask's alpha. */
private fun progressiveBlur(step: String, odd: String): String = """
  uniform shader content;
  uniform float blurRadius;
  uniform vec4 crop;
  uniform shader mask;

  const half maxRadius = 150.0;

  float gaussian(float x, float sigma) {
    return exp(-(x * x) / (2.0 * sigma * sigma));
  }

  vec4 blur(vec2 coord, float radius) {
    half r = floor(radius);
    float sigma = max(radius / 2.0, 1.0);
    float weightSum = 1.0;
    vec4 result = content.eval(coord);
    for (half i = 1.0; i < maxRadius; i += 2.0) {
      if (i >= r) { break; }

      float weightL = gaussian(i, sigma);
      float weightH = gaussian(i + 1.0, sigma);
      float weight = weightL + weightH;
      vec2 offset = STEP_;

      vec2 newCoord = coord - offset;
      if (newCoord.x >= crop[0] && newCoord.y >= crop[1]) {
        result += weight * content.eval(newCoord);
        weightSum += weight;
      }

      newCoord = coord + offset;
      if (newCoord.x < crop[2] && newCoord.y < crop[3]) {
        result += weight * content.eval(newCoord);
        weightSum += weight;
      }
    }
    if (r < maxRadius && mod(r, 2.0) == 1.0) {
      float weight = gaussian(r, sigma);
      vec2 offset = ODD_;

      vec2 newCoord = coord - offset;
      if (newCoord.x >= crop[0] && newCoord.y >= crop[1]) {
        result += weight * content.eval(newCoord);
        weightSum += weight;
      }

      newCoord = coord + offset;
      if (newCoord.x < crop[2] && newCoord.y < crop[3]) {
        result += weight * content.eval(newCoord);
        weightSum += weight;
      }
    }

    return result / weightSum;
  }

  vec4 main(vec2 coord) {
    vec2 maskCoord = max(coord - crop.xy, vec2(0.0, 0.0));
    float intensity = mask.eval(maskCoord).a;

    return blur(coord, mix(0.0, blurRadius, intensity));
  }
""".replace("STEP_", step).replace("ODD_", odd)
