package com.music.bitchord.data.apple

import android.content.SharedPreferences
import androidx.core.content.edit
import androidx.media3.common.MimeTypes

/*
 * What a viewer chooses for a film, each thing by itself and once. A film's lists name every language three times (in
 * Atmos, in 5.1, in stereo) and every size once per bitrate: as they came, that was a page to scroll through for every
 * film (the user, 2026-12-30).
 */

/** What a film's sound comes in, the richest first. */
internal enum class SoundFormat(val title: String, private val mimeTypes: List<String>) {
    ATMOS("Dolby Atmos", listOf(MimeTypes.AUDIO_E_AC3_JOC)),
    DOLBY_51("Dolby 5.1", listOf(MimeTypes.AUDIO_E_AC3, MimeTypes.AUDIO_AC3)),
    FIVE_ONE("5.1", listOf(MimeTypes.AUDIO_AAC)),
    STEREO("Stereo", listOf(MimeTypes.AUDIO_AAC)),
    ;

    /** For the player: this one, then the plainer ones, then the richer ones. */
    val order: List<String>
        get() = (entries.filter { it >= this } + entries.filter { it < this }.reversed()).flatMap { it.mimeTypes }.distinct()

    companion object {
        fun of(mime: String?, channels: Int, label: String = ""): SoundFormat = when {
            mime == MimeTypes.AUDIO_E_AC3_JOC || label.contains("atmos", ignoreCase = true) -> ATMOS
            channels in 1..2 -> STEREO
            mime == MimeTypes.AUDIO_E_AC3 || mime == MimeTypes.AUDIO_AC3 -> DOLBY_51
            channels > 2 -> FIVE_ONE
            label.contains("5.1") -> DOLBY_51
            else -> STEREO
        }

        /** Of [there], what comes closest to [wanted]: itself, else the next plainer one, else the plainest there is. */
        fun nearest(there: Collection<SoundFormat>, wanted: SoundFormat): SoundFormat? =
            there.filter { it >= wanted }.minOrNull() ?: there.maxOrNull()
    }
}

private val FORMAT_IN_NAME = Regex(
    """\s*[(\[,·-]?\s*(dolby\s+atmos|dolby(\s+digital)?(\s+plus)?(\s+5\.1)?|5\.1(\s+surround)?|stereo)\s*[)\]]?\s*$""",
    RegexOption.IGNORE_CASE,
)

/** "English (Dolby Atmos)" is English; "English (Audio Description)" stays what it is. */
internal fun languageName(label: String): String {
    val name = label.replace(FORMAT_IN_NAME, "").trim()
    return when {
        name.isEmpty() -> label.trim()
        name.count { it == '(' } > name.count { it == ')' } -> "$name)"
        else -> name
    }
}

private fun plainTag(tag: String) = tag.substringBefore('-').substringBefore('_').lowercase()

/** [all] in two parts: the languages of [yours], in that order, and the others by name. */
internal fun <T> yoursFirst(
    all: List<T>,
    yours: List<String>,
    tag: (T) -> String,
    name: (T) -> String,
): Pair<List<T>, List<T>> {
    val order = yours.map(::plainTag).filter { it.isNotEmpty() && it != "und" }.distinct()
    val (mine, others) = all.partition { plainTag(tag(it)) in order }
    return mine.sortedBy { order.indexOf(plainTag(tag(it))) } to others.sortedBy { name(it).lowercase() }
}

/** Sizes of a picture as people name them. */
internal object PictureSizes {
    private val ALL = listOf("4K", "1440p", "1080p", "720p", "540p", "480p", "360p", "240p")

