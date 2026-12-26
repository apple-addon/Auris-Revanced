package com.music.bitchord.data.account

import com.music.bitchord.data.OwnLinks
import com.music.bitchord.playback.ReadAheadMark
import java.io.IOException
import okhttp3.HttpUrl
import okhttp3.Interceptor
import okhttp3.Response

/**
 * Between the player and our server, for requests that bring sound.
 *
 * To the server a request for sound is somebody pressing play. The player also asks while nothing is
 * to be heard: it gets the song of a restored queue ready when the app is opened, and goes on filling
 * its buffer after a pause. Either would have stopped the music on the listener's other phone. So:
 *
 * - Without anybody listening here a request says that it reads ahead, and takes nothing away.
 * - After the turn went elsewhere it waits for the next press, instead of failing again and again. The
 *   song keeps its place and its buffer, and goes on from them.
 * - Refused right after a press, it was faster than the press itself: once that is through, again.
 */
internal class TurnGate(private val turn: TurnKeeper) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        if (!bringsSound(request.url)) return chain.proceed(request)
        var tries = 0
        while (true) {
            if (turn.isLost) hold(chain)
            val here = turn.here
            val response = chain.proceed(if (here) request else request.newBuilder().header(ReadAheadMark.HEADER, "1").build())
            if (response.code != 402 || !isElsewhere(response)) return response
            if (here && ++tries > MOST_TRIES) return response
            response.close()
            when {
                !here -> hold(chain)
                !turn.claimedBlocking() -> turn.refused()
            }
        }
    }

    private fun hold(chain: Interceptor.Chain) {
        if (!turn.waitForPress { chain.call().isCanceled() }) throw IOException("Canceled")
    }

    private fun isElsewhere(response: Response): Boolean =
        runCatching { Refusal.inBody(response.peekBody(4_096).string()) }.getOrNull() == Refusal.OTHER_DEVICE

    internal companion object {
        private const val MOST_TRIES = 3
        private val SOUND = Regex("""^/(?:media/|radio/(?:segment|init|playlist/))""")

        /** Whether [url] is one of ours that the server takes as playing. */
        fun bringsSound(url: HttpUrl): Boolean {
            val link = OwnLinks.of(url) ?: return false
            return SOUND.containsMatchIn(url.toString().removePrefix(link))
        }
    }
}
