package com.music.bitchord.ui.screens

import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.BoxWithConstraints
import com.music.bitchord.words.stringResource
import com.music.bitchord.R
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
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
import com.music.bitchord.data.apple.FULL_TIER
import com.music.bitchord.words.word
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.net.URLEncoder

/**
 * "My plan": what the website's `/account` page has. The plan with its days, what keeps the music from playing, one's
 * own Apple Music, the addon link, the devices, what is saved and the ways to sign in. Bought is on [AddonPlansScreen].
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
    // context.word(R.string.addon_opening) every time, also on the way back from Plans.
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
    var status1Text by remember { mutableStateOf(context.word(R.string.addon_waiting_apple_id)) }
    var status1Kind by remember { mutableStateOf("") }
    var status2Text by remember { mutableStateOf(context.word(R.string.addon_check_device)) }
    var status2Kind by remember { mutableStateOf("") }
    var status3Text by remember { mutableStateOf(context.word(R.string.addon_linked_pending)) }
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
        }.onFailure { emitToast(context.word(R.string.addon_link_failed), "err") }
    }

    fun openOnline(url: String) {
        if (online()) openExternal(url)
    }

    fun copyText(text: String) {
        if (text.isBlank()) return
        clipboard.setText(AnnotatedString(text))
        emitToast(context.word(R.string.addon_manifest_copied), "ok")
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
            if (notify) emitToast(context.word(R.string.addon_refreshed), "ok")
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

    fun rotateManifest() {
        if (!online()) return
        scope.launch {
            refreshing = true
            try {
                val token = AppAuth.session.value?.sessionToken.orEmpty()
                AppleAddonDashboard.rotateManifest(token)
                runCatching { AppAuth.refresh(context) }
                fetchAndApply(false)
                emitToast(context.word(R.string.addon_new_link_ready), "ok")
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
            emitToast(context.word(R.string.addon_activate_first), "err")
            return
        }
        if (appleId.isBlank() || applePassword.isBlank()) {
            status1Text = context.word(R.string.addon_id_password_needed)
            status1Kind = "err"
            return
        }
        scope.launch {
            sendCodeBusy = true
            status1Text = context.word(R.string.addon_login_starting)
            status1Kind = "warn"
            try {
                AppleAddonDashboard.portalStartApple(
                    current.configToken,
                    appleId.trim(),
                    applePassword,
                )
                applePassword = ""
                appleStep = 1
                status1Text = context.word(R.string.addon_login_checking)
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
            status2Text = context.word(R.string.addon_code_six)
            status2Kind = "err"
            return
        }
        scope.launch {
            verifyBusy = true
            status2Text = context.word(R.string.addon_code_sending)
            status2Kind = "warn"
            try {
                AppleAddonDashboard.portalSubmit2fa(current.configToken, clean)
                status2Text = context.word(R.string.addon_code_sent)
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
            emitToast(context.word(R.string.addon_activate_first), "err")
            return
        }
        scope.launch {
            getAddonBusy = true
            status3Text = context.word(R.string.addon_manifest_making)
            status3Kind = "warn"
            try {
                val manifest = AppleAddonDashboard.portalGenerate(current.configToken)
                if (manifest.isNotBlank()) showManifest(manifest)
                status3Text = context.word(R.string.addon_manifest_made)
                status3Kind = "ok"
                emitToast(context.word(R.string.addon_manifest_ready), "ok")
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
            loadError = context.word(R.string.addon_sign_in_again)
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
                            status1Text = context.word(R.string.addon_waiting_apple_id)
                            status1Kind = ""
                        }
                    }
                    "waiting_2fa" -> {
                        if (!current.appleLinked) appleStep = 2
                        status2Text = data.message.ifBlank { context.word(R.string.addon_code_enter) }
                        status2Kind = "warn"
                    }
                    "starting", "authenticating" -> {
                        if (!current.appleLinked) appleStep = 1
                        status1Text = data.message.ifBlank { context.word(R.string.addon_login_checking) }
                        status1Kind = "warn"
                    }
                    "success" -> {
                        if (!current.appleLinked) appleStep = 3
                        status3Text = data.message.ifBlank { context.word(R.string.addon_login_complete) }
                        status3Kind = "ok"
                        if (data.manifestUrl.isNotBlank()) showManifest(data.manifestUrl)
                        break
                    }
                    "failed" -> {
                        if (!current.appleLinked) appleStep = 1
                        status1Text = data.message.ifBlank { context.word(R.string.addon_login_failed) }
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

    var stopAutopay by remember { mutableStateOf(false) }
    // ---- dialogs ----------------------------------------------------------

    if (stopAutopay) StopAutopayQuestion(
        say = { emitToast(it, "ok") }, onStopped = { runCatching { fetchAndApply(false) } }, onClose = { stopAutopay = false },
    )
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
                PlanFamily(current.tier) { Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .sectionLight(planLook(current.tier).plate.takeIf { current.active })
                        .padding(contentPadding)
                        .padding(horizontal = 16.dp)
                        .padding(bottom = 28.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    PlanTitle(stringResource(R.string.my_plan))
                    PlanColumns(plan = {
                    // What is wrong comes first, then the plan, then what is left to do, then everything that seldom changes.
                    AccountNotices(
                        state = current, onContact = onContact,
                        onApple = { openOnline("https://music.apple.com/account") },
                        onSignInAgain = { openOnline(current.portalUrl) },
                    )
                    PlanHero(state = current, onPlans = { PlanPayment.leaving(onOpenPlans) })
                    current.autopay?.let { AutopayCard(it, onStop = { stopAutopay = true }) }
                    if (!current.active) {
                        // Whoever had a plan before knows the way.
                        if (current.expiry == 0L) SetupGuideCard(current)
                    } else {
                        // The plan that brings everything has our account: there is nothing to connect.
                        if (!current.appleLinked && current.tier != FULL_TIER) AppleSignInCard(
                            appleStep = appleStep,
                            appleId = appleId,
                            onAppleId = { appleId = it },
                            applePassword = applePassword,
                            onApplePassword = { applePassword = it },
                            twofaCode = twofaCode,
                            onTwofaCode = { value -> twofaCode = value.filter { it.isDigit() }.take(6) },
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
                        )
                        if (lastManifest.isNotBlank() && (current.appleLinked || appleStep == 3)) AddonLinkCard(
                            link = lastManifest, onCopy = { copyText(lastManifest) }, onNew = { if (online()) rotateConfirm = true },
                        )
                    }
                    }, rest = {
                    DevicesCard()
                    SavedThingsCard()
                    SignInCard(
                        state = current,
                        onAddGoogle = {
                            openOnline(
                                "${AppleAddonDashboard.BASE_URL}/portal/auth/google?" +
                                    "action=link&config_token=${encodeUrl(current.configToken)}&from_app=1",
                            )
                        },
                        onAddDiscord = {
                            val link = "${AppleAddonDashboard.BASE_URL}/account/link/discord"
                            openOnline(if (current.configToken.isNotBlank()) "$link?config_token=${encodeUrl(current.configToken)}" else link)
                        },
                        onSignOut = onSignOutApp,
                    )
                    HelpLinks(onFaq = { openOnline("${AppleAddonDashboard.BASE_URL}/faq") }, onContact = onContact)
                    })
                } }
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

/** The day Apple Music ended, as the reader writes days. */
internal fun appleEndedDay(seconds: Long): String =
    java.text.DateFormat.getDateInstance(java.text.DateFormat.MEDIUM).format(java.util.Date(seconds * 1000L))

