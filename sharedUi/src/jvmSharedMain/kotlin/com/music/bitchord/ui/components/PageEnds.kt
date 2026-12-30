package com.music.bitchord.ui.components

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Stable
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp

/**
 * The room a page keeps at its end for the bars, with sides and a top of its own. The bars' height is asked for in layout each
 * time and never while the page is composed: it changes as the bar folds, and that must not draw the page anew.
 */
fun PaddingValues.ends(start: Dp = 0.dp, top: Dp = 0.dp, end: Dp = 0.dp, more: Dp = 0.dp): PaddingValues =
    Ends(this, start, top, end, more)

@Stable
private data class Ends(
    private val bars: PaddingValues,
    private val start: Dp,
    private val top: Dp,
    private val end: Dp,
    private val more: Dp,
) : PaddingValues {
    override fun calculateLeftPadding(layoutDirection: LayoutDirection) = if (layoutDirection == LayoutDirection.Ltr) start else end
    override fun calculateRightPadding(layoutDirection: LayoutDirection) = if (layoutDirection == LayoutDirection.Ltr) end else start
    override fun calculateTopPadding() = top
    override fun calculateBottomPadding() = bars.calculateBottomPadding() + more
}
