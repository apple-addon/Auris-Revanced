package com.music.bitchord.playback.reference

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException
import java.nio.file.FileSystems
import java.nio.file.Files
import java.nio.file.Paths
import java.nio.file.attribute.PosixFilePermission
import java.security.MessageDigest

class HostApkStagerTest {
    @get:Rule
    val temporaryFolder = TemporaryFolder()

    @Test
    fun `real temp file has exact octal 0444 and no write bits`() {
        val directory = temporaryFolder.newFolder("reference")
        val content = "read-only-host".toByteArray()
        val permissions = PosixPermissions()
        val stager = stager(directory, { ByteArrayInputStream(content) }, permissions)

        val staged = stager.stageVerified(
            "reference/paws_host.apk",
            "paws_host.apk",
            sha256(content),
        )

        val unixMode = Files.getAttribute(staged.toPath(), "unix:mode") as Int
        assertEquals("0444 octal is 292 decimal", 292, unixMode and 0x1ff)
        assertEquals(
            setOf(
                PosixFilePermission.OWNER_READ,
                PosixFilePermission.GROUP_READ,
                PosixFilePermission.OTHERS_READ,
            ),
            Files.getPosixFilePermissions(staged.toPath()),
        )
        assertFalse(permissions.canWrite(staged))
        assertTrue(permissions.appliedModes.isNotEmpty())
        assertTrue(permissions.appliedModes.all { it and PosixPermissions.WRITE_BITS == 0 })
    }

    @Test
    fun `new and existing hosts are verified without reopening asset`() {
        val directory = temporaryFolder.newFolder("reference")
        val content = "exact-host-apk".toByteArray()
        val permissions = PosixPermissions()
        var assetOpens = 0
        val stager = stager(
            directory,
            openAsset = { assetName ->
                assetOpens++
                assertEquals("reference/paws_host.apk", assetName)
                ByteArrayInputStream(content)
            },
            permissions = permissions,
        )

        val staged = stager.stageVerified(
            "reference/paws_host.apk",
            "paws_host.apk",
            sha256(content),
        )
        assertArrayEquals(content, staged.readBytes())
        assertEquals(sha256(content), sha256Hex(staged))
        assertEquals(292, permissions.statMode(staged.absolutePath))
        assertTrue(directory.listFiles().orEmpty().none { it.name.endsWith(".tmp") })

        val existing = stager.stageVerified(
            "reference/paws_host.apk",
            "paws_host.apk",
            sha256(content),
        )
        assertEquals(staged, existing)
        assertEquals("A matching existing file must not reopen the asset", 1, assetOpens)
        assertEquals(292, permissions.statMode(staged.absolutePath))
    }

    @Test
    fun `corrupt existing host is replaced only by a verified asset`() {
        val directory = temporaryFolder.newFolder("reference")
        val expected = "expected-host".toByteArray()
        val corrupt = "corrupt-host".toByteArray()
        val destination = File(directory, "paws_host.apk").apply { writeBytes(corrupt) }
        val permissions = PosixPermissions()
        var asset = "wrong-asset".toByteArray()
        val stager = stager(directory, { ByteArrayInputStream(asset) }, permissions)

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
        assertEquals(292, permissions.statMode(staged.absolutePath))
    }

    @Test
    fun `writable check rejects matching existing host after exact mode is applied`() {
        val directory = temporaryFolder.newFolder("reference")
        val content = "existing-host".toByteArray()
        val destination = File(directory, "paws_host.apk").apply { writeBytes(content) }
        val permissions = PosixPermissions()
        var assetOpens = 0
        val stager = stager(
            directory,
            openAsset = {
                assetOpens++
                ByteArrayInputStream(content)
            },
            permissions = permissions,
            canWrite = { true },
        )

        val error = assertThrows(IOException::class.java) {
            stager.stageVerified("reference/paws_host.apk", "paws_host.apk", sha256(content))
        }
        assertTrue(error.message.orEmpty().contains("still writable"))
        assertEquals(0, assetOpens)
        assertEquals(292, permissions.statMode(destination.absolutePath))
    }

