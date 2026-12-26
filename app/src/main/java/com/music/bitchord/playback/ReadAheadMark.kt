package com.music.bitchord.playback

import okhttp3.Interceptor
import okhttp3.Response

/**
 * Tells the Apple addon which reads are for a song that is not playing yet.
 *
 * The addon takes a large read of another song as the listener moving to it,
 * and ends the answer still going out for the old one. Read-ahead asks in the
 * same 2 MiB ranges the player does, so unmarked it cut off the song being
 * heard, which then had to ask for the rest again.
 *
 * Only an addon's `/a/<token>/media/` address is marked: no other server has
 * a use for the header.
 */
internal object ReadAheadMark : Interceptor {
    const val HEADER = "X-Appix-Read-Ahead"

    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        // Links from the days of the old name have one part more, "legacy", in front.
        val path = request.url.pathSegments.let { if (it.firstOrNull() == "legacy") it.drop(1) else it }
        if (path.size < 4 || path[0] != "a" || path[2] != "media") return chain.proceed(request)
        return chain.proceed(request.newBuilder().header(HEADER, "1").build())
    }
}
