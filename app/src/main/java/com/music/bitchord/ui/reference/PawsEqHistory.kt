package com.music.bitchord.ui.reference

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** Everything the EQ hub can change, at one moment. Volume is left out: it is the phone's own level. */
data class PawsHubSnapshot(
    val eq: PowerampEqState,
    val mseb: MsebState,
    val presetName: String,
    val presetId: String?,
)

/**
 * Undo for the EQ hub. It watches the published state rather than each
 * control, so presets, imports and AutoEq curves can be undone too. Changes
 * closer together than [GROUP_MS] (a drag) are one step.
 */
class PawsEqHistory {
    private val past = ArrayDeque<PawsHubSnapshot>()
    private var last: PawsHubSnapshot? = null
    private var lastChangeMs = Long.MIN_VALUE / 2
    private var restoring: PawsHubSnapshot? = null
    private var restoreBy = 0L

    var canUndo by mutableStateOf(false)
        private set

    fun record(now: PawsHubSnapshot, timeMs: Long) {
        restoring?.let { target ->
            // EQ, sound character and preset arrive from separate flows: the
            // steps in between belong to the undo and are not edits.
            if (now == target || timeMs > restoreBy) restoring = null
            last = now
            return
        }
        val before = last
        last = now
        if (before == null || before == now) return
        if (timeMs - lastChangeMs > GROUP_MS) {
            past.addLast(before)
            if (past.size > MAX_STEPS) past.removeFirst()
            canUndo = true
        }
        lastChangeMs = timeMs
    }

    fun undo(timeMs: Long): PawsHubSnapshot? {
        val target = past.removeLastOrNull() ?: return null
        canUndo = past.isNotEmpty()
        lastChangeMs = Long.MIN_VALUE / 2
        if (target != last) {
            restoring = target
            restoreBy = timeMs + RESTORE_MS
        }
        return target
    }

    companion object {
        const val GROUP_MS = 500L
        const val RESTORE_MS = 1000L
        const val MAX_STEPS = 50
    }
}