    @Test
    fun `writable check rejects a newly staged host and leaves no destination`() {
        val directory = temporaryFolder.newFolder("reference")
        val content = "new-host".toByteArray()
        val permissions = PosixPermissions()
        val stager = stager(
            directory,
            openAsset = { ByteArrayInputStream(content) },
            permissions = permissions,
            canWrite = { true },
        )

        assertThrows(IOException::class.java) {
            stager.stageVerified("reference/paws_host.apk", "paws_host.apk", sha256(content))
        }
        assertFalse(File(directory, "paws_host.apk").exists())
        assertTrue(directory.listFiles().orEmpty().none { it.name.endsWith(".tmp") })
    }

    @Test
    fun `owner-write mode is rejected fail closed`() {
        val directory = temporaryFolder.newFolder("reference")
        val content = "wrong-mode-host".toByteArray()
        val permissions = PosixPermissions()
        val stager = HostApkStager(
            referenceDirectory = directory,
            openAsset = { ByteArrayInputStream(content) },
            setReadOnly = File::setReadOnly,
            chmod = { path, _ ->
                Files.setPosixFilePermissions(
                    Paths.get(path),
                    PosixPermissions.permissionsFor("rw-r--r--"),
                )
            },
            statMode = permissions::statMode,
            canWrite = { false },
        )

        val error = assertThrows(IOException::class.java) {
            stager.stageVerified("reference/paws_host.apk", "paws_host.apk", sha256(content))
        }
        assertTrue(error.message.orEmpty().contains("expected 444"))
        assertFalse(File(directory, "paws_host.apk").exists())
        assertTrue(directory.listFiles().orEmpty().none { it.name.endsWith(".tmp") })
    }

    @Test
    fun `sha256Hex uses lowercase full digest`() {
        val file = temporaryFolder.newFile("abc").apply { writeText("abc") }
        assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad", sha256Hex(file))
    }

    private fun stager(
        directory: File,
        openAsset: (String) -> ByteArrayInputStream,
        permissions: PosixPermissions,
        canWrite: (File) -> Boolean = permissions::canWrite,
    ): HostApkStager = HostApkStager(
        referenceDirectory = directory,
        openAsset = openAsset,
        setReadOnly = File::setReadOnly,
        chmod = permissions::chmod,
        statMode = permissions::statMode,
        canWrite = canWrite,
    )

    private class PosixPermissions {
        val appliedModes = mutableListOf<Int>()

        init {
            val views = FileSystems.getDefault().supportedFileAttributeViews()
            assumeTrue("Requires real POSIX mode bits", "posix" in views && "unix" in views)
        }

        fun chmod(path: String, mode: Int) {
            appliedModes += mode and 0x1ff
            Files.setPosixFilePermissions(Paths.get(path), permissionsForBits(mode))
        }

        fun statMode(path: String): Int =
            (Files.getAttribute(Paths.get(path), "unix:mode") as Int) and 0x1ff

        fun canWrite(file: File): Boolean = statMode(file.absolutePath) and WRITE_BITS != 0

        private fun permissionsForBits(mode: Int): Set<PosixFilePermission> = buildSet {
            if (mode and 0x100 != 0) add(PosixFilePermission.OWNER_READ)
            if (mode and 0x080 != 0) add(PosixFilePermission.OWNER_WRITE)
            if (mode and 0x040 != 0) add(PosixFilePermission.OWNER_EXECUTE)
            if (mode and 0x020 != 0) add(PosixFilePermission.GROUP_READ)
            if (mode and 0x010 != 0) add(PosixFilePermission.GROUP_WRITE)
            if (mode and 0x008 != 0) add(PosixFilePermission.GROUP_EXECUTE)
            if (mode and 0x004 != 0) add(PosixFilePermission.OTHERS_READ)
            if (mode and 0x002 != 0) add(PosixFilePermission.OTHERS_WRITE)
            if (mode and 0x001 != 0) add(PosixFilePermission.OTHERS_EXECUTE)
        }

        companion object {
            const val WRITE_BITS = 0x092

            fun permissionsFor(text: String): Set<PosixFilePermission> =
                java.nio.file.attribute.PosixFilePermissions.fromString(text)
        }
    }

    private companion object {
        fun sha256(content: ByteArray): String = MessageDigest.getInstance("SHA-256")
            .digest(content)
            .joinToString("") { "%02x".format(it.toInt() and 0xff) }
    }
}
