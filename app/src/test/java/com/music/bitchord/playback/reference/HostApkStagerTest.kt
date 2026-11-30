package com.music.bitchord.playback.reference

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException
import java.security.MessageDigest

class HostApkStagerTest {
    @get:Rule
    val temporaryFolder = TemporaryFolder()

    @Test
    fun `new and existing hosts are verified and checked read only without reopening asset`() {
        val directory = temporaryFolder.newFolder("reference")
        val content = "exact-host-apk".toByteArray()
        val permissions = FakePermissions()
        var assetOpens = 0
        val stager = HostApkStager(
            referenceDirectory = directory,
            openAsset = { assetName ->
                assetOpens++
                assertEquals("reference/paws_host.apk", assetName)
                ByteArrayInputStream(content)
            },
            chmod = permissions::chmod,
            canWrite = permissions::canWrite,
        )

        val staged = stager.stageVerified(
            "reference/paws_host.apk",
            "paws_host.apk",
            sha256(content),
        )
        assertArrayEquals(content, staged.readBytes())
        assertEquals(sha256(content), sha256Hex(staged))
        assertTrue(permissions.modes.isNotEmpty())
        assertTrue(permissions.modes.all { (_, mode) -> mode == READ_ONLY_0444 })
        assertTrue(staged.absolutePath in permissions.writeChecks)
        assertTrue(directory.listFiles().orEmpty().none { it.name.endsWith(".tmp") })

        val existing = stager.stageVerified(
            "reference/paws_host.apk",
            "paws_host.apk",
            sha256(content),
        )
        assertEquals(staged, existing)
        assertEquals("A matching existing file must not reopen the asset", 1, assetOpens)
        assertTrue(permissions.writeChecks.count { it == staged.absolutePath } >= 2)
    }

    @Test
    fun `corrupt existing host is replaced only by a verified asset`() {
        val directory = temporaryFolder.newFolder("reference")
        val expected = "expected-host".toByteArray()
        val corrupt = "corrupt-host".toByteArray()
        val destination = File(directory, "paws_host.apk").apply { writeBytes(corrupt) }
        val permissions = FakePermissions()
        var asset = "wrong-asset".toByteArray()
        val stager = HostApkStager(
            directory,
            openAsset = { ByteArrayInputStream(asset) },
            chmod = permissions::chmod,
            canWrite = permissions::canWrite,
        )

        assertThrows(IOException::class.java) {
            stager.stageVerified("reference/paws_host.apk", "paws_host.apk", sha256(expected))
        }
        assertArrayEquals("A failed replacement must not damage the old inode", corrupt, destination.readBytes())
        assertTrue(directory.listFiles().orEmpty().none { it.name.endsWith(".tmp") })

        asset = expected
        val staged = stager.stageVerified(
            "reference/paws_host.apk",
            "paws_host.apk",
            sha256(expected),
        )
        assertArrayEquals(expected, staged.readBytes())
        assertEquals(sha256(expected), sha256Hex(staged))
    }

    @Test
    fun `writable check rejects matching existing host even after chmod`() {
        val directory = temporaryFolder.newFolder("reference")
        val content = "existing-host".toByteArray()
        File(directory, "paws_host.apk").writeBytes(content)
        val permissions = FakePermissions(reportWritable = true)
        var assetOpens = 0
        val stager = HostApkStager(
            directory,
            openAsset = {
                assetOpens++
                ByteArrayInputStream(content)
            },
            chmod = permissions::chmod,
            canWrite = permissions::canWrite,
        )

        val error = assertThrows(IOException::class.java) {
            stager.stageVerified("reference/paws_host.apk", "paws_host.apk", sha256(content))
        }
        assertTrue(error.message.orEmpty().contains("still writable"))
        assertEquals(0, assetOpens)
        assertEquals(READ_ONLY_0444, permissions.modes.single().second)
    }

    @Test
    fun `writable check rejects a newly staged host and leaves no destination`() {
        val directory = temporaryFolder.newFolder("reference")
        val content = "new-host".toByteArray()
        val permissions = FakePermissions(reportWritable = true)
        val stager = HostApkStager(
            directory,
            openAsset = { ByteArrayInputStream(content) },
            chmod = permissions::chmod,
            canWrite = permissions::canWrite,
        )

        assertThrows(IOException::class.java) {
            stager.stageVerified("reference/paws_host.apk", "paws_host.apk", sha256(content))
        }
        assertFalse(File(directory, "paws_host.apk").exists())
        assertTrue(directory.listFiles().orEmpty().none { it.name.endsWith(".tmp") })
    }

    @Test
    fun `sha256Hex uses lowercase full digest`() {
        val file = temporaryFolder.newFile("abc").apply { writeText("abc") }
        assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad", sha256Hex(file))
    }

    private class FakePermissions(private val reportWritable: Boolean = false) {
        val modes = mutableListOf<Pair<String, Int>>()
        val writeChecks = mutableListOf<String>()
        private val readOnlyPaths = mutableSetOf<String>()

        fun chmod(path: String, mode: Int) {
            modes += path to mode
            readOnlyPaths += path
        }

        fun canWrite(file: File): Boolean {
            writeChecks += file.absolutePath
            return reportWritable || file.absolutePath !in readOnlyPaths
        }
    }

    private companion object {
        const val READ_ONLY_0444 = 0x1a4

        fun sha256(content: ByteArray): String = MessageDigest.getInstance("SHA-256")
            .digest(content)
            .joinToString("") { "%02x".format(it.toInt() and 0xff) }
    }
}
