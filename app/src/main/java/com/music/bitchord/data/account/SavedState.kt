package com.music.bitchord.data.account

import android.content.Context
import android.util.AtomicFile
import android.util.Log
import java.io.File
import java.security.MessageDigest
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull

/** One thing as it stood when phone and account last agreed about it. */
@Serializable
internal data class Agreed(val hash: String, val place: Double? = null)

/** A change the account has not heard of yet; [hash] is null for something deleted. */
@Serializable
internal data class Unsent(val hash: String?, val at: Long)

/** What this phone knows about the account's saved things. Names nobody. */
@Serializable
internal data class SavedState(
    /** The account as the server calls it: the same however somebody signs in to it. */
    val account: String = "",
    /** The sign-in [account] was last asked about, as a hash. */
    val session: String = "",
    val version: Int = 0,
    val rev: Long = 0,
    /** Whether what was here has been joined with what the account had. */
    val joined: Boolean = false,
    val agreed: Map<String, Agreed> = emptyMap(),
    val unsent: Map<String, Unsent> = emptyMap(),
    /** This installation, for the parts each phone writes for itself (the listening history). */
    val install: String = "",
    val lastAt: Long = 0,
    val historyAt: Long = 0,
    /** Kinds that came to the app later and were read once from the beginning: an older version had passed over them. */
    val known: Set<String> = emptySet(),
) {
    /** Notes what is different from what was agreed. A change keeps the time it was first seen at. */
    fun noting(here: Map<String, JsonElement>, looksAt: (String) -> Boolean, now: Long): SavedState {
        val next = HashMap(unsent)
        for ((key, value) in here) {
            val hash = hashOf(value)
            when {
                agreed[key]?.hash == hash -> next.remove(key)
                next[key]?.hash != hash || key !in next -> next[key] = Unsent(hash, now)
            }
        }
        for (key in agreed.keys) if (looksAt(key) && key !in here && next[key]?.let { it.hash == null } != true) next[key] = Unsent(null, now)
        // Made and thrown away again before anybody heard of it.
        next.entries.removeAll { (key, change) -> looksAt(key) && key !in here && key !in agreed && change.hash != null }
        next.entries.removeAll { (key, change) -> change.hash == null && key !in agreed }
        return copy(unsent = next)
    }

    /** The places in their lists of everything agreed about. */
    val places: Map<String, Double> get() = agreed.mapNotNull { (key, one) -> one.place?.let { key to it } }.toMap()

    companion object {
        private const val TAG = "BitChord"
        private const val FILE = "saved_things.json"
        private val json = Json { ignoreUnknownKeys = true }

        fun hashOf(value: JsonElement): String =
            MessageDigest.getInstance("SHA-1").digest(value.toString().toByteArray())
                .take(8).joinToString("") { "%02x".format(it) }

        fun placeOf(value: JsonElement?): Double? = ((value as? JsonObject)?.get(PLACE) as? JsonPrimitive)?.doubleOrNull

        fun read(context: Context): SavedState = runCatching {
            json.decodeFromString(serializer(), AtomicFile(File(context.filesDir, FILE)).readFully().decodeToString())
        }.getOrNull() ?: anew()

        /** This phone knows nothing yet; what it hears from now on is written by a phone of its own. */
        fun anew() = SavedState(install = java.util.UUID.randomUUID().toString().take(8), version = VERSION)

        /** Raised when everything has to be compared once more. */
        const val VERSION = 2

        fun write(context: Context, state: SavedState) {
            val file = AtomicFile(File(context.filesDir, FILE))
            runCatching {
                val out = file.startWrite()
                runCatching { out.write(json.encodeToString(serializer(), state).encodeToByteArray()) }
                    .onSuccess { file.finishWrite(out) }
                    .onFailure { file.failWrite(out); throw it }
            }.onFailure { Log.w(TAG, "saved things: state not written: ${it.message}") }
        }

        /** Under this name an entry of a list carries its place. */
        const val PLACE = "p"
    }
}

internal val JsonElement?.orNull: JsonElement? get() = takeUnless { it == null || it is JsonNull }
