package com.music.bitchord.data.settings

/**
 * How a stream is asked for. Three choices, each a different file:
 *
 * - [DOLBY]: the Atmos mix where a song has one, and [LOSSLESS] where it has none.
 * - [LOSSLESS]: the song's own master, bit for bit.
 * - [LOW]: Apple's AAC 256, for a metered connection; from YouTube, its smallest copy ([maxKbps]).
 *
 * There used to be "High" and "Medium" as well, with sizes of their own on the
 * label. Both were answered with the very same lossless file, at twice to four
 * times the promised data (2026-12-25), so whoever had chosen one is on
 * [LOSSLESS] now and hears what they heard before.
 *
 * [hourly] is what an hour of listening costs in data. The last entry is the
 * best one: the picker shows them in reverse.
 */
enum class AudioQuality(
    val maxKbps: Int,
    val label: String,
    val detail: String,
    val hourly: String,
) {
    LOW(64, "Data saver", "AAC 256 kbps, uses the least data", "115 MB/hr"),
    LOSSLESS(Int.MAX_VALUE, "Lossless", "Up to 24-bit/192 kHz; Hi-Res songs use more", "300+ MB/hr"),
    DOLBY(Int.MAX_VALUE, "Dolby Atmos", "Atmos where a song has it, otherwise Lossless", "350 MB/hr"),
    ;
}

/** The surface that was last open inside the expanded player. */
enum class LastPlayerScreen {
    MAIN,
    LYRICS,
    QUEUE,
}
