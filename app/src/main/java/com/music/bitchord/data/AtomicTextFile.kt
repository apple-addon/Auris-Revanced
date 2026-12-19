package com.music.bitchord.data

import java.io.File
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.UUID

/**
 * Replaces [target] with [text] using a unique temporary file and an atomic
 * move, so concurrent writers cannot truncate, interleave or delete each
 * other's half-written copy. Readers see either the old file or a complete new
 * one. On a filesystem without atomic moves the ordinary replace still never
 * writes into [target] directly.
 */
internal fun writeTextAtomically(target: File, text: String) {
    val parent = target.parentFile ?: return
    parent.mkdirs()
    val temp = File(parent, ".${target.name}.${UUID.randomUUID()}.tmp")
    try {
        temp.writeText(text)
        val source = temp.toPath()
        val destination = target.toPath()
        try {
            Files.move(
                source,
                destination,
                StandardCopyOption.ATOMIC_MOVE,
                StandardCopyOption.REPLACE_EXISTING,
            )
        } catch (_: AtomicMoveNotSupportedException) {
            Files.move(source, destination, StandardCopyOption.REPLACE_EXISTING)
        }
    } finally {
        if (temp.exists()) temp.delete()
    }
}
