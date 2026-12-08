package com.music.bitchord.ui.policy

import com.music.bitchord.data.settings.ReferenceEngineMode
import com.music.bitchord.playback.audio.drivers.OutputDriver

/**
 * The settings involved in audio-path exclusion decisions.
 *
 * This is deliberately a snapshot rather than a reference to AppSettings. A
 * request, its confirmation and the resulting transaction therefore all see
 * the same inputs, and a host can commit [AudioPolicyTransaction.after] as one
 * synchronized settings update.
 */
data class AudioPolicySettings(
    val bitPerfect: Boolean = false,
    val qualityOptions: Boolean = false,
    val referenceEngineMode: ReferenceEngineMode = ReferenceEngineMode.POWERAMP,
    val outputDriver: OutputDriver = OutputDriver.AUDIO_TRACK,
) {
    /**
     * Whether reference DSP can actually process the current path.
     *
     * Quality Options being switched on is not enough: Bit-perfect and the
     * userspace USB driver both bypass that DSP. Treating the preference alone
     * as active would show a conflict where no mutual exclusion exists.
     */
    val qualityDspActive: Boolean
        get() = qualityOptions &&
            referenceEngineMode != ReferenceEngineMode.BIT_PERFECT &&
            !bitPerfect &&
            outputDriver != OutputDriver.USB_EXCLUSIVE

    /** The sole userspace/native USB owner, or null when neither owns it. */
    val exclusiveUsbSink: ExclusiveUsbSink?
        get() = when {
            outputDriver == OutputDriver.USB_EXCLUSIVE || bitPerfect ->
                ExclusiveUsbSink.AURIS_USBDEVFS
            // Only HiBy run on its own claims the DAC through its native sink.
            // Hybrid is the unified graph: HiBy's stages run inside it and the
            // DAC belongs to the Auris USB sink, so it competes with nothing.
            qualityOptions &&
                referenceEngineMode == ReferenceEngineMode.HIBY &&
                outputDriver == OutputDriver.AUDIO_TRACK ->
                ExclusiveUsbSink.HIBY_NATIVE
            else -> null
        }
}

/** USB paths which cannot own the same endpoint at once. */
enum class ExclusiveUsbSink(val label: String) {
    AURIS_USBDEVFS("Auris USB Exclusive"),
    HIBY_NATIVE("HiBy native USB"),
}

/** A user request before any conflict resolution is applied. */
sealed interface AudioPolicyChange {
    data class SetBitPerfect(val enabled: Boolean) : AudioPolicyChange
    data class SetQualityOptions(val enabled: Boolean) : AudioPolicyChange
    data class SetReferenceEngineMode(val mode: ReferenceEngineMode) : AudioPolicyChange
    data class SetOutputDriver(val driver: OutputDriver) : AudioPolicyChange
}

enum class AudioConflictKind {
    BIT_PERFECT_VS_QUALITY_DSP,
    COMPETING_EXCLUSIVE_USB_SINKS,
}

/** A pending request. No setting has changed while this exists. */
data class PendingAudioConflict(
    val kind: AudioConflictKind,
    val request: AudioPolicyChange,
    val title: String,
    val message: String,
    val confirmLabel: String,
)

data class AudioPolicyUiState(
    val settings: AudioPolicySettings = AudioPolicySettings(),
    val pendingConflict: PendingAudioConflict? = null,
)

sealed interface AudioPolicyIntent {
    data class Request(val change: AudioPolicyChange) : AudioPolicyIntent
    data object ConfirmConflict : AudioPolicyIntent
    data object CancelConflict : AudioPolicyIntent

    /** Reconciles an external settings snapshot without losing a pending request. */
    data class SyncSettings(val settings: AudioPolicySettings) : AudioPolicyIntent
}

/** Ordered writes for hosts which persist through the existing setting setters. */
sealed interface AudioPolicyOperation {
    data class SetBitPerfect(val enabled: Boolean) : AudioPolicyOperation
    data class SetQualityOptions(val enabled: Boolean) : AudioPolicyOperation
    data class SetReferenceEngineMode(val mode: ReferenceEngineMode) : AudioPolicyOperation
    data class SetOutputDriver(val driver: OutputDriver) : AudioPolicyOperation
}

