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

    fun oldCount(now: Long = System.currentTimeMillis()): Boolean = now < OLD_UNTIL

    fun has(host: String?, now: Long = System.currentTimeMillis()): Boolean {
        val name = host?.lowercase() ?: return false
        return name in TODAY || (name in OLD && oldCount(now))
    }
}
