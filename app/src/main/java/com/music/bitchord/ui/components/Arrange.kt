package com.music.bitchord.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DragHandle
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import com.music.bitchord.words.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.music.bitchord.R

// Rearranging happens on the page itself (2026-12-17, user): each row gets a
// handle on its left, as the queue's rows have, and a tick in the top bar
// saves the order. Nothing is written until then; the cross and Back leave it.

/** One page being rearranged. */
internal class ArrangeSession(
    /** The browse id of the page whose rows are moved. */
    val pageId: String,
    /** Writes the order; answers whether it was saved. */
    private val write: (order: List<Any>, done: (Boolean) -> Unit) -> Unit,
) {
    class Row(val key: String, val value: Any)

    val rows = mutableStateListOf<Row>()
    private var first = emptyList<String>()

    /** The rows are in: until then the page shows as it always does. */
    var ready by mutableStateOf(false)
        private set
    var saving by mutableStateOf(false)
        private set

    fun fill(items: List<Row>) {
        rows.clear()
        rows.addAll(items)
        first = items.map { it.key }
        ready = true
    }

    fun save() {
        if (!ready || saving) return
        if (rows.map { it.key } == first) return Arranging.end(this)
        saving = true
        write(rows.map { it.value }) { saved ->
            saving = false
            if (saved) Arranging.end(this)
        }
    }
}

internal object Arranging {
    var session by mutableStateOf<ArrangeSession?>(null)
        private set

    fun begin(wanted: ArrangeSession) {
        session = wanted
    }

    fun end(which: ArrangeSession? = session) {
        if (session === which) session = null
    }

    /** The session of the page [pageId], once its rows are there to move. */
    fun on(pageId: String): ArrangeSession? = session?.takeIf { it.pageId == pageId && it.ready }
}

/** On the page itself: Back leaves the rearranging, and so does leaving the page. */
@Composable
internal fun ArrangePageEffects(pageId: String) {
    val session = Arranging.session?.takeIf { it.pageId == pageId } ?: return
    BackHandler { if (!session.saving) Arranging.end(session) }
    DisposableEffect(session) { onDispose { Arranging.end(session) } }
}

/** In the top bar, in place of the page's own buttons: leave it, or save it. */
@Composable
internal fun ArrangeTopBarButtons() {
    val session = Arranging.session ?: return
    IconButton(onClick = { Arranging.end(session) }, enabled = !session.saving) {
        Icon(
            Icons.Rounded.Close,
            contentDescription = stringResource(R.string.cancel),
            tint = MaterialTheme.colorScheme.onSurface,
        )
    }
    IconButton(onClick = session::save, enabled = session.ready && !session.saving) {
        if (session.ready && !session.saving) {
            Icon(
                Icons.Rounded.Check,
                contentDescription = stringResource(R.string.save_order),
                tint = MaterialTheme.colorScheme.primary,
            )
        } else {
            CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
        }
    }
}

/**
 * The drag over a page's lazy list, whose header and other rows stay put.
 *
 * The held row keeps which entry it is ([held]) and how far it is drawn from
 * its own slot ([offset]). Each time its centre crosses into a neighbour the
 * two trade places, and the offset is reduced by exactly what its slot moved,
 * so the row stays under the finger.
 */
