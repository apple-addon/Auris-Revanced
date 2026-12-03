package com.music.bitchord.ui.reference

/** Pure atomic updates. The caller persists the returned snapshot and forwards it to native audio. */
object PowerampEqReducer {
    fun updateBand(
        state: PowerampEqState,
        index: Int,
        update: (PowerampEqBand) -> PowerampEqBand,
    ): PowerampEqState {
        val current = state.normalized()
        if (index !in current.bands.indices) return current
        return current.copy(
            bands = current.bands.mapIndexed { bandIndex, band ->
                if (bandIndex == index) update(band).normalized() else band
            },
        )
    }

    /**
     * Atomic per-channel band edit. L+R writes [PowerampEqState.bands]; L/R write the
     * matching override list, starting from the linked bands when that override is null.
     */
    fun updateChannelBand(
        state: PowerampEqState,
        channel: PowerampChannelMode,
        index: Int,
        update: (PowerampEqBand) -> PowerampEqBand,
    ): PowerampEqState {
        val current = state.normalized()
        val source = current.effectiveBands(channel)
        if (index !in source.indices) return current
        val updated = source.mapIndexed { bandIndex, band ->
            if (bandIndex == index) update(band).normalized() else band
        }
        return when (channel) {
            PowerampChannelMode.L_PLUS_R -> current.copy(bands = updated)
            PowerampChannelMode.LEFT -> current.copy(leftBands = updated)
            PowerampChannelMode.RIGHT -> current.copy(rightBands = updated)
        }
    }

    fun setChannelMode(state: PowerampEqState, mode: PowerampChannelMode): PowerampEqState =
        state.normalized().copy(channelMode = mode)

    /**
     * Resizes every band list to [count], clamped into 5..32. Centers are regenerated
     * logarithmically across 20 Hz..20 kHz; the existing gain curve is interpolated onto
     * them, so growing 10 -> 32 (or adding B6..B31) never pads repeated 20 kHz bands.
     */
    fun setBandCount(state: PowerampEqState, count: Int): PowerampEqState {
        val current = state.normalized()
        val target = count.coerceIn(PowerampEqDefaults.MIN_BAND_COUNT, PowerampEqDefaults.MAX_BAND_COUNT)
        return current.copy(
            bands = current.bands.resizedTo(target),
            leftBands = current.leftBands?.resizedTo(target),
            rightBands = current.rightBands?.resizedTo(target),
        )
    }

    fun addBand(state: PowerampEqState): PowerampEqState {
        val current = state.normalized()
        return setBandCount(current, current.bands.size + 1)
    }

    /** Deletes band [index] from every list, but never below [PowerampEqDefaults.MIN_BAND_COUNT]. */
    fun removeBand(state: PowerampEqState, index: Int): PowerampEqState {
        val current = state.normalized()
        if (current.bands.size <= PowerampEqDefaults.MIN_BAND_COUNT) return current
        if (index !in current.bands.indices) return current
        fun remove(list: List<PowerampEqBand>?): List<PowerampEqBand>? = list?.let {
            if (it.size <= PowerampEqDefaults.MIN_BAND_COUNT || index !in it.indices) it
            else it.filterIndexed { bandIndex, _ -> bandIndex != index }
        }
        return current.copy(
            bands = current.bands.filterIndexed { bandIndex, _ -> bandIndex != index },
            leftBands = remove(current.leftBands),
            rightBands = remove(current.rightBands),
        )
    }

    fun setPreamp(state: PowerampEqState, value: Float): PowerampEqState =
        state.normalized().copy(
            preampDb = value.finiteOr(0f)
                .coerceIn(PowerampEqDefaults.MIN_PREAMP_DB, PowerampEqDefaults.MAX_PREAMP_DB),
        )

    fun setBass(state: PowerampEqState, value: Float): PowerampEqState =
        state.normalized().copy(bassGain = value.unitOr(0f))

    fun setTreble(state: PowerampEqState, value: Float): PowerampEqState =
        state.normalized().copy(trebleGain = value.unitOr(0f))

    fun setBalance(state: PowerampEqState, value: Float): PowerampEqState =
        state.normalized().copy(balance = value.finiteOr(0f).coerceIn(-1f, 1f))

    fun setStereoWidth(state: PowerampEqState, value: Float): PowerampEqState =
        state.normalized().copy(stereoWidth = value.unitOr(0f))

    fun setTempo(state: PowerampEqState, value: Float): PowerampEqState =
        state.normalized().copy(tempo = value.finiteOr(1f).coerceIn(0.5f, 3f))

    fun setVolume(state: PowerampEqState, value: Float): PowerampEqState =
        state.normalized().copy(volume = value.unitOr(1f))

    fun updateReverb(
        state: PowerampEqState,
        update: (PowerampReverbState) -> PowerampReverbState,
    ): PowerampEqState = state.normalized().let { current ->
        current.copy(reverb = update(current.reverb).normalized())
    }

    /** Atomic single-knob update routed through the knob's native parameter id. */
    fun setReverbKnob(
        state: PowerampEqState,
        knob: PowerampReverbKnob,
        value: Float,
    ): PowerampEqState = updateReverb(state) { it.withKnob(knob, value) }

    /** Applies one of the eight exact PAWS built-ins; enable state comes from the preset. */
    fun applyReverbBuiltIn(state: PowerampEqState, builtIn: PowerampReverbBuiltIn): PowerampEqState =
        state.normalized().copy(reverb = builtIn.toState().normalized())

    /**
     * Enables reverb with an audible starting room when every knob is still at
     * its zero default. A toggle that produces no sound until the listener
     * also discovers the Mix knob reads as broken.
     */
    fun setReverbEnabled(state: PowerampEqState, enabled: Boolean): PowerampEqState =
        updateReverb(state) { current ->
            if (enabled && current.isNeutral()) {
                PowerampReverbBuiltIns.byName("Light Reverb")?.toState()
                    ?: current.copy(enabled = true, mix = 0.35f)
            } else {
                current.copy(enabled = enabled)
            }
        }

    private fun PowerampReverbState.isNeutral(): Boolean =
        damp == 0f && filter == 0f && fade == 0f && preDelay == 0f &&
            preDelayMix == 0f && size == 0f && mix == 0f

    fun updateCompressor(
        state: PowerampEqState,
        update: (PowerampCompressorState) -> PowerampCompressorState,
    ): PowerampEqState = state.normalized().let { current ->
        current.copy(compressor = update(current.compressor).normalized())
    }

    fun resetReverb(state: PowerampEqState): PowerampEqState = state.normalized().copy(
        reverb = PowerampReverbState(enabled = state.reverb.enabled),
    )

}
