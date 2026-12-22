package com.music.bitchord.perf

import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.util.Log
import android.view.FrameMetrics
import android.view.Window
import androidx.activity.ComponentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.music.bitchord.data.TransitionLog
import kotlin.math.roundToInt

/**
 * Prints [TransitionLog] and how smoothly each movement ran. Off for everyone
 * unless a computer asks for it, and then from the next time the app comes to
 * the front:
 *
 *     adb shell setprop log.tag.AppixTrace DEBUG
 *
 * Printed with `println`: every `Log` call is taken out of a release build.
 */
object TransitionTrace {
    private const val TAG = "AppixTrace"

    private var running: Running? = null

    fun follow(activity: ComponentActivity) {
        activity.lifecycle.addObserver(
            LifecycleEventObserver { _, event ->
                when (event) {
                    Lifecycle.Event.ON_START ->
                        if (running == null && Log.isLoggable(TAG, Log.DEBUG)) running = Running(activity.window).also { it.start() }
                    Lifecycle.Event.ON_STOP -> {
                        running?.stop()
                        running = null
                    }
                    else -> Unit
                }
            },
        )
    }

    private class Running(private val window: Window) {
        private val thread = HandlerThread(TAG).apply { start() }
        private val handler = Handler(thread.looper)
        private var tally: FrameTally? = null
        private val frames = Window.OnFrameMetricsAvailableListener { _, metrics, _ ->
            tally?.add(
                vsyncNs = metrics.getMetric(FrameMetrics.INTENDED_VSYNC_TIMESTAMP),
                totalNs = metrics.getMetric(FrameMetrics.TOTAL_DURATION),
                deadlineNs = if (Build.VERSION.SDK_INT >= 31) metrics.getMetric(FrameMetrics.DEADLINE) else FRAME_60_NS,
                uiNs = metrics.getMetric(FrameMetrics.INPUT_HANDLING_DURATION) +
                    metrics.getMetric(FrameMetrics.ANIMATION_DURATION) +
                    metrics.getMetric(FrameMetrics.LAYOUT_MEASURE_DURATION) +
                    metrics.getMetric(FrameMetrics.DRAW_DURATION),
                gpuNs = if (Build.VERSION.SDK_INT >= 31) metrics.getMetric(FrameMetrics.GPU_DURATION) else 0,
            )
        }

        fun start() {
            window.addOnFrameMetricsAvailableListener(frames, handler)
            TransitionLog.sink = TransitionLog.Sink { text, opens ->
                println("$TAG $text")
                if (opens) {
                    val at = System.nanoTime()
                    handler.post { begin(FrameTally(text, at)) }
                }
            }
        }

        fun stop() {
            TransitionLog.sink = null
            runCatching { window.removeOnFrameMetricsAvailableListener(frames) }
            handler.post { end() }
            thread.quitSafely()
        }

        private fun begin(next: FrameTally) {
            end()
            tally = next
            // A frame is reported a little after it was shown.
            handler.postDelayed({ if (tally === next) end() }, FrameTally.WINDOW_MS + 200)
        }

        private fun end() {
            tally?.summary()?.let { println("$TAG $it") }
            tally = null
        }
    }

    private const val FRAME_60_NS = 16_666_667L
}

/** The frames of the second after [name] began, and which of them came late. */
internal class FrameTally(private val name: String, private val startNs: Long) {
    private var count = 0
    private var late = 0
    private var worst = 0L
    private var worstUi = 0L
    private var worstGpu = 0L
    private var worstAt = 0L

    fun add(vsyncNs: Long, totalNs: Long, deadlineNs: Long, uiNs: Long, gpuNs: Long) {
        if (vsyncNs + totalNs < startNs || vsyncNs > startNs + WINDOW_MS * 1_000_000) return
        count++
        if (totalNs > deadlineNs) late++
        if (totalNs > worst) {
            worst = totalNs
            worstUi = uiNs
            worstGpu = gpuNs
            worstAt = vsyncNs - startNs
        }
    }

    fun summary(): String? = if (count == 0) null else {
        "frames of '$name': $count, late $late, worst ${ms(worst)} ms at ${ms(worstAt.coerceAtLeast(0))} ms " +
            "(app ${ms(worstUi)}, graphics ${ms(worstGpu)})"
    }

    private fun ms(ns: Long) = (ns / 1e6).roundToInt()

    companion object {
        const val WINDOW_MS = 1000L
    }
}
