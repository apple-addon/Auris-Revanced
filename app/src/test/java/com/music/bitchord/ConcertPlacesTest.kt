package com.music.bitchord

import com.music.bitchord.data.apple.ConcertPlaces
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ConcertPlacesTest {
    @Test
    fun `a town has the four letters Apple asks for`() {
        assertEquals("gcpv", ConcertPlaces.hash(51.5074, -0.1278))
        assertEquals("te7u", ConcertPlaces.hash(19.0760, 72.8777))
        assertEquals("r3gx", ConcertPlaces.hash(-33.8688, 151.2093))
        // The example everybody checks a geohash with.
        assertEquals("ezs42", ConcertPlaces.hash(42.6, -5.6, 5))
        ConcertPlaces.CITIES.forEach { assertTrue(it.name, Regex("[0-9bcdefghjkmnpqrstuvwxyz]{4}").matches(it.hash)) }
    }

    @Test
    fun `the listener's own country comes first`() {
        assertEquals("Mumbai", ConcertPlaces.offered("in").first().name)
        assertTrue(ConcertPlaces.offered("IN").all { it.country == "IN" })
        val elsewhere = ConcertPlaces.offered("ZZ")
        assertTrue(elsewhere.size > 5 && elsewhere.map { it.country }.toSet().size == elsewhere.size)
    }

    @Test
    fun `a town is found in every language of the app`() {
        assertEquals("Mumbai", ConcertPlaces.matching("mum").single().name)
        assertEquals("Delhi", ConcertPlaces.matching("दिल्ली").single().name)
        assertEquals("Lahore", ConcertPlaces.matching("لاہور").single().name)
        assertEquals("São Paulo", ConcertPlaces.matching("sao p").single().name)
        assertTrue(ConcertPlaces.matching(" ").isEmpty())
    }
}
