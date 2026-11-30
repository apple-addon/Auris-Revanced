package com.music.bitchord.playback.reference

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.LinkOption

class HibyPluginSymlinkerTest {
    @get:Rule
    val temporaryFolder = TemporaryFolder()

    @Test
    fun `mapping preserves scanner names and packaged target order`() {
        assertEquals(
            listOf(
                "Balance.so" to "libhiby_plugin_balance.so",
                "EFOSVirtualizer V1.86.so" to "libhiby_plugin_efos_virtualizer.so",
                "EFOSpatializer V1.62.so" to "libhiby_plugin_efos_spatializer.so",
                "Sound Field.so" to "libhiby_plugin_sound_field.so",
            ),
            HibyPluginSymlinker.PLUGIN_MAPPINGS.map { it.linkName to it.targetName },
        )
    }

    @Test
    fun `stale files and links become validated absolute symlinks`() {
        val plugins = temporaryFolder.newFolder("Plugins")
        val native = temporaryFolder.newFolder("native")
        createTargets(native)
        File(plugins, "Balance.so").writeText("old copied binary")
        val wrongTarget = File(native, "wrong.so").apply { writeText("wrong") }
        Files.createSymbolicLink(
            File(plugins, "EFOSVirtualizer V1.86.so").toPath(),
            wrongTarget.absoluteFile.toPath(),
        )
        Files.createSymbolicLink(
            File(plugins, "EFOSpatializer V1.62.so").toPath(),
            File(native, "missing-old-target.so").absoluteFile.toPath(),
        )
        val symlinker = HibyPluginSymlinker(plugins, native, NioHibySymlinkOperations)

        val links = symlinker.linkPlugins()
        assertEquals(HibyPluginSymlinker.PLUGIN_MAPPINGS.map { it.linkName }, links.map { it.name })
        HibyPluginSymlinker.PLUGIN_MAPPINGS.forEachIndexed { index, mapping ->
            val link = links[index]
            val target = File(native, mapping.targetName).absoluteFile
            assertTrue("${link.name} must be a link", Files.isSymbolicLink(link.toPath()))
            assertEquals(target.absolutePath, Files.readSymbolicLink(link.toPath()).toString())
            assertEquals(target.canonicalFile, link.canonicalFile)
        }

        // Existing correct links are also removed/recreated and revalidated.
        assertEquals(4, symlinker.linkPlugins().size)
        assertEquals(4, plugins.listFiles().orEmpty().size)
    }

    @Test
    fun `directory is strictly pruned to the exact four target symlinks`() {
        val plugins = temporaryFolder.newFolder("Plugins")
        val native = temporaryFolder.newFolder("native")
        createTargets(native)
        // Stale regular file, stale .so, wrong symlink and a non-.so entry:
        // P-SCAN dlopen()s every .so entry, so none of these may survive.
        File(plugins, "stale-binary.so").writeText("old copied binary")
        File(plugins, "notes.txt").writeText("not a plugin")
        val wrongTarget = File(native, "wrong.so").apply { writeText("wrong") }
        Files.createSymbolicLink(File(plugins, "Other.so").toPath(), wrongTarget.absoluteFile.toPath())
        File(plugins, "subdir").mkdirs()

        val symlinker = HibyPluginSymlinker(plugins, native, NioHibySymlinkOperations)
        val links = symlinker.linkPlugins()

        assertEquals(HibyPluginSymlinker.PLUGIN_MAPPINGS.map { it.linkName }.sorted(), plugins.listFiles().orEmpty().map { it.name }.sorted())
        assertEquals(4, plugins.listFiles().orEmpty().size)
        links.forEach { link ->
            assertTrue(Files.isSymbolicLink(link.toPath()))
        }
    }

    @Test
    fun `missing target fails before any candidate links are created`() {
        val plugins = temporaryFolder.newFolder("Plugins")
        val native = temporaryFolder.newFolder("native")
        HibyPluginSymlinker.PLUGIN_MAPPINGS.dropLast(1).forEach {
            File(native, it.targetName).writeText(it.targetName)
        }
        val symlinker = HibyPluginSymlinker(plugins, native, NioHibySymlinkOperations)

        val error = assertThrows(IOException::class.java) { symlinker.linkPlugins() }
        assertTrue(error.message.orEmpty().contains("libhiby_plugin_sound_field.so"))
        assertEquals(0, plugins.listFiles().orEmpty().size)
    }

    private fun createTargets(native: File) {
        HibyPluginSymlinker.PLUGIN_MAPPINGS.forEach {
            File(native, it.targetName).writeText(it.targetName)
        }
    }

    private object NioHibySymlinkOperations : HibySymlinkOperations {
        override fun entryExists(file: File): Boolean =
            Files.exists(file.toPath(), LinkOption.NOFOLLOW_LINKS)

        override fun isSymbolicLink(file: File): Boolean = Files.isSymbolicLink(file.toPath())

        override fun readLink(file: File): String = Files.readSymbolicLink(file.toPath()).toString()

        override fun createSymbolicLink(target: File, link: File) {
            Files.createSymbolicLink(link.toPath(), target.absoluteFile.toPath())
        }
    }
}
