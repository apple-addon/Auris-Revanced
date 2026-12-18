package com.music.bitchord.auth

import android.content.Context
import android.content.Intent
import android.net.Uri
import com.music.bitchord.data.sources.SourceConfig
import com.music.bitchord.data.sources.SourceKind
import com.music.bitchord.data.sources.SourceRegistry
import com.music.bitchord.data.sources.addon.AddonClient
import com.music.bitchord.data.sources.module.AurisModuleIdentity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject

/** The two account providers the login gate accepts. */
enum class LoginProvider(val id: String) {
    GOOGLE("google"),
    DISCORD("discord"),
    ;

    companion object {
        fun fromId(id: String?): LoginProvider? =
            entries.firstOrNull { it.id == id }
    }
}

/**
 * The app-level account login returned by the website.
 *
 * [subject] is the provider's immutable identifier (Google's `sub` or a
 * Discord user id), never an email address. The subscription/token fields are
 * empty for a signed-in listener without an active addon.
 */
data class AppLoginSession(
    val provider: String,
    val subject: String,
    val name: String = "",
    val email: String = "",
    val picture: String = "",
    val active: Boolean = false,
    val expiry: Long = 0L,
    val planDays: Int = 30,
    val configToken: String = "",
    val manifestUrl: String = "",
    val addonBaseUrl: String = "",
    val portalUrl: String = "",
    val sessionToken: String = "",
    val lastCheckedAt: Long = 0L,
) {
    val loginProvider: LoginProvider
        get() = LoginProvider.fromId(provider) ?: LoginProvider.GOOGLE
}

/** A parsed `auris://auth/callback?...` result waiting for exchange. */
data class AuthCallback(
    val code: String? = null,
    val provider: String? = null,
    val error: String? = null,
)

/**
 * App-level Google/Discord login, stored in the encrypted [AuthStore].
 *
 * Google and Discord both use the website's single Web OAuth flow opened in
 * Chrome Custom Tabs. The callback lands on `auris://auth/callback` with a
 * one-time code; this object posts it to `/portal/auth/exchange` and stores
 * the returned account state. A verified active subscription's Apple Music
 * addon is added to Sources automatically.
 */
object AppAuth {
    private const val WEBSITE = AurisModuleIdentity.WEBSITE
    private const val EXCHANGE_PATH = "/portal/auth/exchange"
    private const val REFRESH_PATH = "/portal/auth/refresh"

    private lateinit var appContext: Context
    private lateinit var store: AuthStore

    private val _session = MutableStateFlow<AppLoginSession?>(null)
    val session: StateFlow<AppLoginSession?> = _session.asStateFlow()

    private val _pendingLink = MutableStateFlow<AuthCallback?>(null)
    val pendingLink: StateFlow<AuthCallback?> = _pendingLink.asStateFlow()

    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy.asStateFlow()

    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error.asStateFlow()

    /** Bumped whenever the account/addon state changed so screens reload. */
    private val _revision = MutableStateFlow(0)
    val revision: StateFlow<Int> = _revision.asStateFlow()

    /** Loads the persisted app login. Called once at process start. */
    fun init(context: Context, authStore: AuthStore) {
        appContext = context.applicationContext
        store = authStore
        _session.value = decodeSession(store.appLoginJson)
    }

    /** Parses the `auris://auth/callback` deep link carried by [intent]. */
    fun consume(intent: Intent?) {
        val data = intent?.data ?: return
        if (data.scheme != "auris" || data.host != "auth") return
        if (data.path?.trimEnd('/') != "/callback") return
        val code = data.getQueryParameter("code")?.takeIf { it.isNotBlank() }
        val provider = data.getQueryParameter("provider")?.takeIf { it.isNotBlank() }
        val error = data.getQueryParameter("error")?.takeIf { it.isNotBlank() }
        _pendingLink.value = AuthCallback(code = code, provider = provider, error = error)
        _error.value = null
        // Consume the intent data so reusing the activity does not replay it.
        intent.data = null
    }

    /** Opens Chrome Custom Tabs for the chosen provider's website login. */
    fun startLogin(context: Context, provider: LoginProvider) {
        _error.value = null
        val url = when (provider) {
            LoginProvider.GOOGLE -> "$WEBSITE/portal/auth/google?client=android"
            LoginProvider.DISCORD -> "$WEBSITE/login?client=android"
        }
        runCatching { openAuthTab(context, Uri.parse(url)) }
            .onFailure { _error.value = it.message ?: "Could not open the sign-in page" }
    }

