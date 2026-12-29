package com.music.bitchord.data.apple

/**
 * Looks at a film that waits, and says when the line does not carry its picture: by what its pieces brought since they
 * were asked for, not by the time alone. The lists before them are as long for a small picture as for a large one, and
 * a film that has just drawn its first picture is not one to begin again.
 */
internal class LineWatch(
    /** Tried without a slow line: half a second of waiting is enough. */
    private val quick: Boolean = false,
) {
    private var bytesBefore = -1L
    private var askedBefore = 0
    private var since = -1L

    /**
     * What the line brings, in bits a second, when that is less than [needs]; null to go on as it is.
     * [bytes] and [asked] are running totals of the pieces.
     */
    fun look(waits: Boolean, now: Long, bytes: Long, asked: Int, needs: Long?): Long? {
        if (!waits) {
            bytesBefore = -1L
            since = -1L
            return null
        }
        if (bytesBefore < 0) {
            bytesBefore = bytes
            askedBefore = asked
        }
        if (since < 0) {
            if (bytes == bytesBefore && asked == askedBefore) return null
            since = now
        }
        val took = now - since
        if (needs == null || took <= 0) return null
        val came = bytes - bytesBefore
        val rate = came * 8_000 / took
        if (quick) return rate.takeIf { took >= 500 }
        val sure = when {
            came < A_LITTLE -> 8_000L // a hiccup looks the same
            rate < LADDER_NEEDS -> 5_000L // from here it is the smallest pictures: not on a first impression
            else -> 3_000L
        }
        return rate.takeIf { took >= sure && it < needs }
    }

    companion object {
        private const val A_LITTLE = 64 * 1024

        /** Under this not even the smallest picture of the answer up to 1080p comes in time (2 Mbit/s on average). */
        const val LADDER_NEEDS = 2_400_000L

        /** The largest pictures: 8.4 Mbit/s on average for the lightest of them. */
        const val LARGEST_NEED = 10_000_000L

        /** What a picture needs of the line: its average and a fifth more; [peak] is about 1.7 times the average. */
        fun needs(average: Int, peak: Int): Long? = when {
            average > 0 -> average * 6L / 5
            peak > 0 -> peak * 7L / 10
            else -> null
        }
    }
}
