package com.music.bitchord.data.sources.addon

import com.music.bitchord.data.OwnNames

/**
 * What our servers can do beyond the addon protocol, and which of them could not a moment ago.
 *
 * A server that does not know an address answers 404. It is left alone with it for
 * [UNKNOWN_MS], then asked again: it may have been renewed since.
 */
internal object ServerSkills {
    private const val UNKNOWN_MS = 10 * 60_000L
    private val unknown = HashMap<String, Long>()

    /** Whose servers are asked; a test puts its own here. */
    var ours: (String?) -> Boolean = { OwnNames.has(it) }

    fun asks(host: String?, skill: String, now: Long = System.currentTimeMillis()): Boolean =
        ours(host) && synchronized(unknown) { (unknown["$skill@$host"] ?: 0L) <= now }

    fun knowsNot(host: String, skill: String, now: Long = System.currentTimeMillis()) {
        synchronized(unknown) { unknown["$skill@$host"] = now + UNKNOWN_MS }
    }

    /** For tests. */
    fun forget() = synchronized(unknown) {
        unknown.clear()
        ours = { OwnNames.has(it) }
    }
}
