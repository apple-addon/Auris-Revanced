package com.music.bitchord.ui.screens

import com.music.bitchord.ui.inOrder
import androidx.compose.ui.res.stringResource
import com.music.bitchord.R
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.music.bitchord.auth.AppAuth
import com.music.bitchord.data.apple.AddonDashboardException
import com.music.bitchord.data.apple.AddonDashboardState
import com.music.bitchord.data.apple.AddonOffline
import com.music.bitchord.data.apple.AppleAddonDashboard
import com.music.bitchord.ui.components.QrCode
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.net.URLEncoder
import java.util.Locale

/**
 * Native mirror of the website's `/account` dashboard, opened from Accounts →
 * Login method → Apple Addon Dashboard.
 *
 * Every section and action of the web page is here: membership + validity,
 * manifest rotation, Apple linking and 2FA setup, manifest copy, renewal
 * warning, the way to the plans (bought on [AddonPlansScreen]),
 * account-provider linking, account/slot details, refresh and log out.
 */
@Composable
fun AppleAddonDashboardScreen(
    contentPadding: PaddingValues,
    onSignOutApp: () -> Unit,
    onOpenPlans: () -> Unit,
    onContact: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    val session by AppAuth.session.collectAsStateWithLifecycle()

    // Opened on the last answer, refreshed behind it: the page used to show
    // context.getString(R.string.addon_opening) every time, also on the way back from Plans.
    val known = remember { AppleAddonDashboard.lastState() }
    var state by remember { mutableStateOf(known) }
    var loading by remember { mutableStateOf(known == null) }
    var loadError by remember { mutableStateOf<String?>(null) }
    var refreshing by remember { mutableStateOf(false) }
    var toast by remember { mutableStateOf<Pair<String, String>?>(null) }
    var rotateConfirm by remember { mutableStateOf(false) }

    var appleStep by remember { mutableIntStateOf(1) }
    var appleId by remember { mutableStateOf("") }
    var applePassword by remember { mutableStateOf("") }
    var twofaCode by remember { mutableStateOf("") }
    var status1Text by remember { mutableStateOf(context.getString(R.string.addon_waiting_apple_id)) }
    var status1Kind by remember { mutableStateOf("") }
    var status2Text by remember { mutableStateOf(context.getString(R.string.addon_check_device)) }
    var status2Kind by remember { mutableStateOf("") }
    var status3Text by remember { mutableStateOf(context.getString(R.string.addon_linked_pending)) }
    var status3Kind by remember { mutableStateOf("") }
    var lastManifest by remember { mutableStateOf(known?.manifestUrl.orEmpty()) }
    var sendCodeBusy by remember { mutableStateOf(false) }
    var verifyBusy by remember { mutableStateOf(false) }
    var getAddonBusy by remember { mutableStateOf(false) }
    var applePollKick by remember { mutableIntStateOf(0) }

    fun emitToast(message: String, kind: String = "") {
        toast = message to kind
    }

    /** Says why when there is no internet, instead of starting something that cannot finish. */
    fun online(): Boolean {
        val reason = AddonOffline.reason(context) ?: return true
        emitToast(reason, "err")
        return false
    }

    fun openExternal(url: String) {
        if (url.isBlank()) return
        runCatching {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        }.onFailure { emitToast(context.getString(R.string.addon_link_failed), "err") }
    }

    fun openOnline(url: String) {
        if (online()) openExternal(url)
    }

    fun copyText(text: String) {
        if (text.isBlank()) return
        clipboard.setText(AnnotatedString(text))
        emitToast(context.getString(R.string.addon_manifest_copied), "ok")
    }

    fun showManifest(url: String) {
        if (url.isBlank()) return
        lastManifest = url
    }

    fun applyState(fresh: AddonDashboardState) {
        state = fresh
        if (fresh.manifestUrl.isNotBlank()) lastManifest = fresh.manifestUrl
    }

    suspend fun fetchAndApply(notify: Boolean): Boolean {
        return try {
            val token = AppAuth.session.value?.sessionToken.orEmpty()
            val fresh = AppleAddonDashboard.fetchState(token)
            applyState(fresh)
            loadError = null
            if (notify) emitToast(context.getString(R.string.addon_refreshed), "ok")
            true
        } catch (e: Exception) {
            val message = AddonOffline.explain(context, e, R.string.addon_refresh_failed)
            if (notify) emitToast(message, "err") else if (state == null) loadError = message
            false
        } finally {
            loading = false
        }
    }

    suspend fun refreshState(notify: Boolean = false) {
        refreshing = true
        try {
            runCatching { AppAuth.refresh(context) }
            fetchAndApply(notify)
        } finally {
            refreshing = false
        }
    }

    fun refreshFromButton() {
        if (refreshing || !online()) return
        scope.launch {
            runCatching { AppAuth.refresh(context) }
            fetchAndApply(true)
        }
    }

    fun rotateManifest() {
        if (!online()) return
        scope.launch {
            refreshing = true
            try {
                val token = AppAuth.session.value?.sessionToken.orEmpty()
                AppleAddonDashboard.rotateManifest(token)
                runCatching { AppAuth.refresh(context) }
                fetchAndApply(false)
                emitToast(context.getString(R.string.addon_new_link_ready), "ok")
            } catch (e: Exception) {
                emitToast(AddonOffline.explain(context, e, R.string.addon_rotate_failed), "err")
            } finally {
                refreshing = false
            }
        }
    }

    fun sendAppleCode() {
        if (!online()) return
        val current = state
        if (current?.active != true || current.configToken.isBlank()) {
            emitToast(context.getString(R.string.addon_activate_first), "err")
            return
        }
        if (appleId.isBlank() || applePassword.isBlank()) {
            status1Text = context.getString(R.string.addon_id_password_needed)
            status1Kind = "err"
            return
        }
        scope.launch {
            sendCodeBusy = true
            status1Text = context.getString(R.string.addon_login_starting)
            status1Kind = "warn"
            try {
                AppleAddonDashboard.portalStartApple(
                    current.configToken,
                    appleId.trim(),
                    applePassword,
                )
                applePassword = ""
                appleStep = 1
                status1Text = context.getString(R.string.addon_login_checking)
                status1Kind = "warn"
                applePollKick++
            } catch (e: Exception) {
                applePassword = ""
                status1Text = AddonOffline.explain(context, e, R.string.addon_login_failed)
                status1Kind = "err"
            } finally {
                sendCodeBusy = false
            }
        }
    }

    fun verifyAppleCode() {
        if (!online()) return
        val current = state
        if (current == null) return
        val clean = twofaCode.filter { it.isDigit() }.take(6)
        twofaCode = clean
        if (clean.length != 6) {
            status2Text = context.getString(R.string.addon_code_six)
            status2Kind = "err"
            return
        }
        scope.launch {
            verifyBusy = true
            status2Text = context.getString(R.string.addon_code_sending)
            status2Kind = "warn"
            try {
                AppleAddonDashboard.portalSubmit2fa(current.configToken, clean)
                status2Text = context.getString(R.string.addon_code_sent)
                status2Kind = "warn"
                applePollKick++
            } catch (e: Exception) {
                status2Text = AddonOffline.explain(context, e, R.string.addon_code_failed)
                status2Kind = "err"
            } finally {
                verifyBusy = false
            }
        }
    }

    fun getAddon() {
        if (!online()) return
        val current = state
        if (current?.active != true || current.configToken.isBlank()) {
            emitToast(context.getString(R.string.addon_activate_first), "err")
            return
        }
        scope.launch {
            getAddonBusy = true
            status3Text = context.getString(R.string.addon_manifest_making)
            status3Kind = "warn"
            try {
                val manifest = AppleAddonDashboard.portalGenerate(current.configToken)
                if (manifest.isNotBlank()) showManifest(manifest)
                status3Text = context.getString(R.string.addon_manifest_made)
                status3Kind = "ok"
                emitToast(context.getString(R.string.addon_manifest_ready), "ok")
                refreshState()
            } catch (e: Exception) {
                status3Text = AddonOffline.explain(context, e, R.string.addon_manifest_failed)
                status3Kind = "err"
            } finally {
                getAddonBusy = false
            }
        }
    }

    var firstResume by remember { mutableStateOf(true) }
    LaunchedEffect(Unit) {
        if (AppAuth.session.value == null) {
            loading = false
            loadError = context.getString(R.string.addon_sign_in_again)
            return@LaunchedEffect
        }
        runCatching { AppAuth.refresh(context) }
        fetchAndApply(notify = false)
    }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        if (firstResume) {
            firstResume = false
        } else {
            scope.launch { refreshState(notify = false) }
        }
    }

    // Website refreshes the account every 15 seconds while its tab is visible.
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(Unit) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (isActive) {
                delay(15_000)
                runCatching {
                    val token = AppAuth.session.value?.sessionToken.orEmpty()
                    formatStateRefresh(token)
                }.onSuccess { fresh ->
                    applyState(fresh)
                }
            }
        }
    }

    LaunchedEffect(toast) {
        val shown = toast ?: return@LaunchedEffect
        delay(3_500)
        if (toast == shown) toast = null
    }

    // Apple login polling: active, not linked, every 5 seconds like the web page.
    LaunchedEffect(state?.active, state?.appleLinked, state?.configToken, applePollKick) {
        val current = state ?: return@LaunchedEffect
        if (!current.active || current.appleLinked || current.configToken.isBlank()) return@LaunchedEffect
        while (isActive) {
            try {
                val data = AppleAddonDashboard.portalStatus(current.configToken)
                when (data.phase) {
                    "idle" -> {
                        if (!current.appleLinked) {
                            appleStep = 1
                            status1Text = context.getString(R.string.addon_waiting_apple_id)
                            status1Kind = ""
                        }
                    }
                    "waiting_2fa" -> {
                        if (!current.appleLinked) appleStep = 2
                        status2Text = data.message.ifBlank { context.getString(R.string.addon_code_enter) }
                        status2Kind = "warn"
                    }
                    "starting", "authenticating" -> {
                        if (!current.appleLinked) appleStep = 1
                        status1Text = data.message.ifBlank { context.getString(R.string.addon_login_checking) }
                        status1Kind = "warn"
                    }
                    "success" -> {
                        if (!current.appleLinked) appleStep = 3
                        status3Text = data.message.ifBlank { context.getString(R.string.addon_login_complete) }
                        status3Kind = "ok"
                        if (data.manifestUrl.isNotBlank()) showManifest(data.manifestUrl)
                        break
                    }
                    "failed" -> {
                        if (!current.appleLinked) appleStep = 1
                        status1Text = data.message.ifBlank { context.getString(R.string.addon_login_failed) }
                        status1Kind = "err"
                        break
                    }
                }
            } catch (e: AddonDashboardException) {
                if (e.code == 401) break
            } catch (_: Exception) {
                // Keep polling; a transient network error is not a login failure.
            }
            delay(5_000)
        }
    }

    // ---- dialogs ----------------------------------------------------------

    if (rotateConfirm) {
        AlertDialog(
            onDismissRequest = { rotateConfirm = false },
            title = { Text(stringResource(R.string.addon_new_link_title)) },
            text = {
                Text(
                    stringResource(R.string.addon_new_link_text),
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    rotateConfirm = false
                    rotateManifest()
                }) { Text(stringResource(R.string.addon_yes)) }
            },
            dismissButton = {
                TextButton(onClick = { rotateConfirm = false }) { Text(stringResource(R.string.addon_no)) }
            },
        )
    }
    // ---- page -------------------------------------------------------------

    val current = state
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        when {
            loading && current == null -> {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(contentPadding),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    CircularProgressIndicator(Modifier.size(28.dp), strokeWidth = 2.5.dp)
                    Spacer(Modifier.height(12.dp))
                    Text(
                        stringResource(R.string.addon_opening),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            current == null -> {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(contentPadding)
                        .padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Text(
                        stringResource(R.string.addon_open_failed),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                    if (!loadError.isNullOrBlank()) {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            loadError.orEmpty(),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                    }
                    Spacer(Modifier.height(16.dp))
                    Button(onClick = {
                        if (online()) scope.launch { refreshState(notify = false) }
                    }) { Text(stringResource(R.string.retry)) }
                }
            }
            else -> {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(contentPadding)
                        .padding(horizontal = 16.dp)
                        .padding(bottom = 28.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Spacer(Modifier.height(2.dp))
                    DashboardTopBar(
                        state = current,
                        refreshing = refreshing,
                        onRefresh = {
                            if (!current.active) refreshFromButton() else if (online()) rotateConfirm = true
                        },
                        onSignOut = onSignOutApp,
                    )

                    if (!current.active || !current.appleLinked) SetupGuideCard(current)

                    MembershipCard(
                        state = current,
                        refreshing = refreshing,
                        onRelink = { openOnline(current.portalUrl) },
                        onLinkGoogle = {
                            openOnline(
                                "${AppleAddonDashboard.BASE_URL}/portal/auth/google?" +
                                    "action=link&config_token=${encodeUrl(current.configToken)}&from_app=1",
                            )
                        },
                        onLinkDiscord = {
                            val base = "${AppleAddonDashboard.BASE_URL}/account/link/discord"
                            val url = if (current.configToken.isNotBlank()) {
                                "$base?config_token=${encodeUrl(current.configToken)}"
                            } else {
                                base
                            }
                            openOnline(url)
                        },
                        onRefresh = {
                            if (!current.active) refreshFromButton() else if (online()) rotateConfirm = true
                        },
                    )

                    ValidityCard(state = current, onRenew = { PlanPayment.leaving(onOpenPlans) })

                    if (!current.active) {
                        HelpLinks(onFaq = { openOnline("${AppleAddonDashboard.BASE_URL}/faq") })
                    } else {
                        ActiveAddonCard(
                            state = current,
                            lastManifest = lastManifest,
                            onCopyManifest = { copyText(lastManifest) },
                            onOpenUpi = { openOnline(current.renewalUpiLink) },
                            onContact = onContact,
                            appleStep = appleStep,
                            appleId = appleId,
                            onAppleId = { appleId = it },
                            applePassword = applePassword,
                            onApplePassword = { applePassword = it },
                            twofaCode = twofaCode,
                            onTwofaCode = { value ->
                                twofaCode = value.filter { it.isDigit() }.take(6)
                            },
                            status1Text = status1Text,
                            status1Kind = status1Kind,
                            status2Text = status2Text,
                            status2Kind = status2Kind,
                            status3Text = status3Text,
                            status3Kind = status3Kind,
                            sendCodeBusy = sendCodeBusy,
                            verifyBusy = verifyBusy,
                            getAddonBusy = getAddonBusy,
                            onSendCode = ::sendAppleCode,
                            onVerifyCode = ::verifyAppleCode,
                            onGetAddon = ::getAddon,
                            onBackToStep1 = { appleStep = 1 },
                            onCopyManifestSetup = { copyText(lastManifest) },
                        )
                    }

                    DevicesCard()
                    SavedThingsCard()
                    AccountDetailsCard(state = current)
                    ContactMeButton(onContact)
                }
            }
        }

        toast?.let { (message, kind) ->
            DashboardToast(
                message = message,
                kind = kind,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(
                        start = 20.dp,
                        end = 20.dp,
                        bottom = contentPadding.calculateBottomPadding() + 16.dp,
                    ),
            )
        }
    }
}