    private fun openAuthTab(context: Context, uri: Uri) {
        fun tabIntent(): Intent = Intent(Intent.ACTION_VIEW, uri).apply {
            addCategory(Intent.CATEGORY_BROWSABLE)
            // Custom Tabs extras without pulling in the browser library: any
            // browser that understands them opens a Custom Tab; others treat
            // the intent as an ordinary web link. A null session binder is
            // what CustomTabsIntent itself attaches when no service is bound.
            putExtras(android.os.Bundle().apply {
                putBinder("android.support.customtabs.extra.SESSION", null)
            })
            putExtra("android.support.customtabs.extra.EXTRA_ENABLE_INSTANT_APPS", true)
            putExtra("androidx.browser.customtabs.extra.SHARE_STATE", 0)
        }
        val chrome = Intent(tabIntent()).setPackage("com.android.chrome")
        try {
            context.startActivity(chrome)
        } catch (_: Exception) {
            context.startActivity(tabIntent())
        }
    }

    /** Exchanges a one-time deep-link code and closes the gate on success. */
    suspend fun completeLogin(context: Context, callback: AuthCallback) {
        if (!callback.error.isNullOrBlank()) {
            _error.value = callback.error
            _pendingLink.value = null
            return
        }
        val code = callback.code
        if (code.isNullOrBlank()) {
            _error.value = "The sign-in callback had no code."
            _pendingLink.value = null
            return
        }
        _busy.value = true
        _error.value = null
        try {
            val session = withContext(Dispatchers.IO) {
                val body = JSONObject().put("code", code).toString()
                val request = Request.Builder()
                    .url(WEBSITE + EXCHANGE_PATH)
                    .post(body.toRequestBody("application/json".toMediaType()))
                    .build()
                com.music.bitchord.data.Http.client.newCall(request).execute().use { response ->
                    val text = response.body?.string().orEmpty()
                    if (!response.isSuccessful) {
                        throw IllegalStateException(errorMessage(text, response.code))
                    }
                    parseSession(JSONObject(text), previous = _session.value)
                }
            }
            storeSession(session)
            syncAddon(context, session)
            _revision.value += 1
        } catch (e: Exception) {
            _error.value = e.message ?: "Sign in failed"
        } finally {
            _busy.value = false
            _pendingLink.value = null
        }
    }

    /** Re-checks the subscription/addon state with the stored session token. */
    suspend fun refresh(context: Context) {
        val current = _session.value ?: return
        if (current.sessionToken.isBlank()) return
        try {
            val updated = withContext(Dispatchers.IO) {
                val body = JSONObject().put("session_token", current.sessionToken).toString()
                val request = Request.Builder()
                    .url(WEBSITE + REFRESH_PATH)
                    .post(body.toRequestBody("application/json".toMediaType()))
                    .build()
                com.music.bitchord.data.Http.client.newCall(request).execute().use { response ->
                    val text = response.body?.string().orEmpty()
                    if (!response.isSuccessful) {
                        throw IllegalStateException(errorMessage(text, response.code))
                    }
                    parseSession(JSONObject(text), previous = current)
                }
            }
            _error.value = null
            if (current.active && !updated.active) removeAutoAddon(current)
            storeSession(updated)
            syncAddon(context, updated)
            _revision.value += 1
        } catch (e: Exception) {
            _error.value = e.message ?: "Could not refresh your account"
        }
    }

    /** Clears the app login and returns to the login gate. */
    fun signOut(context: Context) {
        val old = _session.value
        removeAutoAddon(old)
        _session.value = null
        store.appLoginJson = null
        _error.value = null
        _pendingLink.value = null
        _revision.value += 1
    }

    private fun storeSession(session: AppLoginSession) {
        _session.value = session
        store.appLoginJson = encodeSession(session)
    }

    /**
     * Called at startup after [SourceRegistry] is ready: an active saved login
     * gets its Apple Music addon added/enabled without user action.
     */
    suspend fun syncSavedAddon(context: Context) {
        val session = _session.value ?: return
        syncAddon(context, session)
    }

