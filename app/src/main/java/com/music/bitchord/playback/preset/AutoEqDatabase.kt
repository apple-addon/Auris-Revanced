package com.music.bitchord.playback.preset

import android.content.Context

data class AutoEqEntry(
    val id: Long,
    val name: String,
    val source: String,
    val parametric: Boolean,
)

/** One headphone's correction. Configuration only: nothing is filtered here. */
data class AutoEqPreset(
    val id: Long,
    val name: String,
    val source: String,
    val parameters: PawsEqParameters,
) {
    val parametric: Boolean get() = parameters.parametric
    val preamp: Float get() = parameters.preamp
    val bands: List<PawsBand> get() = parameters.bands
    val regularBands: List<PawsBand> get() = parameters.regularBands
}

/**
 * The 17,703 headphone corrections in `assets/auto_eq.bin`, written by `tools/pack_auto_eq.py`.
 *
 * They came as an SQLite file of 7.3 MB, copied to the cache each time the page opened. Every number is still the same
 * (`AutoEqDatabaseTest` compares all rows with that file, now in the test resources); only the order on disk is another:
 * each column lies together, and a gain is a place in its band's table. A row is put together when it is asked for.
 */
class AutoEqDatabase internal constructor(private val bytes: ByteArray) {
    private var at = MAGIC.length

    private val count: Int
    private val graphicCount: Int
    private val frequencies: IntArray
    private val names: List<String>
    private val sources: List<String>
    private val sourceOf: Int
    private val kindOf: Int

    /** A row's place among the rows of its own kind. */
    private val placeOf: IntArray
    private val bandGains: List<FloatArray>
    private val gainPlaces: Int
    private val kinds: Int
    private val bandFrequencies: Int
    private val gains: FloatArray
    private val gainAt: Int
    private val qs: FloatArray
    private val qAt: Int
    private val colours: IntArray
    private val colourAt: Int

    init {
        require(bytes.size > MAGIC.length && String(bytes, 0, MAGIC.length, Charsets.US_ASCII) == MAGIC) { "not a file of headphone corrections" }
        count = u16()
        graphicCount = u16()
        val sourceCount = u16()
        frequencies = IntArray(GRAPHIC_BANDS) { u16() }
        val length = byte(at) or (byte(at + 1) shl 8) or (byte(at + 2) shl 16) or (byte(at + 3) shl 24)
        at += 4
        val texts = String(bytes, take(length), length, Charsets.UTF_8).split('\u0000')
        sources = texts.subList(0, sourceCount)
        names = texts.subList(sourceCount, texts.size)
        check(names.size == count) { "${names.size} names for $count rows" }
        sourceOf = take(count)
        kindOf = take(count)
        var graphic = 0
        placeOf = IntArray(count) { if (byte(kindOf + it) == 0) graphic++ else it - graphic }
        check(graphic == graphicCount) { "$graphic graphic rows, not $graphicCount" }
        val sizes = IntArray(GRAPHIC_BANDS) { u16() }
        val steps = planes(sizes.sum())
        var from = 0
        bandGains = sizes.map { size -> numbers(steps, from, size).also { from += size } }
        gainPlaces = take(graphicCount * GRAPHIC_BANDS * 2)
        val bands = (count - graphicCount) * PARAMETRIC_BANDS
        kinds = take(bands)
        bandFrequencies = take(bands * 2)
        gains = u16().let { numbers(planes(it), 0, it) }
        gainAt = take(bands * 2)
        qs = u16().let { numbers(planes(it), 0, it) }
        qAt = take(bands * 2)
        colours = planes(u16())
        colourAt = take(bands)
        check(at == bytes.size) { "${bytes.size - at} bytes too many" }
    }

