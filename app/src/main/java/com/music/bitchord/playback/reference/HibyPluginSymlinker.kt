package com.music.bitchord.playback.reference

import android.content.Context
import android.system.ErrnoException
import android.system.Os
import android.system.OsConstants
import java.io.File
import java.io.IOException

internal data class HibyPluginMapping(val linkName: String, val targetName: String)

internal interface HibySymlinkOperations {
    fun entryExists(file: File): Boolean
    fun isSymbolicLink(file: File): Boolean
    fun readLink(file: File): String
    fun createSymbolicLink(target: File, link: File)
}

private object AndroidHibySymlinkOperations : HibySymlinkOperations {
    override fun entryExists(file: File): Boolean = try {
        Os.lstat(file.absolutePath)
        true
    } catch (error: ErrnoException) {
        if (error.errno == OsConstants.ENOENT) false else throw error
    }

    override fun isSymbolicLink(file: File): Boolean {
        val mode = Os.lstat(file.absolutePath).st_mode
        return mode and OsConstants.S_IFMT == OsConstants.S_IFLNK
    }

    override fun readLink(file: File): String = Os.readlink(file.absolutePath)

    override fun createSymbolicLink(target: File, link: File) {
        Os.symlink(target.absolutePath, link.absolutePath)
    }
}

/** P-SCAN permits a symlink candidate statically; only the runtime probe can accept it. */
internal class HibyPluginSymlinker internal constructor(
    private val pluginDirectory: File,
    private val nativeLibraryDirectory: File,
    private val operations: HibySymlinkOperations,
) {
    constructor(context: Context) : this(
        pluginDirectory = File(context.filesDir, "Plugins"),
        nativeLibraryDirectory = File(context.applicationInfo.nativeLibraryDir),
        operations = AndroidHibySymlinkOperations,
    )

    @Synchronized
    fun linkPlugins(): List<File> {
        if (!pluginDirectory.isDirectory && !pluginDirectory.mkdirs()) {
            throw IOException("Unable to create ${pluginDirectory.absolutePath}")
        }
        val mappings = PLUGIN_MAPPINGS.map { mapping ->
            val target = File(nativeLibraryDirectory, mapping.targetName).absoluteFile
            if (!target.isFile) {
                throw IOException("Missing HiBy plugin target: ${target.absolutePath}")
            }
            Triple(mapping, File(pluginDirectory, mapping.linkName).absoluteFile, target)
        }

        // Delete regular files left by the old extractor, wrong links, and broken
        // links. File.delete() removes the link itself, never its native target.
        mappings.forEach { (_, link, _) ->
            if (operations.entryExists(link) && !link.delete()) {
                throw IOException("Unable to remove stale HiBy plugin entry: ${link.absolutePath}")
            }
        }

        // P-SCAN (libhibyservice.so@0x1715cc) dlopen()s every .so entry it finds
        // in filesDir/Plugins, so the directory must be pruned to exactly the
        // four intended symlinks: stale regular files, stale .so files, wrong
        // symlinks and any other non-target entry all go.
        val keepNames = mappings.map { (mapping, _, _) -> mapping.linkName }.toSet()
        pluginDirectory.listFiles()?.forEach { entry ->
            if (entry.name in keepNames) return@forEach
            if (!operations.entryExists(entry)) return@forEach
            val removed = if (entry.isDirectory) entry.deleteRecursively() else entry.delete()
            if (!removed) {
                throw IOException("Unable to prune non-target HiBy plugin entry: ${entry.absolutePath}")
            }
        }

        val created = mutableListOf<File>()
        try {
            mappings.forEach { (_, link, target) ->
                operations.createSymbolicLink(target, link)
                created += link
                validateLink(target, link)
            }
        } catch (error: Throwable) {
            created.forEach { link ->
                runCatching { if (operations.entryExists(link)) link.delete() }
            }
            throw error
        }
        return mappings.map { (_, link, _) -> link }
    }

    private fun validateLink(target: File, link: File) {
        if (!operations.isSymbolicLink(link)) {
            throw IOException("HiBy plugin is not a symlink: ${link.absolutePath}")
        }
        if (operations.readLink(link) != target.absolutePath) {
            throw IOException("HiBy plugin symlink has wrong target: ${link.absolutePath}")
        }
        if (!link.isFile || link.canonicalFile != target.canonicalFile) {
            throw IOException("HiBy plugin symlink does not resolve to ${target.absolutePath}")
        }
    }

    companion object {
        val PLUGIN_MAPPINGS = listOf(
            HibyPluginMapping("Balance.so", "libhiby_plugin_balance.so"),
            HibyPluginMapping("EFOSVirtualizer V1.86.so", "libhiby_plugin_efos_virtualizer.so"),
            HibyPluginMapping("EFOSpatializer V1.62.so", "libhiby_plugin_efos_spatializer.so"),
            HibyPluginMapping("Sound Field.so", "libhiby_plugin_sound_field.so"),
        )
    }
}
