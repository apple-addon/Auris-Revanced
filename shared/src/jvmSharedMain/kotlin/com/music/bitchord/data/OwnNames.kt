package com.music.bitchord.data

/**
 * The names our own servers answer to. Only these are told which phone is asking.
 *
 * The [OLD] ones belong to somebody else and run out on 2027-01-19. From then on anybody
 * can own them, so they stop being ours a day before, whether the phone is updated or not.
 */
object OwnNames {
    val TODAY = setOf("alac.in", "music.alac.in", "us.alac.in")
    val OLD = setOf(
        "music.csproject.org",
        "apple-addon.duckdns.org",
        "addon-utility.csproject.org",
        "addon-utility.duckdns.org",
    )

    /** 2027-01-18, 00:00 UTC. */
    const val OLD_UNTIL = 1_800_230_400_000L

    /**
     * The name [host] has today, when it is an old one of the same server. A video's answer named the old one until
     * 2026-12-29, whichever it was asked by: a second connection at every start, and nothing at all once the name ends.
     */
    fun today(host: String): String = if (host.equals("music.csproject.org", ignoreCase = true)) "music.alac.in" else host

    fun oldCount(now: Long = System.currentTimeMillis()): Boolean = now < OLD_UNTIL

    fun has(host: String?, now: Long = System.currentTimeMillis()): Boolean {
        val name = host?.lowercase() ?: return false
        return name in TODAY || (name in OLD && oldCount(now))
    }
}