/** Pulls a fresh state inside the 15-second poll without touching the loading UI. */
private suspend fun formatStateRefresh(token: String): AddonDashboardState =
    AppleAddonDashboard.fetchState(token)

private fun encodeUrl(value: String): String = URLEncoder.encode(value, "UTF-8")

// ---------------------------------------------------------------------------
// Header and cards
// ---------------------------------------------------------------------------

@Composable
private fun DashboardTopBar(
    state: AddonDashboardState,
    refreshing: Boolean,
    onRefresh: () -> Unit,
    onSignOut: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.addon_my_account),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    letterSpacing = 1.2.sp,
                )
                Text(
                    text = stringResource(R.string.app_name),
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onBackground,
                )
            }
            if (refreshing) {
                CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                Spacer(Modifier.width(10.dp))
            }
            Pill(
                text = if (state.active) stringResource(R.string.addon_state_active) else stringResource(R.string.addon_state_inactive),
                kind = if (state.active) "on" else "off",
            )
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(30.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = initialFor(state),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            Spacer(Modifier.width(8.dp))
            Text(
                text = displayNameFor(state),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = onSignOut) {
                Text(stringResource(R.string.addon_log_out), color = MaterialTheme.colorScheme.error)
            }
        }
    }
}

@Composable
private fun displayNameFor(state: AddonDashboardState): String =
    state.displayName.ifBlank { state.name }.ifBlank { state.discordUsername }.ifBlank {
        if (state.isGoogleLogin) stringResource(R.string.addon_google_account) else "Discord ${state.discordId}"
    }

