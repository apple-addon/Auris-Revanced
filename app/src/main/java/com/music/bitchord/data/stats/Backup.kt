package com.music.bitchord.data.stats

import com.music.bitchord.data.account.PortableIds
import com.music.bitchord.ui.reference.PawsEqStore
import com.music.bitchord.data.flow.FlowStore
import com.music.bitchord.data.spotify.LocalPlaylistStore
import com.music.bitchord.ui.appText
import android.content.Context
import android.net.Uri
import com.music.bitchord.BuildConfig
import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.data.settings.SearchHistory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * The whole of what this app knows about you, as one JSON file you own.
 *
 * Two errands, and they are the same errand: moving to a new phone, and being
 * able to see what is being kept. Everything Replay counts lives only on this
 * device, which is the point of it — and the flip side of that is that a factory
 * reset takes it with no way back, so there has to be a way out.
 *
 * ## What is in it
 *
 * Every preference except credentials (see [AppSettings.exportPrefs]), every
 * month of listening, and what was made on this phone: playlists, equalizer
 * and reverb presets, the tuning of Flow. No addon link: it is a password. Not the audio cache, the downloads or the artwork: those
 * are megabytes that re-fetch themselves, and a backup that is mostly cache is
 * one nobody keeps.
 *
 * ## Typed values rather than a JSON object
 *
 * Preferences come off Android as `Map<String, Any?>` and go back the same way,
 * where the *type* decides which `put` is called. Written as plain JSON, `0.5`
 * comes back a Double and lands in a Float preference as a class-cast crash the
 * first time it is read — weeks later, in a settings screen, with nothing
 * pointing at the import. So each value carries its type and is parsed back into
 * exactly the type it left as, and anything unrecognised is skipped rather than
 * guessed at.
 */
