package com.music.bitchord.data

import com.music.bitchord.data.sources.module.AurisModuleIdentity
import okhttp3.CacheControl
import okhttp3.Request

/**
 * The newest public release, in GitHub's own words.
 *
 * Asked at our server, which keeps GitHub's answer: GitHub allows an address
 * sixty questions an hour, and thousands of phones share one address of a
 * mobile network. GitHub itself is asked only when our server does not answer.
 */
internal object ReleaseFeed {
    private const val GITHUB = "https://api.github.com/repos/Ekanshe110/Appix-releases/releases/latest"
    private const val KEPT = AurisModuleIdentity.SITE + "/api/app/latest"

    sealed interface Answer
    /** Nothing newer than what [etag][ask] stood for, or no release is public. */
    data object Nothing : Answer
    data class Release(val body: String, val etag: String?) : Answer

    /** Null when neither could be reached. Blocks. */
    fun ask(etag: String? = null): Answer? = at(KEPT, etag) ?: at(GITHUB, null)

    private fun at(address: String, etag: String?): Answer? = runCatching {
        val request = Request.Builder().url(address)
            .header("Accept", "application/vnd.github+json")
            .apply { if (etag != null) header("If-None-Match", etag) }
            // Always the live answer, never a copy from the HTTP cache.
            .cacheControl(CacheControl.FORCE_NETWORK)
            .build()
        Http.client.newCall(request).execute().use { response ->
            when {
                response.code == 304 || response.code == 404 -> Nothing
                response.isSuccessful -> response.body?.string()?.let { Release(it, response.header("ETag")) }
                else -> null
            }
        }
    }.getOrNull()
}
