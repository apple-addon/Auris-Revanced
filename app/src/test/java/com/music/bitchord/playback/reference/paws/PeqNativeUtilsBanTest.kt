package com.music.bitchord.playback.reference.paws

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.regex.Pattern

/**
 * Guards the banned-symbol contract: `PeqNativeUtils.getParameter` is declared in the
 * PAWS host but NOT registered in the app core and must never be called from app code
 * (`docs/native_audit/discovered_contracts.json` -> `bannedSymbols`).
 */
class PeqNativeUtilsBanTest {
    @Test
    fun `no app source references PeqNativeUtils getParameter`() {
        val mainRoot = repoFile("app/src/main/java")
        val offenders = mainRoot.walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .filter { file ->
                val text = file.readText()
                text.contains("PeqNativeUtils") && text.contains("getParameter")
            }
            .toList()
        assertTrue("PeqNativeUtils.getParameter used in: ${offenders.map { it.path }}", offenders.isEmpty())
    }

    @Test
    fun `no app source calls any getParameter at all`() {
        val mainRoot = repoFile("app/src/main/java")
        val offenders = mainRoot.walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .filter { it.readText().contains("getParameter") }
            .toList()
        assertTrue("getParameter used in: ${offenders.map { it.path }}", offenders.isEmpty())
    }

    @Test
    fun `discovered contracts ban getParameter with usageAllowed false`() {
        val json = repoFile("docs/native_audit/discovered_contracts.json").readText()
        val banned = json.substringAfter("\"bannedSymbols\"").substringBefore("\"gates\"")
        val entry = Pattern.compile(
            "PeqNativeUtils\\.getParameter[^}]*?\"usageAllowed\":\\s*false",
            Pattern.DOTALL,
        )
        assertTrue("bannedSymbols must mark PeqNativeUtils.getParameter usageAllowed=false", entry.matcher(banned).find())
        assertTrue(banned.contains("com/auris/equalizer/eq/PeqNativeUtils.getParameter(Ljava/lang/Object;[B[B)I"))
    }

    @Test
    fun `loader validates the allowed setParameter declaration, not getParameter`() {
        val loader = repoFile("app/src/main/java/com/music/bitchord/playback/reference/ReferenceEngineLoader.kt").readText()
        assertTrue(loader.contains("\"com.auris.equalizer.eq.PeqNativeUtils\""))
        assertTrue(loader.contains("\"setParameter\""))
        assertFalse(loader.contains("getParameter"))
    }

    private fun repoFile(relativePath: String): File {
        val root = generateSequence(File(System.getProperty("user.dir") ?: ".").canonicalFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile && File(it, "app").isDirectory }
            ?: error("Unable to locate repository root from ${System.getProperty("user.dir")}")
        return File(root, relativePath)
    }
}
