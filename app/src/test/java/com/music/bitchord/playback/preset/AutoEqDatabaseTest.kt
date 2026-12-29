package com.music.bitchord.playback.preset

import android.database.sqlite.SQLiteDatabase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File
import java.security.MessageDigest

/** `assets/auto_eq.bin` against the database it was packed from, `src/test/resources/auto_eq.db`. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class AutoEqDatabaseTest {
    private val database = AutoEqDatabase.open(RuntimeEnvironment.getApplication())
    private val original = File("src/test/resources/auto_eq.db")

    @Test
    fun `every row is the original's, to the last bit`() {
        SQLiteDatabase.openDatabase(original.path, null, SQLiteDatabase.OPEN_READONLY).use { db ->
            var rows = 0
            db.rawQuery("SELECT _id, name, meta, parametric, data_blob FROM eq_presets", null).use {
                while (it.moveToNext()) {
                    val own = database.get(it.getLong(0))!!
                    val expected = PawsAutoEqBlob.decode(it.getBlob(4))
                    assertEquals(it.getString(1), own.name)
                    assertEquals(it.getString(2), own.source)
                    assertEquals(it.getInt(3) == 1, own.parametric)
                    // Data classes compare numbers by their bits, minus nought included.
                    assertEquals(own.name, expected, own.parameters)
                    rows++
                }
            }
            assertEquals(17_703, rows)
            val order = db.rawQuery(
                "SELECT _id, name, meta, parametric FROM eq_presets ORDER BY name COLLATE NOCASE, meta COLLATE NOCASE, parametric, _id", null,
            ).use { c -> generateSequence { if (c.moveToNext()) AutoEqEntry(c.getLong(0), c.getString(1), c.getString(2), c.getInt(3) == 1) else null }.toList() }
            assertEquals(order, database.list())
        }
    }

    @Test
    fun `the original is the locked one`() {
        val digest = MessageDigest.getInstance("SHA-256").digest(original.readBytes()).joinToString("") { "%02x".format(it) }
        assertEquals("34d816301f2e7894fdc9434c1860790f1e78665f8c12c4bd64b206bcc9f4de19", digest)
    }

    @Test
    fun `known rows`() {
        val graphic = database.get(1)
        assertNotNull(graphic)
        graphic!!
        assertEquals("7Hz Salnotes Zero", graphic.name)
        assertEquals("Auriculares Argentina in-ear", graphic.source)
        assertFalse(graphic.parametric)
        assertEquals(0.0f, graphic.preamp)
        assertEquals(34, graphic.bands.size)
        assertEquals(32, graphic.regularBands.size)
        assertEquals(PawsBandType.BASS, graphic.bands[0].type)
        assertEquals(90, graphic.bands[0].frequencyHz)
        assertEquals(PawsBandType.TREBLE, graphic.bands[1].type)
        assertEquals(10_000, graphic.bands[1].frequencyHz)
        assertEquals(20, graphic.regularBands.first().frequencyHz)
        assertEquals(4.0f, graphic.regularBands.first().gain)
        assertEquals(PawsBandType.GRAPHIC, graphic.regularBands.first().type)
        assertEquals(19_871, graphic.regularBands.last().frequencyHz)
        assertEquals(-3.5f, graphic.regularBands.last().gain)

        val parametric = database.get(2)
        assertNotNull(parametric)
        parametric!!
        assertTrue(parametric.parametric)
        assertEquals(12, parametric.bands.size)
        assertEquals(10, parametric.regularBands.size)
        val first = parametric.regularBands.first()
        assertEquals(PawsBandType.LOW_SHELF, first.type)
        assertEquals(105, first.frequencyHz)
        assertEquals(2.6f, first.gain)
        assertEquals(0.7f, first.q)
        val second = parametric.regularBands[1]
        assertEquals(PawsBandType.PEAKING, second.type)
        assertEquals(6_337, second.frequencyHz)
        assertEquals(5.3f, second.gain)
        assertEquals(3.61f, second.q)
        assertEquals(0xFF113399.toInt(), second.color)
        assertEquals(PawsBandType.HIGH_SHELF, parametric.regularBands[5].type)
    }

    @Test
    fun `rows that are not there`() {
        assertNull(database.get(0))
        assertNull(database.get(17_704))
        assertNull(database.get(Long.MAX_VALUE))
    }
}
