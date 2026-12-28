package com.music.bitchord.ui.components

import androidx.compose.ui.geometry.Rect
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class SlidingPillTest {
    private val places = mapOf(0 to Rect(0f, 0f, 60f, 30f), 1 to Rect(62f, 0f, 162f, 30f), 2 to Rect(164f, 0f, 200f, 30f))

    @Test
    fun itStandsOnTheChoiceItWasAskedFor() {
        for (index in 0..2) assertEquals(places[index], pillAt(index.toFloat(), places))
    }

    @Test
    fun itGlidesAndTakesTheSizeOfWhereItGoes() {
        assertEquals(Rect(31f, 0f, 111f, 30f), pillAt(0.5f, places))
        var last = pillAt(0f, places)!!
        for (step in 1..40) {
            val now = pillAt(step / 20f, places)!!
            assert(now.left >= last.left && now.right >= last.right)
            last = now
        }
    }

    @Test
    fun aLittlePastTheLastOneIsStillThere() {
        assertEquals(places[2], pillAt(2.03f, places))
        assertEquals(places[0], pillAt(-0.02f, places))
        assertNull(pillAt(0f, emptyMap()))
    }
}
