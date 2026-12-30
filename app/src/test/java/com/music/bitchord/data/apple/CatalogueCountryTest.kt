package com.music.bitchord.data.apple

import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import okhttp3.mockwebserver.SocketPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CatalogueCountryTest {
    @Test
    fun untilOneIsChosenItIsTheCountryTheListenerIsIn() {
        assertEquals("de", CatalogueCountry.shown(chosen = "", here = "de", account = "in"))
        assertEquals("fr", CatalogueCountry.shown(chosen = "fr", here = "de", account = "in"))
    }

    @Test
    fun theAccountsOwnCountryIsNotNamed() {
        assertEquals("", CatalogueCountry.shown(chosen = "", here = "in", account = "in"))
        assertEquals("", CatalogueCountry.shown(chosen = "in", here = "de", account = "in"))
        assertEquals("", CatalogueCountry.shown(chosen = "", here = "", account = "in"))
    }

    @Test
    fun homeStaysTheListenersOwnWhenACountryIsChosen() {
        com.music.bitchord.data.settings.AppSettings.run { appleCatalogueStorefront.value = "jp"; appleAccountStorefront.value = "in" }
        try {
            assertEquals("jp", CatalogueCountry.of(listOf("browse", "page")))
            listOf("home", "recommendations").forEach { assertEquals(it, "", CatalogueCountry.of(listOf(it))) }
        } finally {
            com.music.bitchord.data.settings.AppSettings.run { appleCatalogueStorefront.value = ""; appleAccountStorefront.value = "" }
        }
    }

    @Test
    fun anotherCountryIsReadInTheAppsLanguage() {
        com.music.bitchord.data.settings.AppSettings.run { appleCatalogueStorefront.value = "fr"; appleAccountStorefront.value = "in" }
        try {
            CatalogueCountry.speaks("en-GB"); assertEquals("fr", CatalogueCountry.of(listOf("browse", "page")))
            CatalogueCountry.speaks("de"); assertEquals("fr-de", CatalogueCountry.of(listOf("browse", "page")))
            assertEquals("fr-de", CatalogueCountry.ofKept("page-new")); assertEquals("in-de", CatalogueCountry.of(listOf("home")))
            com.music.bitchord.data.settings.AppSettings.appleCatalogueStorefront.value = "in"
            for ((phone, said) in listOf("hi-IN" to "in-hi", "ko" to "in-ko", "iw" to "in-he", "zh-Hant-TW" to "in-zht", "zh-Hans-CN" to "in-zh", "en-US" to "")) {
                CatalogueCountry.speaks(phone); assertEquals(phone, said, CatalogueCountry.of(listOf("browse", "page")))
            }
            assertEquals("", CatalogueCountry.of(listOf("library", "albums")))
        } finally {
            CatalogueCountry.speaks("en")
            com.music.bitchord.data.settings.AppSettings.run { appleCatalogueStorefront.value = ""; appleAccountStorefront.value = "" }
        }
    }

    @Test
    fun onlyCataloguePagesNameACountry() {
        com.music.bitchord.data.settings.AppSettings.run {
            appleCatalogueStorefront.value = ""; appleCatalogueHere.value = "de"; appleAccountStorefront.value = "in"
        }
        try {
            listOf("browse", "catalog", "charts", "radio", "search", "suggest").forEach { assertEquals(it, "de", CatalogueCountry.of(listOf(it, "x"))) }
            listOf("home", "recommendations", "library", "storefronts", "lyrics").forEach { assertEquals(it, "", CatalogueCountry.of(listOf(it))) }
            assertEquals("de", CatalogueCountry.of(listOf("tv", "music-video", "1", "play")))
            // TV catalogue pages follow the chosen country; playback and its sessions stay on the account's.
            listOf("tv", "tvplus", "catalogue").forEach {
                assertEquals(it, "de", CatalogueCountry.of(listOf("tv", it, "x")))
            }
            assertEquals("de", CatalogueCountry.of(listOf("tv", "tvplus", "all")))
            assertEquals("de", CatalogueCountry.of(listOf("tv", "movie", "12345", "play")))
            assertEquals("", CatalogueCountry.of(listOf("tv", "movie", "umc.cmc.x", "play")))
            assertEquals("", CatalogueCountry.of(listOf("tv", "episode", "umc.cmc.x", "play")))
            assertEquals("", CatalogueCountry.of(listOf("tv", "session", "x", "play")))
            // Library's Apple catalogue film folders follow the chosen country; saved rows do not.
            listOf("movies", "documentaries", "concerts", "tv-shows").forEach {
                assertEquals(it, "de", CatalogueCountry.of(listOf("library", it)))
            }
            assertEquals("", CatalogueCountry.of(listOf("library", "albums")))
            assertEquals("de", CatalogueCountry.ofKept("page-new"))
            assertEquals("", CatalogueCountry.ofKept("library-albums"))
            assertEquals("de", CatalogueCountry.ofKept("library-movies-100"))
            assertEquals("de", CatalogueCountry.ofKept("tvplus-home"))
        } finally {
            com.music.bitchord.data.settings.AppSettings.run { appleCatalogueHere.value = ""; appleAccountStorefront.value = "" }
        }
    }

    @Test
    fun anAddonThatDoesNotSayWhereWeAreHoldsNoPageUp() {
        val asked = java.util.Collections.synchronizedList(mutableListOf<String>())
        val server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                asked += request.path.orEmpty()
                return if ("storefronts" in request.path.orEmpty()) MockResponse().setSocketPolicy(SocketPolicy.NO_RESPONSE)
                else MockResponse().setBody("""{"page":"new","elements":[]}""")
            }
        }
        server.start()
        try {
            val base = server.url("/").toString()
            val began = System.currentTimeMillis()
            runBlocking { repeat(2) { AppleCatalogue.editorialPage(base, "new") } }
            val took = System.currentTimeMillis() - began
            assertTrue("two pages took $took ms", took < 6_000)
            assertEquals("asked once, not for every page", 1, asked.count { "storefronts" in it })
            assertEquals(2, asked.count { "browse/page" in it && "sf=" !in it })
        } finally {
            server.shutdown()
        }
    }
}