    private suspend fun syncAddon(context: Context, session: AppLoginSession) {
        if (!session.active) return
        val base = addonBase(session) ?: return
        if (!SourceRegistry.ready.value) {
            withTimeoutOrNull(10_000L) { SourceRegistry.ready.first { it } } ?: return
        }
        val normalized = AddonClient.normalizeBase(base)
        val configs = SourceRegistry.configs.value
        val existing = configs.firstOrNull {
            it.kind == SourceKind.ADDON &&
                AddonClient.normalizeBase(it.baseUrl) == normalized
        } ?: configs.firstOrNull {
            it.kind == SourceKind.ADDON &&
                it.baseUrl.contains("/a/sh_") &&
                com.music.bitchord.data.apple.AppleManifestLocator.isOwnHost(it.baseUrl)
        }
        if (existing == null) {
            SourceRegistry.add(
                SourceConfig(
                    kind = SourceKind.ADDON,
                    label = "Apple Music",
                    baseUrl = normalized,
                    enabled = true,
                ),
            )
        } else {
            if (AddonClient.normalizeBase(existing.baseUrl) != normalized || !existing.enabled) {
                SourceRegistry.update(
                    existing.copy(
                        baseUrl = normalized,
                        enabled = true,
                        label = existing.label.ifBlank { "Apple Music" },
                    ),
                )
            }
        }
        com.music.bitchord.data.apple.AppleManifestLocator.invalidate()
        // Verify in the background so the login screen is not held up by the
        // addon manifest request.
        kotlinx.coroutines.CoroutineScope(Dispatchers.IO).launch {
            com.music.bitchord.data.apple.AppleManifestLocator.verifyWithServer()
            runCatching {
                com.music.bitchord.data.apple.AppleFace.refresh(appContext)
            }
        }
    }

    private fun removeAutoAddon(session: AppLoginSession?) {
        val base = session?.let(::addonBase) ?: return
        if (!SourceRegistry.ready.value) return
        val normalized = AddonClient.normalizeBase(base)
        val config = SourceRegistry.configs.value.firstOrNull {
            it.kind == SourceKind.ADDON &&
                AddonClient.normalizeBase(it.baseUrl) == normalized &&
                !it.stock
        } ?: return
        SourceRegistry.remove(config.id)
        com.music.bitchord.data.apple.AppleManifestLocator.invalidate()
    }

    private fun addonBase(session: AppLoginSession): String? {
        val explicit = session.addonBaseUrl.trim().trimEnd('/')
        if (explicit.isNotBlank()) return explicit
        val manifest = session.manifestUrl.trim()
        if (manifest.endsWith("/manifest.json")) {
            return manifest.removeSuffix("/manifest.json").trimEnd('/')
        }
        return null
    }

    private fun errorMessage(body: String, code: Int): String {
        val detail = runCatching {
            JSONObject(body).optString("detail").takeIf { it.isNotBlank() }
        }.getOrNull()
        return detail ?: "Sign in failed (HTTP $code)"
    }

    private fun parseSession(json: JSONObject, previous: AppLoginSession?): AppLoginSession {
        val provider = json.optString("provider").ifBlank { previous?.provider ?: "google" }
        return AppLoginSession(
            provider = provider,
            subject = json.optString("subject").ifBlank { previous?.subject.orEmpty() },
            name = json.optString("name").ifBlank { previous?.name.orEmpty() },
            email = json.optString("email").ifBlank { previous?.email.orEmpty() },
            picture = json.optString("picture").ifBlank { previous?.picture.orEmpty() },
            active = json.optBoolean("active", false),
            expiry = json.optLong("expiry", 0L),
            planDays = json.optInt("plan_days", previous?.planDays ?: 30),
            configToken = json.optString("config_token"),
            manifestUrl = json.optString("manifest_url"),
            addonBaseUrl = json.optString("addon_base_url"),
            portalUrl = json.optString("portal_url"),
            sessionToken = json.optString("session_token").ifBlank { previous?.sessionToken.orEmpty() },
            lastCheckedAt = System.currentTimeMillis(),
        )
    }

    private fun encodeSession(session: AppLoginSession): String = JSONObject().apply {
        put("provider", session.provider)
        put("subject", session.subject)
        put("name", session.name)
        put("email", session.email)
        put("picture", session.picture)
        put("active", session.active)
        put("expiry", session.expiry)
        put("plan_days", session.planDays)
        put("config_token", session.configToken)
        put("manifest_url", session.manifestUrl)
        put("addon_base_url", session.addonBaseUrl)
        put("portal_url", session.portalUrl)
        put("session_token", session.sessionToken)
        put("last_checked_at", session.lastCheckedAt)
    }.toString()

    private fun decodeSession(raw: String?): AppLoginSession? {
        if (raw.isNullOrBlank()) return null
        return runCatching {
            val json = JSONObject(raw)
            val provider = json.optString("provider")
            if (provider.isBlank()) null else AppLoginSession(
                provider = provider,
                subject = json.optString("subject"),
                name = json.optString("name"),
                email = json.optString("email"),
                picture = json.optString("picture"),
                active = json.optBoolean("active", false),
                expiry = json.optLong("expiry", 0L),
                planDays = json.optInt("plan_days", 30),
                configToken = json.optString("config_token"),
                manifestUrl = json.optString("manifest_url"),
                addonBaseUrl = json.optString("addon_base_url"),
                portalUrl = json.optString("portal_url"),
                sessionToken = json.optString("session_token"),
                lastCheckedAt = json.optLong("last_checked_at", 0L),
            )
        }.getOrNull()
    }
}
