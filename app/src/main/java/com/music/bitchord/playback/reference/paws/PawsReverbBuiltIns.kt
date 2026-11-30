package com.music.bitchord.playback.reference.paws

/**
 * Original XML parameter IDs for Damp, Filter, Fade, PreDelay, PreDelayMix, Size, Mix.
 * [PawsControlState.reverbValues] is stored in that visual order, so index i is routed
 * to native parameter [PAWS_REVERB_PARAMETER_IDS][i].
 */
internal val PAWS_REVERB_PARAMETER_IDS = intArrayOf(7, 2, 3, 4, 6, 1, 5)

/** Visual order of the seven reverb knobs, matching the original reverb tab layout. */
internal val PAWS_REVERB_VISUAL_ORDER = listOf("Damp", "Filter", "Fade", "PreDelay", "PreDelayMix", "Size", "Mix")

/**
 * One exact reverb built-in from `docs/native_audit/discovered_contracts.json`
 * (`paws.reverb.builtIns`). [valuesByParameterId] is indexed by parameter id - 1,
 * i.e. index 0 = id 1 (Size) ... index 6 = id 7 (Damp).
 */
data class PawsReverbBuiltIn(
    val id: Int,
    val name: String,
    val valuesByParameterId: FloatArray,
) {
    init {
        require(valuesByParameterId.size == 7) { "PAWS reverb built-in needs seven values" }
    }

    /**
     * Values in [PawsControlState.reverbValues] visual order
     * [Damp, Filter, Fade, PreDelay, PreDelayMix, Size, Mix], mapped through
     * [PAWS_REVERB_PARAMETER_IDS].
     */
    fun toControlValues(): FloatArray = FloatArray(7) { index ->
        valuesByParameterId[PAWS_REVERB_PARAMETER_IDS[index] - 1]
    }

    override fun equals(other: Any?): Boolean =
        other is PawsReverbBuiltIn && other.id == id && other.name == name &&
            other.valuesByParameterId.contentEquals(valuesByParameterId)

    override fun hashCode(): Int = id * 31 + name.hashCode()
}

/** The exact eight reverb built-ins recovered from the packaged PAWS host. */
object PawsReverbBuiltIns {
    val ALL: List<PawsReverbBuiltIn> = listOf(
        PawsReverbBuiltIn(
            id = 1000,
            name = "Auditorium",
            valuesByParameterId = floatArrayOf(
                0.99273175f, 0.6207867f, 0.8282098f, 0.44543958f,
                0.3755351f, 0.7394479f, 0.8401153f,
            ),
        ),
        PawsReverbBuiltIn(
            id = 999,
            name = "Great Hall",
            valuesByParameterId = floatArrayOf(
                0.02965866f, 0.109779954f, 1.0f, 0.03626263f,
                0.47f, 0.43655583f, 0.98939615f,
            ),
        ),
        PawsReverbBuiltIn(
            id = 998,
            name = "Small Room",
            valuesByParameterId = floatArrayOf(
                0.0f, 0.6970213f, 0.81444156f, 0.0f,
                0.5f, 0.0f, 0.89834315f,
            ),
        ),
        PawsReverbBuiltIn(
            id = 997,
            name = "Echo",
            valuesByParameterId = floatArrayOf(
                0.51898223f, 0.7093144f, 0.0f, 0.94572f,
                0.44f, 0.5255431f, 0.2586396f,
            ),
        ),
        PawsReverbBuiltIn(
            id = 996,
            name = "Light Reverb",
            valuesByParameterId = floatArrayOf(
                0.0f, 1.0f, 1.0f, 0.0f,
                0.32f, 0.62293524f, 0.5294075f,
            ),
        ),
        PawsReverbBuiltIn(
            id = 995,
            name = "Scene",
            valuesByParameterId = floatArrayOf(
                0.7267943f, 0.905343f, 0.27195704f, 0.54128265f,
                0.37f, 0.5830082f, 0.36289334f,
            ),
        ),
        PawsReverbBuiltIn(
            id = 994,
            name = "Stadium",
            valuesByParameterId = floatArrayOf(
                0.6020329f, 0.801616f, 0.3168983f, 0.25056827f,
                0.3750593f, 0.34842435f, 0.44140986f,
            ),
        ),
        PawsReverbBuiltIn(
            id = 993,
            name = "Studio",
            valuesByParameterId = floatArrayOf(
                0.24476308f, 0.7045222f, 0.5030038f, 0.12124112f,
                0.45f, 0.42505726f, 0.41231552f,
            ),
        ),
    )

    fun byId(id: Int): PawsReverbBuiltIn? = ALL.firstOrNull { it.id == id }

    fun byName(name: String): PawsReverbBuiltIn? = ALL.firstOrNull { it.name.equals(name, ignoreCase = true) }
}
