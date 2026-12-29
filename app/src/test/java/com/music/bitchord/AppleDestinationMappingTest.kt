package com.music.bitchord

import com.music.bitchord.data.apple.AppleSources
import com.music.bitchord.data.model.AppleEditorialDestination
import com.music.bitchord.data.sources.addon.AddonManifest
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class AppleDestinationMappingTest {
    private lateinit var server: MockWebServer
    private lateinit var handle: AppleSources.Handle

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        // The country is known: these tests are about the pages alone.
        com.music.bitchord.data.settings.AppSettings.appleCatalogueLink.value = server.url("/").toString().hashCode()
        handle = AppleSources.Handle(
            configId = "apple-test",
            baseUrl = server.url("/").toString(),
            manifest = AddonManifest(),
        )
    }

    @After
    fun tearDown() {
        com.music.bitchord.data.settings.AppSettings.appleCatalogueLink.value = 0
        server.shutdown()
    }

    @Test
    fun `chart destination keeps full ids and nested typed routes`() = runBlocking {
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "application/json")
                .setBody(
                    """{
                      "page":"charts","title":"Top Charts",
                      "destination":{"kind":"charts","id":"34","popId":"11","route":"browse/destination"},
                      "elements":[{
                        "id":"11","kind":"327","title":"Top Songs","resourceTypes":["songs"],
                        "itemIds":["1","2","missing-preview"],
                        "destination":{"kind":"charts","id":"34","popId":"11","route":"browse/destination"},
                        "items":[{"id":"1","type":"songs","name":"One","artistName":"Artist"}],
                        "links":[{"label":"More","url":"https://itunes.apple.com/in/collection/dance/id171952?fcId=6737578221&mt=14","destination":{"kind":"room","id":"6737578221","route":"browse/destination"}}]
                      }]
                    }""",
                ),
        )

        val content = AppleSources.editorialDestination(
            handle,
            AppleEditorialDestination(kind = "charts", id = "34", popId = "11"),
        ).getOrThrow()
        val element = content.elements.single()

        assertEquals("Top Charts", content.title)
        assertEquals(listOf("1", "2", "missing-preview"), element.itemIds)
        assertEquals(1, element.items.size)
        assertEquals("11", element.destination?.popId)
        assertEquals("room", element.links.single().destination?.kind)
        assertEquals("6737578221", element.links.single().destination?.id)
        val request = server.takeRequest()
        assertEquals("charts", request.requestUrl?.queryParameter("kind"))
        assertEquals("34", request.requestUrl?.queryParameter("id"))
        assertEquals("11", request.requestUrl?.queryParameter("popId"))
    }

    @Test
    fun `concert hub maps real artists venues dates and ticket providers`() = runBlocking {
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "application/json")
                .setBody(
                    """{
                      "page":"concerts","locationRequired":false,"geoHashLocation":"gcpv",
                      "concertHub":{"order":["popular"],"containers":[{
                        "id":"popular","title":"Popular","data":[{
                          "id":"ce.one","type":"concerts",
                          "attributes":{"name":"Live Show","startISODateTime":"2026-11-23T19:00:00Z","endISODateTime":"2026-11-23T21:00:00Z","timezone":"Asia/Kolkata","tickets":[{"vendor":"Ticketmaster","url":"https://tickets.example/show"}]},
                          "relationships":{
                            "artists":{"data":[{"attributes":{"name":"Artist","artwork":{"url":"https://img/artist/{w}x{h}.jpg"}}}]},
                            "venues":{"data":[{"attributes":{"name":"Venue","structuredAddress":{"city":"Mumbai","countryCode":"IN","latitude":19.0}}}]}
                          }
                        }]
                      }]}
                    }""",
                ),
        )

        val content = AppleSources.editorialDestination(
            handle,
            AppleEditorialDestination(kind = "concerts", geo = "gcpv"),
        ).getOrThrow()
        val hub = requireNotNull(content.concertHub)
        val event = hub.containers.single().events.single()

        assertFalse(hub.locationRequired)
        assertEquals("gcpv", hub.geoHashLocation)
        assertEquals("Artist", event.artistName)
        assertEquals("https://img/artist/600x600.jpg", event.artworkUrl)
        assertEquals("Venue", event.venueName)
        assertEquals("Mumbai", event.address)
        assertEquals("Ticketmaster", event.ticketVendor)
        assertEquals("https://tickets.example/show", event.ticketUrl)
        assertEquals("gcpv", server.takeRequest().requestUrl?.queryParameter("geo"))
    }

    @Test
    fun `an artist's picture inside a list does not spoil the whole page`() = runBlocking {
        server.enqueue(
            MockResponse().setResponseCode(200).setHeader("Content-Type", "application/json").setBody(
                """{"page":"concerts","locationRequired":false,"geoHashLocation":"te7u","concertHub":{"order":["popular"],"containers":[{"id":"popular","title":"Popular","data":[
                {"id":"ce.1","attributes":{"name":"Aditya Gadhvi","startISODateTime":"2026-12-28T13:30:00Z","timezone":"Asia/Kolkata"},"relationships":{"artists":{"data":[{"attributes":{"genreNames":["Folk"],"hero":[],"name":"Aditya Gadhvi"}}]}}},
                {"id":"ce.2","attributes":{"name":"Someone"},"relationships":{"artists":{"data":[{"attributes":{"hero":[{"content":[{"artwork":{"bgColor":"000000","url":"https://img/hero/{w}x{h}.jpg"}}]}],"name":"Someone"}}]},"venues":{"data":[{"attributes":{"name":"Hall","structuredAddress":[]}}]}}}
                ]}]}}""",
            ),
        )
        val events = requireNotNull(AppleSources.editorialDestination(handle, AppleEditorialDestination(kind = "concerts", geo = "te7u")).getOrThrow().concertHub).containers.single().events
        assertEquals(listOf("Aditya Gadhvi", "Someone"), events.map { it.name })
        assertNull(events[0].artworkUrl)
        assertEquals("https://img/hero/600x600.jpg", events[1].artworkUrl)
        assertEquals("Hall", events[1].venueName)
        server.takeRequest()
        Unit
    }

    @Test
    fun `concerts without a geohash retain location requirement`() = runBlocking {
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "application/json")
                .setBody(
                    """{"page":"concerts","locationRequired":true,"geoHashLocation":null,"concertHub":{"order":[],"containers":[]}}""",
                ),
        )

        val hub = AppleSources.editorialDestination(
            handle,
            AppleEditorialDestination(kind = "concerts"),
        ).getOrThrow().concertHub

        assertTrue(hub?.locationRequired == true)
        assertNull(hub?.geoHashLocation)
        assertTrue(hub?.containers?.isEmpty() == true)
        assertNull(server.takeRequest().requestUrl?.queryParameter("geo"))
    }

    @Test
    fun `room destination maps optional editorial description and hero`() = runBlocking {
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "application/json")
                .setBody(
                    """{
                      "page":"room","roomId":"1671703549","title":"Shaadi Mubarak",
                      "description":"A great Indian wedding—of any size or scale—is only complete when the music plays.",
                      "heroArtworkURL":"https://is1-ssl.mzstatic.com/image/thumb/Features/hero/1600x900sr.jpg",
                      "heroIsEditorial":true,
                      "destination":{"kind":"room","id":"1671703549","route":"browse/destination"},
                      "elements":[
                        {"id":"6478473654","kind":"345","title":"Wedding Party","items":[
                          {"id":"pl.1","type":"playlists","name":"Amit Trivedi’s Shaadi Bangers","artistName":"Apple Music","artworkURL":"https://img/cover.jpg"}
                        ]},
                        {"id":"1671703214","kind":"345","title":"Shaadi Ceremonies","items":[
                          {"id":"pl.2","type":"playlists","name":"Sangeet Hits","artistName":"Apple Music"},
                          {"id":"pl.3","type":"playlists","name":"Mehndi & Haldi Hits","artistName":"Apple Music"}
                        ]}
                      ]
                    }""",
                ),
        )

        val content = AppleSources.editorialDestination(
            handle,
            AppleEditorialDestination(kind = "room", id = "1671703549"),
        ).getOrThrow()

        assertEquals("Shaadi Mubarak", content.title)
        assertEquals(
            "A great Indian wedding—of any size or scale—is only complete when the music plays.",
            content.description,
        )
        assertEquals(
            "https://is1-ssl.mzstatic.com/image/thumb/Features/hero/1600x900sr.jpg",
            content.heroArtworkUrl,
        )
        assertTrue(content.heroIsEditorial)
        assertEquals(listOf("Wedding Party", "Shaadi Ceremonies"), content.elements.map { it.title })
        assertEquals(1, content.elements[0].items.size)
        assertEquals("Amit Trivedi’s Shaadi Bangers", content.elements[0].items.single().title)
        assertEquals(2, content.elements[1].items.size)
    }

    @Test
    fun `room destination without optional editorial header leaves fields blank`() = runBlocking {
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "application/json")
                .setBody(
                    """{"page":"room","roomId":"1671703549","title":"","elements":[
                      {"id":"1","kind":"345","title":"Wedding Party","items":[
                        {"id":"pl.1","type":"playlists","name":"Amit Trivedi’s Shaadi Bangers","artistName":"Apple Music"}
                      ]}
                    ]}""",
                ),
        )

        val content = AppleSources.editorialDestination(
            handle,
            AppleEditorialDestination(kind = "room", id = "1671703549"),
        ).getOrThrow()

        assertEquals("", content.title)
        assertEquals("", content.description)
        assertNull(content.heroArtworkUrl)
        assertFalse(content.heroIsEditorial)
        assertEquals("Wedding Party", content.elements.single().title)
    }
}