    /** Every headphone, by name, then by who measured it. */
    fun list(): List<AutoEqEntry> {
        // SQLite's NOCASE, the order this list always had: only A to Z count as one with a to z.
        val name = names.map(::folded)
        val source = sources.map(::folded)
        return (0 until count).sortedWith { a, b ->
            var order = name[a].compareTo(name[b])
            if (order == 0) order = source[byte(sourceOf + a)].compareTo(source[byte(sourceOf + b)])
            if (order == 0) order = byte(kindOf + a) - byte(kindOf + b)
            if (order == 0) a - b else order
        }.map { AutoEqEntry(it + 1L, names[it], sources[byte(sourceOf + it)], byte(kindOf + it) == 1) }
    }

    fun get(id: Long): AutoEqPreset? {
        if (id !in 1..count) return null
        val row = (id - 1).toInt()
        val parametric = byte(kindOf + row) == 1
        val place = placeOf[row]
        val bands = ArrayList<PawsBand>(TONES.size + if (parametric) PARAMETRIC_BANDS else GRAPHIC_BANDS)
        bands += TONES
        if (parametric) {
            val rows = count - graphicCount
            repeat(PARAMETRIC_BANDS) {
                val n = it * rows + place
                bands += PawsBand(
                    type = PawsBandType.entries[byte(kinds + n)],
                    channels = 0,
                    frequencyHz = pair(bandFrequencies, rows * PARAMETRIC_BANDS, n),
                    gain = gains[pair(gainAt, rows * PARAMETRIC_BANDS, n)],
                    enabled = true,
                    q = qs[pair(qAt, rows * PARAMETRIC_BANDS, n)],
                    color = colours[byte(colourAt + n)],
                )
            }
        } else {
            repeat(GRAPHIC_BANDS) {
                val gain = bandGains[it][pair(gainPlaces, graphicCount * GRAPHIC_BANDS, place * GRAPHIC_BANDS + it)]
                bands += PawsBand(PawsBandType.GRAPHIC, channels = 0, frequencyHz = frequencies[it], gain = gain, enabled = true)
            }
        }
        return AutoEqPreset(id, names[row], sources[byte(sourceOf + row)], PawsEqParameters(parametric, preamp = 0f, bands = bands))
    }

    private fun byte(index: Int): Int = bytes[index].toInt() and 0xFF

    private fun take(length: Int): Int = at.also {
        at += length
        check(length >= 0 && at <= bytes.size) { "the file ends too early" }
    }

    private fun u16(): Int = take(2).let { byte(it) or (byte(it + 1) shl 8) }

    /** The [n]th number of two planes with [size] numbers each. */
    private fun pair(from: Int, size: Int, n: Int): Int = byte(from + n) or (byte(from + size + n) shl 8)

    private fun planes(size: Int): IntArray {
        val from = take(size * 4)
        return IntArray(size) { byte(from + it) or (byte(from + size + it) shl 8) or (byte(from + 2 * size + it) shl 16) or (byte(from + 3 * size + it) shl 24) }
    }

    /** Numbers from small to large, each as the step from the one before it. */
    private fun numbers(steps: IntArray, from: Int, size: Int): FloatArray {
        var key = 0
        return FloatArray(size) {
            key += steps[from + it]
            Float.fromBits(if (key >= 0) key else (-key - 1) or Int.MIN_VALUE)
        }
    }

    private fun folded(text: String): String = String(CharArray(text.length) { text[it].let { c -> if (c in 'A'..'Z') c + 32 else c } })

    companion object {
        const val ASSET_NAME = "auto_eq.bin"
        private const val MAGIC = "AEQ1"
        private const val GRAPHIC_BANDS = 32
        private const val PARAMETRIC_BANDS = 10

        /** Bass and treble, flat, in front of every correction. */
        private val TONES = listOf(
            PawsBand(PawsBandType.BASS, channels = 0, frequencyHz = 90, gain = 0f, enabled = false),
            PawsBand(PawsBandType.TREBLE, channels = 0, frequencyHz = 10_000, gain = 0f, enabled = false),
        )

        fun open(context: Context): AutoEqDatabase = AutoEqDatabase(context.assets.open(ASSET_NAME).use { it.readBytes() })
    }
}
