package com.music.bitchord.playback.reference.paws

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Verifies the eight reverb built-ins bit-exactly against
 * `docs/native_audit/discovered_contracts.json` (`paws.reverb`), including the
 * visual-order parameter ids [7, 2, 3, 4, 6, 1, 5].
 */
class PawsReverbBuiltInsTest {
    @Test
    fun `seven key ids are the exact XML parameter order not visual order`() {
        assertArrayEquals(intArrayOf(7, 2, 3, 4, 6, 1, 5), PAWS_REVERB_PARAMETER_IDS)
        assertEquals(
            listOf("Damp", "Filter", "Fade", "PreDelay", "PreDelayMix", "Size", "Mix"),
            PAWS_REVERB_VISUAL_ORDER,
        )
    }

    @Test
    fun `exactly eight built ins with the recovered ids and names`() {
        val all = PawsReverbBuiltIns.ALL
        assertEquals(8, all.size)
        assertEquals(listOf(1000, 999, 998, 997, 996, 995, 994, 993), all.map { it.id })
        assertEquals(
            listOf(
                "Auditorium", "Great Hall", "Small Room", "Echo",
                "Light Reverb", "Scene", "Stadium", "Studio",
            ),
            all.map { it.name },
        )
        all.forEach { builtIn ->
            assertEquals(7, builtIn.valuesByParameterId.size)
            assertEquals(builtIn, PawsReverbBuiltIns.byId(builtIn.id))
            assertEquals(builtIn, PawsReverbBuiltIns.byName(builtIn.name))
        }
    }

    @Test
    fun `built in values match discovered_contracts json bit for bit`() {
        val json = repoFile("docs/native_audit/discovered_contracts.json").readText()
        val reverb = json.substringAfter("\"reverb\"").substringBefore("\"sources\"")

        // visualOrderIds in the contract must equal the Kotlin 7-key array.
        val visualOrderIds = reverb.substringAfter("\"visualOrderIds\":")
            .substringAfter("[")
            .substringBefore("]")
            .split(",").map { it.trim().toInt() }
        assertEquals(PAWS_REVERB_PARAMETER_IDS.toList(), visualOrderIds)

        // parameterIds: Size=1, Filter=2, Fade=3, PreDelay=4, Mix=5, PreDelayMix=6, Damp=7.
        val parameterIds = reverb.substringAfter("\"parameterIds\"").substringBefore("},")
        for ((name, id) in listOf("Size" to 1, "Filter" to 2, "Fade" to 3, "PreDelay" to 4, "Mix" to 5, "PreDelayMix" to 6, "Damp" to 7)) {
            assertTrue("$name must be id $id", parameterIds.contains("\"$name\": $id"))
        }

        val builtInsBlock = reverb.substringAfter("\"builtIns\"").substringBefore("\"sources\"")
        val entries = builtInsBlock.split(Regex("\\},\\s*\\{")).map { it.trim('{', '}', ' ', '\n') }
        assertEquals(8, entries.size)
        val jsonBuiltIns = entries.map { entry ->
            val id = entry.substringAfter("\"id\":").substringBefore(",").trim().toInt()
            val name = entry.substringAfter("\"name\": \"").substringBefore("\"")
            val valuesRaw = entry.substringAfter("\"valuesById1Through7\": [").substringBefore("]")
                .split(",").map { it.trim() }
            Triple(id, name, valuesRaw)
        }
        assertEquals(PawsReverbBuiltIns.ALL.map { it.id }, jsonBuiltIns.map { it.first })
        jsonBuiltIns.forEachIndexed { index, (id, name, valuesRaw) ->
            val builtIn = PawsReverbBuiltIns.byId(id)!!
            assertEquals(name, builtIn.name)
            assertEquals(7, valuesRaw.size)
            valuesRaw.forEachIndexed { valueIndex, raw ->
                val expectedBits = java.lang.Float.parseFloat(raw).toRawBits()
                assertEquals(
                    "built-in $id ($name) value id ${valueIndex + 1}",
                    expectedBits,
                    builtIn.valuesByParameterId[valueIndex].toRawBits(),
                )
            }
        }
    }

    @Test
    fun `control values map visual order through the 7-key ids`() {
        // Small Room (998): byId = [Size=0.0, Filter=0.6970213, Fade=0.81444156,
        // PreDelay=0.0, Mix=0.5, PreDelayMix=0.0, Damp=0.89834315]
        val smallRoom = PawsReverbBuiltIns.byId(998)!!
        val control = smallRoom.toControlValues()
        // visual order [Damp, Filter, Fade, PreDelay, PreDelayMix, Size, Mix]
        assertEquals(0.89834315f, control[0], 0f)
        assertEquals(0.6970213f, control[1], 0f)
        assertEquals(0.81444156f, control[2], 0f)
        assertEquals(0.0f, control[3], 0f)
        assertEquals(0.0f, control[4], 0f)
        assertEquals(0.0f, control[5], 0f)
        assertEquals(0.5f, control[6], 0f)
        // Generic rule: control[i] == valuesByParameterId[PAWS_REVERB_PARAMETER_IDS[i] - 1]
        PawsReverbBuiltIns.ALL.forEach { builtIn ->
            val control = builtIn.toControlValues()
            for (i in 0 until 7) {
                assertEquals(
                    builtIn.valuesByParameterId[PAWS_REVERB_PARAMETER_IDS[i] - 1].toRawBits(),
                    control[i].toRawBits(),
                )
            }
        }
    }

    private fun repoFile(relativePath: String): File {
        val root = generateSequence(File(System.getProperty("user.dir") ?: ".").canonicalFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile && File(it, "app").isDirectory }
            ?: error("Unable to locate repository root from ${System.getProperty("user.dir")}")
        return File(root, relativePath)
    }
}
