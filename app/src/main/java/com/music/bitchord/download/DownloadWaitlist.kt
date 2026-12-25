package com.music.bitchord.download

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.util.AtomicFile
import android.util.Log
import com.music.bitchord.data.model.Song
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.io.File

/** What stands between the download queue and the network. */
enum class DownloadGate { OPEN, NO_NETWORK, WAIT_FOR_WIFI, OFFLINE_MODE }

/** [metered] is null when there is no connection at all. */
internal fun downloadGate(offlineMode: Boolean, connected: Boolean, metered: Boolean?, wifiOnly: Boolean): DownloadGate = when {
    offlineMode -> DownloadGate.OFFLINE_MODE
    !connected || metered == null -> DownloadGate.NO_NETWORK
    wifiOnly && metered -> DownloadGate.WAIT_FOR_WIFI
    else -> DownloadGate.OPEN
}

/**
 * The songs still to be downloaded, on disk.
 *
 * Kept in memory only, a queue of three hundred songs was gone without a word
 * as soon as Android closed the app, the phone restarted or an update went in.
 */
internal object DownloadWaitlist {
    private const val TAG = "BitChord"
    private const val FILE = "downloads_waiting.json"
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = false }

    data class Entry(val song: Song, val from: String?)

    fun read(context: Context): List<Entry> {
        val file = AtomicFile(File(context.filesDir, FILE))
        if (!file.baseFile.isFile) return emptyList()
        return runCatching { decode(file.readFully().decodeToString()) }
            .onFailure { Log.w(TAG, "waiting downloads unreadable: ${it.message}") }
            .getOrDefault(emptyList())
    }

    fun write(context: Context, entries: List<Entry>) {
        val file = AtomicFile(File(context.filesDir, FILE))
        if (entries.isEmpty()) {
            file.delete()
            return
        }
        runCatching {
            val out = file.startWrite()
            runCatching { out.write(encode(entries).encodeToByteArray()) }
                .onSuccess { file.finishWrite(out) }
                .onFailure { file.failWrite(out); throw it }
        }.onFailure { Log.w(TAG, "waiting downloads not written: ${it.message}") }
    }

    fun encode(entries: List<Entry>): String = json.encodeToString(ListSerializer(Row.serializer()), entries.map(Row::of))

    fun decode(text: String): List<Entry> = json.decodeFromString(ListSerializer(Row.serializer()), text).map(Row::entry)

    /** What a download and its tags need of a song; nothing about the queue it was played in. */
    @Serializable
    private data class Row(
        val id: String,
        val title: String,
        val artist: String,
        val artwork: String? = null,
        val duration: String? = null,
        val date: String? = null,
        val artistId: String? = null,
        val albumId: String? = null,
        val album: String? = null,
        val explicit: Boolean? = null,
        val video: Boolean = false,
        val videoOrigin: Boolean = false,
        val radio: String? = null,
        val quality: String? = null,
        val atmos: Boolean = false,
        val hiRes: Boolean = false,
        val from: String? = null,
    ) {
        fun entry() = Entry(
            Song(
                videoId = id, title = title, artist = artist, thumbnailUrl = artwork, durationText = duration, publishedDate = date,
                artistId = artistId, albumId = albumId, albumName = album, isExplicit = explicit, isVideo = video, isVideoOrigin = videoOrigin,
                radioName = radio, sourceQuality = quality, atmosAvailable = atmos, hiResAvailable = hiRes,
            ),
            from,
        )

        companion object {
            fun of(entry: Entry) = with(entry.song) {
                Row(
                    videoId, title, artist, thumbnailUrl, durationText, publishedDate, artistId, albumId, albumName, isExplicit,
                    isVideo, isVideoOrigin, radioName, sourceQuality, atmosAvailable, hiResAvailable, entry.from,
                )
            }
        }
    }
}

/** Wakes the queue when the connection it waits for is there, also after a restart of the phone. */
class DownloadWaitJob : JobService() {
    override fun onStartJob(params: JobParameters): Boolean {
        Downloads.goOn(this)
        return false
    }

    override fun onStopJob(params: JobParameters): Boolean = false

    companion object {
        private const val ID = 0x8176

        fun schedule(context: Context, wifi: Boolean) {
            val jobs = context.getSystemService(JobScheduler::class.java) ?: return
            runCatching {
                jobs.schedule(
                    JobInfo.Builder(ID, ComponentName(context, DownloadWaitJob::class.java))
                        .setRequiredNetworkType(if (wifi) JobInfo.NETWORK_TYPE_UNMETERED else JobInfo.NETWORK_TYPE_ANY)
                        .setPersisted(true)
                        .build(),
                )
            }
        }
    }
}
