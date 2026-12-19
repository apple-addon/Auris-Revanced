package com.music.bitchord.ui.screens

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
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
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
import coil3.compose.AsyncImage
import com.music.bitchord.auth.AppAuth
import com.music.bitchord.data.apple.AddonBinanceInvoice
import com.music.bitchord.data.apple.AddonDashboardException
import com.music.bitchord.data.apple.AddonDashboardState
import com.music.bitchord.data.apple.AddonUpiReservation
import com.music.bitchord.data.apple.AppleAddonDashboard
import com.music.bitchord.ui.components.QrCode
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.net.URLEncoder
import java.util.Locale

/**
 * Native mirror of the website's `/account` dashboard, opened from Accounts →
 * Login method → Apple Addon Dashboard.
 *
 * Every section and action of the web page is here: membership + validity,
 * manifest rotation, Apple linking and 2FA setup, manifest copy, renewal
 * warning, UPI and Binance checkout with reservations/timers/polling/cancel,
 * account-provider linking, account/slot details, refresh and log out.
 */
@Composable
fun AppleAddonDashboardScreen(
    contentPadding: PaddingValues,
    onSignOutApp: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    val session by AppAuth.session.collectAsStateWithLifecycle()

    var state by remember { mutableStateOf<AddonDashboardState?>(null) }
    var loading by remember { mutableStateOf(true) }
    var loadError by remember { mutableStateOf<String?>(null) }
    var refreshing by remember { mutableStateOf(false) }
    var toast by remember { mutableStateOf<Pair<String, String>?>(null) }
    var rotateConfirm by remember { mutableStateOf(false) }

    var upiReservation by remember { mutableStateOf<AddonUpiReservation?>(null) }
    var upiPriceText by remember { mutableStateOf("Payment closed") }
    var upiAmountText by remember { mutableStateOf("") }
    var upiLink by remember { mutableStateOf("") }
    var upiTimerText by remember { mutableStateOf("5:00") }
    var upiStarting by remember { mutableStateOf(false) }
    var upiCancelling by remember { mutableStateOf(false) }
    var confirmUpiCancel by remember { mutableStateOf(false) }

    var binanceInvoice by remember { mutableStateOf<AddonBinanceInvoice?>(null) }
    var binanceDeadline by remember { mutableLongStateOf(0L) }
    var binancePriceText by remember { mutableStateOf("Payment closed") }
    var binanceAmountText by remember { mutableStateOf("") }
    var binanceTimerText by remember { mutableStateOf("5:00") }
    var binanceWaiting by remember { mutableStateOf(false) }
    var binanceStarting by remember { mutableStateOf(false) }
    var binanceCancelling by remember { mutableStateOf(false) }

    var checkoutStatusText by remember {
        mutableStateOf("Pay by UPI or Binance Pay. Your slot is reserved for 5 minutes.")
    }
    var checkoutStatusKind by remember { mutableStateOf("") }

    var appleStep by remember { mutableIntStateOf(1) }
    var appleId by remember { mutableStateOf("") }
    var applePassword by remember { mutableStateOf("") }
    var twofaCode by remember { mutableStateOf("") }
    var status1Text by remember { mutableStateOf("Waiting for Apple ID email or phone number.") }
    var status1Kind by remember { mutableStateOf("") }
    var status2Text by remember { mutableStateOf("Check your Apple device or SMS.") }
    var status2Kind by remember { mutableStateOf("") }
    var status3Text by remember { mutableStateOf("Apple account linked. Manifest pending.") }
    var status3Kind by remember { mutableStateOf("") }
    var lastManifest by remember { mutableStateOf("") }
    var sendCodeBusy by remember { mutableStateOf(false) }
    var verifyBusy by remember { mutableStateOf(false) }
    var getAddonBusy by remember { mutableStateOf(false) }
    var applePollKick by remember { mutableIntStateOf(0) }

    fun emitToast(message: String, kind: String = "") {
        toast = message to kind
    }

    fun openExternal(url: String) {
        if (url.isBlank()) return
        runCatching {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        }.onFailure { emitToast("Could not open link.", "err") }
    }

    fun copyText(text: String, label: String = "Manifest URL") {
        if (text.isBlank()) return
        clipboard.setText(AnnotatedString(text))
        emitToast("$label copied.", "ok")
    }

    fun showManifest(url: String) {
        if (url.isBlank()) return
        lastManifest = url
    }

    fun clearCheckout() {
        upiReservation = null
        upiPriceText = "Payment closed"
        upiAmountText = ""
        upiLink = ""
        upiTimerText = "5:00"
        upiStarting = false
        confirmUpiCancel = false
        binanceInvoice = null
        binanceDeadline = 0L
        binancePriceText = "Payment closed"
        binanceAmountText = ""
        binanceTimerText = "5:00"
        binanceWaiting = false
        binanceStarting = false
        checkoutStatusText = "Pay by UPI or Binance Pay. Your slot is reserved for 5 minutes."
        checkoutStatusKind = ""
    }

    fun applyState(fresh: AddonDashboardState) {
        val wasActive = state?.active == true
        state = fresh
        if (fresh.manifestUrl.isNotBlank()) lastManifest = fresh.manifestUrl
        if (fresh.active) {
            if (!wasActive) clearCheckout()
        } else if (wasActive) {
            clearCheckout()
        }
    }

    fun renderUpi(reservation: AddonUpiReservation) {
        upiReservation = reservation
        val amount = formatRupees(reservation.amountPaise, reservation.amount)
        upiPriceText = "₹$amount"
        upiAmountText = "Pay exactly ₹$amount"
        upiLink = reservation.upiLink
    }

    fun renderBinance(invoice: AddonBinanceInvoice, deadlineSeconds: Long) {
        binanceInvoice = invoice
        binanceDeadline = deadlineSeconds
        binancePriceText = "$${invoice.exactAmount}"
        binanceAmountText = "Send exactly ${invoice.exactAmount} USDT"
        binanceWaiting = true
    }

    fun resetBinance() {
        binanceInvoice = null
        binanceDeadline = 0L
        binancePriceText = "Payment closed"
        binanceAmountText = ""
        binanceTimerText = "5:00"
        binanceWaiting = false
    }

    suspend fun resumeBinanceIfAny() {
        if (state?.active == true || binanceInvoice != null) return
        try {
            val token = AppAuth.session.value?.sessionToken.orEmpty()
            val invoice = AppleAddonDashboard.activeBinanceInvoice(token) ?: return
            renderBinance(invoice, nowEpochSeconds() + invoice.expiresIn)
            checkoutStatusText =
                "Slot ${invoice.slotId} reserved. Send exactly ${invoice.exactAmount} USDT within the remaining time."
            checkoutStatusKind = "warn"
        } catch (_: Exception) {
            // Dashboard still works; checkout can be started manually.
        }
    }

    suspend fun fetchAndApply(notify: Boolean, resumeBinance: Boolean = false): Boolean {
        return try {
            val token = AppAuth.session.value?.sessionToken.orEmpty()
            val fresh = AppleAddonDashboard.fetchState(token)
            applyState(fresh)
            loadError = null
            if (notify) emitToast("Account refreshed.", "ok")
            if (resumeBinance) resumeBinanceIfAny()
            true
        } catch (e: Exception) {
            val message = e.message ?: "Could not refresh account."
            if (notify) emitToast(message, "err") else if (state == null) loadError = message
            false
        } finally {
            loading = false
        }
    }

    suspend fun refreshState(notify: Boolean = false, resumeBinance: Boolean = false) {
        refreshing = true
        try {
            runCatching { AppAuth.refresh(context) }
            fetchAndApply(notify, resumeBinance)
        } finally {
            refreshing = false
        }
    }

    suspend fun cancelBinanceInternal(silent: Boolean): Boolean {
        val invoice = binanceInvoice ?: return true
        binanceCancelling = true
        try {
            val token = AppAuth.session.value?.sessionToken.orEmpty()
            AppleAddonDashboard.cancelBinance(token, invoice.slotId)
            resetBinance()
            binanceCancelling = false
            if (!silent) {
                checkoutStatusText = "Binance payment cancelled. Slot released."
                checkoutStatusKind = "warn"
            }
            return true
        } catch (e: AddonDashboardException) {
            if (e.code == 409) {
                binanceWaiting = false
                checkoutStatusText = "Payment already received. Reloading…"
                checkoutStatusKind = "ok"
                scope.launch {
                    delay(1_200)
                    refreshState()
                }
                return false
            }
            if (!silent) {
                checkoutStatusText = e.message ?: "Could not cancel payment."
                checkoutStatusKind = "err"
            }
            return false
        } catch (e: Exception) {
            if (!silent) {
                checkoutStatusText = e.message ?: "Could not cancel payment."
                checkoutStatusKind = "err"
            }
            return false
        } finally {
            binanceCancelling = false
        }
    }

    suspend fun cancelUpiInternal(silent: Boolean): Boolean {
        upiCancelling = true
        try {
            val token = AppAuth.session.value?.sessionToken.orEmpty()
            AppleAddonDashboard.cancelUpi(token)
            upiReservation = null
            upiLink = ""
            upiPriceText = ""
            upiAmountText = ""
            upiTimerText = "5:00"
            if (!silent) {
                checkoutStatusText = "UPI payment cancelled. Slot released."
                checkoutStatusKind = "warn"
            }
            return true
        } catch (e: AddonDashboardException) {
            if (e.code == 409) {
                checkoutStatusText = "Payment already received. Reloading…"
                checkoutStatusKind = "ok"
                upiReservation = null
                upiLink = ""
                scope.launch {
                    delay(1_200)
                    refreshState()
                }
                return false
            }
            if (!silent) {
                checkoutStatusText = e.message ?: "Could not cancel payment."
                checkoutStatusKind = "err"
            }
            return false
        } catch (e: Exception) {
            if (!silent) {
                checkoutStatusText = e.message ?: "Could not cancel payment."
                checkoutStatusKind = "err"
            }
            return false
        } finally {
            upiCancelling = false
        }
    }

    fun refreshFromButton() {
        if (refreshing) return
        scope.launch {
            runCatching { AppAuth.refresh(context) }
            fetchAndApply(true)
        }
    }

    fun rotateManifest() {
        scope.launch {
            refreshing = true
            try {
                val token = AppAuth.session.value?.sessionToken.orEmpty()
                AppleAddonDashboard.rotateManifest(token)
                runCatching { AppAuth.refresh(context) }
                fetchAndApply(false)
                emitToast("Manifest rotated", "ok")
            } catch (e: Exception) {
                emitToast(e.message ?: "Could not rotate manifest.", "err")
            } finally {
                refreshing = false
            }
        }
    }

    fun stopUpiDisplayOnly() {
        upiReservation = null
        upiPriceText = ""
        upiAmountText = ""
        upiLink = ""
        upiTimerText = "5:00"
    }

    fun startUpi() {
        if (upiStarting) return
        scope.launch {
            upiStarting = true
            if (binanceInvoice != null) {
                val cancelled = cancelBinanceInternal(silent = true)
                if (!cancelled && binanceInvoice != null) {
                    upiStarting = false
                    checkoutStatusText = "Could not cancel the active Binance invoice. Try again."
                    checkoutStatusKind = "err"
                    return@launch
                }
            }
            checkoutStatusText = "Reserving a slot…"
            checkoutStatusKind = "warn"
            try {
                val token = AppAuth.session.value?.sessionToken.orEmpty()
                val reservation = AppleAddonDashboard.reserveUpi(token)
                if (!reservation.configured) {
                    throw AddonDashboardException("UPI is not configured. Contact support.")
                }
                renderUpi(reservation)
                val amount = formatRupees(reservation.amountPaise, reservation.amount)
                checkoutStatusText =
                    "Slot ${reservation.slot} reserved. Pay ₹$amount within 5 minutes."
                checkoutStatusKind = "warn"
            } catch (e: Exception) {
                checkoutStatusText = e.message ?: "Could not reserve a slot."
                checkoutStatusKind = "err"
            } finally {
                upiStarting = false
            }
        }
    }

    fun startBinance() {
        if (binanceStarting) return
        scope.launch {
            binanceStarting = true
            if (upiReservation != null) {
                val cancelled = cancelUpiInternal(silent = true)
                if (!cancelled) {
                    binanceStarting = false
                    return@launch
                }
            }
            stopUpiDisplayOnly()
            checkoutStatusText = "Reserving a slot for Binance…"
            checkoutStatusKind = "warn"
            try {
                val token = AppAuth.session.value?.sessionToken.orEmpty()
                val invoice = AppleAddonDashboard.createBinanceInvoice(token)
                renderBinance(invoice, nowEpochSeconds() + invoice.expiresIn)
                checkoutStatusText =
                    "Slot ${invoice.slotId} reserved. Send exactly ${invoice.exactAmount} USDT within 5 minutes."
                checkoutStatusKind = "warn"
            } catch (e: Exception) {
                checkoutStatusText = e.message ?: "Could not create Binance invoice."
                checkoutStatusKind = "err"
            } finally {
                binanceStarting = false
            }
        }
    }

    fun sendAppleCode() {
        val current = state
        if (current?.active != true || current.configToken.isBlank()) {
            emitToast("Activate the addon first.", "err")
            return
        }
        if (appleId.isBlank() || applePassword.isBlank()) {
            status1Text = "Apple ID email or phone number and password are required."
            status1Kind = "err"
            return
        }
        scope.launch {
            sendCodeBusy = true
            status1Text = "Starting Apple login…"
            status1Kind = "warn"
            try {
                AppleAddonDashboard.portalStartApple(
                    current.configToken,
                    appleId.trim(),
                    applePassword,
                )
                applePassword = ""
                appleStep = 1
                status1Text = "Checking Apple ID and password…"
                status1Kind = "warn"
                applePollKick++
            } catch (e: Exception) {
                applePassword = ""
                status1Text = e.message ?: "Apple login failed."
                status1Kind = "err"
            } finally {
                sendCodeBusy = false
            }
        }
    }

    fun verifyAppleCode() {
        val current = state
        if (current == null) return
        val clean = twofaCode.filter { it.isDigit() }.take(6)
        twofaCode = clean
        if (clean.length != 6) {
            status2Text = "Enter a 6-digit code."
            status2Kind = "err"
            return
        }
        scope.launch {
            verifyBusy = true
            status2Text = "Sending code to Apple…"
            status2Kind = "warn"
            try {
                AppleAddonDashboard.portalSubmit2fa(current.configToken, clean)
                status2Text = "Code delivered. Waiting for Apple…"
                status2Kind = "warn"
                applePollKick++
            } catch (e: Exception) {
                status2Text = e.message ?: "Code verification failed."
                status2Kind = "err"
            } finally {
                verifyBusy = false
            }
        }
    }

    fun getAddon() {
        val current = state
        if (current?.active != true || current.configToken.isBlank()) {
            emitToast("Activate the addon first.", "err")
            return
        }
        scope.launch {
            getAddonBusy = true
            status3Text = "Generating addon manifest…"
            status3Kind = "warn"
            try {
                val manifest = AppleAddonDashboard.portalGenerate(current.configToken)
                if (manifest.isNotBlank()) showManifest(manifest)
                status3Text = "Manifest generated."
                status3Kind = "ok"
                emitToast("Addon manifest ready.", "ok")
                refreshState()
            } catch (e: Exception) {
                status3Text = e.message ?: "Manifest generation failed."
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
            loadError = "Sign in again to open the dashboard."
            return@LaunchedEffect
        }
        runCatching { AppAuth.refresh(context) }
        fetchAndApply(notify = false, resumeBinance = true)
    }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        if (firstResume) {
            firstResume = false
        } else {
            scope.launch { refreshState(notify = false, resumeBinance = true) }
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
                            status1Text = "Waiting for Apple ID email or phone number."
                            status1Kind = ""
                        }
                    }
                    "waiting_2fa" -> {
                        if (!current.appleLinked) appleStep = 2
                        status2Text = data.message.ifBlank { "Enter the 6-digit code." }
                        status2Kind = "warn"
                    }
                    "starting", "authenticating" -> {
                        if (!current.appleLinked) appleStep = 1
                        status1Text = data.message.ifBlank { "Checking Apple ID and password…" }
                        status1Kind = "warn"
                    }
                    "success" -> {
                        if (!current.appleLinked) appleStep = 3
                        status3Text = data.message.ifBlank { "Apple login complete." }
                        status3Kind = "ok"
                        if (data.manifestUrl.isNotBlank()) showManifest(data.manifestUrl)
                        break
                    }
                    "failed" -> {
                        if (!current.appleLinked) appleStep = 1
                        status1Text = data.message.ifBlank { "Apple login failed." }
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

    // UPI reservation countdown + paid-status polling.
    LaunchedEffect(upiReservation, state?.serverTime) {
        val reservation = upiReservation ?: return@LaunchedEffect
        val skew = (state?.serverTime ?: 0L).let { server ->
            if (server > 0L) server - nowEpochSeconds() else 0L
        }
        var lastPollMs = 0L
        while (isActive) {
            val left = (reservation.expiresAt - (nowEpochSeconds() + skew)).coerceAtLeast(0L)
            upiTimerText = if (left <= 0L) "expired" else formatCountdown(left)
            if (left <= 0L) {
                val token = AppAuth.session.value?.sessionToken.orEmpty()
                runCatching { AppleAddonDashboard.cancelUpi(token) }
                upiReservation = null
                upiLink = ""
                upiPriceText = ""
                upiAmountText = ""
                upiStarting = false
                checkoutStatusText = "Reservation expired. Generate a new QR."
                checkoutStatusKind = "warn"
                break
            }
            val nowMs = System.currentTimeMillis()
            if (nowMs - lastPollMs >= 1_500L) {
                lastPollMs = nowMs
                try {
                    val token = AppAuth.session.value?.sessionToken.orEmpty()
                    val result = AppleAddonDashboard.upiStatus(token)
                    if (result.status.equals("paid", ignoreCase = true) || result.active) {
                        checkoutStatusText = "Payment received. Reloading your account…"
                        checkoutStatusKind = "ok"
                        upiReservation = null
                        upiLink = ""
                        delay(300)
                        refreshState()
                        break
                    }
                } catch (e: AddonDashboardException) {
                    if (e.code == 401) break
                } catch (_: Exception) {
                    // Keep waiting; the next poll retries.
                }
            }
            delay(250)
        }
    }

    // Binance invoice countdown + payment polling.
    LaunchedEffect(binanceInvoice, binanceDeadline) {
        val invoice = binanceInvoice ?: return@LaunchedEffect
        if (!binanceWaiting) return@LaunchedEffect
        var lastPollMs = 0L
        while (isActive) {
            val left = (binanceDeadline - nowEpochSeconds()).coerceAtLeast(0L)
            binanceTimerText = if (left <= 0L) "expired" else formatCountdown(left)
            if (left <= 0L) {
                binanceWaiting = false
                checkoutStatusText = "Binance invoice expired. Click Pay with Binance again."
                checkoutStatusKind = "warn"
                break
            }
            val nowMs = System.currentTimeMillis()
            if (nowMs - lastPollMs >= 5_000L) {
                lastPollMs = nowMs
                try {
                    val token = AppAuth.session.value?.sessionToken.orEmpty()
                    val result: JSONObject = AppleAddonDashboard.checkBinance(
                        token,
                        invoice.slotId,
                        invoice.exactAmount,
                    )
                    if (result.optBoolean("success", false)) {
                        binanceWaiting = false
                        checkoutStatusText = "Payment received. Reloading your account…"
                        checkoutStatusKind = "ok"
                        delay(1_200)
                        refreshState()
                        break
                    }
                    if (result.optBoolean("expired", false) || result.optBoolean("missing", false)) {
                        binanceWaiting = false
                        checkoutStatusText = "Binance invoice expired. Click Pay with Binance again."
                        checkoutStatusKind = "warn"
                        break
                    }
                    val err = result.optString("error")
                    if (err == "reservation_expired" || err == "slot_not_available") {
                        binanceWaiting = false
                        checkoutStatusText =
                            "This reservation is no longer active. Click Pay with Binance again."
                        checkoutStatusKind = "err"
                        break
                    }
                    if (err.isNotBlank()) {
                        checkoutStatusText = "Verification temporarily unavailable — retrying…"
                        checkoutStatusKind = "warn"
                    }
                } catch (e: AddonDashboardException) {
                    if (e.code == 401) break
                    checkoutStatusText = "Verification retry failed — still waiting…"
                    checkoutStatusKind = "warn"
                } catch (_: Exception) {
                    checkoutStatusText = "Verification retry failed — still waiting…"
                    checkoutStatusKind = "warn"
                }
            }
            delay(250)
        }
    }

    // ---- dialogs ----------------------------------------------------------

    if (rotateConfirm) {
        AlertDialog(
            onDismissRequest = { rotateConfirm = false },
            title = { Text("Rotate manifest?") },
            text = {
                Text(
                    "Rotate your manifest? The old manifest link stops working and you will " +
                        "need to add the new one in the app.",
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    rotateConfirm = false
                    rotateManifest()
                }) { Text("Rotate") }
            },
            dismissButton = {
                TextButton(onClick = { rotateConfirm = false }) { Text("Cancel") }
            },
        )
    }
    if (confirmUpiCancel) {
        AlertDialog(
            onDismissRequest = { confirmUpiCancel = false },
            title = { Text("Cancel UPI payment?") },
            text = { Text("Cancel this UPI payment? Only do this if you have NOT paid.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmUpiCancel = false
                    scope.launch { cancelUpiInternal(silent = false) }
                }) { Text("Cancel payment", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { confirmUpiCancel = false }) { Text("Keep payment") }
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
                        "Opening your account…",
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
                        "Could not open account",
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
                        scope.launch { refreshState(notify = false) }
                    }) { Text("Retry") }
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
                            if (current.active) rotateConfirm = true else refreshFromButton()
                        },
                        onSignOut = onSignOutApp,
                    )

                    MembershipCard(
                        state = current,
                        refreshing = refreshing,
                        onRelink = { openExternal(current.portalUrl) },
                        onLinkGoogle = {
                            openExternal(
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
                            openExternal(url)
                        },
                        onRefresh = {
                            if (current.active) rotateConfirm = true else refreshFromButton()
                        },
                    )

                    ValidityCard(state = current)

                    if (!current.active) {
                        if (current.purchasesOpen) {
                            ActivateCard(
                                upiPriceText = upiPriceText,
                                upiTimerText = upiTimerText,
                                upiReservation = upiReservation,
                                upiAmountText = upiAmountText,
                                upiLink = upiLink,
                                upiStarting = upiStarting,
                                upiCancelling = upiCancelling,
                                onStartUpi = ::startUpi,
                                onCopyUpiLink = { copyText(upiLink, "UPI link") },
                                onCancelUpi = { confirmUpiCancel = true },
                                binanceInvoice = binanceInvoice,
                                binancePriceText = binancePriceText,
                                binanceTimerText = binanceTimerText,
                                binanceAmountText = binanceAmountText,
                                binanceWaiting = binanceWaiting,
                                binanceStarting = binanceStarting,
                                binanceCancelling = binanceCancelling,
                                onStartBinance = ::startBinance,
                                onCancelBinance = {
                                    scope.launch { cancelBinanceInternal(silent = false) }
                                },
                                checkoutStatusText = checkoutStatusText,
                                checkoutStatusKind = checkoutStatusKind,
                                onFaq = { openExternal("${AppleAddonDashboard.BASE_URL}/faq") },
                                onContact = { openExternal("${AppleAddonDashboard.BASE_URL}/contact") },
                            )
                        } else {
                            PurchaseClosedCard(
                                planDays = state?.planDays ?: 30,
                                onFaq = { openExternal("${AppleAddonDashboard.BASE_URL}/faq") },
                                onContact = { openExternal("${AppleAddonDashboard.BASE_URL}/contact") },
                            )
                        }
                    } else {
                        ActiveAddonCard(
                            state = current,
                            lastManifest = lastManifest,
                            onCopyManifest = { copyText(lastManifest, "Manifest URL") },
                            onOpenUpi = { openExternal(current.renewalUpiLink) },
                            onContact = { openExternal("${AppleAddonDashboard.BASE_URL}/contact") },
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
                            onCopyManifestSetup = { copyText(lastManifest, "Manifest URL") },
                        )
                    }

                    AccountDetailsCard(state = current)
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

private fun nowEpochSeconds(): Long = System.currentTimeMillis() / 1000L

private fun formatCountdown(seconds: Long): String {
    val safe = seconds.coerceAtLeast(0L)
    return "%02d:%02d".format(Locale.US, safe / 60L, safe % 60L)
}

private fun formatRupees(paise: Long, amount: String): String {
    if (amount.isNotBlank()) {
        return amount.toDoubleOrNull()?.let { String.format(Locale.US, "%.2f", it) } ?: amount
    }
    return String.format(Locale.US, "%.2f", paise / 100.0)
}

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
                    text = "MY ACCOUNT",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    letterSpacing = 1.2.sp,
                )
                Text(
                    text = "Addon Utility",
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onBackground,
                )
            }
            if (refreshing) {
                CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                Spacer(Modifier.width(10.dp))
            }
            Pill(
                text = if (state.active) "active" else "inactive",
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
                Text("Log out", color = MaterialTheme.colorScheme.error)
            }
        }
    }
}

