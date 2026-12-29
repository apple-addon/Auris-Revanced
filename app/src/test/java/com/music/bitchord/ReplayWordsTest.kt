package com.music.bitchord

import com.music.bitchord.ui.replay.HeadlineRun
import com.music.bitchord.ui.replay.headlineRuns
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Test

class ReplayWordsTest {
    @Test
    fun `the words between the stars are the loud ones`() {
        assertEquals(
            listOf(HeadlineRun("You spent ", false), HeadlineRun("42 minutes", true), HeadlineRun(" with music.", false)),
            headlineRuns("You spent *42 minutes* with music."),
        )
        assertEquals(listOf(HeadlineRun("One artist", true), HeadlineRun(" kept coming back.", false)), headlineRuns("*One artist* kept coming back."))
    }

    @Test
    fun `every language has its stars in pairs and all the numbers`() {
        val sentence = Regex("<string name=\"(replay_line_\\w+)\">(.*?)</string>")
        val files = (listOf(File("src/main/res/values/strings.xml")) + File("src/main/words").listFiles().orEmpty().filter { it.isFile }).map { it.readText() }
        val english = sentence.findAll(files[0]).associate { it.groupValues[1] to it.groupValues[2] }
        assertEquals(8, english.size)
        files.forEach { file ->
            sentence.findAll(file).forEach { (_, name, text) ->
                assertEquals(name, 0, text.count { it == '*' } % 2)
                val numbers = { from: String -> Regex("%\\d[$]s").findAll(from).map { it.value }.toSet() }
                assertEquals(name, numbers(english.getValue(name)), numbers(text))
            }
        }
    }

    private operator fun MatchResult.component1() = value
    private operator fun MatchResult.component2() = groupValues[1]
    private operator fun MatchResult.component3() = groupValues[2]
}
