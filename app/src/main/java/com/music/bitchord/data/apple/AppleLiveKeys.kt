package com.music.bitchord.data.apple

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request
import java.util.concurrent.TimeUnit

/**
 * The key a live station's playlist publishes.
 *
 * A live station's audio is encrypted, and the key it is encrypted under is
 * named in its playlist. The playlist is public, so the device can read the
 * key itself — and it should, because the key is rotated as the stream goes
 * on: the key the device read a moment ago is not necessarily the key the
 * server would read now.
 *
 * So the device reads the key and hands it over with its license request.
 * The server then asks Apple about the very key the device is playing,
 * rather than about whichever one it happened to read itself.
 */
internal data class AppleLiveKey(
    /** The whole Widevine address, the way the playlist writes it. */
    val widevineUri: String,
    /** Apple's own key identifier for the same stream. */
    val skd: String? = null,
) {
    /** The key id the address carries, for the server to match a challenge against. */
    val pssh: String
        get() = widevineUri.substringAfterLast("base64,", widevineUri).trim()
}