/**
 * One atomic decision, plus a safe ordering for the existing setters.
 *
 * [before] and [after] are complete snapshots, not a mutable settings alias.
 * A host should verify that its current snapshot is still [before], then hold
 * its settings/output lock while applying [operations]. In particular, a
 * Bit-perfect confirmation writes Quality Options OFF before enabling the
 * requested path. No operation is emitted for an unrelated setting.
 */
data class AudioPolicyTransaction(
    val before: AudioPolicySettings,
    val after: AudioPolicySettings,
    val request: AudioPolicyChange,
    val resolvedConflict: AudioConflictKind?,
    val operations: List<AudioPolicyOperation>,
)

data class AudioPolicyReduction(
    val state: AudioPolicyUiState,
    val transaction: AudioPolicyTransaction? = null,
)

/** Central, side-effect-free reducer for every audio-path conflict dialog. */
object AudioConflictPolicy {
    fun reduce(state: AudioPolicyUiState, intent: AudioPolicyIntent): AudioPolicyReduction =
        when (intent) {
            is AudioPolicyIntent.SyncSettings -> AudioPolicyReduction(
                state.copy(settings = intent.settings),
            )
            AudioPolicyIntent.CancelConflict -> {
                // In particular, do not call apply() on the pending request.
                AudioPolicyReduction(state.copy(pendingConflict = null))
            }
            AudioPolicyIntent.ConfirmConflict -> confirm(state)
            is AudioPolicyIntent.Request -> request(state, intent.change)
        }

    private fun request(state: AudioPolicyUiState, change: AudioPolicyChange): AudioPolicyReduction {
        val before = state.settings
        val requested = change.applyTo(before)
        if (requested == before) {
            return AudioPolicyReduction(state.copy(pendingConflict = null))
        }
        val kind = conflictFor(before, change)
        if (kind != null) {
            return AudioPolicyReduction(
                state.copy(
                    // Settings are untouched until ConfirmConflict.
                    pendingConflict = pendingConflict(kind, before, change),
                ),
            )
        }
        return committed(state, before, requested, change, resolvedConflict = null)
    }

    private fun confirm(state: AudioPolicyUiState): AudioPolicyReduction {
        val pending = state.pendingConflict ?: return AudioPolicyReduction(state)
        val before = state.settings
        // Re-evaluate against the latest synchronized snapshot. A route or
        // settings change while the dialog was open must not be overwritten by
        // a stale copy captured when the request was first made.
        val requested = pending.request.applyTo(before)
        val currentConflict = conflictFor(before, pending.request)
        if (requested == before) {
            return AudioPolicyReduction(state.copy(pendingConflict = null))
        }
        val resolved = if (currentConflict == null) {
            requested
        } else {
            resolve(before, pending.request, currentConflict)
        }
        return committed(
            state = state,
            before = before,
            after = resolved,
            request = pending.request,
            resolvedConflict = currentConflict,
        )
    }

    private fun committed(
        state: AudioPolicyUiState,
        before: AudioPolicySettings,
        after: AudioPolicySettings,
        request: AudioPolicyChange,
        resolvedConflict: AudioConflictKind?,
    ): AudioPolicyReduction {
        val transaction = AudioPolicyTransaction(
            before = before,
            after = after,
            request = request,
            resolvedConflict = resolvedConflict,
            operations = orderedOperations(before, after, request),
        )
        return AudioPolicyReduction(
            state = AudioPolicyUiState(settings = after),
            transaction = transaction,
        )
    }

