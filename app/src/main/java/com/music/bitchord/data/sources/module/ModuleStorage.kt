package com.music.bitchord.data.sources.module

import java.io.File

/**
 * Where a module or extension keeps state between runs.
 *
 * A JS module in this app is one interpreter per module, thrown away whenever
 * the pool evicts it or the process dies — so anything a module wants to
 * remember past a single call (a session token, a device id, a cookie jar, a
 * region) has to live out here. The contract is deliberately tiny and
 * synchronous: JavaScript calls `storage.get(key)` and gets an answer, because
 * that is what the modules written for this host expect, and a promise there
 * would have to be awaited by code that was not written to await it.
 *
 * Synchronous means the bindings that call this run on the interpreter's own
 * thread — a `Dispatchers.Default` worker, never the main thread — so a file
 * read here cannot stall a frame. It can still stall that one module's call,
 * which is the price of a key/value store a script can use inline.
 *
 * Two namespaces, one store: [set] is state the extension can hold openly,
 * while secrets are kept apart by the caller (see [SflxModuleStorage]) so a
 * token is never written into the same slot as a genre preference.
 */
interface ModuleStorage {

    /** The text stored under [moduleId]/[key], or null when nothing is. */
    fun get(moduleId: String, key: String): String?

    /** Stores [value] under [moduleId]/[key]. */
    fun set(moduleId: String, key: String, value: String)

    /** Forgets [moduleId]/[key]. Forgetful is not an error. */
    fun remove(moduleId: String, key: String)

    /** Every key [moduleId] currently holds. Used for cleanup and for tests. */
    fun keys(moduleId: String): List<String>
}

/**
 * The default when no store has been installed: kept for the life of the
 * process and no longer.
 *
 * Deliberately not a no-op. A module that silently loses every write behaves
 * differently from one that never tried, and the difference shows up as "the
 * extension asks for a new token on every track" rather than as a crash — which
 * is much harder to read. Nothing is written to disk, so a test or a preview
 * run cannot leave state behind for the next one.
 */
class MemoryModuleStorage : ModuleStorage {
    private val values = mutableMapOf<String, MutableMap<String, String>>()

    override fun get(moduleId: String, key: String): String? = values[moduleId]?.get(key)

    override fun set(moduleId: String, key: String, value: String) {
        values.getOrPut(moduleId) { mutableMapOf() }[key] = value
    }

    override fun remove(moduleId: String, key: String) {
        values[moduleId]?.remove(key)
    }

    override fun keys(moduleId: String): List<String> = values[moduleId]?.keys?.toList().orEmpty()
}

