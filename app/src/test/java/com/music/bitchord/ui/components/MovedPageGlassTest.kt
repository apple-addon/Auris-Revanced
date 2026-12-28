package com.music.bitchord.ui.components

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.music.bitchord.ui.components.backdrop.backdrops.LayerBackdrop
import com.music.bitchord.ui.components.backdrop.backdrops.layerBackdrop
import com.music.bitchord.ui.components.backdrop.backdrops.rememberLayerBackdrop
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** The side menu moves the page over; the glass above it has to hear of that (a moving cover went black, 2026-12-28). */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w1000dp-h700dp-mdpi")
class MovedPageGlassTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun `the glass knows where the page stands now`() {
        var menu by mutableStateOf(0.dp)
        lateinit var glass: LayerBackdrop
        compose.setContent {
            glass = rememberLayerBackdrop()
            Row {
                Spacer(Modifier.width(menu))
                Box(Modifier.fillMaxSize().layerBackdrop(glass))
            }
        }
        compose.runOnIdle { assertEquals(Offset.Zero, glass.place) }
        menu = 284.dp
        compose.runOnIdle { assertEquals(Offset(284f, 0f), glass.place) }
        menu = 0.dp
        compose.runOnIdle { assertEquals(Offset.Zero, glass.place) }
    }
}
