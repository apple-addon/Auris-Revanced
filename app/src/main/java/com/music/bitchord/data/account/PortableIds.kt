package com.music.bitchord.data.account

import com.music.bitchord.data.apple.AppleManifestLocator
import com.music.bitchord.data.sources.SourceRegistry
import com.music.bitchord.data.sources.SourceTrackKeys

/**
 * An Apple song is known by the number of the addon it came through, and every
 * phone makes up its own number for the same addon. Whatever leaves the phone (the
 * account's saved things, a backup) therefore says "apple" there, and gets this
 * phone's number when it comes in: otherwise a playlist made on one phone would be
 * a list of dead rows on the next.
 */
internal object PortableIds {
    private const val COMMON = "${SourceTrackKeys.PREFIX}apple${SourceTrackKeys.SEPARATOR}"

    /** The numbers of the listener's own Apple addon here, the one in use first. */
    fun own(): List<String> {
        val configs = SourceRegistry.configs.value
        val bases = AppleManifestLocator.ownAddons(configs, evenOff = true)
        return configs.filter { it.baseUrl in bases }.sortedByDescending { it.enabled }.map { it.id }
    }

    fun outgoing(text: String, own: List<String> = own()): String =
        own.fold(text) { now, id -> now.replace(key(id), COMMON) }

    fun incoming(text: String, own: List<String> = own()): String =
        own.firstOrNull()?.let { text.replace(COMMON, key(it)) } ?: text

    private fun key(id: String) = "${SourceTrackKeys.PREFIX}$id${SourceTrackKeys.SEPARATOR}"
}
