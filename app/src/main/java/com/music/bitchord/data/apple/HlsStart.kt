package com.music.bitchord.data.apple

/**
 * Which of a video's lists the player begins with, known before the player knows it.
 *
 * Media3 always loads the first picture list an index names, and only then chooses the quality and loads that one's
 * list. Apple's music videos name their smallest picture first (556 x 232 of twelve), its films their heaviest: every
 * start waited for a list nobody watched, up to 1.2 MB of it (2026-12-29). Put first here is the one the player will
 * choose, by the player's own rules; and because it is known, it is asked for at once.
 */
internal class HlsStart(
    /** What the line is taken to carry, in bits a second: what the player's own meter starts with. */
    private val carries: Long,
    /** The screen in pixels, either way round; null when unknown. */
    private val screen: Pair<Int, Int>? = null,
    /** What the viewer hears films in, when something was chosen. */
    private val heard: Heard? = null,
    /** The viewer's own choice out of these, when there is one. */
    private val wanted: ((List<Variant>) -> Variant?)? = null,
) {
    /** [language]: "" for the film's own; [format]: null for what the film has. */
    data class Heard(val language: String, val format: SoundFormat?)

    val hasChoice get() = wanted != null

    data class Variant(
        val line: Int,
        val uri: String,
        val bandwidth: Long,
        val width: Int,
        val height: Int,
        val codecs: String,
        val audioGroup: String,
    )

    /** The picture list to begin with, and the sound list that goes with it (null: the sound is in the picture's). */
    data class Pick(val variant: Variant, val audio: String?)

    fun pick(index: String): Pick? {
        val lines = index.split('\n')
        val all = variants(lines)
        if (all.isEmpty()) return null
        val variant = wanted?.invoke(all) ?: automatic(all)
        return Pick(variant, sound(lines, variant.audioGroup, heard))
    }

    /** [index] with [pick] in front of the other pictures; nothing else moves. */
    fun first(index: String, pick: Pick): String {
        val lines = index.split('\n').toMutableList()
        val top = lines.indexOfFirst { it.startsWith(VARIANT) }
        val at = pick.variant.line
        if (top < 0 || at <= top) return index
        val address = (at + 1 until lines.size).firstOrNull { lines[it].isNotBlank() && !lines[it].startsWith("#") } ?: return index
        val uri = lines.removeAt(address)
        val about = lines.removeAt(at)
        lines.add(top, uri)
        lines.add(top, about)
        return lines.joinToString("\n")
    }

    /** As Media3 chooses: one kind of picture, no more of it than the screen shows, the best the line carries. */
    private fun automatic(all: List<Variant>): Variant {
        val best = all.maxOf(::kind)
        val same = all.filter { kind(it) == best }
        val most = screen?.let { (w, h) -> pixelsWorthKeeping(same, w, h) } ?: Long.MAX_VALUE
        val fit = same.filter { it.width.toLong() * it.height <= most }.ifEmpty { same }
        return fit.filter { it.bandwidth <= (carries * SHARE).toLong() }.maxByOrNull { it.bandwidth } ?: fit.minBy { it.bandwidth }
    }

    private fun kind(variant: Variant): Int = when {
        variant.codecs.contains("dvh") -> 3
        variant.codecs.contains("hvc1") || variant.codecs.contains("hev1") -> 2
        else -> 1
    }

    companion object {
        private const val VARIANT = "#EXT-X-STREAM-INF:"
        private const val SHARE = 0.7f
        private const val FULL_SCREEN = 0.98f
        private val ATTRIBUTE = Regex("""([A-Z0-9-]+)=("[^"]*"|[^,]*)""")

        private fun attributes(line: String): Map<String, String> =
            ATTRIBUTE.findAll(line.substringAfter(':')).associate { it.groupValues[1] to it.groupValues[2].trim().trim('"') }

        fun variants(lines: List<String>): List<Variant> = lines.mapIndexedNotNull { at, line ->
            if (!line.startsWith(VARIANT)) return@mapIndexedNotNull null
            val uri = (at + 1 until lines.size).firstOrNull { lines[it].isNotBlank() && !lines[it].startsWith("#") }
                ?.let { lines[it].trim() } ?: return@mapIndexedNotNull null
            val about = attributes(line)
            val size = about["RESOLUTION"].orEmpty().split('x')
            Variant(
                line = at,
                uri = uri,
                bandwidth = about["BANDWIDTH"]?.toLongOrNull() ?: return@mapIndexedNotNull null,
                width = size.getOrNull(0)?.toIntOrNull() ?: 0,
                height = size.getOrNull(1)?.toIntOrNull() ?: 0,
                codecs = about["CODECS"].orEmpty(),
                audioGroup = about["AUDIO"].orEmpty(),
            )
        }

        /** The sound the player takes: of [group] the one marked as default, else the first; or the one [heard] asks for. */
        private fun sound(lines: List<String>, group: String, heard: Heard?): String? {
            if (group.isEmpty()) return null
            val all = lines.filter { it.startsWith("#EXT-X-MEDIA:") }.map(::attributes).filter { it["TYPE"] == "AUDIO" }
            val sounds = all.filter { it["GROUP-ID"] == group }
            val own = sounds.firstOrNull { it["DEFAULT"] == "YES" } ?: sounds.firstOrNull() ?: return null
            return ((heard?.let { theirs(all, own, it) } ?: own)["URI"])?.takeIf { it.isNotBlank() }
        }

        private fun theirs(all: List<Map<String, String>>, own: Map<String, String>, heard: Heard): Map<String, String>? {
            fun plain(tag: String?) = tag.orEmpty().substringBefore('-').lowercase()
            fun format(of: Map<String, String>): SoundFormat {
                val channels = of["CHANNELS"].orEmpty()
                return when {
                    channels.endsWith("/JOC") -> SoundFormat.ATMOS
                    (channels.substringBefore('/').toIntOrNull() ?: 2) > 2 -> SoundFormat.DOLBY_51
                    else -> SoundFormat.STEREO
                }
            }
            val wanted = plain(heard.language)
            val language = if (wanted.isNotEmpty() && all.any { plain(it["LANGUAGE"]) == wanted }) wanted else plain(own["LANGUAGE"])
            val there = all.filter { plain(it["LANGUAGE"]) == language && "describes-video" !in it["CHARACTERISTICS"].orEmpty() }
            val nearest = SoundFormat.nearest(there.map(::format), heard.format ?: format(own))
            return there.firstOrNull { format(it) == nearest }
        }

        /** DefaultTrackSelector's rule: the smallest picture that fills the screen, and nothing larger than it. */
        private fun pixelsWorthKeeping(all: List<Variant>, screenWidth: Int, screenHeight: Int): Long {
            var most = Long.MAX_VALUE
            for (variant in all) {
                val (w, h) = variant.width to variant.height
                if (w <= 0 || h <= 0) continue
                val turned = (w > h) != (screenWidth > screenHeight)
                val (sw, sh) = if (turned) screenHeight to screenWidth else screenWidth to screenHeight
                val (fullWidth, fullHeight) = if (w.toLong() * sh >= h.toLong() * sw) {
                    sw to ceil(sw.toLong() * h, w)
                } else {
                    ceil(sh.toLong() * w, h) to sh
                }
                val pixels = w.toLong() * h
                if (w >= (fullWidth * FULL_SCREEN).toInt() && h >= (fullHeight * FULL_SCREEN).toInt() && pixels < most) most = pixels
            }
            return most
        }

        private fun ceil(top: Long, bottom: Int): Int = ((top + bottom - 1) / bottom).toInt()
    }
}
