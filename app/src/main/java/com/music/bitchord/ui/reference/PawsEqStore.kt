package com.music.bitchord.ui.reference

import android.content.Context
import com.music.bitchord.data.settings.decodePowerampEqSnapshot
import com.music.bitchord.data.settings.encodePowerampEqSnapshot
import kotlin.math.log10

/**
 * The equalizer's own library: the listener's saved presets, saved reverb
 * rooms and the editor lock. Kept apart from the live snapshot in AppSettings,
 * which stays the one thing the audio path reads.
 */
internal object PawsEqStore {
    private const val PREFS = "paws_eq_library"
    private const val KEY_ORDER = "eq_order"
    private const val EQ_PREFIX = "eq:"
    private const val REVERB_ORDER = "reverb_order"
    private const val REVERB_PREFIX = "rv:"
    private const val KEY_LOCK = "locked"
    private const val SEP = "\u001F"

    const val USER_ID_PREFIX = "u:"

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun userPresetNames(context: Context): List<String> =
        prefs(context).getString(KEY_ORDER, null)?.split(SEP)?.filter { it.isNotEmpty() } ?: emptyList()

    fun loadUserPreset(context: Context, name: String): PowerampEqState? =
        prefs(context).getString(EQ_PREFIX + name, null)?.let(::decodePowerampEqSnapshot)

    fun saveUserPreset(context: Context, name: String, state: PowerampEqState) {
        val names = userPresetNames(context).filterNot { it == name } + name
        prefs(context).edit()
            .putString(EQ_PREFIX + name, encodePowerampEqSnapshot(state.normalized()))
            .putString(KEY_ORDER, names.joinToString(SEP))
            .apply()
    }

    fun deleteUserPreset(context: Context, name: String) {
        prefs(context).edit()
            .remove(EQ_PREFIX + name)
            .putString(KEY_ORDER, userPresetNames(context).filterNot { it == name }.joinToString(SEP))
            .apply()
    }

    fun renameUserPreset(context: Context, from: String, to: String) {
        val state = loadUserPreset(context, from) ?: return
        val names = userPresetNames(context).map { if (it == from) to else it }.distinct()
        prefs(context).edit()
            .remove(EQ_PREFIX + from)
            .putString(EQ_PREFIX + to, encodePowerampEqSnapshot(state))
            .putString(KEY_ORDER, names.joinToString(SEP))
            .apply()
    }

    fun reverbPresetNames(context: Context): List<String> =
        prefs(context).getString(REVERB_ORDER, null)?.split(SEP)?.filter { it.isNotEmpty() } ?: emptyList()

    fun loadReverbPreset(context: Context, name: String): PowerampReverbState? =
        prefs(context).getString(REVERB_PREFIX + name, null)?.let { raw ->
            val v = raw.split(',').mapNotNull { it.toFloatOrNull() }
            if (v.size != 7) null else PowerampReverbState(
                enabled = true,
                damp = v[0], filter = v[1], fade = v[2], preDelay = v[3],
                preDelayMix = v[4], size = v[5], mix = v[6],
            ).normalized()
        }

    fun saveReverbPreset(context: Context, name: String, reverb: PowerampReverbState) {
        val r = reverb.normalized()
        val names = reverbPresetNames(context).filterNot { it == name } + name
        prefs(context).edit()
            .putString(
                REVERB_PREFIX + name,
                listOf(r.damp, r.filter, r.fade, r.preDelay, r.preDelayMix, r.size, r.mix).joinToString(","),
            )
            .putString(REVERB_ORDER, names.joinToString(SEP))
            .apply()
    }

    /** Every preset as it is kept, under "preset/<name>" or "reverb/<name>". */
    fun raw(context: Context): Map<String, String> {
        val now = prefs(context)
        return userPresetNames(context).mapNotNull { name -> now.getString(EQ_PREFIX + name, null)?.let { "preset/$name" to it } }.toMap() +
            reverbPresetNames(context).mapNotNull { name -> now.getString(REVERB_PREFIX + name, null)?.let { "reverb/$name" to it } }
    }

    /** Takes over presets in the shape of [raw]; null deletes one. One that cannot be read is left out. */
    fun takeRaw(context: Context, changes: Map<String, String?>) {
        val now = prefs(context)
        val names = LinkedHashSet(userPresetNames(context))
        val reverbs = LinkedHashSet(reverbPresetNames(context))
        now.edit().apply {
            changes.forEach { (key, value) ->
                val name = key.substringAfter('/')
                val (list, prefix) = if (key.startsWith("preset/")) names to EQ_PREFIX else reverbs to REVERB_PREFIX
                if (value == null) {
                    list -= name
                    remove(prefix + name)
                } else if (prefix == REVERB_PREFIX || runCatching { decodePowerampEqSnapshot(value) }.getOrNull() != null) {
                    list += name
                    putString(prefix + name, value)
                }
            }
            putString(KEY_ORDER, names.joinToString(SEP))
            putString(REVERB_ORDER, reverbs.joinToString(SEP))
        }.apply()
    }

    /** Puts the presets of a backup beside the ones here; one of the same name is replaced. */
    fun restore(context: Context, values: Map<String, Any?>) {
        if (values.isEmpty()) return
        val now = prefs(context)
        now.edit().apply {
            values.forEach { (key, value) ->
                when {
                    value is String && (key.startsWith(EQ_PREFIX) || key.startsWith(REVERB_PREFIX)) -> putString(key, value)
                    value is String && (key == KEY_ORDER || key == REVERB_ORDER) ->
                        putString(key, (now.getString(key, null).orEmpty().split(SEP) + value.split(SEP)).filter { it.isNotEmpty() }.distinct().joinToString(SEP))
                    value is Boolean && key == KEY_LOCK -> putBoolean(key, value)
                }
            }
        }.apply()
    }

