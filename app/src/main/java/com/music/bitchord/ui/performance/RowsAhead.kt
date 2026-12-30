@file:Suppress("DEPRECATION")
@file:OptIn(ExperimentalFoundationApi::class)

package com.music.bitchord.ui.performance

import android.os.SystemClock
import android.view.Choreographer
import android.view.View
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.lazy.layout.PrefetchRequest
import androidx.compose.foundation.lazy.layout.PrefetchRequestScope
import androidx.compose.foundation.lazy.layout.PrefetchScheduler
import com.music.bitchord.ui.ScrollActivity
import java.util.concurrent.TimeUnit

/**
 * How long the lists may prepare rows ahead between two pictures.
 *
 * Compose's own clock takes "no picture for two intervals" for an idle screen and then prepares a whole row in one go. On a
 * slow phone that is simply a late picture in the middle of a scroll, and the row (up to 47 ms on a Snapdragon 680, measured
 * 2026-12-30) made the next ones late too. While a list moves nothing is idle here: the work goes on in small pieces, larger
 * only for a piece that has waited, so that it is still done before the row comes into view.
 */
internal object AheadBudget {
    const val WHOLE = Long.MAX_VALUE

    /** @param rest what is left until the next picture; @param waited how many pictures the first request has been going on for. */
    fun nanos(rest: Long, interval: Long, idle: Boolean, moving: Boolean, waited: Int): Long = when {
        !moving -> if (idle) WHOLE else maxOf(0L, rest)
        waited >= LONG_WAITED -> WHOLE
        waited >= WAITED -> maxOf(rest, interval * 2)
        waited >= WAITED_A_LITTLE -> maxOf(rest, interval * 4 / 5)
        else -> maxOf(rest, interval * 7 / 20)
    }

    private const val WAITED_A_LITTLE = 3
    private const val WAITED = 6
    private const val LONG_WAITED = 10
}

/** Compose's look-ahead for lists with [AheadBudget] for its clock; otherwise as `AndroidPrefetchScheduler` does it. */
internal class RowsAhead private constructor(private val view: View) :
    PrefetchScheduler, PrefetchRequestScope, View.OnAttachStateChangeListener, Choreographer.FrameCallback, Runnable {

    private val requests = ArrayDeque<PrefetchRequest>()
    private val choreographer = Choreographer.getInstance()
    private var scheduled = false
    private var active = view.isAttachedToWindow
    private var pictureNanos = 0L
    private var waited = 0
    private var until = 0L

    private var interval = 0L
    private var intervalReadAt = 0L

    override fun availableTimeNanos(): Long =
        if (until == AheadBudget.WHOLE) AheadBudget.WHOLE else maxOf(0L, until - System.nanoTime())

    override fun schedulePrefetch(prefetchRequest: PrefetchRequest) {
        requests += prefetchRequest
        if (!scheduled) {
            scheduled = true
            view.post(this)
        }
    }

    override fun run() {
        if (requests.isEmpty() || !scheduled || !active || view.windowVisibility != View.VISIBLE) {
            scheduled = false
            return
        }
        val now = System.nanoTime()
        val step = interval()
        val drawn = TimeUnit.MILLISECONDS.toNanos(view.drawingTime)
        val budget = AheadBudget.nanos(
            rest = maxOf(pictureNanos, drawn) + step - now,
            interval = step,
            idle = now > drawn + 2 * step,
            moving = ScrollActivity.active,
            waited = waited,
        )
        until = if (budget == AheadBudget.WHOLE) budget else now + budget
        var later = false
        while (requests.isNotEmpty() && !later) {
            if (availableTimeNanos() <= 0) {
                later = true
            } else if (with(requests.first()) { execute() }) {
                later = true
                waited++
            } else {
                requests.removeFirst()
                waited = 0
            }
            // Only one request gets all the time it wants.
            if (until == AheadBudget.WHOLE) until = maxOf(pictureNanos, drawn) + step
        }
        if (later) choreographer.postFrameCallback(this) else scheduled = false
    }

    override fun doFrame(frameTimeNanos: Long) {
        if (!active) return
        pictureNanos = frameTimeNanos
        view.post(this)
    }

    override fun onViewAttachedToWindow(v: View) {
        active = true
    }

    override fun onViewDetachedFromWindow(v: View) {
        active = false
        scheduled = false
        view.removeCallbacks(this)
        choreographer.removeFrameCallback(this)
    }

    /** The display's rate changes while the app runs (it rests between touches), so it is looked at again now and then. */
    private fun interval(): Long {
        val now = SystemClock.uptimeMillis()
        if (interval == 0L || now - intervalReadAt > RATE_FOR_MS) {
            val rate = view.display?.refreshRate?.takeIf { it >= 30f } ?: 60f
            interval = (1_000_000_000L / rate).toLong()
            intervalReadAt = now
        }
        return interval
    }

    companion object {
        private const val RATE_FOR_MS = 1_000L

        /** To be called before the first list of [view] is composed: the lists look for their scheduler in this tag. */
        fun install(view: View): RowsAhead {
            val tag = androidx.compose.foundation.R.id.compose_prefetch_scheduler
            (view.getTag(tag) as? RowsAhead)?.let { return it }
            return RowsAhead(view).also {
                view.addOnAttachStateChangeListener(it)
                view.setTag(tag, it)
            }
        }
    }
}