    /** By its 16:9 class, so a 3840x1600 scope film is "4K", not "1600p". */
    fun of(width: Int, height: Int): String {
        if (width <= 0 && height <= 0) return ""
        val lines = maxOf(height, Math.round(width * 9f / 16f))
        return when {
            lines >= 2000 -> "4K"
            lines >= 1400 -> "1440p"
            lines >= 1000 -> "1080p"
            lines >= 700 -> "720p"
            lines >= 520 -> "540p"
            lines >= 460 -> "480p"
            lines >= 300 -> "360p"
            else -> "240p"
        }
    }

    /** A size as an older version kept it ("313p") by the name it has now; "" for none. */
    fun known(size: String): String =
        if (size in ALL) size else size.removeSuffix("p").toIntOrNull()?.let { of(0, it) }.orEmpty()

    fun sorted(sizes: Collection<String>): List<String> = sizes.distinct().filter { it in ALL }.sortedBy(ALL::indexOf)

    /** Of [there], the one to take for [wanted]: itself, else the next smaller one, else the smallest there is. */
    fun nearest(there: Collection<String>, wanted: String): String? {
        val sizes = sorted(there)
        return sizes.firstOrNull { ALL.indexOf(it) >= ALL.indexOf(wanted) } ?: sizes.lastOrNull()
    }

    /**
     * What can be chosen: the sizes [here], those [seen] in this title before, and of a film the smaller ones the
     * server has in lists of their own (a film's 4K list holds nothing but 4K).
     */
    fun offered(here: Collection<String>, seen: Collection<String>, film: Boolean): List<String> {
        val known = sorted(here + seen)
        if (!film || known.isEmpty()) return known
        val least = ALL.indexOf(known.last())
        return known + OWN_LISTS.filter { ALL.indexOf(it) > least }
    }

    private val OWN_LISTS = listOf("1080p", "720p", "540p")

    /** The height to ask the server for so that [size] is in the list; 0 for no limit. */
    fun most(size: String): Int = when (ALL.indexOf(size)) {
        -1, 0, 1 -> 0
        2, 3 -> 1080
        else -> 540
    }
}

/** Chosen in one film, in force in the next ones. */
internal class KeptChoices(private val prefs: SharedPreferences) {
    /** The picture's size; "" for Auto. */
    var size: String
        get() = if (prefs.getInt(HEIGHT, 0) <= 0) "" else PictureSizes.known(prefs.getString(LABEL, "").orEmpty().substringBefore("  "))
        set(value) = prefs.edit {
            putInt(HEIGHT, if (value.isEmpty()) 0 else 1)
            putString(LABEL, value)
        }

    /** What the sound comes in; null until one was chosen. */
    var sound: SoundFormat?
        get() = SoundFormat.entries.firstOrNull { it.name == prefs.getString(SOUND, "") }
        set(value) = prefs.edit { putString(SOUND, value?.name.orEmpty()) }

    val language: String get() = prefs.getString(LANGUAGE, "").orEmpty()
    val languageRoles: Int get() = prefs.getInt(LANGUAGE_ROLES, 0)

    /** [roles]: a description for the blind and the like, as the player marks them. */
    fun keepLanguage(tag: String, roles: Int) = prefs.edit {
        putString(LANGUAGE, tag)
        putInt(LANGUAGE_ROLES, roles)
    }

    /** "" for no subtitles. */
    val subtitles: String get() = prefs.getString(SUBTITLES, "").orEmpty()
    val subtitleRoles: Int get() = prefs.getInt(SUBTITLE_ROLES, 0)

    fun keepSubtitles(tag: String, roles: Int) = prefs.edit {
        putString(SUBTITLES, tag)
        putInt(SUBTITLE_ROLES, roles)
    }

    companion object {
        const val FILE = "video_player"
        private const val HEIGHT = "video_quality_height"
        private const val LABEL = "video_quality_label"
        private const val SOUND = "sound_format"
        private const val LANGUAGE = "sound_language"
        private const val LANGUAGE_ROLES = "sound_roles"
        private const val SUBTITLES = "subtitle_language"
        private const val SUBTITLE_ROLES = "subtitle_roles"
    }
}