/** As wide as [PlanColumns] under it, so that it begins where the cards do. */
@Composable
private fun PlanTitle(text: String) = BoxWithConstraints(Modifier.fillMaxWidth()) {
    Column(Modifier.widthIn(max = if (maxWidth >= 760.dp) 1160.dp else 620.dp).fillMaxWidth().align(Alignment.TopCenter)) {
        com.music.bitchord.ui.components.PageTitle(text, inset = 4.dp, below = 0.dp)
    }
}

/**
 * The plan first and what seldom changes after it; beside each other where there is room for two, with nothing wider than a
 * hand can use (2026-12-29: on a tablet every button was as long as the screen).
 */
@Composable
internal fun PlanColumns(plan: @Composable ColumnScope.() -> Unit, rest: @Composable ColumnScope.() -> Unit) = BoxWithConstraints(Modifier.fillMaxWidth()) {
    val between = Arrangement.spacedBy(14.dp)
    if (maxWidth >= 760.dp) {
        Row(Modifier.widthIn(max = 1160.dp).fillMaxWidth().align(Alignment.TopCenter), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Column(Modifier.weight(1f), verticalArrangement = between, content = plan)
            Column(Modifier.weight(1f), verticalArrangement = between, content = rest)
        }
    } else {
        Column(Modifier.widthIn(max = 620.dp).fillMaxWidth().align(Alignment.TopCenter), verticalArrangement = between) {
            plan()
            rest()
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
    PlanCardPlain {
        PlanHeading(stringResource(R.string.addon_guide_title))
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

/** One's own Apple Music: the Apple ID, the code Apple sends, and the link. */
@Composable
private fun AppleSignInCard(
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
) = PlanCardPlain {
    val shape = RoundedCornerShape(14.dp)
    PlanHeading(stringResource(R.string.pay_connect))
    PlanSaying(
        stringResource(when (appleStep) { 1 -> R.string.addon_guide_link_hint; 2 -> R.string.addon_code_prompt; else -> R.string.addon_generate_now }),
        modifier = Modifier.padding(top = 4.dp),
    )
    Spacer(Modifier.height(14.dp))
    when (appleStep) {
        1 -> {
            OutlinedTextField(
                value = appleId,
                onValueChange = onAppleId,
                modifier = Modifier.fillMaxWidth(),
                label = { Text(stringResource(R.string.addon_id_label)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                shape = shape,
            )
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(
                value = applePassword,
                onValueChange = onApplePassword,
                modifier = Modifier.fillMaxWidth(),
                label = { Text(stringResource(R.string.addon_password)) },
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                shape = shape,
            )
            PlanButton(stringResource(R.string.addon_send_code), onSendCode, Modifier.fillMaxWidth().padding(top = 14.dp), busy = sendCodeBusy)
            Told(status1Text, status1Kind)
        }
        2 -> {
            OutlinedTextField(
                value = twofaCode,
                onValueChange = onTwofaCode,
                modifier = Modifier.fillMaxWidth(),
                label = { Text(stringResource(R.string.addon_code_label)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                shape = shape,
            )
            PlanButtonPair(
                Modifier.padding(top = 14.dp),
                first = { PlanButton(stringResource(R.string.addon_verify_code), onVerifyCode, it, busy = verifyBusy) },
                second = { PlanButton(stringResource(R.string.addon_back), onBackToStep1, it, quiet = true) },
            )
            Told(status2Text, status2Kind)
        }
        else -> {
            PlanButton(stringResource(R.string.addon_get_addon), onGetAddon, Modifier.fillMaxWidth(), busy = getAddonBusy)
            Told(status3Text, status3Kind)
        }
    }
}

/** How it goes; before anything was done there is nothing to say. */
@Composable
private fun Told(text: String, kind: String) {
    if (kind.isNotBlank()) StatusBox(text, kind, Modifier.padding(top = 12.dp))
}

// ---------------------------------------------------------------------------
// Small shared pieces
// ---------------------------------------------------------------------------

@Composable
internal fun DashboardCard(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    PlanCardPlain(modifier, content = content)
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

/** The answers to common questions, and a message to us. */
@Composable
private fun HelpLinks(onFaq: () -> Unit, onContact: () -> Unit) = PlanButtonPair(
    first = { PlanButton(stringResource(R.string.addon_faq), onFaq, it, quiet = true) },
    second = { PlanButton(stringResource(R.string.contact_me), onContact, it, quiet = true) },
)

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
