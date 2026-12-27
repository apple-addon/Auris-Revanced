package com.music.bitchord.ui.components

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Stable
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.coerceAtLeast
import androidx.compose.ui.unit.dp

/** The widest a page of settings, forms and texts gets: a row whose switch is a metre from its name cannot be read. */
private val PAGE_OF_ROWS = 720.dp

/** This padding, and on a tablet or a desktop as much on both sides as leaves the rows in the middle. */
internal fun PaddingValues.centred(window: Dp): PaddingValues =
    if (window <= PAGE_OF_ROWS) this else Centred(this, sideOf(window))

internal fun sideOf(window: Dp): Dp = ((window - PAGE_OF_ROWS) / 2).coerceAtLeast(0.dp)

/** Asks the bars' own padding each time: their height changes while a page stands. */
@Stable
private class Centred(private val bars: PaddingValues, private val side: Dp) : PaddingValues {
    override fun calculateLeftPadding(layoutDirection: LayoutDirection) = bars.calculateLeftPadding(layoutDirection) + side
    override fun calculateRightPadding(layoutDirection: LayoutDirection) = bars.calculateRightPadding(layoutDirection) + side
    override fun calculateTopPadding() = bars.calculateTopPadding()
    override fun calculateBottomPadding() = bars.calculateBottomPadding()
    override fun equals(other: Any?) = other is Centred && other.bars == bars && other.side == side
    override fun hashCode() = 31 * bars.hashCode() + side.hashCode()
}

/** The same, beginning at [top]: a page beside a list has no bar of its own over it. */
internal fun PaddingValues.from(top: Dp): PaddingValues = FromTop(this, top)

@Stable
private class FromTop(private val bars: PaddingValues, private val top: Dp) : PaddingValues {
    override fun calculateLeftPadding(layoutDirection: LayoutDirection) = bars.calculateLeftPadding(layoutDirection)
    override fun calculateRightPadding(layoutDirection: LayoutDirection) = bars.calculateRightPadding(layoutDirection)
    override fun calculateTopPadding() = top
    override fun calculateBottomPadding() = bars.calculateBottomPadding()
    override fun equals(other: Any?) = other is FromTop && other.bars == bars && other.top == top
    override fun hashCode() = 31 * bars.hashCode() + top.hashCode()
}
