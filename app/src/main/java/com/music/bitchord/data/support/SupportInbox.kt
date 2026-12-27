package com.music.bitchord.data.support

import java.util.zip.GZIPOutputStream
import java.io.ByteArrayOutputStream
import okhttp3.HttpUrl.Companion.toHttpUrl
import android.content.Context
import android.os.Build
import com.music.bitchord.BuildConfig
import com.music.bitchord.auth.AppAuth
import com.music.bitchord.data.Http
import com.music.bitchord.data.sources.module.AurisModuleIdentity
import com.music.bitchord.ui.components.LANGUAGE_HEADER
import com.music.bitchord.ui.components.appLanguageTag
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * One message in Your inbox. [fromMe] is the member; the others are ours.
 * The member's messages are final; ours can be edited ([editedAt]) or taken back.
 */
internal data class InboxMessage(
    val id: Long,
    val fromMe: Boolean,
    val text: String,
    val sentAt: Long,
    val editedAt: Long = 0,
)

/** "Your inbox": one conversation with us, answered from the server's admin page. */
internal object SupportInbox {
    private const val PATH = "/account/api/support"
    private val JSON = "application/json".toMediaType()

    private val _unread = MutableStateFlow(0)

    /** Our messages the member has not opened yet. */
    val unread: StateFlow<Int> = _unread.asStateFlow()

    /** The conversation, oldest first; null when it could not be read. */
    suspend fun load(): List<InboxMessage>? = withContext(Dispatchers.IO) {
        call(PATH, Request.Builder().get())?.let { body ->
            runCatching {
                val json = JSONObject(body)
                _unread.value = json.optInt("unread", 0)
                parse(body)
            }.getOrNull()
        }
    }

    /** The member is looking at the conversation: what we wrote is read. */
    suspend fun seen() = withContext(Dispatchers.IO) {
        if (call("$PATH/seen", Request.Builder().post("{}".toRequestBody(JSON))) != null) _unread.value = 0
    }

    /** True only once the server has the message. */
    suspend fun send(text: String, crash: Boolean = false): Boolean = withContext(Dispatchers.IO) {
        val body = JSONObject()
            .put("text", text)
            .put("crash", crash)
            .put("version", BuildConfig.VERSION_NAME)
            .put("device", Build.MODEL)
        call(PATH, Request.Builder().post(body.toString().toRequestBody(JSON))) != null
    }

    enum class LogSent { YES, NO, ENOUGH_TODAY }

