package com.music.bitchord.ui.components

import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.util.lerp
import com.music.bitchord.ui.motion.LocalPageRest
import com.music.bitchord.ui.motion.PageRest
import com.music.bitchord.ui.motion.asDrawn
import kotlinx.coroutines.flow.first

/**
 * The listener's picture on its way between the button that opens Settings and the head of Settings, and back: one picture
 * that moves, as a cover does between its card and its page, instead of one that goes here while another comes there.
 */
@Stable
internal object FaceFlight {
    private var button: LayoutCoordinates? = null
    private var head: LayoutCoordinates? by mutableStateOf(null)

    /** Where the picture was when it was tapped; null when Settings was opened by anything else. */
    private var tapped: Rect? = null
    private var page: PageRest? by mutableStateOf(null)

    /** The picture is under way, and drawn by [Layer] alone. */
    private var aloft by mutableStateOf(false)

    /** The button's picture. */
    fun Modifier.faceButton(): Modifier = onGloballyPositioned { button = it }.graphicsLayer { alpha = if (aloft) 0f else 1f }

    /** The button is tapped, and Settings opens. */
    fun leaves() {
        tapped = button?.takeIf { it.isAttached }?.seen()
    }

    /** The picture at the head of Settings. */
    @Composable
    fun Modifier.faceHead(): Modifier {
        val rest = LocalPageRest.current ?: return this
        DisposableEffect(rest) {
            page = rest
            // A page of Settings may stand in its place for a while; what was tapped is kept until Settings closes.
            onDispose { head = null }
        }
        return onGloballyPositioned { head = it }.graphicsLayer { alpha = if (aloft) 0f else 1f }
    }

    /** Over the pages and the bar the button stands in. */
    @Composable
    fun Layer() {
        val page = page ?: return
        val from = tapped ?: return
        val moving by remember(page) { derivedStateOf { page.place().let { it > 0f && it < 1f } } }
        val arrived = remember(page) { booleanArrayOf(false) }
        LaunchedEffect(page) {
            snapshotFlow { page.place() == 0f }.first { it }
            arrived[0] = true
            snapshotFlow { page.place() == 1f }.first { it }
            tapped = null
            this@FaceFlight.page = null
        }
        if (!moving) return
        // Where it will stand on a page that opens; where it is seen now on one that goes, which a finger may have shrunk.
        val farthest = with(LocalDensity.current) { FARTHEST.toPx() }
        // The head of a phone's Settings is built a picture after its page.
        val to = remember(head) {
            head?.takeIf { it.isAttached }
                ?.let { if (arrived[0]) it.seen() else page.inWindow(it) }
                // Across a wide screen it was a lost dot over other people's rows (Tab S9, 2026-12-29).
                ?.takeIf { onScreen(it) && (it.center - from.center).getDistance() <= farthest }
        } ?: return
        DisposableEffect(Unit) {
            aloft = true
            onDispose { aloft = false }
        }
        var layer by remember { mutableStateOf<LayoutCoordinates?>(null) }
        Box(Modifier.fillMaxSize().onPlaced { layer = it }) {
            AppleAccountAvatar(
                size = with(LocalDensity.current) { to.width.toDp() },
                modifier = Modifier.graphicsLayer {
                    val home = layer?.takeIf { it.isAttached }?.positionInWindow() ?: Offset.Zero
                    val rect = faceAt(from, to, page.place(), returning = arrived[0])
                    transformOrigin = TransformOrigin(0f, 0f)
                    scaleX = rect.width / to.width
                    scaleY = scaleX
                    translationX = rect.left - home.x
                    translationY = rect.top - home.y
                },
            )
        }
    }

    /** Scrolled away, it has nowhere to fly from. */
    private fun onScreen(at: Rect): Boolean {
        val window = head?.findRootCoordinates()?.size ?: return false
        return at.width > 0f && at.top >= 0f && at.left >= 0f && at.bottom <= window.height && at.right <= window.width
    }

    private fun LayoutCoordinates.seen(): Rect =
        Rect(localToWindow(Offset.Zero).asDrawn(), localToWindow(Offset(size.width.toFloat(), size.height.toFloat())).asDrawn())
}

/** From the corner to the middle of a tablet held upright. */
private val FARTHEST = 420.dp

/** The picture between the button [from] and the head [to] of a page that stands at [place]: 1 is closed, 0 is there. */
internal fun faceAt(from: Rect, to: Rect, place: Float, returning: Boolean = false): Rect {
    // Ahead of the page both ways, or its rows are read with the picture still over them: going back it came after the page,
    // and crossed a Home that was long there (2026-12-30).
    val t = place.coerceIn(0f, 1f).let { if (returning) (1f - it) * (1f - it) else 1f - it * it }
    val size = lerp(from.width, to.width, t)
    val x = lerp(from.center.x, to.center.x, t)
    val y = lerp(from.center.y, to.center.y, t)
    return Rect(x - size / 2f, y - size / 2f, x + size / 2f, y + size / 2f)
}