    private fun conflictFor(
        before: AudioPolicySettings,
        change: AudioPolicyChange,
    ): AudioConflictKind? {
        val after = change.applyTo(before)
        val enablesAurisBitPerfect = change is AudioPolicyChange.SetBitPerfect && change.enabled
        val enablesAurisUsb = change is AudioPolicyChange.SetOutputDriver &&
            change.driver == OutputDriver.USB_EXCLUSIVE
        val activatesDsp = after.qualityOptions &&
            after.referenceEngineMode != ReferenceEngineMode.BIT_PERFECT &&
            when (change) {
                is AudioPolicyChange.SetQualityOptions -> change.enabled
                is AudioPolicyChange.SetReferenceEngineMode -> true
                else -> false
            }
        val activatesHiby = activatesDsp &&
            after.referenceEngineMode == ReferenceEngineMode.HIBY

        return when {
            // Enabling either direct path must first retire a genuinely active
            // reference DSP graph. The HiBy case is also a USB ownership change.
            // USB Exclusive runs the verified DSP -> SoX -> dither cascade, so
            // selecting it no longer retires Quality Options. Only Perfect
            // Bit Perfect needs the untouched-path confirmation.
            enablesAurisBitPerfect && before.qualityDspActive ->
                AudioConflictKind.BIT_PERFECT_VS_QUALITY_DSP

            // HiBy native and Auris usbdevfs still cannot own one endpoint.
            enablesAurisUsb && before.exclusiveUsbSink == ExclusiveUsbSink.HIBY_NATIVE ->
                AudioConflictKind.COMPETING_EXCLUSIVE_USB_SINKS

            // The reverse request is real too: enabling DSP while Bit-perfect
            // owns the path cannot silently leave the new switch ineffectual.
            activatesDsp && before.bitPerfect ->
                AudioConflictKind.BIT_PERFECT_VS_QUALITY_DSP

            enablesAurisUsb && before.exclusiveUsbSink == ExclusiveUsbSink.HIBY_NATIVE ->
                AudioConflictKind.COMPETING_EXCLUSIVE_USB_SINKS

            // Selecting HiBy while Auris owns usbdevfs requires handing the
            // endpoint back before native HiBy output can be enabled.
            activatesHiby && before.exclusiveUsbSink == ExclusiveUsbSink.AURIS_USBDEVFS ->
                AudioConflictKind.COMPETING_EXCLUSIVE_USB_SINKS

            else -> null
        }
    }

    private fun resolve(
        before: AudioPolicySettings,
        request: AudioPolicyChange,
        kind: AudioConflictKind,
    ): AudioPolicySettings {
        val requested = request.applyTo(before)
        return when (kind) {
            AudioConflictKind.BIT_PERFECT_VS_QUALITY_DSP -> when (request) {
                is AudioPolicyChange.SetBitPerfect,
                is AudioPolicyChange.SetOutputDriver,
                -> requested.copy(qualityOptions = false)
                else -> requested.copy(bitPerfect = false)
            }
            AudioConflictKind.COMPETING_EXCLUSIVE_USB_SINKS -> when (request) {
                is AudioPolicyChange.SetBitPerfect,
                is AudioPolicyChange.SetOutputDriver,
                -> requested
                else -> requested.copy(
                    bitPerfect = false,
                    outputDriver = OutputDriver.AUDIO_TRACK,
                )
            }
        }
    }

    private fun orderedOperations(
        before: AudioPolicySettings,
        after: AudioPolicySettings,
        request: AudioPolicyChange,
    ): List<AudioPolicyOperation> {
        val operations = mutableListOf<AudioPolicyOperation>()

        // Release the old path before enabling its replacement. These are
        // deliberately explicit rather than a map iteration: ordering is part
        // of the conflict contract.
        if (before.qualityOptions && !after.qualityOptions) {
            operations += AudioPolicyOperation.SetQualityOptions(false)
        }
        if (before.bitPerfect && !after.bitPerfect) {
            operations += AudioPolicyOperation.SetBitPerfect(false)
        }
        if (before.outputDriver == OutputDriver.USB_EXCLUSIVE &&
            after.outputDriver != OutputDriver.USB_EXCLUSIVE
        ) {
            operations += AudioPolicyOperation.SetOutputDriver(after.outputDriver)
        }

        val requestedOperation = request.toOperation()
        if (requestedOperation !in operations) operations += requestedOperation

        // A resolution can require one additional write (for example, moving
        // from USB Exclusive to AudioTrack before selecting HiBy). Preserve it
        // without touching any unrelated preference.
        if (before.qualityOptions != after.qualityOptions) {
            operations += AudioPolicyOperation.SetQualityOptions(after.qualityOptions)
        }
        if (before.bitPerfect != after.bitPerfect) {
            operations += AudioPolicyOperation.SetBitPerfect(after.bitPerfect)
        }
        if (before.referenceEngineMode != after.referenceEngineMode) {
            operations += AudioPolicyOperation.SetReferenceEngineMode(after.referenceEngineMode)
        }
        if (before.outputDriver != after.outputDriver) {
            operations += AudioPolicyOperation.SetOutputDriver(after.outputDriver)
        }
        return operations.distinct()
    }

