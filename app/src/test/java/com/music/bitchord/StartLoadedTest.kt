package com.music.bitchord

import androidx.media3.common.Player
import com.music.bitchord.playback.startLoaded
import java.lang.reflect.Proxy
import org.junit.Assert.assertEquals
import org.junit.Test

class StartLoadedTest {
    private fun calls(state: Int): List<String> {
        val said = mutableListOf<String>()
        val player = Proxy.newProxyInstance(Player::class.java.classLoader, arrayOf(Player::class.java)) { _, method, _ ->
            when (method.name) {
                "getPlaybackState" -> state
                "prepare", "play" -> { said += method.name; null }
                else -> null
            }
        } as Player
        player.startLoaded()
        return said
    }

    @Test
    fun `a song that is only shown is loaded before it plays`() = assertEquals(listOf("prepare", "play"), calls(Player.STATE_IDLE))

    @Test
    fun `a loaded one just plays`() = assertEquals(listOf("play"), calls(Player.STATE_READY))
}
