package com.music.bitchord.playback.preset

/** PAWS band type values stored in the low byte of each PaP v1 band descriptor. */
enum class PawsBandType(val wireValue: Int) {
    BASS(0),
    TREBLE(1),
    GRAPHIC(2),
    PEAKING(3),
    LOW_SHELF(4),
    HIGH_SHELF(5)
}

/** One PAWS `com.auris.dsp.data.Band`, with values in the same units as PAWS JSON export. */
data class PawsBand(
    val type: PawsBandType,
    val channels: Int,
    val frequencyHz: Int,
    val gain: Float,
    val enabled: Boolean,
    /** Present only for parametric non-tone bands. */
    val q: Float? = null,
    /** Raw packed PAWS/Android color integer; present only when Q is present. */
    val color: Int? = null,
)

/**
 * One headphone correction as the equalizer takes it.
 *
 * [bands] includes PAWS's two leading tone records (bass and treble). [regularBands] is the
 * 32-band graphic or 10-band parametric AutoEq correction. [preamp] is PAWS's raw preamp value,
 * not a value relabeled as HiBy dB. This is configuration data only: no filtering is performed.
 */
data class PawsEqParameters(
    val parametric: Boolean,
    val preamp: Float,
    val bands: List<PawsBand>,
) {
    val regularBands: List<PawsBand> get() = bands.drop(2)
}
