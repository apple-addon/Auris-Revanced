package com.music.bitchord.ui.theme

import androidx.compose.ui.graphics.Color
import kotlin.test.Test
import kotlin.test.assertEquals

class AppleArtistPageTest {
    @Test
    fun aDarkPhotographIsUsedAsItIs() {
        assertEquals(Color(0xFF20242A), AppleCollectionScheme.artistPage(Color(0xFF20242A)))
    }

    @Test
    fun aBrightOneLosesSixTenthsOfItsLuminance() {
        assertEquals(Color(0xFF666666), AppleCollectionScheme.artistPage(Color.White))
    }
}
