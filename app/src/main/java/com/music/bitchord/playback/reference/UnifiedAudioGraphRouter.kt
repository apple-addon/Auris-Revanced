package com.music.bitchord.playback.reference

import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.data.settings.AudioEngineMode
import com.music.bitchord.data.settings.ReferenceEngineMode
import com.music.bitchord.data.settings.UnifiedMasterTopology
import com.music.bitchord.playback.reference.paws.PawsAbi
import com.music.bitchord.playback.reference.paws.PawsTrace
import com.music.bitchord.playback.usb.UsbExclusiveArbiter
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * The unified audio graph's single routing brain (Phase 2 + Phase 4.5 + Phase 5).
 *
 * Resolves the active [GraphRoute] from the frozen 2-mode schema
 * ([AppSettings.audioEngineMode] / [AppSettings.unifiedMasterTopology]) and the
 * live native load state, then enforces the H-OUT-B lock from
 * docs/native_audit/discovered_contracts.json bindingUpdates.hOutRoutingLock:
 *
 * - PURE_BIT_PERFECT            -> DECENT_UAC2_DRIVER via DecentUsbAudioOutput
 * - UNIFIED_MASTER PAWS_ONLY    -> PAWS SINK_TAP -> DECENT_UAC2_DRIVER
 * - UNIFIED_MASTER HIBY_ONLY    -> UsbExclusiveArbiter releases DECENT_UAC2_DRIVER
 *                                  and grants HIBY_SMART_USB
 * - UNIFIED_MASTER CASCADE      -> PAWS SINK_TAP -> S32_LE bridge ->
 *                                  OtHiByTrackUtils.write(sampleBits=32, formatType=1)
 *                                  -> HIBY_SMART_USB; all HiBy OFF returns USB to
 *                                  DECENT_UAC2_DRIVER
 *
 * Topology changes run through [ToggleTransitionController] as 30 ms
 * equal-power cross-topology transitions, and the PAWS/HiBy preamp headroom is
 * one-way `<= 0 dB` — on HiBy only ever through `peq_global_param_peq`
 * (never `peq_global_param`, whose ARM64 handler consumes only element 0).
 */
