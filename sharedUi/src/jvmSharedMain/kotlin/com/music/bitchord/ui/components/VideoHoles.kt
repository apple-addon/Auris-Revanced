package com.music.bitchord.ui.components

import androidx.compose.ui.geometry.Rect

/**
 * Where moving covers are playing on their own video surfaces, in window
 * pixels. A recorded snapshot of a card leaves those areas empty; a held
 * card's lifted copy fills exactly them from the screen, and nothing else.
 * Main thread only.
 */
object VideoHoles {
    internal val rects = HashMap<Any, Rect>()

    fun set(key: Any, bounds: Rect?) {
        if (bounds == null || bounds.isEmpty) rects.remove(key) else rects[key] = bounds
    }

    internal fun within(bounds: Rect): List<Rect> =
        rects.values.mapNotNull { hole -> hole.intersect(bounds).takeIf { !it.isEmpty } }
}
