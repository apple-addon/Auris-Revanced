package com.music.bitchord

import com.music.bitchord.auth.SignInProof
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SignInProofTest {
    @Test
    fun `the fingerprint is the one of RFC 7636`() {
        assertEquals("E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM", SignInProof.fingerprint("dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk"))
    }

    @Test
    fun `every sign-in has a secret of its own that fits into an address`() {
        val secret = SignInProof.secret()
        assertNotEquals(secret, SignInProof.secret())
        assertTrue(Regex("[A-Za-z0-9_-]{43}").matches(secret))
    }
}
