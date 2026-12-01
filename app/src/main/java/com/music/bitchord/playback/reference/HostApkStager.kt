package com.music.bitchord.playback.reference

import android.content.Context
import android.system.Os
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.security.MessageDigest

/** Verified, same-directory atomic staging for the read-only reference host APKs. */
internal class HostApkStager internal constructor(
    private val referenceDirectory: File,
    private val openAsset: (String) -> InputStream,
    private val setReadOnly: (File) -> Boolean = File::setReadOnly,
    private val chmod: (String, Int) -> Unit = { path, mode -> Os.chmod(path, mode) },
    private val statMode: (String) -> Int = { path ->
        Os.stat(path).st_mode and PERMISSION_MASK
    },
    private val canWrite: (File) -> Boolean = File::canWrite,
) {
    constructor(context: Context) : this(
        referenceDirectory = File(context.filesDir, "reference"),
        openAsset = { assetName -> context.assets.open(assetName) },
    )

    @Synchronized
    fun stagePaws(): File = stage(ReferenceHostSpec.PAWS)

    @Synchronized
    fun stageHiby(): File = stage(ReferenceHostSpec.HIBY)

    private fun stage(spec: ReferenceHostSpec): File = stageVerified(
        assetName = spec.assetName,
        destinationName = spec.stagedFileName,
        expectedSha256 = spec.apkSha256,
    )

    @Synchronized
    internal fun stageVerified(
        assetName: String,
        destinationName: String,
        expectedSha256: String,
    ): File {
        require(File(destinationName).name == destinationName) { "Host APK name must not contain a path" }
        if (!referenceDirectory.isDirectory && !referenceDirectory.mkdirs()) {
            throw IOException("Unable to create ${referenceDirectory.absolutePath}")
        }
        val destination = File(referenceDirectory, destinationName)
        if (destination.isFile && sha256Hex(destination).equals(expectedSha256, ignoreCase = true)) {
            requireReadOnly(destination)
            return destination
        }

        val temporary = File.createTempFile("$destinationName.", ".tmp", referenceDirectory)
        try {
            openAsset(assetName).use { input ->
                temporary.outputStream().use { output -> input.copyTo(output) }
            }
            val actualSha256 = sha256Hex(temporary)
            if (!actualSha256.equals(expectedSha256, ignoreCase = true)) {
                throw IOException(
                    "SHA-256 mismatch for $assetName: expected=$expectedSha256 actual=$actualSha256",
                )
            }
            requireReadOnly(temporary)
            // rename(2) within filesDir/reference replaces the old inode atomically.
            if (!temporary.renameTo(destination)) {
                throw IOException("Unable to atomically stage $assetName at ${destination.absolutePath}")
            }
            requireReadOnly(destination)
            return destination
        } finally {
            if (temporary.exists()) temporary.delete()
        }
    }

    private fun requireReadOnly(file: File) {
        if (!setReadOnly(file)) {
            throw IOException("Unable to mark reference host APK read-only: ${file.absolutePath}")
        }
        chmod(file.absolutePath, READ_ONLY_MODE)
        val actualMode = statMode(file.absolutePath) and PERMISSION_MASK
        if (actualMode != READ_ONLY_MODE) {
            throw IOException(
                "Reference host APK mode is ${actualMode.toString(8).padStart(3, '0')}, " +
                    "expected 444: ${file.absolutePath}",
            )
        }
        if (canWrite(file)) {
            throw IOException("Reference host APK is still writable after chmod 0444: ${file.absolutePath}")
        }
    }

    private companion object {
        const val READ_ONLY_MODE = 0x124 // 0444 octal = 292 decimal
        const val PERMISSION_MASK = 0x1ff // 0777 octal
    }
}

fun sha256Hex(file: File): String {
    val digest = MessageDigest.getInstance("SHA-256")
    file.inputStream().buffered().use { input ->
        val buffer = ByteArray(32 * 1024)
        while (true) {
            val count = input.read(buffer)
            if (count < 0) break
            if (count > 0) digest.update(buffer, 0, count)
        }
    }
    val digits = "0123456789abcdef"
    return buildString(64) {
        digest.digest().forEach { byte ->
            val value = byte.toInt() and 0xff
            append(digits[value ushr 4])
            append(digits[value and 0x0f])
        }
    }
}
