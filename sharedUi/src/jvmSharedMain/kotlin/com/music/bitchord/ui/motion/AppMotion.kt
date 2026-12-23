package com.music.bitchord.ui.motion

import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import kotlinx.coroutines.launch
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.music.bitchord.data.settings.MotionMode
import com.music.bitchord.ui.player.PlayerSettings

/** One motion vocabulary for navigation, controls, artwork, and theme changes. */
object AppMotion {
    const val QUICK_MS = 150
    const val STANDARD_MS = 240

    const val PRESS_SCALE = 0.975f

    val EaseOut: Easing = FastOutSlowInEasing

    fun duration(
        mode: MotionMode,
        fullMs: Int = STANDARD_MS,
        reducedMs: Int = QUICK_MS,
    ): Int = when (mode) {
        MotionMode.FULL -> fullMs
        MotionMode.REDUCED -> reducedMs
        MotionMode.OFF -> 0
    }

    /** Native, allocation-free tween selection. OFF still uses the framework driver. */
    fun <T> tween(
        mode: MotionMode,
        fullMs: Int = STANDARD_MS,
        reducedMs: Int = QUICK_MS,
        easing: Easing = EaseOut,
    ): FiniteAnimationSpec<T> = tween(durationMillis = duration(mode, fullMs, reducedMs), easing = easing)

    /** Gentle physics for direct manipulation and small control feedback. */
    fun <T> spring(
        mode: MotionMode,
        dampingRatio: Float = 0.86f,
        stiffness: Float = 420f,
    ): FiniteAnimationSpec<T> = if (mode == MotionMode.OFF) {
        snap()
    } else {
        spring(dampingRatio = dampingRatio, stiffness = stiffness)
    }

}

/**
 * Apple-style springs, as response (seconds to settle visually) and bounce,
 * converted to Compose's stiffness and damping ratio:
 * stiffness = (2π / response)², dampingRatio = 1 − bounce.
 *
 * Springs, not tweens, wherever a gesture or a second tap can land mid-flight:
 * a spring that is retargeted keeps its current position *and velocity*, so a
 * tab tapped twice or a page backed out of halfway turns around in one smooth
 * curve instead of restarting a fixed-length easing from a standstill. They
 * are also frame-rate independent, so 60, 90 and 120 Hz draw the same curve,
 * just sampled more finely.
 */
object MotionSpec {
    private fun stiffness(responseSeconds: Float): Float {
        val omega = (2.0 * kotlin.math.PI / responseSeconds).toFloat()
        return omega * omega
    }

    /** A page pushed or popped: critically damped, no overshoot, ~0.4 s. */
    val PageStiffness = stiffness(0.42f)
    const val PageDamping = 1f

    /** Tabs, segmented controls, selection pills: quick and settled. */
    val SnappyStiffness = stiffness(0.30f)
    const val SnappyDamping = 0.88f

    /** Sheets and panels following a finger: a touch softer than a page, never past the edge they rest on. */
    val SheetStiffness = stiffness(0.45f)
    const val SheetDamping = 1f

    /** Small state morphs (play/pause, toggles, press release): a hint of life. */
    val LivelyStiffness = stiffness(0.34f)
    const val LivelyDamping = 0.72f

    /** Menus growing out of what was pressed. */
    val MenuStiffness = stiffness(0.34f)
    const val MenuDamping = 0.84f

    /** Spring for [T], or a snap when the listener turned motion off. */
    fun <T> spring(
        mode: MotionMode,
        stiffness: Float,
        dampingRatio: Float,
        visibilityThreshold: T? = null,
    ): FiniteAnimationSpec<T> = if (mode == MotionMode.OFF) {
        snap()
    } else {
        androidx.compose.animation.core.spring(dampingRatio, stiffness, visibilityThreshold)
    }

    fun page(mode: MotionMode): FiniteAnimationSpec<androidx.compose.ui.unit.IntOffset> =
        frameSafe(spring(mode, PageStiffness, PageDamping, androidx.compose.ui.unit.IntOffset(1, 1)))

    fun snappyOffset(mode: MotionMode): FiniteAnimationSpec<androidx.compose.ui.unit.IntOffset> =
        frameSafe(spring(mode, SnappyStiffness, 1f, androidx.compose.ui.unit.IntOffset(1, 1)))

    fun <T> snappy(mode: MotionMode, visibilityThreshold: T? = null): FiniteAnimationSpec<T> =
        spring(mode, SnappyStiffness, SnappyDamping, visibilityThreshold)

    fun <T> sheet(mode: MotionMode, visibilityThreshold: T? = null): FiniteAnimationSpec<T> =
        spring(mode, SheetStiffness, SheetDamping, visibilityThreshold)