object Backup {

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        prettyPrint = true
    }

    /** A suggested filename, dated so successive exports don't collide. */
    fun suggestedName(): String =
        "appix-backup-${DateTimeFormatter.ofPattern("yyyy-MM-dd").format(
            Instant.now().atZone(ZoneId.systemDefault()),
        )}.json"

    /**
     * Writes a backup to [target], a document the user picked.
     *
     * Through the content resolver rather than a [java.io.File] because the
     * destination is wherever they chose — Drive, a USB stick, a folder this app
     * has no path to and no permission for. The picker grants access to that one
     * document and nothing else, which is the correct amount.
     */
    suspend fun exportTo(context: Context, target: Uri): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            val buckets = ListeningStats.exportAll()
            val file = BackupFile(
                versionName = BuildConfig.VERSION_NAME,
                exportedAt = Instant.now().toString(),
                settings = AppSettings.exportPrefs().mapNotNull { (key, value) ->
                    PrefValue.of(value)?.let { key to it }
                }.toMap(),
                listening = buckets,
                stores = STORES.associateWith { name ->
                    context.getSharedPreferences(name, Context.MODE_PRIVATE).all
                        .filterKeys { !it.startsWith("flow_snapshot") && it != "flow_built_at" }
                        .mapNotNull { (key, value) -> PrefValue.of(value)?.let { key to it } }.toMap()
                }.filterValues { it.isNotEmpty() },
            )
            val text = PortableIds.outgoing(json.encodeToString(BackupFile.serializer(), file))
            val bytes = text.toByteArray()
            // "w" is the document-provider standard truncating mode; "wt" is
            // rejected or ignored by some providers, leaving the freshly
            // created document at zero bytes while still reporting success.
            context.contentResolver.openOutputStream(target, "w")
                ?.use { it.write(bytes) }
                ?: error(appText("Couldn't open that file for writing"))
            // Never claim a backup succeeded when the provider stored nothing:
            // an empty file cannot be restored and the user would only find out
            // after a factory reset.
            val written = context.contentResolver.openInputStream(target)?.use { it.readBytes() }
            require(written != null && written.isNotEmpty()) {
                appText("The backup file came out empty. Choose another place for it.")
            }
            buckets.size
        }
    }

    /**
     * Reads [source] and replaces this device's settings and listening with it.
     *
     * Validated before anything is written: a file that isn't one of ours, or is
     * from a schema this build can't read, is refused whole. A half-applied
     * import is worse than a refused one — it leaves settings from two devices
     * mixed together with nothing to say which came from where.
     */
    suspend fun importFrom(context: Context, source: Uri): Result<Summary> = withContext(Dispatchers.IO) {
        runCatching {
            val text = context.contentResolver.openInputStream(source)
                ?.use { it.readBytes().decodeToString() }
                ?: error(appText("Couldn't open that file"))
            val file = runCatching { json.decodeFromString(BackupFile.serializer(), PortableIds.incoming(text)) }
                .getOrElse { error(appText("That doesn't look like an Appix backup")) }
            require(file.app == APP_TAG) { appText("That backup is from another app") }
            require(file.version <= SCHEMA_VERSION) {
                appText("That backup was written by a newer version of Appix")
            }

            ListeningStats.importAll(file.listening)
            AppSettings.importPrefs(file.settings.mapValues { it.value.decoded() })
            // Added to what is here, never instead of it: a playlist made since is not lost.
            fun store(name: String) = file.stores[name]?.mapValues { it.value.decoded() }.orEmpty()
            LocalPlaylistStore.restore(store(PLAYLISTS)["playlists_json"] as? String)
            PawsEqStore.restore(context, store(PRESETS))
            FlowStore.restore(context, store(FLOW))
            store(HiddenHistory.STORE).forEach { (key, until) -> HiddenHistory.put(key, until as? Long) }
            // Shares AppSettings' preference file, so it has already been
            // overwritten by the line above — it just doesn't know yet.
            SearchHistory.reload()
            Summary(
                months = file.listening.size,
                settings = file.settings.size,
                from = file.versionName,
                at = file.exportedAt,
            )
        }
    }

    /** What an import turned out to contain, for the line shown afterwards. */
    data class Summary(
        val months: Int,
        val settings: Int,
        val from: String,
        val at: String,
    )

    private const val APP_TAG = "bitchord"

    /** What the listener made on this phone and nobody could give back: playlists, presets, the tuning of Flow. */
    private const val PLAYLISTS = "bitchord_local_playlists"
    private const val PRESETS = "paws_eq_library"
    private const val FLOW = "bitchord_flow"
    private val STORES = listOf(PLAYLISTS, PRESETS, FLOW, HiddenHistory.STORE)

    /**
     * Bump when the shape below stops being readable by an older build. A file
     * from a *newer* schema is refused rather than partially read; one from an
     * older schema is read as-is, since every field has a default.
     */
    private const val SCHEMA_VERSION = 1

    @Serializable
    data class BackupFile(
        val app: String = APP_TAG,
        val version: Int = SCHEMA_VERSION,
        /** Which build wrote it — for the reader, not for any logic here. */
        val versionName: String = "",
        val exportedAt: String = "",
        val settings: Map<String, PrefValue> = emptyMap(),
        val listening: List<StoredBucket> = emptyList(),
        /** The stores beside the settings, by name; missing in a backup of before 2026-12-25. */
        val stores: Map<String, Map<String, PrefValue>> = emptyMap(),
    )

    /** One preference, with the type it has to be restored as. */
    @Serializable
    data class PrefValue(
        val type: String,
        val value: String? = null,
        val values: List<String> = emptyList(),
    ) {
        fun decoded(): Any? = when (type) {
            BOOLEAN -> value?.toBooleanStrictOrNull()
            INT -> value?.toIntOrNull()
            LONG -> value?.toLongOrNull()
            FLOAT -> value?.toFloatOrNull()
            STRING -> value
            STRING_SET -> values.toSet()
            else -> null
        }

        companion object {
            /**
             * Numbers go out as strings on purpose. JSON has one number type and
             * every parser picks its own Kotlin type back off it, which is
             * exactly the ambiguity this whole class exists to remove.
             */
            fun of(value: Any?): PrefValue? = when (value) {
                is Boolean -> PrefValue(BOOLEAN, value.toString())
                is Int -> PrefValue(INT, value.toString())
                is Long -> PrefValue(LONG, value.toString())
                is Float -> PrefValue(FLOAT, value.toString())
                is String -> PrefValue(STRING, value)
                is Set<*> -> PrefValue(STRING_SET, values = value.filterIsInstance<String>())
                else -> null
            }

            private const val BOOLEAN = "bool"
            private const val INT = "int"
            private const val LONG = "long"
            private const val FLOAT = "float"
            private const val STRING = "string"
            private const val STRING_SET = "stringSet"
        }
    }
}
