package com.music.bitchord

import com.music.bitchord.ui.player.PlayerDock
import com.music.bitchord.ui.player.PlayerSheetMotion
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The player that is put together while a finger rests on the bar. */
class PreparedPlayerTest {
    private var shown = false
    private fun motion() = PlayerSheetMotion(CoroutineScope(Dispatchers.Default), PlayerDock(), { shown }, { shown = it })

    @Test
    fun `it goes when the finger does something else`() {
        val motion = motion()
        motion.touch()
        assertTrue(shown)
        motion.untouch()
        assertFalse(shown)
    }

    @Test
    fun `it goes by itself when nobody says what became of the finger`() = runBlocking {
        val motion = motion()
        motion.touch()
        assertTrue(shown)
        delay(1_300)
        assertFalse(shown)
    }

    @Test
    fun `a player that is open already is left alone`() {
        shown = true
        val motion = motion()
        motion.touch()
        motion.untouch()
        assertTrue(shown)
    }
}