    fun <T> lively(mode: MotionMode, visibilityThreshold: T? = null): FiniteAnimationSpec<T> =
        spring(mode, LivelyStiffness, LivelyDamping, visibilityThreshold)

    fun <T> menu(mode: MotionMode, visibilityThreshold: T? = null): FiniteAnimationSpec<T> =
        spring(mode, MenuStiffness, MenuDamping, visibilityThreshold)

    /** A page on a 0..1 scale. */
    fun pageFraction(mode: MotionMode): FiniteAnimationSpec<Float> =
        frameSafe(spring(mode, PageStiffness, PageDamping, 0.0005f))

    /** The player and the sheets, in pixels. */
    fun sheetPx(mode: MotionMode, endPx: Float = 0.5f): FiniteAnimationSpec<Float> =
        frameSafe(spring(mode, SheetStiffness, SheetDamping, endPx))

    /** A tab change, a cover leaving: as quick as a press, with no overshoot. */
    fun tab(mode: MotionMode): FiniteAnimationSpec<Float> =
        frameSafe(spring(mode, SnappyStiffness, 1f, 0.001f))

    /** A finger's speed made safe to hand to a spring: not-a-number and infinity are 0, the rest is held to [max]. */
    fun thrown(velocity: Float, max: Float): Float =
        if (velocity.isNaN() || velocity.isInfinite()) 0f else velocity.coerceIn(-max, max)
}

/** How far a control sinks under the finger. */
object PressSize {
    const val GLYPH = 0.86f
    const val DISC = 0.90f
    const val ROW = 0.975f
}

/** Thrown from a movement's own frame to end it there. */
internal object Landed : kotlinx.coroutines.CancellationException("landed") {
    private fun readResolve(): Any = Landed
}

/**
 * [androidx.compose.animation.core.Animatable.animateTo] that is over as soon as it is [within] reach of
 * [target], instead of running a spring's unseen tail (and [frameSafe]'s slack after it).
 */
suspend fun androidx.compose.animation.core.Animatable<Float, androidx.compose.animation.core.AnimationVector1D>.landOn(
    target: Float,
    spec: FiniteAnimationSpec<Float>,
    within: Float,
    velocity: Float = this.velocity,
) {
    try {
        animateTo(target, spec, velocity) {
            if (kotlin.math.abs(value - target) <= within) throw Landed
        }
    } catch (landed: Landed) {
        snapTo(target)
    }
}

/** Reduced motion keeps simple transitions; decorative loops require FULL. */
val MotionMode.decorativeEnabled: Boolean get() = this == MotionMode.FULL
val MotionMode.transitionsEnabled: Boolean get() = this != MotionMode.OFF

/** Effective mode after the saved preference and platform constraints are combined. */
@Composable
fun rememberMotionMode(): MotionMode =
    PlayerSettings.motionMode.collectAsStateWithLifecycle().value

/** One app-wide answer, so each decorative instance pays no observer. */
val LocalDecorativeMotionEnabled = staticCompositionLocalOf { true }

/** True only while decorative motion is visible and allowed to schedule frames. */
@Composable
fun rememberDecorativeMotionEnabled(): Boolean = LocalDecorativeMotionEnabled.current

/**
 * The press feel shared by transport buttons and other tap targets: the
 * control sinks quickly while held and springs back with a hint of overshoot
 * on release, the way Apple's controls answer a finger. The scale is applied in
 * the draw phase (graphicsLayer), so a press never recomposes or re-lays out
 * anything; a tap released before the sink finishes turns round mid-flight
 * with its velocity kept.
 */
@Composable
fun Modifier.pressFeedback(
    interactionSource: androidx.compose.foundation.interaction.InteractionSource,
    pressedScale: Float = 0.86f,
): Modifier {
    val mode = rememberMotionMode()
    if (mode == MotionMode.OFF) return this
    val scale = androidx.compose.runtime.remember { androidx.compose.animation.core.Animatable(1f) }
    androidx.compose.runtime.LaunchedEffect(interactionSource, mode) {
        val pressed = HashSet<androidx.compose.foundation.interaction.PressInteraction.Press>()
        interactionSource.interactions.collect { interaction ->
            when (interaction) {
                is androidx.compose.foundation.interaction.PressInteraction.Press -> pressed += interaction
                is androidx.compose.foundation.interaction.PressInteraction.Release -> pressed -= interaction.press
                is androidx.compose.foundation.interaction.PressInteraction.Cancel -> pressed -= interaction.press
                else -> return@collect
            }
            val down = pressed.isNotEmpty()
            launch {
                scale.animateTo(
                    targetValue = if (down) pressedScale else 1f,
                    animationSpec = if (down) MotionSpec.snappy(mode) else MotionSpec.lively(mode),
                )
            }
        }
    }
    return graphicsLayer {
        scaleX = scale.value
        scaleY = scale.value
    }
}

