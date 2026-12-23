package com.music.bitchord.ui.components

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer

/**
 * Small live copies of the moving covers that run on under the glass bars.
 *
 * Such a cover plays on a video surface beneath the window, seen through a
 * hole in the page, and a glass bar blurs the page: over the hole it had
 * nothing to blur. The video used to be cut off at the bar's top edge with its
 * still below, which drew a line across the cover there and stopped it inside
 * the bar (2026-12-23, user). Now the bar puts the copy into the hole before
 * it blurs, and the video itself runs on to the card's own edge.
 *
 * Each copy is a layer placed in window pixels and drawn behind what is there
 * already, so it fills the hole and nothing else. Main thread only.
 */
object VideoUnderlays {
    private val layers = LinkedHashMap<Any, GraphicsLayer>()

    /** Moves when a copy joins or leaves: a bar records which ones it draws. */
    var members by mutableIntStateOf(0)
        private set

    /** Moves with each new picture: the bars draw again for it. */
    var picture by mutableIntStateOf(0)
        private set

    fun set(key: Any, layer: GraphicsLayer?) {
        val before = if (layer == null) layers.remove(key) else layers.put(key, layer)
        if (before !== layer) members++
    }

    fun pictureChanged() {
        picture++
    }

    /** Draws every copy; the scope's origin is the window's. */
    fun drawInto(scope: DrawScope) {
        layers.values.forEach { layer -> if (!layer.isReleased) scope.drawLayer(layer) }
    }
}
