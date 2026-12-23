package com.music.bitchord.ui.screens

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos

/** Rows a Settings page adds in each of the frames it is only just sliding in on. */
internal const val ROWS_PER_FRAME = 3

/**
 * Hands a Settings page's rows out over its first frames.
 *
 * Every row, switch and heading used to be built in the one frame the page
 * started to move in, and all of the index again on the way back: 60 to 108 ms
 * on a budget phone, felt as a stick before each slide (2026-12-23). The rows
 * now come from the top down, a few a frame, and the ones on the screen are
 * there before the page has slid far enough to show them.
 */
internal class RowTurns {
    private var given = 0
    private var reached by mutableIntStateOf(ROWS_PER_FRAME)

    /** The next place in line, in the order the rows are first drawn. */
    fun next(): Int = given++

    fun has(turn: Int): Boolean = turn < reached

    /** Lets the next few in; false once everyone who asked has been. */
    fun advance(): Boolean {
        val more = reached < given
        reached = if (more) reached + ROWS_PER_FRAME else Int.MAX_VALUE
        return more
    }
}

internal val LocalRowTurns = staticCompositionLocalOf<RowTurns?> { null }

/** Turns for the page [key], or null when it is to be drawn whole at once. */
@Composable
internal fun rememberRowTurns(key: Any, whole: Boolean): RowTurns? {
    val turns = remember(key) { if (whole) null else RowTurns() }
    LaunchedEffect(turns) {
        if (turns != null) {
            do withFrameNanos { } while (turns.advance())
        }
    }
    return turns
}

/** Draws [content] once its turn on the page has come. */
@Composable
internal fun InTurn(content: @Composable () -> Unit) {
    val turns = LocalRowTurns.current
    if (turns == null) {
        content()
    } else {
        val turn = remember(turns) { turns.next() }
        if (turns.has(turn)) content()
    }
}