/**
 * [spec], but never more than [FRAME_SAFE_STEP_NANOS] further along per frame.
 *
 * A page is built in the frames just after its slide has started, and on a
 * budget phone one of them can take 70-110 ms. The slide is a function of
 * elapsed time, so the frame after that one drew the page a third of the way
 * across: a strip at the edge, then a leap. Here a long frame counts as a
 * short one, and the slide carries on from where it was, as if the frame had
 * been on time. Frames at 60, 90 or 120 Hz are all well inside the step and
 * run exactly as before.
 *
 * [stepNanos] is that limit. A movement whose visible part is short needs a smaller one: a page's
 * dissolve lasts 48 ms, and one frame of 25 ms took it from a tenth to over a half (S24, 2026-12-23).
 */
fun <T> frameSafe(spec: FiniteAnimationSpec<T>, stepNanos: Long = FRAME_SAFE_STEP_NANOS): FiniteAnimationSpec<T> =
    if (spec is androidx.compose.animation.core.SnapSpec<*>) spec else FrameSafeSpec(spec, stepNanos)

/** Two 60 Hz frames: the most a slide moves on in one frame. */
private const val FRAME_SAFE_STEP_NANOS = 34_000_000L
/**
 * How long past the spring's own length the slide is given, so the time a
 * long frame held it back is made up at the end rather than snapped.
 */
private const val FRAME_SAFE_SLACK_NANOS = 150_000_000L

private class FrameSafeSpec<T>(private val inner: FiniteAnimationSpec<T>, private val step: Long) : FiniteAnimationSpec<T> {
    override fun <V : androidx.compose.animation.core.AnimationVector> vectorize(
        converter: androidx.compose.animation.core.TwoWayConverter<T, V>,
    ): androidx.compose.animation.core.VectorizedFiniteAnimationSpec<V> = FrameSafeVectorized(inner.vectorize(converter), step)

    override fun equals(other: Any?): Boolean = other is FrameSafeSpec<*> && other.inner == inner && other.step == step
    override fun hashCode(): Int = inner.hashCode() * 31 + 7
}

/**
 * One running animation's clock. Each animation vectorises its spec afresh, so
 * this state belongs to a single slide.
 */
private class FrameSafeVectorized<V : androidx.compose.animation.core.AnimationVector>(
    private val inner: androidx.compose.animation.core.VectorizedFiniteAnimationSpec<V>,
    private val step: Long,
) : androidx.compose.animation.core.VectorizedFiniteAnimationSpec<V> {
    private var lastReal = -1L
    private var virtual = 0L

    private fun clock(playTimeNanos: Long, initial: V, target: V, velocity: V): Long {
        // The end is asked about directly (is it finished, where does it land):
        // answer it as it is, without moving this slide's clock.
        if (playTimeNanos >= getDurationNanos(initial, target, velocity)) return playTimeNanos
        if (lastReal < 0 || playTimeNanos < lastReal) {
            // First frame, or time went back (a seek): start from there.
            virtual = playTimeNanos.coerceAtMost(step)
        } else {
            virtual += (playTimeNanos - lastReal).coerceAtMost(step)
        }
        lastReal = playTimeNanos
        return virtual.coerceAtMost(playTimeNanos)
    }

    override fun getValueFromNanos(playTimeNanos: Long, initialValue: V, targetValue: V, initialVelocity: V): V =
        inner.getValueFromNanos(
            clock(playTimeNanos, initialValue, targetValue, initialVelocity),
            initialValue, targetValue, initialVelocity,
        )

    override fun getVelocityFromNanos(playTimeNanos: Long, initialValue: V, targetValue: V, initialVelocity: V): V =
        inner.getVelocityFromNanos(
            // Velocity is asked at the same frame as the value: read, not advance.
            if (lastReal >= 0 && playTimeNanos == lastReal) virtual.coerceAtMost(playTimeNanos)
            else clock(playTimeNanos, initialValue, targetValue, initialVelocity),
            initialValue, targetValue, initialVelocity,
        )

    override fun getDurationNanos(initialValue: V, targetValue: V, initialVelocity: V): Long =
        inner.getDurationNanos(initialValue, targetValue, initialVelocity) + FRAME_SAFE_SLACK_NANOS
}
