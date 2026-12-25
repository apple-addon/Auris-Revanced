package com.music.bitchord

import coil3.intercept.Interceptor
import coil3.request.ErrorResult
import coil3.request.ImageResult
import java.io.File
import java.io.IOException
import kotlinx.coroutines.delay

/**
 * Asks again for a cover on screen whose download failed.
 *
 * A picture that failed once stayed an empty grey square for as long as its
 * row was shown, so a few seconds without network left holes in a list whose
 * other covers were on disk already (Recent searches, 2026-12-16). Only
 * network failures, and only pictures being drawn: a notification or a widget
 * waits for its answer and has its own fallback. Scrolling the row away
 * cancels the wait.
 */
internal class CoverRetry(
    private val waits: List<Long> = WAITS,
    private val savedCover: (String) -> File? = { null },
) : Interceptor {
    override suspend fun intercept(chain: Interceptor.Chain): ImageResult {
        var result = chain.proceed()
        if (chain.request.target == null) return result
        if ((result as? ErrorResult)?.throwable is IOException) {
            // A downloaded song brought its cover along: no need to wait for the network.
            savedCover(chain.request.data.toString())?.let { file ->
                val kept = chain.withRequest(chain.request.newBuilder().data(file).build()).proceed()
                if (kept !is ErrorResult) return kept
            }
        }
        for (wait in waits) {
            if ((result as? ErrorResult)?.throwable !is IOException) return result
            delay(wait)
            result = chain.proceed()
        }
        return result
    }

    private companion object {
        val WAITS = listOf(1_000L, 3_000L, 8_000L, 20_000L)
    }
}
