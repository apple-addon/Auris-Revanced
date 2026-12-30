package com.music.bitchord.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.unit.Velocity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Whether any list on the current page is being dragged or is still flinging.
 *
 * Cover clips in lists pause while this is true. Each playing clip is a
 * TextureView, and every new video frame makes the whole window redraw, blur
 * and glass included, on top of the frames the scroll itself needs. Frozen on
 * their last frame for the length of a scroll, the covers look the same and
 * the scroll keeps its frame budget.
 */
object ScrollActivity {
    var active by mutableStateOf(false)
        private set

    private var idleJob: Job? = null

    internal fun touched(scope: CoroutineScope) {
        active = true
        idleJob?.cancel()
        idleJob = scope.launch {
            delay(SCROLL_IDLE_MS)
            active = false
        }
    }
}

private const val SCROLL_IDLE_MS = 180L

/** Observes every scroll beneath it without consuming any of it. */
fun Modifier.observeScrollActivity(scope: CoroutineScope): Modifier = nestedScroll(
    object : NestedScrollConnection {
        override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
            if (available != Offset.Zero) ScrollActivity.touched(scope)
            return Offset.Zero
        }

        override suspend fun onPreFling(available: Velocity): Velocity {
            ScrollActivity.touched(scope)
            return Velocity.Zero
        }

        override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
            ScrollActivity.touched(scope)
            return Velocity.Zero
        }
    },
)

/**
 * How much of the window the translucent chrome covers: the blurred strip at
 * the top and the floating mini player and tab bar at the bottom, in pixels.
 *
 * A clip on a SurfaceView is drawn by the system compositor beneath the window,
 * so a glass bar over it shows the video sharp instead of blurring it. Clips
 * play only where no chrome lies over them; see the list clip player. Bars that
 * can blur a copy of the clip ([glassShowsVideo]) are the exception.
 */
object ChromeInsets {
    var topPx by mutableIntStateOf(0)
    var bottomPx by mutableIntStateOf(0)

    /** Whether the bottom bars fill a clip's hole themselves; see [com.music.bitchord.ui.components.VideoUnderlays]. */
    var glassShowsVideo by mutableStateOf(false)

    /** Whether a clip may run on under the bottom bars: they fill its hole, or are solid and sample nothing. */
    var videoRunsUnder by mutableStateOf(false)
}

/**
 * Whether something made of glass lies over the whole page: a held item's
 * menu, the sort menu, the menu behind the three dots.
 *
 * Moving covers play beneath the window ([ChromeInsets]), where no blur can
 * reach them: they went on playing, sharp, through the blurred page and its
 * menu. While anything holds this they show their still instead, which is part
 * of the page and blurs with it. Main thread only.
 */
object MotionCovers {
    private val holders = HashSet<Any>()

    var covered by androidx.compose.runtime.mutableStateOf(false)
        private set

    fun hold(key: Any) {
        holders += key
        covered = true
    }

    fun release(key: Any) {
        holders -= key
        covered = holders.isNotEmpty()
    }
}

/**
 * Waits for the moving covers to be put away ([HoldMotionCovers]). A video's
 * surface follows every drawing of its page, the scaled copy inside an opening
 * glass pane included: drawn before the covers were hidden, the pane shrank
 * and shifted them on the page for a moment (2026-12-17).
 */
suspend fun awaitMotionCoversHeld(pictures: Int = MOTION_COVERS_REST) {
    repeat(pictures) { androidx.compose.runtime.withFrameNanos { } }
}

/** So many pictures it takes until they are. */
const val MOTION_COVERS_REST = 4

/** Keeps moving covers still for as long as this is composed; see [MotionCovers]. */
@androidx.compose.runtime.Composable
fun HoldMotionCovers() {
    androidx.compose.runtime.DisposableEffect(Unit) {
        val key = Any()
        MotionCovers.hold(key)
        onDispose { MotionCovers.release(key) }
    }
}