class UnifiedAudioGraphRouter(
    val arbiter: UsbExclusiveArbiter = UsbExclusiveArbiter(),
    private val usbPresent: () -> Boolean = { true },
    private val hibyActive: () -> Boolean = {
        ReferenceEngineLoader.status.value.hiby.state == NativeLoadState.LOADED_ACTIVE
    },
    private val pawsActive: () -> Boolean = {
        ReferenceEngineLoader.status.value.paws.state == NativeLoadState.LOADED_ACTIVE
    },
    private val deviceFingerprint: () -> String = { "" },
    private val clock: () -> Long = System::currentTimeMillis,
    val transitions: ToggleTransitionController = ToggleTransitionController(clock = clock),
    /** S32_LE/S24 availability for the cascade bridge; both are verified in the contracts. */
    private val s32LeAvailable: () -> Boolean = { PawsAbi.CC_SUPPORTED_PCM_FORMATS.contains(PawsAbi.PCM_S32) },
) {
    /** The final-sink topology the Media3 provider dispatches on. */
    enum class GraphRoute {
        PURE_BIT_PERFECT_USB,
        PAWS_TO_USB,
        HIBY_DIRECT,
        CASCADE,
        FALLBACK_AUDIOTRACK,
    }

    private val mutableRoute = MutableStateFlow(GraphRoute.FALLBACK_AUDIOTRACK)
    val route: StateFlow<GraphRoute> = mutableRoute.asStateFlow()
    private var lastModuleTopology: UnifiedMasterTopology? = null
    private var lastLoadMode: ReferenceEngineMode? = null

    /**
     * Resolves the route for the current schema + engine state and performs
     * the arbiter handoff + 30 ms transition when it changed. Safe to call on
     * the audio thread: only flow reads, one synchronized arbiter call, and
     * the pure transition clock.
     */
    fun currentRoute(): GraphRoute {
        val resolved = resolve()
        val previous = mutableRoute.value
        if (resolved != previous) {
            PawsTrace.event(
                "ROUTE",
                "route $previous -> $resolved mode=${AppSettings.audioEngineMode.value} " +
                    "topology=${AppSettings.unifiedMasterTopology.value} moduleTopology=${moduleTopology()} " +
                    "loadMode=${loadMode()} pawsModules=${pawsModulesOn()} hibyModules=${hibyModulesOn()} " +
                    "pawsActive=${pawsActive()} hibyActive=${hibyActive()}",
            )
            transitions.begin(previous.name, resolved.name)
            handoffFor(resolved)
            mutableRoute.value = resolved
        }
        return resolved
    }

    /**
     * The engine topology the module switches demand.
     *
     * In UNIFIED_MASTER a module switch that is ON must route live PCM through
     * the corresponding real engine: HiBy MSEB/PEQ on -> HiBy in the graph,
     * PAWS modules on -> the PAWS tap in the graph, both -> the S32_LE cascade.
     * Only when every module is off does the persisted topology preference
     * decide.
     */
    fun moduleTopology(): UnifiedMasterTopology {
        val paws = pawsModulesOn()
        val hiby = hibyModulesOn()
        val resolved = when {
            paws && hiby -> UnifiedMasterTopology.CASCADE
            hiby -> UnifiedMasterTopology.HIBY_ONLY
            paws -> UnifiedMasterTopology.PAWS_ONLY
            else -> AppSettings.unifiedMasterTopology.value
        }
        if (resolved != lastModuleTopology) {
            lastModuleTopology = resolved
            PawsTrace.event(
                "ROUTE",
                "moduleTopology=$resolved persisted=${AppSettings.unifiedMasterTopology.value} " +
                    "pawsModules=$paws hibyModules=$hiby",
            )
        }
        return resolved
    }

    /** Which legacy reference mode the router needs loaded for the current module switches. */
    fun loadMode(): ReferenceEngineMode {
        // No USB endpoint means the phone speaker/AudioTrack is the sink. HiBy's
        // native renderer cannot reach it, so PAWS is the engine that must be
        // loaded even when the persisted choice names HiBy.
        if (!usbPresent() && AppSettings.audioEngineMode.value == AudioEngineMode.UNIFIED_MASTER) {
            return ReferenceEngineMode.POWERAMP
        }
        val resolved = if (AppSettings.audioEngineMode.value == AudioEngineMode.PURE_BIT_PERFECT) {
            ReferenceEngineMode.BIT_PERFECT
        } else {
            when (moduleTopology()) {
                UnifiedMasterTopology.PAWS_ONLY -> ReferenceEngineMode.POWERAMP
                UnifiedMasterTopology.HIBY_ONLY -> ReferenceEngineMode.HIBY
                UnifiedMasterTopology.CASCADE -> ReferenceEngineMode.HYBRID
            }
        }
        if (resolved != lastLoadMode) {
            lastLoadMode = resolved
            PawsTrace.event("ROUTE", "loadMode=$resolved engineMode=${AppSettings.audioEngineMode.value}")
        }
        return resolved
    }

    /** Any PAWS module switch ON means the PAWS engine must process live PCM. */
    private fun pawsModulesOn(): Boolean {
        val eq = AppSettings.powerampEqState.value
        return eq.equEnabled || eq.toneEnabled || eq.limiterEnabled || eq.monoEnabled ||
            eq.reverb.enabled || eq.balance != 0f || eq.stereoWidth > 0f ||
            eq.bassGain != 0f || eq.trebleGain != 0f || eq.tempo != 1f ||
            eq.bands.any { it.enabled && it.gainDb != 0f } ||
            eq.leftBands?.any { it.enabled && it.gainDb != 0f } == true ||
            eq.rightBands?.any { it.enabled && it.gainDb != 0f } == true
    }

    /** Any HiBy MSEB/PEQ module switch ON means the HiBy engine must process live PCM. */
    private fun hibyModulesOn(): Boolean =
        AppSettings.hibyMsebState.value.enabled || AppSettings.hibyPeqState.value.enabled

    /** Pure resolution, without side effects (tests). */
    fun resolve(): GraphRoute {
        if (!usbPresent()) return GraphRoute.FALLBACK_AUDIOTRACK
        return when (AppSettings.audioEngineMode.value) {
            AudioEngineMode.PURE_BIT_PERFECT -> GraphRoute.PURE_BIT_PERFECT_USB
            AudioEngineMode.UNIFIED_MASTER -> when (moduleTopology()) {
                UnifiedMasterTopology.PAWS_ONLY -> GraphRoute.PAWS_TO_USB
                UnifiedMasterTopology.HIBY_ONLY -> when {
                    hibyActive() -> GraphRoute.HIBY_DIRECT
                    pawsActive() -> GraphRoute.PAWS_TO_USB
                    else -> GraphRoute.FALLBACK_AUDIOTRACK
                }
                UnifiedMasterTopology.CASCADE -> when {
                    // Cascade needs the S32_LE bridge AND a live HiBy terminal;
                    // without them it degrades to the PAWS -> USB tap, and with
                    // no PAWS either, to the plain AudioTrack fallback.
                    hibyActive() && s32LeAvailable() -> GraphRoute.CASCADE
                    pawsActive() -> GraphRoute.PAWS_TO_USB
                    else -> GraphRoute.FALLBACK_AUDIOTRACK
                }
            }
        }
    }

    /**
     * H-OUT-B arbiter handoff for [route]. Exactly one owner at a time:
     * USB topologies hold DECENT_UAC2_DRIVER, HiBy topologies release it and
     * hold HIBY_SMART_USB. Returns false when the claim was rejected
     * (fail-closed: the caller must not open the endpoint).
     */
    fun handoffFor(route: GraphRoute): Boolean {
        val fingerprint = deviceFingerprint()
        return when (route) {
            GraphRoute.PURE_BIT_PERFECT_USB, GraphRoute.PAWS_TO_USB -> {
                // Leaving any HiBy topology returns the USB path to the decent driver.
                arbiter.release(UsbExclusiveArbiter.Owner.HIBY_SMART_USB)
                arbiter.release(UsbExclusiveArbiter.Owner.PAWS_USB_PLUGIN)
                arbiter.claim(UsbExclusiveArbiter.Owner.DECENT_UAC2_DRIVER, fingerprint) is
                    UsbExclusiveArbiter.ClaimResult.Granted
            }
            GraphRoute.HIBY_DIRECT, GraphRoute.CASCADE -> {
                arbiter.release(UsbExclusiveArbiter.Owner.DECENT_UAC2_DRIVER)
                arbiter.release(UsbExclusiveArbiter.Owner.PAWS_USB_PLUGIN)
                arbiter.claim(UsbExclusiveArbiter.Owner.HIBY_SMART_USB, fingerprint) is
                    UsbExclusiveArbiter.ClaimResult.Granted
            }
            GraphRoute.FALLBACK_AUDIOTRACK -> {
                arbiter.release(UsbExclusiveArbiter.Owner.DECENT_UAC2_DRIVER)
                arbiter.release(UsbExclusiveArbiter.Owner.HIBY_SMART_USB)
                arbiter.release(UsbExclusiveArbiter.Owner.PAWS_USB_PLUGIN)
                true
            }
        }
    }

    /** Releases whatever a HiBy topology holds; the decent driver takes USB back. */
    fun releaseHibyToUsb(): Boolean = handoffFor(GraphRoute.PURE_BIT_PERFECT_USB)

    /**
     * Applies the one-way `<= 0 dB` preamp headroom for the unified graph.
     *
     * HiBy side goes through `peq_global_param_peq` ONLY
     * ([HibyHostRuntime.setPeqGlobal], layout `[enable, preampDb, en_preamp]`);
     * `peq_global_param` is never referenced. The PAWS side gets the same
     * one-way headroom as a linear preamp `<= 1`. Returns the applied dB.
     */
    fun applyUnifiedPreampDb(requestedPreampDb: Float, peqEnabled: Boolean): Float {
        val headroomDb = CascadeHeadroomCalculator.oneWayHeadroomDb(requestedPreampDb)
        ReferenceEngineLoader.hibyHost?.setPeqGlobal(peqEnabled, headroomDb)
        pawsPreampLinear = CascadeHeadroomCalculator.headroomLinear(headroomDb)
        return headroomDb
    }

    /** The PAWS-side one-way preamp in linear domain, `<= 1f` after [applyUnifiedPreampDb]. */
    @Volatile var pawsPreampLinear: Float = 1f
        private set
}