    /** The whole system log, to our own inbox; the member's thread shows one line of it. */
    suspend fun sendLog(text: String): LogSent = withContext(Dispatchers.IO) {
        val token = AppAuth.session.value?.sessionToken?.takeIf { it.isNotBlank() } ?: return@withContext LogSent.NO
        val url = (AurisModuleIdentity.SITE + "$PATH/log").toHttpUrl().newBuilder()
            .addQueryParameter("version", "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
            .addQueryParameter("device", Build.MODEL)
            .build()
        val answer = runCatching {
            val call = Http.client.newCall(
                Request.Builder().url(url).header("Authorization", "Bearer $token").post(packed(text).toRequestBody(GZIP)).build(),
            )
            call.timeout().timeout(60, TimeUnit.SECONDS)
            call.execute().use { it.code }
        }.getOrNull()
        when (answer) {
            200 -> LogSent.YES
            429 -> LogSent.ENOUGH_TODAY
            // Its last pages at least, where the fault is, as an ordinary message.
            else -> if (send("System log\n" + text.takeLast(MESSAGE_LIMIT), crash = true)) LogSent.YES else LogSent.NO
        }
    }

    /** Packed, and from the front cut to what the inbox takes: the end is where the fault is. */
    internal fun packed(text: String, whole: Int = LOG_WHOLE, most: Int = LOG_PACKED): ByteArray {
        var bytes = text.toByteArray()
        var keep = minOf(bytes.size, whole)
        while (true) {
            // Never in the middle of a character.
            var from = bytes.size - keep
            while (from < bytes.size && bytes[from].toInt() and 0xC0 == 0x80) from++
            bytes = bytes.copyOfRange(from, bytes.size)
            val out = ByteArrayOutputStream().also { sink -> GZIPOutputStream(sink).use { it.write(bytes) } }.toByteArray()
            if (out.size <= most) return out
            keep = (bytes.size * 0.8).toInt()
        }
    }

    private val GZIP = "application/gzip".toMediaType()
    private const val LOG_WHOLE = 2_900_000
    private const val LOG_PACKED = 1_000_000
    private const val MESSAGE_LIMIT = 11_900

    private fun call(path: String, request: Request.Builder): String? = runCatching {
        val token = AppAuth.session.value?.sessionToken?.takeIf { it.isNotBlank() } ?: return null
        val call = Http.client.newCall(
            request.url(AurisModuleIdentity.SITE + path).header("Authorization", "Bearer $token").build(),
        )
        call.timeout().timeout(20, TimeUnit.SECONDS)
        call.execute().use { response -> if (response.isSuccessful) response.body?.string().orEmpty() else null }
    }.getOrNull()

    fun parse(body: String): List<InboxMessage> {
        val json = JSONObject(body)
        val rows = json.optJSONArray("thread")
        if (rows != null) {
            return List(rows.length()) { index ->
                val row = rows.getJSONObject(index)
                InboxMessage(
                    id = row.getLong("id"),
                    fromMe = row.getString("from") == "me",
                    text = row.getString("text"),
                    sentAt = row.getLong("at") * 1000,
                    editedAt = row.optLong("edited_at") * 1000,
                )
            }
        }
        // A server from before the inbox: each message with one reply, newest first.
        val old = json.getJSONArray("messages")
        return List(old.length()) { old.getJSONObject(it) }.reversed().flatMap { row ->
            val sent = row.getLong("created_at") * 1000
            listOfNotNull(
                InboxMessage(row.getLong("id"), true, row.getString("text"), sent),
                row.optString("reply").takeIf { it.isNotBlank() }?.let {
                    InboxMessage(-row.getLong("id"), false, it, row.optLong("replied_at", 0) * 1000)
                },
            )
        }
    }
}

/** One common fix or question, written on the server's admin page. */
internal data class HelpTopic(val id: Long, val title: String, val text: String)

/** "Common fixes and FAQs": kept on the phone, so they also show offline. */
internal object HelpTopics {
    private const val PATH = "/api/help"

    private fun file(context: Context) = File(context.filesDir, "help-topics.json")

    /** The last list this phone was given, or null before the first. */
    fun saved(context: Context): List<HelpTopic>? = runCatching { parse(file(context).readText()) }.getOrNull()

    /** The newest list, or null when the server could not be reached. */
    suspend fun refresh(context: Context): List<HelpTopic>? = withContext(Dispatchers.IO) {
        try {
            val request = Request.Builder().url(AurisModuleIdentity.SITE + PATH)
                .header(LANGUAGE_HEADER, appLanguageTag()).build()
            val call = Http.client.newCall(request)
            call.timeout().timeout(20, TimeUnit.SECONDS)
            val body = call.execute().use { response ->
                if (!response.isSuccessful) return@withContext null
                response.body?.string().orEmpty()
            }
            val topics = parse(body)
            val part = File(context.filesDir, "help-topics.json.part")
            part.writeText(body)
            part.renameTo(file(context))
            topics
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
    }

    fun parse(body: String): List<HelpTopic> {
        val rows: JSONArray = JSONObject(body).getJSONArray("items")
        return List(rows.length()) { index ->
            val row = rows.getJSONObject(index)
            HelpTopic(row.getLong("id"), row.getString("title"), row.getString("text"))
        }
    }
}