@Composable
private fun initialFor(state: AddonDashboardState): String =
    displayNameFor(state).firstOrNull()?.uppercaseChar()?.toString() ?: "A"

/** The day Apple Music ended, as the reader writes days. */
internal fun appleEndedDay(seconds: Long): String =
    java.text.DateFormat.getDateInstance(java.text.DateFormat.MEDIUM).format(java.util.Date(seconds * 1000L))

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MembershipCard(
    state: AddonDashboardState,
    refreshing: Boolean,
    onRelink: () -> Unit,
    onLinkGoogle: () -> Unit,
    onLinkDiscord: () -> Unit,
    onRefresh: () -> Unit,
) {
    DashboardCard {
        Text(
            text = stringResource(R.string.addon_membership),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            letterSpacing = 1.1.sp,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = when {
                state.active -> stringResource(R.string.addon_active)
                state.plansOpen -> stringResource(R.string.addon_choose_plan)
                else -> stringResource(R.string.addon_plans_soon)
            },
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.onBackground,
        )
        Spacer(Modifier.height(6.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(
                        if (state.active) Color(0xFF34D399) else MaterialTheme.colorScheme.onSurfaceVariant,
                    ),
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = when {
                    state.active -> stringResource(R.string.addon_active_until, state.expiryText.ifBlank { "—" })
                    state.plansOpen -> stringResource(R.string.addon_choose_then_link)
                    else -> stringResource(R.string.addon_see_plans_now)
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        // Without it the songs simply stopped, and nothing said why.
        if (state.active && state.appleEndedAt > 0L) {
            Spacer(Modifier.height(12.dp))
            Text(
                text = stringResource(R.string.apple_music_ended_text, appleEndedDay(state.appleEndedAt)),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error,
            )
        }
        Spacer(Modifier.height(12.dp))
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (state.active && state.appleLinked && state.reauthRequired && state.portalUrl.isNotBlank()) {
                DashboardButton(
                    text = stringResource(R.string.addon_relink),
                    onClick = onRelink,
                    primary = true,
                )
            }
            if (state.active && state.linkGoogleAvailable && state.configToken.isNotBlank()) {
                DashboardButton(
                    text = stringResource(R.string.addon_link_google),
                    onClick = onLinkGoogle,
                )
            }
            if (state.linkDiscordAvailable && !state.discordLinked) {
                DashboardButton(
                    text = stringResource(R.string.addon_link_discord),
                    onClick = onLinkDiscord,
                )
            }
            DashboardButton(
                text = stringResource(R.string.refresh),
                onClick = onRefresh,
                primary = true,
                loading = refreshing,
            )
        }
    }
}

/** The four steps from a new account to the first song; gone once they are done. */
@Composable
private fun SetupGuideCard(state: AddonDashboardState) {
    val steps = listOf(
        stringResource(R.string.addon_guide_sign_in) to "",
        stringResource(R.string.addon_guide_plan) to stringResource(R.string.addon_guide_plan_hint),
        stringResource(R.string.addon_guide_link) to stringResource(R.string.addon_guide_link_hint),
        stringResource(R.string.addon_guide_play) to stringResource(R.string.addon_guide_play_hint),
    )
    val now = if (state.active) 2 else 1
    DashboardCard {
        Text(
            text = stringResource(R.string.addon_guide_title),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onBackground,
        )
        steps.forEachIndexed { index, (title, hint) ->
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(
                    modifier = Modifier
                        .size(24.dp)
                        .clip(CircleShape)
                        .background(
                            if (index <= now) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)
                            },
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = if (index < now) "✓" else "${index + 1}",
                        style = MaterialTheme.typography.labelMedium,
                        color = if (index <= now) {
                            MaterialTheme.colorScheme.onPrimary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
                }
                Column(Modifier.weight(1f)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.bodyLarge,
                        color = if (index == now) {
                            MaterialTheme.colorScheme.onBackground
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
                    if (index == now) {
                        Text(
                            text = hint,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ValidityCard(state: AddonDashboardState, onRenew: () -> Unit) {
    val fraction = if (state.active) {
        (state.daysLeft.toFloat() / state.planDays.coerceAtLeast(1).toFloat()).coerceIn(0f, 1f)
    } else {
        0f
    }
    DashboardCard {
        Text(
            text = stringResource(R.string.addon_validity),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            letterSpacing = 1.1.sp,
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = stringResource(R.string.addon_days, if (state.active) state.daysLeft else 0),
            style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.onBackground,
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = if (state.active) {
                state.expiryText.takeIf { it.isNotBlank() }?.let { stringResource(R.string.addon_expires_at, it) } ?: stringResource(R.string.addon_active_word)
            } else {
                stringResource(R.string.addon_no_active_plan)
            },
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(12.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(7.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(fraction)
                    .height(7.dp)
                    .clip(CircleShape)
                    .background(
                        if (state.active) Color(0xFF22D3EE) else Color.Transparent,
                    ),
            )
        }
        Spacer(Modifier.height(8.dp))
        Text(
            text = when {
                state.active -> state.plan.ifBlank { stringResource(R.string.addon_period) }
                state.plansOpen -> stringResource(R.string.addon_choose_to_start)
                else -> stringResource(R.string.addon_no_plan_yet)
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(14.dp))
        DashboardButton(
            text = if (state.active) state.renewText.ifBlank { stringResource(R.string.addon_renew) } else stringResource(R.string.addon_see_plans),
            onClick = onRenew,
            modifier = Modifier.fillMaxWidth(),
            primary = true,
            enabled = !state.active || state.renewOpen,
        )
        // The other plan can be taken on any day; Renew alone hid the page until the last five.
        if (state.active && !state.renewOpen) {
            Spacer(Modifier.height(8.dp))
            DashboardButton(
                text = stringResource(R.string.plans_see),
                onClick = onRenew,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (state.active && state.renewNote.isNotBlank()) {
            Spacer(Modifier.height(8.dp))
            Text(
                text = state.renewNote,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun ActiveAddonCard(
    state: AddonDashboardState,
    lastManifest: String,
    onCopyManifest: () -> Unit,
    onOpenUpi: () -> Unit,
    onContact: () -> Unit,
    appleStep: Int,
    appleId: String,
    onAppleId: (String) -> Unit,
    applePassword: String,
    onApplePassword: (String) -> Unit,
    twofaCode: String,
    onTwofaCode: (String) -> Unit,
    status1Text: String,
    status1Kind: String,
    status2Text: String,
    status2Kind: String,
    status3Text: String,
    status3Kind: String,
    sendCodeBusy: Boolean,
    verifyBusy: Boolean,
    getAddonBusy: Boolean,
    onSendCode: () -> Unit,
    onVerifyCode: () -> Unit,
    onGetAddon: () -> Unit,
    onBackToStep1: () -> Unit,
    onCopyManifestSetup: () -> Unit,

) {
    DashboardCard {
        Row(verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.addon_card_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = if (state.appleLinked) {
                        stringResource(R.string.addon_connected)
                    } else {
                        stringResource(R.string.addon_link_and_make)
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.width(8.dp))
            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Pill(
                    text = if (state.appleLinked) stringResource(R.string.addon_linked) else stringResource(R.string.addon_not_linked),
                    kind = if (state.appleLinked) "on" else "off",
                )
            }
        }

        if (state.renewalDue && state.renewalUpiLink.isNotBlank()) {
            Spacer(Modifier.height(14.dp))
            StatusBox("", "warn") {
                Text(
                    text = stringResource(R.string.addon_ending_soon),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onBackground,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = stringResource(
                        R.string.addon_pay_to_keep,
                        state.expiryText.ifBlank { "—" },
                        String.format(Locale.US, "%.2f", state.renewalAmountPaise / 100.0),
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(10.dp))
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    QrCode(
                        content = state.renewalUpiLink,
                        size = 190.dp,
                        foreground = Color.Black,
                        background = Color.White,
                    )
                }
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    DashboardButton(
                        text = stringResource(R.string.addon_open_upi),
                        onClick = onOpenUpi,
                        primary = true,
                        modifier = Modifier.weight(1f),
                    )
                    DashboardButton(
                        text = stringResource(R.string.addon_payment_issue),
                        onClick = onContact,
                        modifier = Modifier.weight(1f),
                    )
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    text = stringResource(R.string.addon_pay_exact_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        Spacer(Modifier.height(14.dp))

        if (state.appleLinked) {
            StatusBox(stringResource(R.string.addon_apple_is_linked), "ok")
            Spacer(Modifier.height(12.dp))
            DetailRow(stringResource(R.string.addon_storefront), state.storefront.uppercase(Locale.US).ifBlank { "—" })
            if (state.reauthRequired) {
                DetailRow(stringResource(R.string.addon_reauth), stringResource(R.string.addon_reauth_yes))
            }
            Spacer(Modifier.height(12.dp))
            if (lastManifest.isNotBlank()) {
                ManifestBox(
                    lastManifest = lastManifest,
                    onCopy = onCopyManifest,
                )
            }
        } else {
            when (appleStep) {
                1 -> {
                    FieldLabel(stringResource(R.string.addon_id_label))
                    OutlinedTextField(
                        value = appleId,
                        onValueChange = onAppleId,
                        modifier = Modifier.fillMaxWidth(),
                        placeholder = { Text(stringResource(R.string.addon_id_hint)) },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = stringResource(R.string.addon_id_help),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(12.dp))
                    FieldLabel(stringResource(R.string.addon_password))
                    OutlinedTextField(
                        value = applePassword,
                        onValueChange = onApplePassword,
                        modifier = Modifier.fillMaxWidth(),
                        placeholder = { Text(stringResource(R.string.addon_password)) },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        shape = RoundedCornerShape(12.dp),
                    )
                    Spacer(Modifier.height(12.dp))
                    DashboardButton(
                        text = stringResource(R.string.addon_send_code),
                        onClick = onSendCode,
                        primary = true,
                        enabled = !sendCodeBusy,
                        loading = sendCodeBusy,
                    )
                    Spacer(Modifier.height(10.dp))
                    StatusBox(status1Text, status1Kind)
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = stringResource(R.string.addon_password_note),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                2 -> {
                    StatusBox(
                        stringResource(R.string.addon_code_prompt),
                        "warn",
                    )
                    Spacer(Modifier.height(12.dp))
                    FieldLabel(stringResource(R.string.addon_code_label))
                    OutlinedTextField(
                        value = twofaCode,
                        onValueChange = onTwofaCode,
                        modifier = Modifier.fillMaxWidth(),
                        placeholder = { Text("123456") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        shape = RoundedCornerShape(12.dp),
                    )
                    Spacer(Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        DashboardButton(
                            text = stringResource(R.string.addon_verify_code),
                            onClick = onVerifyCode,
                            primary = true,
                            enabled = !verifyBusy,
                            loading = verifyBusy,
                            modifier = Modifier.weight(1f),
                        )
                        DashboardButton(
                            text = stringResource(R.string.addon_back),
                            onClick = onBackToStep1,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    StatusBox(status2Text, status2Kind)
                }
                else -> {
                    StatusBox(stringResource(R.string.addon_generate_now), "ok")
                    Spacer(Modifier.height(12.dp))
                    DashboardButton(
                        text = stringResource(R.string.addon_get_addon),
                        onClick = onGetAddon,
                        primary = true,
                        enabled = !getAddonBusy,
                        loading = getAddonBusy,
                    )
                    Spacer(Modifier.height(10.dp))
                    StatusBox(status3Text, status3Kind)
                    if (lastManifest.isNotBlank()) {
                        Spacer(Modifier.height(12.dp))
                        ManifestBox(
                            lastManifest = lastManifest,
                            onCopy = onCopyManifestSetup,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AccountDetailsCard(state: AddonDashboardState) {
    DashboardCard {
        Text(
            text = stringResource(R.string.addon_account),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onBackground,
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = stringResource(R.string.addon_account_text),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(10.dp))
        DetailRow(stringResource(R.string.addon_row_login), state.loginLabel)
        DetailRow("Google", stringResource(state.googleLabel))
        DetailRow(stringResource(R.string.addon_row_email), state.email.ifBlank { "—" })
        DetailRow(
            "Discord",
            if (state.discordLinked) state.discordId.ifBlank { "—" } else "—",
            mono = true,
        )
        DetailRow(stringResource(R.string.addon_row_plan), state.plan.ifBlank { "—" })
        DetailRow(stringResource(R.string.addon_row_expires), state.expiryText.ifBlank { "—" })
        DetailRow(stringResource(R.string.addon_row_apple), if (state.appleLinked) stringResource(R.string.addon_word_yes) else stringResource(R.string.addon_word_no))
    }
}

// ---------------------------------------------------------------------------
// Small shared pieces
// ---------------------------------------------------------------------------

@Composable
internal fun DashboardCard(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .padding(16.dp),
        content = content,
    )
}

@Composable
private fun DashboardButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    primary: Boolean = false,
    enabled: Boolean = true,
    loading: Boolean = false,
) {
    val content: @Composable () -> Unit = {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (loading) {
                CircularProgressIndicator(
                    modifier = Modifier.size(15.dp),
                    strokeWidth = 2.dp,
                    color = if (primary) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onBackground,
                )
                Spacer(Modifier.width(8.dp))
            }
            Text(text = text, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
    if (primary) {
        Button(
            onClick = onClick,
            enabled = enabled && !loading,
            modifier = modifier.heightIn(min = 44.dp),
            shape = RoundedCornerShape(12.dp),
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
        ) { content() }
    } else {
        OutlinedButton(
            onClick = onClick,
            enabled = enabled && !loading,
            modifier = modifier.heightIn(min = 44.dp),
            shape = RoundedCornerShape(12.dp),
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
            colors = ButtonDefaults.outlinedButtonColors(
                contentColor = MaterialTheme.colorScheme.onBackground,
            ),
        ) { content() }
    }
}

@Composable
private fun statusColors(kind: String): Triple<Color, Color, Color> {
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val fg = when (kind) {
        "ok" -> if (dark) Color(0xFF34D399) else Color(0xFF047857)
        "warn" -> if (dark) Color(0xFFFBBF24) else Color(0xFFB45309)
        "err" -> if (dark) Color(0xFFFB7185) else Color(0xFFBE123C)
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    val bg = when (kind) {
        "ok", "warn", "err" -> fg.copy(alpha = if (dark) 0.14f else 0.10f)
        else -> MaterialTheme.colorScheme.surface.copy(alpha = 0.65f)
    }
    val border = when (kind) {
        "ok", "warn", "err" -> fg.copy(alpha = 0.35f)
        else -> MaterialTheme.colorScheme.outline.copy(alpha = 0.6f)
    }
    return Triple(bg, fg, border)
}

@Composable
private fun StatusBox(
    text: String,
    kind: String,
    modifier: Modifier = Modifier,
    content: (@Composable ColumnScope.() -> Unit)? = null,
) {
    val (bg, fg, border) = statusColors(kind)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(bg)
            .border(1.dp, border, RoundedCornerShape(12.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        if (content != null) {
            content()
        } else {
            Text(
                text = text,
                style = MaterialTheme.typography.bodyMedium,
                color = if (kind.isBlank()) MaterialTheme.colorScheme.onSurfaceVariant else fg,
            )
        }
    }
}

@Composable
private fun Pill(text: String, kind: String) {
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val (fg, bg) = when (kind) {
        "on" -> (if (dark) Color(0xFF34D399) else Color(0xFF047857)) to Color(0xFF34D399).copy(alpha = 0.16f)
        "warn" -> (if (dark) Color(0xFFFBBF24) else Color(0xFFB45309)) to Color(0xFFFBBF24).copy(alpha = 0.16f)
        "cyan" -> (if (dark) Color(0xFF22D3EE) else Color(0xFF0E7490)) to Color(0xFF22D3EE).copy(alpha = 0.16f)
        "off" -> MaterialTheme.colorScheme.onSurfaceVariant to MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)
        else -> MaterialTheme.colorScheme.onSurfaceVariant to MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)
    }
    Box(
        modifier = Modifier
            .clip(CircleShape)
            .background(bg)
            .padding(horizontal = 9.dp, vertical = 4.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = fg,
            maxLines = 1,
        )
    }
}

@Composable
private fun DetailRow(key: String, value: String, mono: Boolean = false) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 5.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Text(
            text = key,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(0.42f),
        )
        Spacer(Modifier.width(10.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium.copy(
                fontFamily = if (mono) FontFamily.Monospace else null,
            ),
            color = MaterialTheme.colorScheme.onBackground,
            textAlign = TextAlign.End,
            modifier = Modifier.weight(0.58f),
        )
    }
}

@Composable
private fun FieldLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onBackground,
    )
    Spacer(Modifier.height(6.dp))
}

@Composable
private fun ManifestBox(
    lastManifest: String,
    onCopy: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surface)
            .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.6f), RoundedCornerShape(12.dp))
            .padding(12.dp),
    ) {
        Text(
            text = stringResource(R.string.addon_manifest_url),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            letterSpacing = 0.8.sp,
        )
        Spacer(Modifier.height(8.dp))
        ManifestField(
            value = AppleAddonDashboard.maskManifest(lastManifest).inOrder(),
            onCopy = onCopy,
            copyLabel = stringResource(R.string.addon_copy),
            mono = true,
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = stringResource(R.string.addon_any_player) + "\n" + stringResource(R.string.addon_manifest_masked),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun ManifestField(
    value: String,
    onCopy: () -> Unit,
    copyLabel: String,
    mono: Boolean,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(
            modifier = Modifier
                .weight(1f)
                .heightIn(min = 42.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f))
                .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f), RoundedCornerShape(10.dp))
                .padding(horizontal = 10.dp, vertical = 9.dp),
            contentAlignment = Alignment.CenterStart,
        ) {
            Text(
                text = value,
                style = MaterialTheme.typography.bodySmall.copy(
                    fontFamily = if (mono) FontFamily.Monospace else null,
                ),
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        DashboardButton(
            text = copyLabel,
            onClick = onCopy,
            primary = true,
        )
    }
}

@Composable
private fun HelpLinks(onFaq: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TextButton(onClick = onFaq) { Text(stringResource(R.string.addon_faq)) }
    }
}

@Composable
private fun DashboardToast(
    message: String,
    kind: String,
    modifier: Modifier = Modifier,
) {
    val (bg, fg, border) = statusColors(kind)
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(22.dp))
            .background(
                MaterialTheme.colorScheme.surface,
            )
            .border(1.dp, border, RoundedCornerShape(22.dp))
            .padding(horizontal = 16.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = message,
            style = MaterialTheme.typography.bodyMedium,
            color = if (kind.isBlank()) MaterialTheme.colorScheme.onSurface else fg,
            textAlign = TextAlign.Center,
        )
    }
}