    fun isLocked(context: Context): Boolean = prefs(context).getBoolean(KEY_LOCK, false)

    fun setLocked(context: Context, locked: Boolean) {
        prefs(context).edit().putBoolean(KEY_LOCK, locked).apply()
    }
}

/**
 * Poweramp's sixteen built-in graphic presets, copied value for value from
 * the PAWS app's own preset table. Band values there are fractions of 15 dB,
 * the preamp a linear gain, and bass/treble the tone knobs' 0..1 travel.
 */
internal object PawsBuiltInPresets {
    const val ID_PREFIX = "builtin:"

    private val TABLE = listOf(
        "Bass" to "bass=0.15;31=0.39;62=0.39;125=0.2;250=0.0;500=-0.1;1K=-0.1;2K=0;4K=0;8K=0;16K=0;preamp=1",
        "Bass Extreme" to "bass=0.60;31=0.4;62=0.4;125=0.33;250=0.0;500=-0.1;1K=-0.1;2K=0;4K=0;8K=0;16K=0;preamp=.8",
        "Bass & Treble" to "bass=0.15;treble=0.20;31=0.39;62=0.39;125=0.2;250=0.0;500=-0.1;1K=-0.1;2K=0;4K=0.1;8K=0.39;16K=0.39;preamp=1",
        "Classical" to "31=0;62=0;125=0;250=0;500=0;1K=0;2K=-0.2;4K=-0.2;8K=-0.2;16K=-.3;preamp=1",
        "Dance" to "31=0.39;62=0.21;125=0.141;250=0;500=0;1K=-0.178;2K=-0.132;4K=-0.146;8K=-0.04;16K=0.007;preamp=1",
        "Flat" to "31=0;62=0;125=0;250=0;500=0;1K=0;2K=0;4K=0;8K=0;16K=0;preamp=1",
        "Speaker (Loud)" to "31=-0.19;62=-0.19;125=0.169;250=0.241;500=0.317;1K=0.312;2K=0.399;4K=0.3999;8K=0.2;16K=0.2;preamp=1.6",
        "Rock" to "31=0.39;62=0.213;125=0.086;250=-0.199;500=-0.15;1K=0.15;2K=0.24;4K=0.39;8K=0.39;16K=0.39;preamp=1",
        "Techno" to "31=0.39;62=0.39;125=0;250=-0.19;500=-0.143;1K=0;2K=0.24;4K=0.492;8K=0.516;16K=0.499;preamp=1",
        "Treble" to "31=-0.2;62=-0.2;125=-0.2;250=-0.2;500=-0.1;1K=-0.1;2K=0;4K=0.42;8K=.64;16K=.82;preamp=1",
        "Live" to "31=-0.30;62=-0.25;125=0.15;250=0.15;500=0.15;1K=0.15;2K=0.14;4K=0.1;8K=0.1;16K=0.1;preamp=1",
        "Middle" to "31=-0.30;62=-0.3;125=-0.1;250=0.1;500=0.3;1K=0.3;2K=0.1;4K=0;8K=-0.3;16K=-0.4;preamp=1",
        "Soft Bass" to "31=0.2;62=0.2;125=0.2;250=0.0;500=-0.2;1K=-0.2;2K=0;4K=0;8K=0;16K=0;preamp=1",
        "Pop" to "31=0.1;62=0.3;125=0.39;250=0.2;500=0.1;1K=0.0;2K=0.0;4K=0.0;8K=0.1;16K=0.2;preamp=1",
        "Soft" to "31=0.3691548;62=0.1653552;125=0.058627367;250=-0.17592722;500=-0.3307554;1K=-0.70558697;2K=-0.8295697;4K=-0.8890234;8K=-0.7044911;16K=-0.44787562;preamp=1",
        "Soft Treble" to "31=0.0;62=0.0;125=-0.3;250=-0.3;500=-0.3;1K=-0.3;2K=-0.2;4K=0.0;8K=0.3;16K=0.3;preamp=1",
    )

    private val BAND_KEYS = listOf("31", "62", "125", "250", "500", "1K", "2K", "4K", "8K", "16K")

    data class BuiltIn(
        val name: String,
        val gainsDb: List<Float>,
        val preampDb: Float,
        val bass: Float,
        val treble: Float,
    ) {
        val id: String get() = ID_PREFIX + name

        fun applyTo(base: PowerampEqState): PowerampEqState = base.copy(
            parametricMode = false,
            extendedRange = false,
            preampDb = preampDb,
            bands = PowerampEqDefaults.frequenciesHz.mapIndexed { i, f -> PowerampEqBand(f, gainsDb[i]) },
            leftBands = null,
            rightBands = null,
            channelMode = PowerampChannelMode.L_PLUS_R,
            bassGain = bass,
            trebleGain = treble,
        ).normalized()
    }

    val ALL: List<BuiltIn> = TABLE.map { (name, raw) ->
        val map = raw.split(';').mapNotNull { part ->
            val kv = part.split('=')
            if (kv.size == 2) kv[0].trim() to (kv[1].trim().toFloatOrNull() ?: 0f) else null
        }.toMap()
        BuiltIn(
            name = name,
            gainsDb = BAND_KEYS.map { (map[it] ?: 0f) * 15f },
            preampDb = (map["preamp"] ?: 1f).let { if (it > 0f) 20f * log10(it) else 0f },
            bass = map["bass"] ?: 0f,
            treble = map["treble"] ?: 0f,
        )
    }

    fun byId(id: String): BuiltIn? = ALL.firstOrNull { it.id == id }
}