internal class ArrangeDrag(
    private val list: LazyListState,
    private val session: ArrangeSession,
    /** Within this of the list's top or bottom, where the app's bars are, it scrolls. */
    private val edge: Float,
    val speed: Float,
) {
    var held by mutableStateOf<String?>(null)
        private set
    var offset by mutableFloatStateOf(0f)
        private set
    var autoScroll by mutableFloatStateOf(0f)
        private set

    fun start(key: String) {
        held = key
        offset = 0f
    }

    fun end() {
        held = null
        offset = 0f
        autoScroll = 0f
    }

    fun by(delta: Float) {
        offset += delta
        settle()
    }

    private fun settle() {
        val key = held ?: return
        val items = list.layoutInfo.visibleItemsInfo
        val dragged = items.firstOrNull { it.key == KEY + key } ?: return
        val top = dragged.offset + offset
        val center = top + dragged.size / 2f
        val target = items.firstOrNull { item ->
            item.key != dragged.key && (item.key as? String)?.startsWith(KEY) == true &&
                center >= item.offset && center <= item.offset + item.size
        }
        val rows = session.rows
        if (target != null) {
            val from = rows.indexOfFirst { it.key == key }
            val to = rows.indexOfFirst { KEY + it.key == target.key }
            if (from < 0 || to < 0) return
            // The list holds its place by the key of its first visible row;
            // moving that row would take the whole list along.
            val firstRow = list.firstVisibleItemIndex
            val firstOffset = list.firstVisibleItemScrollOffset
            rows.add(to, rows.removeAt(from))
            if (dragged.index == firstRow || target.index == firstRow) {
                list.requestScrollToItem(firstRow, firstOffset)
            }
            offset -= (target.offset - dragged.offset).toFloat()
        }
        val at = rows.indexOfFirst { it.key == key }
        val view = list.layoutInfo
        autoScroll = when {
            at > 0 && top < view.viewportStartOffset + edge && list.canScrollBackward -> -speed
            at < rows.lastIndex && top + dragged.size > view.viewportEndOffset - edge &&
                list.canScrollForward -> speed
            else -> 0f
        }
    }

    suspend fun scrollWhileHeld() {
        var previous = withFrameNanos { it }
        while (held != null && autoScroll != 0f) {
            val now = withFrameNanos { it }
            val seconds = ((now - previous) / 1_000_000_000f).coerceAtMost(1f / 30f)
            previous = now
            val moved = list.scrollBy(autoScroll * seconds)
            if (moved == 0f) break
            // The list moved and the finger did not.
            by(moved)
        }
    }

    companion object {
        const val KEY = "arrange:"
    }
}

@Composable
internal fun rememberArrangeDrag(list: LazyListState, session: ArrangeSession?): ArrangeDrag? {
    if (session == null) return null
    val density = LocalDensity.current
    val drag = remember(list, session) {
        with(density) { ArrangeDrag(list, session, edge = 150.dp.toPx(), speed = 900.dp.toPx()) }
    }
    LaunchedEffect(drag, drag.autoScroll) {
        if (drag.autoScroll != 0f) drag.scrollWhileHeld()
    }
    return drag
}

/** The page's rows while they are rearranged: [content] with a handle on its left. */
internal fun LazyListScope.arrangeRows(
    session: ArrangeSession,
    drag: ArrangeDrag,
    content: @Composable (Any) -> Unit,
) {
    itemsIndexed(
        session.rows,
        key = { _, row -> ArrangeDrag.KEY + row.key },
        contentType = { _, _ -> "arrange" },
    ) { _, row ->
        val lifted = drag.held == row.key
        Row(
            modifier = Modifier
                .zIndex(if (lifted) 1f else 0f)
                .graphicsLayer {
                    translationY = if (lifted) drag.offset else 0f
                    val scale = if (lifted) 1.02f else 1f
                    scaleX = scale
                    scaleY = scale
                }
                .then(if (lifted) Modifier else Modifier.animateItem(fadeInSpec = null, fadeOutSpec = null))
                .fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(width = 48.dp, height = 56.dp)
                    .pointerInput(drag, row.key, session.saving) {
                        if (session.saving) return@pointerInput
                        detectVerticalDragGestures(
                            onDragStart = { drag.start(row.key) },
                            onDragEnd = drag::end,
                            onDragCancel = drag::end,
                        ) { change, amount ->
                            change.consume()
                            drag.by(amount)
                        }
                    },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Rounded.DragHandle,
                    contentDescription = stringResource(R.string.drag_to_reorder),
                    tint = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.55f),
                    modifier = Modifier.size(24.dp),
                )
            }
            Box(Modifier.weight(1f)) { content(row.value) }
        }
    }
}