private fun displayNameFor(state: AddonDashboardState): String =
    state.displayName.ifBlank { state.name }.ifBlank { state.discordUsername }.ifBlank {
        if (state.isGoogleLogin) "Google account" else "Discord ${state.discordId}"
    }

private fun initialFor(state: AddonDashboardState): String =
    displayNameFor(state).firstOrNull()?.uppercaseChar()?.toString() ?: "A"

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
            text = "MEMBERSHIP",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            letterSpacing = 1.1.sp,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = when {
                state.active -> "Addon active"
                state.purchasesOpen -> "Activate your addon"
                else -> "Activations closed"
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
                    state.active -> "Active until ${state.expiryText.ifBlank { "—" }}"
                    state.purchasesOpen -> "Add your Apple Music account and activate your addon."
                    else -> "New addon purchases are currently closed."
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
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
                    text = "Re-link Apple Music",
                    onClick = onRelink,
                    primary = true,
                )
            }
            if (state.active && state.linkGoogleAvailable && state.configToken.isNotBlank()) {
                DashboardButton(
                    text = "Link Google Account",
                    onClick = onLinkGoogle,
                )
            }
            if (state.linkDiscordAvailable && !state.discordLinked) {
                DashboardButton(
                    text = "Link Discord Account",
                    onClick = onLinkDiscord,
                )
            }
            DashboardButton(
                text = "Refresh",
                onClick = onRefresh,
                loading = refreshing,
            )
        }
    }
}

