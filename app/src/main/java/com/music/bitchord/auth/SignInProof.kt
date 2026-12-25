package com.music.bitchord.auth

import okio.ByteString.Companion.encodeUtf8
import okio.ByteString.Companion.toByteString

/**
 * Binds a sign-in to the app that began it (RFC 7636).
 *
 * The code comes back over `auris://`, which any other app on the phone can claim and
 * any web page can open. The page is opened with the fingerprint of a secret that never
 * leaves this app; the server gives the session only to whoever has the secret itself.
 */
internal object SignInProof {
    fun secret(): String = ByteArray(32).also { java.security.SecureRandom().nextBytes(it) }.toByteString().base64Url().trimEnd('=')

    fun fingerprint(secret: String): String = secret.encodeUtf8().sha256().base64Url().trimEnd('=')
}
