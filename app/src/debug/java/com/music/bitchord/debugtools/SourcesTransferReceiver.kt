package com.music.bitchord.debugtools

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.music.bitchord.data.sources.SourceConfig
import com.music.bitchord.data.sources.SourceKind
import com.music.bitchord.data.sources.SourceRegistry
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.io.File

/**
 * Debug builds only: saves the user-added addons (with their tokens) to the
 * app's private `files/sources-export.json`, or adds them back from
 * `files/sources-import.json` — for a clean reinstall during testing.
 *
 *   am broadcast -n app.appix.music/com.music.bitchord.debugtools.SourcesTransferReceiver -a com.music.bitchord.SOURCES_EXPORT
 *   am broadcast -n app.appix.music/com.music.bitchord.debugtools.SourcesTransferReceiver -a com.music.bitchord.SOURCES_IMPORT
 *
 * The files stay inside the app's sandbox (reachable only by run-as) and are
 * never logged.
 */
class SourcesTransferReceiver : BroadcastReceiver() {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val serializer = ListSerializer(SourceConfig.serializer())

    override fun onReceive(context: Context, intent: Intent) {
        val dir = context.filesDir
        when (intent.action) {
            ACTION_EXPORT -> {
                val added = SourceRegistry.configs.value.filter { it.kind == SourceKind.ADDON && !it.stock }
                val out = File(dir, "sources-export.json")
                out.writeText(json.encodeToString(serializer, added))
                resultData = "exported ${added.size}"
            }
            ACTION_IMPORT -> {
                val file = File(dir, "sources-import.json")
                if (!file.isFile) { resultData = "no import file"; return }
                val wanted = json.decodeFromString(serializer, file.readText())
                var added = 0
                for (config in wanted) {
                    if (SourceRegistry.duplicateOf(config.baseUrl) != null) continue
                    SourceRegistry.add(config)
                    added++
                }
                file.delete()
                com.music.bitchord.data.apple.AppleManifestLocator.invalidate()
                resultData = "imported $added"
            }
        }
    }

    companion object {
        const val ACTION_EXPORT = "com.music.bitchord.SOURCES_EXPORT"
        const val ACTION_IMPORT = "com.music.bitchord.SOURCES_IMPORT"
    }
}
