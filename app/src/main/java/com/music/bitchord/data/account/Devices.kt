package com.music.bitchord.data.account

import android.content.Context
import android.os.Build
import android.provider.Settings
import android.util.Log
import com.music.bitchord.auth.AppAuth
import com.music.bitchord.auth.AuthStore
import com.music.bitchord.data.Http
import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.data.sources.module.AurisModuleIdentity
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject

/** A phone or player the account is used on. */
internal data class AccountDevice(val id: String, val name: String, val since: Long, val last: Long, val here: Boolean)

/**
 * The phones of an account, three at most, and the number the server gave this one.
 *
 * The number goes along with every request to our own names (see [Http.deviceNumber]),
 * so that this phone is known wherever its network puts it. Never waited for: without
 * an answer the app goes on with the number it has.
 */
internal object Devices {
    private const val PATH = "/account/api/devices"
    private val JSON = "application/json".toMediaType()

    data class State(
        val limit: Int = 3,
        val list: List<AccountDevice> = emptyList(),
        /** The account is on as many phones as it may be, and this is not one of them. */
        val tooMany: Boolean = false,
    )

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private lateinit var app: Context
    private lateinit var store: AuthStore

    fun init(context: Context, authStore: AuthStore) {
        app = context.applicationContext
        store = authStore
        Http.deviceNumber = store.deviceNumber
    }

    /** Asks for a number after a sign-in, once at each start, and when the internet comes back. */
    suspend fun follow() {
        combine(AppAuth.session, AppSettings.effectiveOffline) { session, offline -> session?.sessionToken.orEmpty().takeUnless { offline } }
            .distinctUntilChanged()
            .collectLatest { token -> if (!token.isNullOrBlank()) runCatching { register(token) } }
    }

    suspend fun again(): Boolean = AppAuth.session.value?.sessionToken?.takeIf { it.isNotBlank() }?.let { runCatching { register(it) }.isSuccess } == true

    private suspend fun register(token: String) = withContext(Dispatchers.IO) {
        val body = JSONObject().put("name", phoneName()).put("phone", samePhone()).toString().toRequestBody(JSON)
        ask(Request.Builder().url(AurisModuleIdentity.SITE + PATH).post(body), token) { code, why, answer ->
            when {
                code in 200..299 && answer != null -> {
                    answer.optString("device").takeIf { it.isNotBlank() }?.let(::keep)
                    _state.value = read(answer)
                }
                code == 409 -> {
                    Log.i("BitChord", "this account is on as many phones as it may be")
                    val list = ask(Request.Builder().url(AurisModuleIdentity.SITE + PATH), token) { ok, _, rows -> rows?.takeIf { ok in 200..299 } }
                    _state.value = (list?.let(::read) ?: _state.value).copy(tooMany = true)
                }
                code == 401 && why == "device_removed" -> removed()
                else -> Unit
            }
        }
    }

    /**
     * Stays the same when the app is deleted and put on again, so that a phone does not stand in the list twice. Android gives
     * every app another one, and only what it hashes to leaves the phone.
     */
    @android.annotation.SuppressLint("HardwareIds")
    private fun samePhone(): String {
        val own = android.provider.Settings.Secure.getString(app.contentResolver, android.provider.Settings.Secure.ANDROID_ID).orEmpty()
        if (own.isEmpty()) return ""
        return java.security.MessageDigest.getInstance("SHA-256").digest("appix:$own".toByteArray())
            .take(12).joinToString("") { "%02x".format(it) }
    }

    /** The list as it is now, for the account page. */
    suspend fun refresh() = withContext(Dispatchers.IO) {
        val token = AppAuth.session.value?.sessionToken?.takeIf { it.isNotBlank() } ?: return@withContext
        runCatching {
            ask(Request.Builder().url(AurisModuleIdentity.SITE + PATH), token) { code, _, answer ->
                if (code in 200..299 && answer != null) _state.value = read(answer).copy(tooMany = _state.value.tooMany)
            }
        }
    }

    suspend fun remove(device: AccountDevice): Boolean = withContext(Dispatchers.IO) {
        val token = AppAuth.session.value?.sessionToken?.takeIf { it.isNotBlank() } ?: return@withContext false
        val done = runCatching {
            ask(Request.Builder().url("${AurisModuleIdentity.SITE}$PATH/${android.net.Uri.encode(device.id)}").delete(), token) { code, _, _ -> code in 200..299 || code == 404 }
        }.getOrDefault(false)
        // There is room now: this phone takes it.
        if (done) if (_state.value.tooMany) again() else refresh()
        done
    }

    /** This phone was taken off the account on another one. */
    fun removed() {
        if (AppAuth.session.value == null) return
        AppAuth.signOut(app, reason = com.music.bitchord.ui.appText("This phone was removed from your account. Sign in to use it here again."))
    }

    /** Signed out: another account gets another number, and with [token] this one's place is free. */
    fun left(token: String?) {
        val here = _state.value.list.firstOrNull { it.here }
        val number = store.deviceNumber
        if (token != null && here != null && number != null) {
            scope.launch {
                // Sent with its own number, forgotten here by then: leaving is no change of device.
                val leaving = Request.Builder().url("${AurisModuleIdentity.SITE}$PATH/${android.net.Uri.encode(here.id)}").delete().header("X-Appix-Device", number)
                runCatching { ask(leaving, token) { _, _, _ -> } }
            }
        }
        store.deviceNumber = null
        Http.deviceNumber = null
        _state.value = State()
    }

    fun later() {
        _state.value = _state.value.copy(tooMany = false)
    }

    private fun keep(number: String) {
        if (store.deviceNumber != number) store.deviceNumber = number
        Http.deviceNumber = number
    }

    private fun read(answer: JSONObject): State {
        val rows = answer.optJSONArray("devices")
        return State(
            limit = answer.optInt("limit", 3),
            list = List(rows?.length() ?: 0) { index ->
                val row = rows!!.getJSONObject(index)
                AccountDevice(
                    id = row.optString("id"),
                    name = row.optString("name"),
                    since = row.optLong("since"),
                    last = row.optLong("last"),
                    here = row.optBoolean("here"),
                )
            },
        )
    }

    private fun <T> ask(request: Request.Builder, token: String, then: (code: Int, why: String?, answer: JSONObject?) -> T): T =
        Http.client.newCall(request.header("Authorization", "Bearer $token").header("Accept", "application/json").build()).execute().use { response ->
            val text = response.body?.string().orEmpty()
            if (response.code >= 500) throw IOException("HTTP ${response.code}")
            then(response.code, response.header("X-Appix-Why"), runCatching { JSONObject(text) }.getOrNull())
        }

    /** As the listener calls it, else as its maker does: "Galaxy S24 FE". */
    private fun phoneName(): String = if (isWindows(Build.MODEL)) WINDOWS_PC else
        runCatching { Settings.Global.getString(app.contentResolver, Settings.Global.DEVICE_NAME) }.getOrNull()?.trim()?.takeIf { it.isNotEmpty() }?.take(60)
            ?: "${Build.MANUFACTURER.replaceFirstChar { it.uppercase() }} ${Build.MODEL}".take(60)

    /** Windows' Android calls itself "Subsystem for Android(TM)", which tells nobody which of their devices that is. */
    internal fun isWindows(model: String): Boolean = model.contains("Subsystem for Android", ignoreCase = true)
    private const val WINDOWS_PC = "Windows PC"
}
