package com.music.bitchord.playback.audio

import com.music.bitchord.ui.reference.MsebState
import com.music.bitchord.ui.reference.PowerampEqState
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * The EQ hub and Sound Character belong to listeners with the Auris Apple
 * addon (2026-12-15, user). Without it the hub cannot be opened, so nothing
 * saved in it may go on shaping the sound either: every stage it controls is
 * off. The saved settings are untouched and return with the addon.
 */
internal object HubLock {
    val locked: Boolean
        get() = !com.music.bitchord.data.apple.AppleManifestLocator.memberFeatures

    @Volatile private var eqCache: Pair<PowerampEqState, PowerampEqState>? = null
    @Volatile private var msebCache: Pair<MsebState, MsebState>? = null

    fun eq(saved: PowerampEqState, locked: Boolean = this.locked): PowerampEqState {
        if (!locked) return saved
        eqCache?.let { if (it.first === saved) return it.second }
        val off = PowerampEqState(equEnabled = false, toneEnabled = false, volume = saved.volume, tempo = saved.tempo)
        eqCache = saved to off
        return off
    }

    fun mseb(saved: MsebState, locked: Boolean = this.locked): MsebState {
        if (!locked) return saved
        msebCache?.let { if (it.first === saved) return it.second }
        val off = saved.copy(enabled = false)
        msebCache = saved to off
        return off
    }
}

/**
 * "Hold to compare" in the EQ hub: while [bypassed], the DSP renders without
 * EQ, tone, reverb, compressor and sound character.
 *
 * Held in memory only. No setting or preset is written, so Auto Save cannot
 * store the bypass and nothing has to be put back if the app dies mid-hold.
 * The limiter, balance, stereo width and mono stay as they are.
 */
object EffectsCompare {
    val bypassed = MutableStateFlow(false)

    @Volatile private var eqCache: Pair<PowerampEqState, PowerampEqState>? = null
    @Volatile private var msebCache: Pair<MsebState, MsebState>? = null

    // One copy per saved state: the processor rebuilds its filters when the
    // object changes, so it must not get a new one every block.
    internal fun eq(saved: PowerampEqState): PowerampEqState {
        if (!bypassed.value) return saved
        eqCache?.let { if (it.first === saved) return it.second }
        val off = saved.copy(
            equEnabled = false,
            toneEnabled = false,
            reverb = saved.reverb.copy(enabled = false),
            compressor = saved.compressor.copy(enabled = false),
        )
        eqCache = saved to off
        return off
    }

    internal fun mseb(saved: MsebState): MsebState {
        if (!bypassed.value) return saved
        msebCache?.let { if (it.first === saved) return it.second }
        val off = saved.copy(enabled = false)
        msebCache = saved to off
        return off
    }
}
