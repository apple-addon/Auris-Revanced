package com.music.bitchord.auth

import com.music.bitchord.data.apple.AppleManifestLocator
import com.music.bitchord.data.account.Devices
import com.music.bitchord.R
import com.music.bitchord.data.apple.AddonOffline
import com.music.bitchord.ui.appText
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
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
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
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
 * addon is added to Sources once per sign-in (user, 2026-12-23): after that
 * Sources belongs to the listener. See [AccountAddonState].
 */
object AppAuth {
    /** Sign-in and everything after it. Which name Google and Discord send people back to is the server's to say. */
    private const val SITE = AurisModuleIdentity.SITE
    private const val EXCHANGE_PATH = "/portal/auth/exchange"
    private const val REFRESH_PATH = "/portal/auth/refresh"
    private const val LOGIN_WINDOW_MS = 15 * 60_000L
    /** So long a request that met a dead link waits for the new one. */
    private const val LINK_WAIT_MS = 8_000L

    /** Coming to the front asks for the account's state again after this long. */
    private const val LOOK_AGAIN_MS = 10 * 60_000L

    private const val RECHECK_MS = 24 * 60 * 60_000L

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
        com.music.bitchord.data.OwnLinks.successor = ::successorOf
        val saved = decodeSession(store.appLoginJson)
        _session.value = saved
        // Signed in before this was kept: those versions put the addon in at
        // every start, so whatever is in Sources now is how it is meant to be.
        if (saved != null && store.accountAddonState == null) {
            addonState = if (saved.active && addonBase(saved) != null) AccountAddonState.APPLIED else AccountAddonState.WAITING
        }
        showKeptPlan()
    }

    /** The plan's limits as last known for whoever is signed in; none known means no limits. */
    private fun showKeptPlan() = com.music.bitchord.data.apple.PlanGate.show(
        runCatching { keptDashboard()?.let(::JSONObject) }.getOrNull(),
    )

    /** Asks for the plan at start, after a sign-in, and when the internet comes back. */
    suspend fun followPlan() {
        kotlinx.coroutines.flow.combine(
            session, com.music.bitchord.data.settings.AppSettings.effectiveOffline,
        ) { session, offline -> session?.sessionToken.orEmpty().takeUnless { offline } }
            .distinctUntilChanged()
            .collectLatest { token ->
                if (token.isNullOrBlank()) return@collectLatest
                accountAskedAt = System.currentTimeMillis()
                runCatching { com.music.bitchord.data.apple.AppleAddonDashboard.fetchState(token) }
                    .onFailure { if (it is kotlinx.coroutines.CancellationException) throw it }
            }
    }

    /** Parses the `auris://auth/callback` deep link carried by [intent]. */
    fun consume(intent: Intent?) {
        val data = intent?.data ?: return
        if (data.scheme != "auris" || data.host != "auth") return
        if (data.path?.trimEnd('/') != "/callback") return
        val code = data.getQueryParameter("code")?.takeIf { it.isNotBlank() }
        val provider = data.getQueryParameter("provider")?.takeIf { it.isNotBlank() }
        val error = data.getQueryParameter("error")?.takeIf { it.isNotBlank() }?.take(200)
        // Consume the intent data so reusing the activity does not replay it.
        intent.data = null
        // Only the answer to a sign-in this app started: any web page can open
        // this link, and one nobody asked for must not swap the account.
        val startedAt = store.appLoginStartedAt
        store.appLoginStartedAt = 0L
        if (System.currentTimeMillis() - startedAt !in 0..LOGIN_WINDOW_MS) return
        _pendingLink.value = AuthCallback(code = code, provider = provider, error = error)
        _error.value = null
    }

    /** Opens Chrome Custom Tabs for the chosen provider's website login. */
    fun startLogin(context: Context, provider: LoginProvider) {
        _error.value = null
        val secret = SignInProof.secret()
        val url = when (provider) {
            LoginProvider.GOOGLE -> "$SITE/portal/auth/google?client=android"
            LoginProvider.DISCORD -> "$SITE/login?client=android"
        } + "&challenge=" + SignInProof.fingerprint(secret)
        store.appLoginSecret = secret
        store.appLoginStartedAt = System.currentTimeMillis()
        runCatching { openWebTab(context, Uri.parse(url)) }
            .onFailure { _error.value = appText("Could not open the sign-in page") }
    }

    /** A page of ours, or of a payment, in a browser tab over the app. */
    internal fun openWebTab(context: Context, uri: Uri) {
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
        val by = tabBrowser(context)
        try {
            context.startActivity(if (by == null) tabIntent() else tabIntent().setPackage(by))
        } catch (_: Exception) {
            context.startActivity(tabIntent())
        }
    }

    /**
     * The browser that can lay a page over the app instead of taking people away to itself: their own if it can, else
     * Chrome, else any that can. Null when none can, and then the page opens as an ordinary link.
     */
    internal fun tabBrowser(context: Context): String? {
        val packages = context.packageManager
        val able = packages.queryIntentServices(Intent("android.support.customtabs.action.CustomTabsService"), 0).mapNotNull { it.serviceInfo?.packageName }
        val own = packages.resolveActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://alac.in")).addCategory(Intent.CATEGORY_BROWSABLE), PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.packageName
        return own?.takeIf { it in able } ?: CHROME.takeIf { it in able } ?: able.firstOrNull()
    }

    private const val CHROME = "com.android.chrome"

    /** Exchanges a one-time deep-link code and closes the gate on success. */
    suspend fun completeLogin(context: Context, callback: AuthCallback) {
        if (!callback.error.isNullOrBlank()) {
            _error.value = callback.error
            _pendingLink.value = null
            return
        }
        val code = callback.code
        if (code.isNullOrBlank()) {
            _error.value = appText("Sign in failed")
            _pendingLink.value = null
            return
        }
        _busy.value = true
        _error.value = null
        try {
            val session = withContext(Dispatchers.IO) {
                val body = JSONObject().put("code", code).put("verifier", store.appLoginSecret.orEmpty()).toString()
                val request = Request.Builder()
                    .url(SITE + EXCHANGE_PATH)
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
            // Put the addon into Sources before the session is published, so
            // the first frame after login already sees the Apple source.
            val readyNow = session.active && SourceRegistry.ready.value
            addonState = if (session.active && addonBase(session) != null) AccountAddonState.SIGNING_IN else AccountAddonState.WAITING
            if (readyNow) installAddon(session)
            storeSession(session)
            store.appLoginSecret = null
            if (readyNow) {
                finishAddonInstall(session)
            } else if (session.active) {
                syncAddon(session)
            }
            _revision.value += 1
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            _error.value = AddonOffline.explain(appContext, e, R.string.ui_s_signin_failed)
        } finally {
            _busy.value = false
            _pendingLink.value = null
        }
    }

    /** Re-checks the subscription/addon state with the stored session token. */
    suspend fun refresh(context: Context, quiet: Boolean = false) {
        val current = _session.value ?: return
        if (current.sessionToken.isBlank()) return
        try {
            val updated = withContext(Dispatchers.IO) {
                val body = JSONObject().put("session_token", current.sessionToken).toString()
                val request = Request.Builder()
                    .url(com.music.bitchord.data.apple.AppleAddonDashboard.base + REFRESH_PATH)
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
            // Signed out, or into another account, while the server answered.
            if (_session.value !== current) return
            _error.value = null
            // Taken out with the plan, so it comes back with the plan.
            if (current.active && !updated.active && removeAutoAddon(current)) addonState = AccountAddonState.WAITING
            val readyNow = updated.active && SourceRegistry.ready.value
            val previousBase = addonBase(current)
            if (readyNow) installAddon(updated, previousBase)
            storeSession(updated)
            if (readyNow) {
                finishAddonInstall(updated)
            } else if (updated.active) {
                syncAddon(updated, previousBase)
            }
            _revision.value += 1
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            if (!quiet) _error.value = AddonOffline.explain(appContext, e, R.string.ui_s_account_refresh_failed)
        }
    }

    private val links = LinkFollower(
        has = { _session.value?.let(::addonBase) },
        ask = {
            // Sources belong to the main thread, and a site that hangs must not hold the song for longer than this.
            val asking = kotlinx.coroutines.MainScope().launch { refresh(appContext, quiet = true) }
            kotlinx.coroutines.runBlocking { withTimeoutOrNull(LINK_WAIT_MS) { asking.join() } }
        },
    )

    /** For [com.music.bitchord.data.OwnLinks]; nothing on the main thread, which must not wait for the network. */
    private fun successorOf(dead: String): String? =
        if (android.os.Looper.myLooper() == android.os.Looper.getMainLooper()) null else links.successorOf(dead)

    /**
     * What the account's page says now. Another link, or a plan that began or ended, was changed on
     * another phone or the website: this phone fetches it properly at once, not tomorrow.
     */
    fun accountSeen(manifestUrl: String, active: Boolean) {
        val session = _session.value ?: return
        if (!changedElsewhere(session.active, addonBase(session), active, manifestUrl)) return
        // Should the two answers ever differ for good, they must not go on asking each other.
        val said = "$active $manifestUrl"
        val now = System.currentTimeMillis()
        if (said == accountSaid && now - accountSaidAt in 0..LOOK_AGAIN_MS) return
        accountSaid = said
        accountSaidAt = now
        kotlinx.coroutines.MainScope().launch { refresh(appContext, quiet = true) }
    }

    @Volatile
    private var accountAskedAt = 0L

    @Volatile
    private var accountSaid: String? = null

    @Volatile
    private var accountSaidAt = 0L

    /** The app comes to the front: the account is looked at again when the last look is a while ago. */
    suspend fun lookAgain() {
        val token = _session.value?.sessionToken?.takeIf { it.isNotBlank() } ?: return
        val now = System.currentTimeMillis()
        if (now - accountAskedAt in 0..LOOK_AGAIN_MS || com.music.bitchord.data.settings.AppSettings.effectiveOffline.value) return
        accountAskedAt = now
        runCatching { com.music.bitchord.data.apple.AppleAddonDashboard.fetchState(token) }
            .onFailure { if (it is kotlinx.coroutines.CancellationException) throw it }
    }

    /** Clears the app login and returns to the login gate, which shows [reason] when there is one. */
    fun signOut(context: Context, reason: String? = null) {
        val old = _session.value
        // A phone signed out by its owner leaves its place to another one.
        Devices.left(old?.sessionToken?.takeIf { reason == null })
        // Drop the session before any addon cleanup: signing out must always
        // close the gate even if the source list is mid-mutation.
        _session.value = null
        store.appLoginJson = null
        store.dashboardJson = null
        showKeptPlan()
        _error.value = reason
        _pendingLink.value = null
        runCatching { removeAutoAddon(old) }
        store.accountAddonState = null
        _revision.value += 1
    }

    private val AppLoginSession.owner get() = "$provider:$subject"

    /** Keeps the dashboard's answer for this sign-in; one for another sign-in is dropped. */
    internal fun keepDashboard(sessionToken: String, body: String): Boolean {
        val session = _session.value?.takeIf { it.sessionToken == sessionToken } ?: return false
        val kept = JSONObject().put("owner", session.owner).put("body", body).toString()
        if (store.dashboardJson != kept) store.dashboardJson = kept
        return true
    }

    /** The last answer kept for whoever is signed in now. */
    internal fun keptDashboard(): String? {
        val session = _session.value ?: return null
        return runCatching {
            JSONObject(store.dashboardJson ?: return null)
                .takeIf { it.getString("owner") == session.owner }?.getString("body")
        }.getOrNull()
    }

    private fun storeSession(session: AppLoginSession) {
        val another = _session.value?.owner != session.owner
        _session.value = session
        if (another) showKeptPlan()
        store.appLoginJson = encodeSession(session)
    }

    /**
     * Called at startup after [SourceRegistry] is ready: finishes a sign-in
     * whose addon could not be put in yet. Otherwise Sources stays as it is.
     */
    suspend fun syncSavedAddon(context: Context) {
        val session = _session.value ?: return
        syncAddon(session)
    }

    /**
     * Re-reads the subscription once a day at startup, so a renewal or a new
     * addon address arrives by itself and the 180-day sign-in keeps renewing.
     */
    suspend fun recheckIfStale(context: Context) {
        val session = _session.value ?: return
        val stale = System.currentTimeMillis() - session.lastCheckedAt !in 0..RECHECK_MS
        val expired = session.active && session.expiry * 1000 <= System.currentTimeMillis()
        if (stale || expired) refresh(context, quiet = true)
    }

    private suspend fun syncAddon(session: AppLoginSession, previousBase: String? = null) {
        if (!session.active) return
        if (addonBase(session) == null) return
        if (!SourceRegistry.ready.value) {
            withTimeoutOrNull(10_000L) { SourceRegistry.ready.first { it } } ?: return
        }
        installAddon(session, previousBase)
        finishAddonInstall(session)
    }

    private var addonState: AccountAddonState
        get() = AccountAddonState.entries.firstOrNull { it.name == store.accountAddonState } ?: AccountAddonState.WAITING
        set(value) {
            store.accountAddonState = value.name
        }

    /**
     * Puts the paid addon into the in-memory source list, once per sign-in;
     * afterwards only follows a new link of the account's own. Kept
     * synchronous and waiter-free and called before the session is published
     * on the hot login path, so Home's first load sees the Apple source.
     */
    private fun installAddon(session: AppLoginSession, previousBase: String? = null) {
        if (!session.active) return
        val base = addonBase(session) ?: return
        if (!SourceRegistry.ready.value) return
        val normalized = AddonClient.normalizeBase(base)
        val state = addonState
        val place = accountAddonPlace(SourceRegistry.configs.value, normalized, previousBase, state)
        when (place) {
            AccountAddonPlace.Leave -> Unit
            AccountAddonPlace.Add -> SourceRegistry.add(
                SourceConfig(
                    kind = SourceKind.ADDON,
                    label = "Apple Music",
                    baseUrl = normalized,
                    enabled = true,
                ),
            )
            is AccountAddonPlace.Update -> {
                SourceRegistry.update(
                    place.config.copy(
                        baseUrl = normalized,
                        // One switched off later stays off, also with a new link.
                        enabled = place.config.enabled || state != AccountAddonState.APPLIED,
                        label = place.config.label.ifBlank { "Apple Music" },
                    ),
                )
                val before = place.config.baseUrl
                if (state == AccountAddonState.SIGNING_IN && AddonClient.normalizeBase(before) != normalized) keepTypedLink(before)
            }
        }
        addonState = AccountAddonState.APPLIED
    }

    /** The link a sign-in put aside, when it runs by itself (another account's): it stays, switched off. */
    private fun keepTypedLink(base: String) {
        kotlinx.coroutines.CoroutineScope(Dispatchers.IO).launch {
            if (!AppleManifestLocator.answers(base)) return@launch
            withContext(Dispatchers.Main) {
                if (SourceRegistry.configs.value.none { AddonClient.normalizeBase(it.baseUrl) == AddonClient.normalizeBase(base) }) {
                    SourceRegistry.add(SourceConfig(kind = SourceKind.ADDON, label = appText("Apple Music, earlier link"), baseUrl = base, enabled = false))
                }
            }
        }
    }

    /**
     * Invalidates the cached manifest immediately so Home can reload, and
     * refreshes the face off the main thread. Server verification is already
     * started by the SourceRegistry collector when the source list changes,
     * so it is not requested a second time here.
     */
    private fun finishAddonInstall(session: AppLoginSession) {
        if (!session.active || addonBase(session) == null) return
        com.music.bitchord.data.apple.AppleManifestLocator.invalidate()
        kotlinx.coroutines.CoroutineScope(Dispatchers.IO).launch {
            runCatching {
                com.music.bitchord.data.apple.AppleFace.refresh(appContext)
            }
        }
    }

    /** Takes the account's own addon out; false when it was not there. */
    private fun removeAutoAddon(session: AppLoginSession?): Boolean {
        val base = session?.let(::addonBase) ?: return false
        if (!SourceRegistry.ready.value) return false
        val normalized = AddonClient.normalizeBase(base)
        val config = SourceRegistry.configs.value.firstOrNull {
            it.kind == SourceKind.ADDON &&
                AddonClient.normalizeBase(it.baseUrl) == normalized &&
                !it.stock
        } ?: return false
        SourceRegistry.remove(config.id)
        com.music.bitchord.data.apple.AppleManifestLocator.invalidate()
        return true
    }

    private fun addonBase(session: AppLoginSession): String? {
        val explicit = session.addonBaseUrl.trim().trimEnd('/').takeIf { it.isNotBlank() }
        val manifest = session.manifestUrl.trim().takeIf { it.endsWith("/manifest.json") }?.removeSuffix("/manifest.json")?.trimEnd('/')
        // Under today's name, like the stored one: two names would be two addons.
        return (explicit ?: manifest)?.let { AppleManifestLocator.underNewName(it) ?: it }
    }

    private fun errorMessage(body: String, code: Int): String {
        val detail = runCatching {
            JSONObject(body).optString("detail").takeIf { it.isNotBlank() }
        }.getOrNull()
        return detail ?: appText("No answer from the server (HTTP %1\$s)", code)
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

/**
 * How far the signed-in account's addon has come.
 *
 * It is put into Sources at a sign-in and never by itself after that (user,
 * 2026-12-23). It used to go in at every start and every account check, over
 * any other Appix link: one pasted into Sources worked until the app was next
 * opened, and one removed there came back.
 */
internal enum class AccountAddonState {
    /** Just signed in: the account's addon goes in, in place of an older Appix link. */
    SIGNING_IN,

    /** The account had none to give yet (no plan, Apple not linked): goes in once it has, unless another is there by then. */
    WAITING,

    /** Done. Sources is the listener's; only a new link for the account's own row is followed. */
    APPLIED,
}

/** Whether the account's page ([active], [manifestUrl]) says something else than this phone has kept. */
internal fun changedElsewhere(hadActive: Boolean, hadBase: String?, active: Boolean, manifestUrl: String): Boolean {
    if (hadActive != active) return true
    val seen = manifestUrl.trim().removeSuffix("/manifest.json").trimEnd('/').takeIf { it.startsWith("https://") } ?: return false
    return hadBase == null || plainLink(hadBase) != plainLink(seen)
}

/** What to do with the signed-in account's addon among the sources. */
internal sealed interface AccountAddonPlace {
    data class Update(val config: SourceConfig) : AccountAddonPlace
    data object Add : AccountAddonPlace
    data object Leave : AccountAddonPlace
}

/** Where the account's link [base] goes; [previousBase] is the link the account had before, if it changed. */
internal fun accountAddonPlace(
    configs: List<SourceConfig>,
    base: String,
    previousBase: String?,
    state: AccountAddonState,
): AccountAddonPlace {
    val addons = configs.filter { it.kind == SourceKind.ADDON }
    fun row(url: String?) = url?.takeIf { it.isNotBlank() }?.let(AddonClient::normalizeBase)
        ?.let { wanted -> addons.firstOrNull { AddonClient.normalizeBase(it.baseUrl) == wanted } }
    val current = row(base)
    val previous = row(previousBase)
    if (state == AccountAddonState.APPLIED) {
        return if (current == null && previous != null) AccountAddonPlace.Update(previous) else AccountAddonPlace.Leave
    }
    (current ?: previous)?.let { return AccountAddonPlace.Update(it) }
    val another = addons.firstOrNull {
        it.baseUrl.contains("/a/sh_") && com.music.bitchord.data.apple.AppleManifestLocator.isOwnHost(it.baseUrl)
    } ?: return AccountAddonPlace.Add
    return if (state == AccountAddonState.SIGNING_IN) AccountAddonPlace.Update(another) else AccountAddonPlace.Leave
}