    private fun pendingConflict(
        kind: AudioConflictKind,
        before: AudioPolicySettings,
        request: AudioPolicyChange,
    ): PendingAudioConflict {
        val requestedLabel = request.label()
        return when (kind) {
            AudioConflictKind.BIT_PERFECT_VS_QUALITY_DSP -> {
                val enablingDirectPath = request is AudioPolicyChange.SetBitPerfect ||
                    request is AudioPolicyChange.SetOutputDriver
                PendingAudioConflict(
                    kind = kind,
                    request = request,
                    title = if (enablingDirectPath) "Enable $requestedLabel?" else "Enable Quality Options DSP?",
                    message = if (enablingDirectPath) {
                        "$requestedLabel and active Quality Options DSP cannot process the same samples. " +
                            "Quality Options will turn off before $requestedLabel is enabled."
                    } else {
                        "Bit-perfect and active Quality Options DSP cannot process the same samples. " +
                            "Bit-perfect will turn off before $requestedLabel is applied."
                    },
                    confirmLabel = if (enablingDirectPath) "Turn off DSP & enable" else "Turn off Bit-perfect",
                )
            }
            AudioConflictKind.COMPETING_EXCLUSIVE_USB_SINKS -> {
                val current = before.exclusiveUsbSink?.label ?: "The current USB sink"
                val enablingAuris = request is AudioPolicyChange.SetBitPerfect ||
                    request is AudioPolicyChange.SetOutputDriver
                PendingAudioConflict(
                    kind = kind,
                    request = request,
                    title = "Switch exclusive USB output?",
                    message = if (enablingAuris) {
                        "$current and Auris USB Exclusive cannot own the same USB device. " +
                            "The HiBy native sink will be released before the Auris sink is enabled; " +
                            "Quality Options and DSP stay on."
                    } else {
                        "$current and HiBy native USB cannot own the same USB device. " +
                            "The Auris sink will be released before HiBy native output is enabled."
                    },
                    confirmLabel = "Switch USB output",
                )
            }
        }
    }
}

fun AudioPolicyChange.applyTo(settings: AudioPolicySettings): AudioPolicySettings = when (this) {
    is AudioPolicyChange.SetBitPerfect -> settings.copy(bitPerfect = enabled)
    is AudioPolicyChange.SetQualityOptions -> settings.copy(qualityOptions = enabled)
    is AudioPolicyChange.SetReferenceEngineMode -> settings.copy(referenceEngineMode = mode)
    is AudioPolicyChange.SetOutputDriver -> settings.copy(outputDriver = driver)
}

private fun AudioPolicyChange.toOperation(): AudioPolicyOperation = when (this) {
    is AudioPolicyChange.SetBitPerfect -> AudioPolicyOperation.SetBitPerfect(enabled)
    is AudioPolicyChange.SetQualityOptions -> AudioPolicyOperation.SetQualityOptions(enabled)
    is AudioPolicyChange.SetReferenceEngineMode -> AudioPolicyOperation.SetReferenceEngineMode(mode)
    is AudioPolicyChange.SetOutputDriver -> AudioPolicyOperation.SetOutputDriver(driver)
}

private fun AudioPolicyChange.label(): String = when (this) {
    is AudioPolicyChange.SetBitPerfect -> if (enabled) "Bit-perfect" else "Bit-perfect off"
    is AudioPolicyChange.SetQualityOptions -> if (enabled) "Quality Options" else "Quality Options off"
    is AudioPolicyChange.SetReferenceEngineMode -> mode.label
    is AudioPolicyChange.SetOutputDriver -> driver.label
}