@Composable
private fun ValidityCard(state: AddonDashboardState) {
    val fraction = if (state.active) {
        (state.daysLeft.toFloat() / state.planDays.coerceAtLeast(1).toFloat()).coerceIn(0f, 1f)
    } else {
        0f
    }
    DashboardCard {
        Text(
            text = "VALIDITY",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            letterSpacing = 1.1.sp,
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = if (state.active) "${state.daysLeft} days" else "0 days",
            style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.onBackground,
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = if (state.active) {
                state.expiryText.takeIf { it.isNotBlank() }?.let { "Expires $it" } ?: "Active"
            } else {
                "No active plan"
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
                state.active -> "${state.plan.ifBlank { "addon period" }} · ${state.expiryText.ifBlank { "—" }}"
                state.purchasesOpen -> "Activate a 30-day addon period."
                else -> "Existing addon periods remain active until expiry."
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun ActivateCard(
    upiPriceText: String,
    upiTimerText: String,
    upiReservation: AddonUpiReservation?,
    upiAmountText: String,
    upiLink: String,
    upiStarting: Boolean,
    upiCancelling: Boolean,
    onStartUpi: () -> Unit,
    onCopyUpiLink: () -> Unit,
    onCancelUpi: () -> Unit,
    binanceInvoice: AddonBinanceInvoice?,
    binancePriceText: String,
    binanceTimerText: String,
    binanceAmountText: String,
    binanceWaiting: Boolean,
    binanceStarting: Boolean,
    binanceCancelling: Boolean,
    onStartBinance: () -> Unit,
    onCancelBinance: () -> Unit,
    checkoutStatusText: String,
    checkoutStatusKind: String,
    onFaq: () -> Unit,
    onContact: () -> Unit,
) {
    DashboardCard {
        Row(verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f)) {
                Text(
                    text = "Activate the addon",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = "New addon purchases are currently closed. Existing addon periods remain active until expiry.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.width(8.dp))
            Pill("inactive", "off")
        }
        Spacer(Modifier.height(14.dp))

        PaymentBox {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        text = "UPI payment · India",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = upiPriceText,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                }
                Pill(upiTimerText, "warn")
            }
            Spacer(Modifier.height(10.dp))
            PaymentNote(
                "Each slot gets a unique price. Pay the exact amount shown from any UPI app.",
            )
            Spacer(Modifier.height(12.dp))
            DashboardButton(
                text = "Generate payment QR",
                onClick = onStartUpi,
                primary = true,
                enabled = upiReservation == null && !upiStarting,
                loading = upiStarting,
                modifier = Modifier.fillMaxWidth(),
            )
            if (upiReservation != null) {
                Spacer(Modifier.height(12.dp))
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    if (upiLink.isNotBlank()) {
                        QrCode(
                            content = upiLink,
                            size = 190.dp,
                            foreground = Color.Black,
                            background = Color.White,
                        )
                    }
                    if (upiAmountText.isNotBlank()) {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = upiAmountText,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    ManifestField(
                        value = upiLink,
                        onCopy = onCopyUpiLink,
                        copyLabel = "Copy",
                        mono = true,
                    )
                    Spacer(Modifier.height(8.dp))
                    DashboardButton(
                        text = "Cancel payment",
                        onClick = onCancelUpi,
                        enabled = !upiCancelling,
                        loading = upiCancelling,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }

        Spacer(Modifier.height(12.dp))

        PaymentBox {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        text = "Binance Pay · USDT",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = binancePriceText,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                }
                Pill(binanceTimerText, "warn")
            }
            Spacer(Modifier.height(10.dp))
            PaymentNote(
                "Pay the EXACT USDT amount shown after clicking. Convert other crypto on the Binance page first, then send the exact amount.",
            )
            Spacer(Modifier.height(12.dp))
            DashboardButton(
                text = "Pay with Binance",
                onClick = onStartBinance,
                primary = true,
                enabled = !binanceStarting && !binanceWaiting,
                loading = binanceStarting,
                modifier = Modifier.fillMaxWidth(),
            )
            if (binanceInvoice != null) {
                Spacer(Modifier.height(12.dp))
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    AsyncImage(
                        model = "${AppleAddonDashboard.BASE_URL}/binance-qr.jpg",
                        contentDescription = "Binance Pay USDT QR",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .size(190.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color.White)
                            .padding(6.dp),
                    )
                    if (binanceAmountText.isNotBlank()) {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = binanceAmountText,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                    }
                    if (binanceWaiting) {
                        Spacer(Modifier.height(10.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = "Waiting for Payment...",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    DashboardButton(
                        text = "Cancel payment",
                        onClick = onCancelBinance,
                        enabled = !binanceCancelling,
                        loading = binanceCancelling,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }

        Spacer(Modifier.height(14.dp))
        Text(
            text = "This amount is not for any personal profit. It's solely for the cost of resources " +
                "that are being used to provide you this addon and it will help me continue providing this service.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(12.dp))
        StatusBox(checkoutStatusText, checkoutStatusKind)
        Spacer(Modifier.height(10.dp))
        HelpLinks(onFaq = onFaq, onContact = onContact)
    }
}

@Composable
private fun PurchaseClosedCard(
    planDays: Int,
    onFaq: () -> Unit,
    onContact: () -> Unit,
) {
    DashboardCard {
        Row(verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f)) {
                Text(
                    text = "Activations are closed",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = "New addon purchases are not being accepted right now.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.width(8.dp))
            Pill("closed", "off")
        }
        Spacer(Modifier.height(14.dp))
        StatusBox(
            "Existing ${if (planDays == 30) "30-day " else ""}addon periods remain active until their expiry date. Your account, " +
                "manifest and playback are unaffected.",
            "warn",
        )
        Spacer(Modifier.height(10.dp))
        HelpLinks(onFaq = onFaq, onContact = onContact)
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
                    text = "Addon Utility",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = if (state.appleLinked) {
                        "Apple Music is connected. Your manifest is ready."
                    } else {
                        "Link Apple Music and generate your manifest."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.width(8.dp))
            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Pill(
                    text = state.slot?.let { slot ->
                        "#${(slot.index + 1).toString().padStart(2, '0')} · :${slot.port} · booked"
                    } ?: "slot pending",
                    kind = "cyan",
                )
                Pill(
                    text = if (state.appleLinked) "linked" else "not linked",
                    kind = if (state.appleLinked) "on" else "off",
                )
            }
        }

        if (state.renewalDue && state.renewalUpiLink.isNotBlank()) {
            Spacer(Modifier.height(14.dp))
            StatusBox("", "warn") {
                Text(
                    text = "Plan ending soon.",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onBackground,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "Expires ${state.expiryText.ifBlank { "—" }}. Pay ₹${
                        String.format(Locale.US, "%.2f", state.renewalAmountPaise / 100.0)
                    } on the QR to keep this slot.",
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
                        text = "Open UPI",
                        onClick = onOpenUpi,
                        primary = true,
                        modifier = Modifier.weight(1f),
                    )
                    DashboardButton(
                        text = "Payment issue",
                        onClick = onContact,
                        modifier = Modifier.weight(1f),
                    )
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "Pay the exact amount. After paying, refresh this page. If it is not extended " +
                        "within 5 minutes, contact support with the transaction ID.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        Spacer(Modifier.height(14.dp))

        if (state.appleLinked) {
            StatusBox("Apple Music is linked to this account.", "ok")
            Spacer(Modifier.height(12.dp))
            DetailRow("Apple storefront", state.storefront.uppercase(Locale.US).ifBlank { "—" })
            DetailRow(
                "Re-auth required",
                if (state.reauthRequired) "yes — re-link required" else "no",
            )
            Spacer(Modifier.height(12.dp))
            if (lastManifest.isNotBlank()) {
                ManifestBox(
                    lastManifest = lastManifest,
                    onCopy = onCopyManifest,
                )
            }
            Spacer(Modifier.height(12.dp))
            HelpLinks(onFaq = null, onContact = onContact)
        } else {
            when (appleStep) {
                1 -> {
                    FieldLabel("Apple ID email or phone number")
                    OutlinedTextField(
                        value = appleId,
                        onValueChange = onAppleId,
                        modifier = Modifier.fillMaxWidth(),
                        placeholder = { Text("email or +country phone number") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "Any email domain or international number with country code.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(12.dp))
                    FieldLabel("Apple ID password")
                    OutlinedTextField(
                        value = applePassword,
                        onValueChange = onApplePassword,
                        modifier = Modifier.fillMaxWidth(),
                        placeholder = { Text("Apple ID password") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        shape = RoundedCornerShape(12.dp),
                    )
                    Spacer(Modifier.height(12.dp))
                    DashboardButton(
                        text = "Send code",
                        onClick = onSendCode,
                        primary = true,
                        enabled = !sendCodeBusy,
                        loading = sendCodeBusy,
                    )
                    Spacer(Modifier.height(10.dp))
                    StatusBox(status1Text, status1Kind)
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "Password is passed anonymously and wiped.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                2 -> {
                    StatusBox(
                        "Apple sent a verification prompt. Enter the 6-digit code from your device.",
                        "warn",
                    )
                    Spacer(Modifier.height(12.dp))
                    FieldLabel("6-digit Apple code")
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
                            text = "Verify code",
                            onClick = onVerifyCode,
                            primary = true,
                            enabled = !verifyBusy,
                            loading = verifyBusy,
                            modifier = Modifier.weight(1f),
                        )
                        DashboardButton(
                            text = "Back",
                            onClick = onBackToStep1,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    StatusBox(status2Text, status2Kind)
                }
                else -> {
                    StatusBox("Apple login complete. Generate your addon manifest.", "ok")
                    Spacer(Modifier.height(12.dp))
                    DashboardButton(
                        text = "Get addon",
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
            Spacer(Modifier.height(12.dp))
            HelpLinks(onFaq = null, onContact = onContact)
        }
    }
}

@Composable
private fun AccountDetailsCard(state: AddonDashboardState) {
    DashboardCard {
        Text(
            text = "Account",
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onBackground,
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = "Identity, plan and wrapper",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(10.dp))
        DetailRow("Login", state.loginLabel)
        DetailRow("Google", state.googleLabel)
        DetailRow("Email", state.email.ifBlank { "—" })
        DetailRow(
            "Discord",
            if (state.discordLinked) state.discordId.ifBlank { "—" } else "—",
            mono = true,
        )
        DetailRow("Plan", state.plan.ifBlank { "—" })
        DetailRow("Expires", state.expiryText.ifBlank { "—" })
        DetailRow(
            "Slot",
            state.slot?.let { slot ->
                slot.label.ifBlank { "#${(slot.index + 1).toString().padStart(2, '0')}" }
            } ?: "pending",
            mono = true,
        )
        DetailRow(
            "Wrapper port",
            state.slot?.let { it.port.toString() } ?: "assigned on first stream",
            mono = true,
        )
        DetailRow("Apple linked", if (state.appleLinked) "yes" else "no")
    }
}

// ---------------------------------------------------------------------------
// Small shared pieces
// ---------------------------------------------------------------------------

@Composable
private fun DashboardCard(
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
private fun PaymentBox(content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.surface)
            .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.6f), RoundedCornerShape(14.dp))
            .padding(14.dp),
        content = content,
    )
}

@Composable
private fun PaymentNote(text: String) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.08f))
            .padding(10.dp),
    ) {
        Text(
            text = "PAYMENT NOTE",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            letterSpacing = 0.8.sp,
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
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
            text = "MANIFEST URL",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            letterSpacing = 0.8.sp,
        )
        Spacer(Modifier.height(8.dp))
        ManifestField(
            value = AppleAddonDashboard.maskManifest(lastManifest),
            onCopy = onCopy,
            copyLabel = "Copy",
            mono = true,
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = "Manifest URL is masked. Use Copy to copy the full URL. Treat it like a password.",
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
private fun HelpLinks(
    onFaq: (() -> Unit)?,
    onContact: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (onFaq != null) {
            TextButton(onClick = onFaq) { Text("FAQ / fixes") }
            Text("·", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        TextButton(onClick = onContact) { Text("Contact me") }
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
