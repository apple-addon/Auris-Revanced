package com.music.bitchord

import com.music.bitchord.auth.AccountAddonPlace
import com.music.bitchord.auth.AccountAddonState
import com.music.bitchord.auth.accountAddonPlace
import com.music.bitchord.data.sources.SourceConfig
import com.music.bitchord.data.sources.SourceKind
import org.junit.Assert.assertEquals
import org.junit.Test

/** The account's addon goes into Sources at a sign-in; after that Sources is the listener's. */
class AccountAddonPlaceTest {
    private fun link(token: String) = "https://music.csproject.org/a/sh_$token"
    private fun addon(url: String) = SourceConfig(kind = SourceKind.ADDON, baseUrl = url)

    private val account = link("aaaa")
    private val own = addon(account)
    private val pasted = addon(link("bbbb"))
    private val other = addon("https://my-addon.example.com")

    private fun place(state: AccountAddonState, vararg configs: SourceConfig, previous: String? = null) =
        accountAddonPlace(configs.toList(), account, previous, state)

    @Test
    fun `after the sign-in nothing is put back or written over`() {
        val applied = AccountAddonState.APPLIED
        assertEquals(AccountAddonPlace.Leave, place(applied))
        assertEquals(AccountAddonPlace.Leave, place(applied, own))
        assertEquals(AccountAddonPlace.Leave, place(applied, pasted))
        assertEquals(AccountAddonPlace.Leave, place(applied, pasted, previous = account))
        assertEquals(AccountAddonPlace.Leave, place(applied, pasted, previous = link("cccc")))
    }

    @Test
    fun `a new link for the account is followed only by the account's own row`() {
        val old = addon(link("cccc"))
        val applied = AccountAddonState.APPLIED
        assertEquals(AccountAddonPlace.Update(old), place(applied, old, previous = link("cccc") + "/"))
        assertEquals(AccountAddonPlace.Update(old), place(applied, pasted, old, previous = link("cccc")))
        assertEquals(AccountAddonPlace.Leave, place(applied, own, old, previous = link("cccc")))
    }

    @Test
    fun `signing in puts the account's addon in`() {
        val signingIn = AccountAddonState.SIGNING_IN
        assertEquals(AccountAddonPlace.Add, place(signingIn))
        assertEquals(AccountAddonPlace.Add, place(signingIn, other))
        assertEquals(AccountAddonPlace.Update(own), place(signingIn, pasted, own))
        assertEquals(AccountAddonPlace.Update(pasted), place(signingIn, other, pasted))
    }

    @Test
    fun `an addon that comes after the sign-in does not push out a pasted link`() {
        val waiting = AccountAddonState.WAITING
        assertEquals(AccountAddonPlace.Add, place(waiting, other))
        assertEquals(AccountAddonPlace.Update(own), place(waiting, own))
        assertEquals(AccountAddonPlace.Leave, place(waiting, pasted))
    }
}
