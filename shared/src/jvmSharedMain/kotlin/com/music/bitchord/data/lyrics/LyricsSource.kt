package com.music.bitchord.data.lyrics

/**
 * The databases [LyricsRepository] can ask, in the order it asks them.
 *
 * Exposed in Settings because the trade-offs are real and personal: all
 * but Apple's are third-party services being reached on
 * the user's connection. Anyone who would rather not talk to a given one
 * should be able to say so.
 */
enum class LyricsSource(
    private val baseLabel: String,
    private val baseDetail: String,
    /** Whether it can return per-word timings, or only whole lines. */
    val wordSynced: Boolean,
) {
    // Declaration order is the default priority — [AppSettings.lyricsSourceOrder]
    // and [AppSettings.lyricsSources] both fall back to [LyricsSource.entries]
    // verbatim, so this list *is* the out-of-the-box experience. Stored by
    // name rather than position, so this can be rearranged without disturbing
    // an order somebody has already chosen for themselves.
    //
    // Apple's own come first, and are the only ones an Apple Music song is ever
    // given (see [LyricsRepository.isAppleSong]). The other three are for songs
    // from anywhere else, picked on 21 Dec 2026 by asking the sources this app
    // had for 21 real songs: together they had timed lyrics for all 20 that
    // anyone had, 14 of them word by word, and no other three did better.
    APPLE_MUSIC(
        baseLabel = "Apple Music",
        baseDetail = "Full lyrics from your own Apple Music account",
        wordSynced = true,
    ),
    LRC_RED(
        baseLabel = "lrc.red",
        baseDetail = "Apple timings by recording, syllable by syllable",
        wordSynced = true,
    ),
    PAXSENIX(
        baseLabel = "PaxSenix",
        baseDetail = "Apple Music timings, word by word",
        wordSynced = true,
    ),
    LRCLIB(
        baseLabel = "LRCLIB",
        baseDetail = "Whole lines only, and always up",
        wordSynced = false,
    ),
    ;

    val label: String get() = baseLabel

    val detail: String get() = baseDetail

    companion object {
        /** Every source a listener can see and choose, in default priority. */
        val offered: List<LyricsSource> = entries

        /**
         * A saved order brought up to date with this build: sources that
         * are gone dropped, and any source added since it was saved slotted in right
         * after the one it is declared behind — at the very top if nothing is
         * declared ahead of it. So a new source lands where a fresh install
         * puts it relative to its neighbours, rather than under every
         * line-only fallback where it would never get to answer.
         */
        fun ordered(saved: List<LyricsSource>): List<LyricsSource> {
            val result = saved.filter { it in offered }.distinct().toMutableList()
            offered.forEachIndexed { index, source ->
                if (source in result) return@forEachIndexed
                val before = offered.subList(0, index).lastOrNull { it in result }
                result.add(before?.let { result.indexOf(it) + 1 } ?: 0, source)
            }
            return result
        }
    }
}
