package com.music.bitchord.auth

import com.music.bitchord.data.apple.AppleManifestLocator
import com.music.bitchord.data.sources.addon.AddonClient

/**
 * The link the account has now, when the server no longer knows the one it had: somebody made a new
 * one on another phone or the website. Not for links of anybody else's, which stay as they were typed.
 *
 * A dead link is met by many requests at once (the song, the ones read ahead, a page), on any thread:
 * one of them asks, the others wait and take its answer. An account that has no other link is asked
 * about once a minute, not for every request.
 */
internal class LinkFollower(
    /** The account's link as this phone has it. */
    private val has: () -> String?,
    /** Fetches the account again; may take a moment. */
    private val ask: () -> Unit,
    private val now: () -> Long = System::currentTimeMillis,
) {
    private val gone = HashSet<String>()
    private var askedAt = 0L

    @Synchronized
    fun successorOf(link: String): String? {
        val dead = plain(link)
        val had = has() ?: return null
        if (plain(had) != dead) return had.takeIf { dead in gone }
        if (now() - askedAt in 0..AGAIN_MS) return null
        askedAt = now()
        ask()
        val new = has() ?: return null
        if (plain(new) == dead) return null
        gone += dead
        askedAt = 0L
        return new
    }

    private fun plain(link: String) = plainLink(link)

    private companion object {
        const val AGAIN_MS = 60_000L
    }
}

/** [link] in the one form for comparing: under today's name and without the "legacy" that links once had in front. */
internal fun plainLink(link: String): String =
    AddonClient.normalizeBase(AppleManifestLocator.underNewName(link) ?: link).replaceFirst("/legacy/a/", "/a/")
