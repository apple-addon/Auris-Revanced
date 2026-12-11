package com.music.bitchord.ui.audiophile

/**
 * Adapter for hosts which store one immutable settings snapshot and one immutable UI snapshot.
 * Every explicit callback is wired; hosts needing custom behaviour can construct the groups directly.
 */
fun audiophileReducerCallbacks(
    settings: AudiophileAudioState,
    uiState: AudiophileAudioUiState,
    launchRoot: AudiophileAudioPage = AudiophileAudioPage.HOME,
    onSettingsChange: (AudiophileAudioState) -> Unit,
    onUiStateChange: (AudiophileAudioUiState) -> Unit,
    onExit: () -> Unit,
    onResetEqualizerPresets: () -> Unit,
    onResetReverbPresets: () -> Unit,
): AudiophileAudioCallbacks = AudiophileAudioCallbacks(
    navigation = navigationCallbacks(uiState, launchRoot, onUiStateChange, onExit),
    qualityOptions = QualityOptionsCallbacks(
        onQualityOptionsEnabledChange = {
            onSettingsChange(AudiophileAudioReducer.setQualityOptions(settings, it))
        },
    ),
    crossfadeFadeGapless = crossfadeCallbacks(settings, onSettingsChange),
    replayGain = replayGainCallbacks(settings, onSettingsChange),
    audioFocus = audioFocusCallbacks(settings, onSettingsChange),
    equalizer = equalizerCallbacks(settings, onSettingsChange),
    resampler = resamplerCallbacks(settings, onSettingsChange),
    directVolumeControl = dvcCallbacks(settings, onSettingsChange),
    outputs = outputCallbacks(settings, uiState, onSettingsChange, onUiStateChange),
    bitPerfect = bitPerfectCallbacks(settings, uiState, onSettingsChange, onUiStateChange),
    advancedTweaks = advancedTweaksCallbacks(
        settings,
        onSettingsChange,
        onResetEqualizerPresets,
        onResetReverbPresets,
    ),
)

internal fun navigationCallbacks(
    uiState: AudiophileAudioUiState,
    launchRoot: AudiophileAudioPage,
    onUiStateChange: (AudiophileAudioUiState) -> Unit,
    onExit: () -> Unit,
): AudiophileNavigationCallbacks {
    fun open(page: AudiophileAudioPage) {
        onUiStateChange(
            uiState.copy(
                page = page,
                selectedRouteId = null,
                selectedProfileId = null,
                namedDeviceName = "",
                profileOpenedFrom = null,
            ),
        )
    }
    /**
     * The page one back step lands on. The hub can launch any page directly;
     * that page is this launch's root, so back from it returns to Settings
     * instead of dropping into the Audiophile home page.
     */
    fun parentOf(page: AudiophileAudioPage): AudiophileAudioPage = when (page) {
        AudiophileAudioPage.OUTPUT_PROFILE -> AudiophileAudioPage.OUTPUT_ROUTE
        AudiophileAudioPage.OUTPUT_ADVANCED_TWEAKS -> AudiophileAudioPage.OUTPUTS
        AudiophileAudioPage.OUTPUT_ROUTE ->
            if (launchRoot == AudiophileAudioPage.OUTPUT_ROUTE) launchRoot
            else AudiophileAudioPage.OUTPUTS
        else -> launchRoot
    }
    return AudiophileNavigationCallbacks(
        onBack = {
            if (uiState.page == launchRoot) {
                onExit()
            } else if (uiState.page == AudiophileAudioPage.OUTPUT_PROFILE &&
                uiState.profileOpenedFrom == AudiophileAudioPage.OUTPUT_ROUTE &&
                uiState.selectedRouteId != null
            ) {
                // Back to the device's own page, still that device's. Through
                // open() the device was dropped, and a device page with no
                // device draws the Outputs list: Back looked done and the
                // next Back seemed to do nothing, being the real step to it.
                onUiStateChange(
                    uiState.copy(
                        page = AudiophileAudioPage.OUTPUT_ROUTE,
                        selectedProfileId = null,
                        namedDeviceName = "",
                        profileOpenedFrom = null,
                    ),
                )
            } else if (uiState.page == AudiophileAudioPage.OUTPUT_PROFILE &&
                uiState.profileOpenedFrom != null &&
                uiState.profileOpenedFrom != AudiophileAudioPage.OUTPUT_ROUTE
            ) {
                open(uiState.profileOpenedFrom)
            } else {
                val parent = parentOf(uiState.page)
                if (parent == uiState.page) onExit() else open(parent)
            }
        },
        onOpenPage = ::open,
        onOpenAudioInfo = { open(AudiophileAudioPage.AUDIO_INFO) },
        onOpenCrossfadeFadeGapless = { open(AudiophileAudioPage.CROSSFADE_FADE_GAPLESS) },
        onOpenReplayGain = { open(AudiophileAudioPage.REPLAY_GAIN) },
        onOpenAudioFocus = { open(AudiophileAudioPage.AUDIO_FOCUS) },
        onOpenEqualizer = { open(AudiophileAudioPage.EQUALIZER) },
        onOpenResampler = { open(AudiophileAudioPage.RESAMPLER) },
        onOpenDirectVolumeControl = { open(AudiophileAudioPage.DIRECT_VOLUME_CONTROL) },
        onOpenOutputs = { open(AudiophileAudioPage.OUTPUTS) },
        onOpenOutputRoute = { routeId ->
            onUiStateChange(
                uiState.copy(
                    page = AudiophileAudioPage.OUTPUT_ROUTE,
                    selectedRouteId = routeId,
                    selectedProfileId = null,
                    namedDeviceName = "",
                ),
            )
        },
        onOpenOutputProfile = { routeId, profileId ->
            onUiStateChange(
                uiState.copy(
                    page = AudiophileAudioPage.OUTPUT_PROFILE,
                    selectedRouteId = routeId,
                    selectedProfileId = profileId,
                    namedDeviceName = "",
                    profileOpenedFrom = uiState.page,
                ),
            )
        },
        onOpenOutputsAdvanced = { open(AudiophileAudioPage.OUTPUT_ADVANCED_TWEAKS) },
        onOpenBitPerfect = { open(AudiophileAudioPage.BIT_PERFECT) },
        onOpenAdvancedTweaks = { open(AudiophileAudioPage.ADVANCED_TWEAKS) },
    )
}

private fun crossfadeCallbacks(
    state: AudiophileAudioState,
    onChange: (AudiophileAudioState) -> Unit,
): CrossfadeFadeGaplessCallbacks {
    fun update(update: (CrossfadeFadeGaplessState) -> CrossfadeFadeGaplessState) {
        onChange(AudiophileAudioReducer.updateCrossfadeFadeGapless(state, update))
    }
    return CrossfadeFadeGaplessCallbacks(
        onAutoAdvanceFadingChange = { value -> update { it.copy(autoAdvanceFading = value) } },
        onManualTrackChangeFadingChange = { value -> update { it.copy(manualTrackChangeFading = value) } },
        onCrossfadeLengthMsChange = { value -> update { it.copy(crossfadeLengthMs = value) } },
        onShortManualCrossfadeLengthMsChange = { value ->
            update { it.copy(shortManualCrossfadeLengthMs = value) }
        },
        onFadeOnPlayPauseStopChange = { value -> update { it.copy(fadeOnPlayPauseStop = value) } },
        onPlayPauseStopFadeLengthMsChange = { value ->
            update { it.copy(playPauseStopFadeLengthMs = value) }
        },
        onFadeOnSeekChange = { value -> update { it.copy(fadeOnSeek = value) } },
        onSeekFadeLengthMsChange = { value -> update { it.copy(seekFadeLengthMs = value) } },
        onGaplessEnabledChange = { value -> update { it.copy(gaplessEnabled = value) } },
        onCutSilenceEnabledChange = { value -> update { it.copy(cutSilenceEnabled = value) } },
        onPreloadGaplessTracksMsChange = { value -> update { it.copy(preloadGaplessTracksMs = value) } },
        onSilenceBetweenTracksMsChange = { value -> update { it.copy(silenceBetweenTracksMs = value) } },
        onRestoreDefaults = {
            onChange(
                AudiophileAudioReducer.resetSection(
                    state,
                    AudiophileSettingsSection.CROSSFADE_FADE_GAPLESS,
                ),
            )
        },
    )
}

private fun replayGainCallbacks(
    state: AudiophileAudioState,
    onChange: (AudiophileAudioState) -> Unit,
): ReplayGainCallbacks {
    fun update(update: (ReplayGainState) -> ReplayGainState) {
        onChange(AudiophileAudioReducer.updateReplayGain(state, update))
    }
    return ReplayGainCallbacks(
        onModeChange = { value -> update { it.copy(mode = value) } },
        onSourceChange = { value -> update { it.copy(source = value) } },
        onRgPreampDbChange = { value -> update { it.copy(rgPreampDb = value) } },
        onNoRgPreampDbChange = { value -> update { it.copy(noRgPreampDb = value) } },
        onRestoreDefaults = {
            onChange(AudiophileAudioReducer.resetSection(state, AudiophileSettingsSection.REPLAY_GAIN))
        },
    )
}

private fun audioFocusCallbacks(
    state: AudiophileAudioState,
    onChange: (AudiophileAudioState) -> Unit,
): AudioFocusCallbacks {
    fun update(update: (AudioFocusState) -> AudioFocusState) {
        onChange(AudiophileAudioReducer.updateAudioFocus(state, update))
    }
    return AudioFocusCallbacks(
        onPauseInCallChange = { value -> update { it.copy(pauseInCall = value) } },
        onShortAudioFocusChangeCallsChange = { value ->
            update { it.copy(shortAudioFocusChangeCalls = value) }
        },
        onDuckVolumeEnabledChange = { value -> update { it.copy(duckVolumeEnabled = value) } },
        onShortFocusDuckPolicyChange = { value -> update { it.copy(shortFocusDuckPolicy = value) } },
        onNotificationDuckPolicyChange = { value ->
            update { it.copy(notificationDuckPolicy = value) }
        },
        onNavigationDuckingEnabledChange = { value ->
            update { it.copy(navigationDuckingEnabled = value) }
        },
        onDuckVolumePercentChange = { value -> update { it.copy(duckVolumePercent = value) } },
        onPermanentAudioFocusChange = { value -> update { it.copy(permanentAudioFocusChange = value) } },
        onResumeAfterCallChange = { value -> update { it.copy(resumeAfterCall = value) } },
        onResumeOnStartChange = { value -> update { it.copy(resumeOnStart = value) } },
        onResumeOnReopenChange = { value -> update { it.copy(resumeOnReopen = value) } },
        onResumeOnFocusGainChange = { value -> update { it.copy(resumeOnFocusGain = value) } },
        onWaitForStorageChange = { value -> update { it.copy(waitForStorage = value) } },
        onRestoreDefaults = {
            onChange(AudiophileAudioReducer.resetSection(state, AudiophileSettingsSection.AUDIO_FOCUS))
        },
    )
}

private fun equalizerCallbacks(
    state: AudiophileAudioState,
    onChange: (AudiophileAudioState) -> Unit,
): EqualizerSettingsCallbacks {
    fun update(update: (EqualizerSettingsState) -> EqualizerSettingsState) {
        onChange(AudiophileAudioReducer.updateEqualizer(state, update))
    }
    return EqualizerSettingsCallbacks(
        onModeChange = { value -> update { it.copy(mode = value) } },
        onBandCountChange = { value -> update { it.copy(bandCount = value) } },
        onCustomBandsEnabledChange = { value -> update { it.copy(customBandsEnabled = value) } },
        onCustomBandCountChange = { value -> update { it.copy(customBandCount = value) } },
        onFirstFrequencyHzChange = { value -> update { it.copy(firstFrequencyHz = value) } },
        onLastFrequencyHzChange = { value -> update { it.copy(lastFrequencyHz = value) } },
        onEqValueLabelsChange = { value -> update { it.copy(eqValueLabels = value) } },
        onToneValueLabelsChange = { value -> update { it.copy(toneValueLabels = value) } },
        onAutoSaveChange = { value -> update { it.copy(autoSave = value) } },
        onSmoothGainsChange = { value -> update { it.copy(smoothGains = value) } },
        onToneChange = { bassHz, bassQ, trebleHz, trebleQ ->
            update { it.copy(toneBassHz = bassHz, toneBassQ = bassQ, toneTrebleHz = trebleHz, toneTrebleQ = trebleQ) }
        },
        onLayoutChange = { value -> update { it.copy(layout = value) } },
        onRestoreDefaults = {
            onChange(AudiophileAudioReducer.resetSection(state, AudiophileSettingsSection.EQUALIZER))
        },
    )
}

private fun resamplerCallbacks(
    state: AudiophileAudioState,
    onChange: (AudiophileAudioState) -> Unit,
): ResamplerSettingsCallbacks {
    fun update(update: (ResamplerSettingsState) -> ResamplerSettingsState) {
        onChange(AudiophileAudioReducer.updateResampler(state, update))
    }
    return ResamplerSettingsCallbacks(
        onTypeChange = { value -> update { it.copy(type = value) } },
        onTargetRateHzChange = { value -> update { it.copy(targetRateHz = value) } },
        onQualityChange = { value -> update { it.copy(quality = value) } },
        onCutoffFrequencyPercentChange = { value -> update { it.copy(cutoffFrequencyPercent = value) } },
        onPhaseChange = { value -> update { it.copy(phase = value) } },
        onSteepFilterEnabledChange = { value -> update { it.copy(steepFilterEnabled = value) } },
        onDitherChange = { value -> update { it.copy(dither = value) } },
        onRestoreDefaults = {
            onChange(AudiophileAudioReducer.resetSection(state, AudiophileSettingsSection.RESAMPLER))
        },
    )
}

private fun dvcCallbacks(
    state: AudiophileAudioState,
    onChange: (AudiophileAudioState) -> Unit,
): DirectVolumeControlCallbacks {
    fun update(update: (DirectVolumeControlState) -> DirectVolumeControlState) {
        onChange(AudiophileAudioReducer.updateDirectVolumeControl(state, update))
    }
    return DirectVolumeControlCallbacks(
        onDvcEnabledChange = { value -> update { it.copy(dvcEnabled = value) } },
        onVolumeCompensationEnabledChange = { value ->
            update { it.copy(volumeCompensationEnabled = value) }
        },
        onNoDvcHeadroomGainDbChange = { value -> update { it.copy(noDvcHeadroomGainDb = value) } },
        onNoDvcForBluetoothAbsoluteVolumeChange = { value ->
            update { it.copy(noDvcForBluetoothAbsoluteVolume = value) }
        },
        onBluetoothAbsoluteVolumeEnabledChange = { value ->
            update { it.copy(bluetoothAbsoluteVolumeEnabled = value) }
        },
        onRestoreDefaults = {
            onChange(
                AudiophileAudioReducer.resetSection(
                    state,
                    AudiophileSettingsSection.DIRECT_VOLUME_CONTROL,
                ),
            )
        },
    )
}

private fun bitPerfectCallbacks(
    state: AudiophileAudioState,
    uiState: AudiophileAudioUiState,
    onChange: (AudiophileAudioState) -> Unit,
    onUiStateChange: (AudiophileAudioUiState) -> Unit,
): BitPerfectSettingsCallbacks {
    fun update(update: (BitPerfectSettingsState) -> BitPerfectSettingsState) {
        onChange(AudiophileAudioReducer.updateBitPerfect(state, update))
    }
    return BitPerfectSettingsCallbacks(
        onPipeline64EnabledChange = { value -> update { it.copy(pipeline64Enabled = value) } },
        onFollowTrackSampleRateChange = { value -> update { it.copy(followTrackSampleRate = value) } },
        onDsdRemasteringEnabledChange = { value -> update { it.copy(dsdRemasteringEnabled = value) } },
        onDsdRateChange = { value -> update { it.copy(dsdRate = value) } },
        onDsdRemaster48kFamilyEnabledChange = { value ->
            update { it.copy(dsdRemaster48kFamilyEnabled = value) }
        },
        onDsdRemasterGainDbChange = { value -> update { it.copy(dsdRemasterGainDb = value) } },
        onPerfectBitPerfectEnabledChange = { value ->
            update { it.copy(perfectBitPerfectEnabled = value) }
        },
        onShowMoreChange = { value -> onUiStateChange(uiState.copy(bitPerfectShowMore = value)) },
        onRestoreDefaults = {
            onChange(AudiophileAudioReducer.resetSection(state, AudiophileSettingsSection.BIT_PERFECT))
        },
    )
}

private fun outputCallbacks(
    state: AudiophileAudioState,
    uiState: AudiophileAudioUiState,
    onChange: (AudiophileAudioState) -> Unit,
    onUiStateChange: (AudiophileAudioUiState) -> Unit,
): OutputSettingsCallbacks {
    fun profile(
        routeId: AudioOutputRouteId,
        profileId: String,
        update: (OutputDeviceProfile) -> OutputDeviceProfile,
    ) {
        onChange(AudiophileAudioReducer.updateOutputProfile(state, routeId, profileId, update))
    }
    fun bitPerfect(
        routeId: AudioOutputRouteId,
        profileId: String,
        update: (BitPerfectSettingsState) -> BitPerfectSettingsState,
    ) {
        onChange(AudiophileAudioReducer.updateOutputBitPerfect(state, routeId, profileId, update))
    }
    return OutputSettingsCallbacks(
        onProfileUpdate = { routeId, profileId, update -> profile(routeId, profileId, update) },
        onRouteSelected = { routeId ->
            onChange(AudiophileAudioReducer.selectOutputRoute(state, routeId))
        },
        onChromecastEnabledChange = { value ->
            onChange(
                AudiophileAudioReducer.updateOutputRoute(state, AudioOutputRouteId.CHROMECAST) {
                    it.copy(enabled = value)
                },
            )
        },
        onProfileEnabledChange = { routeId, profileId, value ->
            profile(routeId, profileId) { it.copy(enabled = value) }
        },
        onProfileDriverChange = { routeId, profileId, driver ->
            onChange(AudiophileAudioReducer.updateOutputProfileDriver(state, routeId, profileId, driver))
        },
        onSampleRateHzChange = { routeId, profileId, value ->
            profile(routeId, profileId) { it.copy(sampleRateHz = value) }
        },
        onSampleFormatChange = { routeId, profileId, value ->
            profile(routeId, profileId) { it.copy(sampleFormat = value) }
        },
        onBufferPresetChange = { routeId, profileId, value ->
            profile(routeId, profileId) {
                when (value) {
                    OutputBufferPreset.SMALL -> it.copy(bufferPreset = value, bufferMs = 25, bufferCount = 2)
                    OutputBufferPreset.NORMAL -> it.copy(bufferPreset = value, bufferMs = 50, bufferCount = 2)
                    OutputBufferPreset.LARGE -> it.copy(bufferPreset = value, bufferMs = 200, bufferCount = 4)
                    OutputBufferPreset.CUSTOM -> it.copy(bufferPreset = value)
                }
            }
        },
        onBufferMsChange = { routeId, profileId, value ->
            profile(routeId, profileId) { it.copy(bufferMs = value, bufferPreset = OutputBufferPreset.CUSTOM) }
        },
        onBufferCountChange = { routeId, profileId, value ->
            profile(routeId, profileId) { it.copy(bufferCount = value, bufferPreset = OutputBufferPreset.CUSTOM) }
        },
        onPostFadeBufferCountChange = { routeId, profileId, value ->
            profile(routeId, profileId) {
                it.copy(postFadeBufferCount = value, bufferPreset = OutputBufferPreset.CUSTOM)
            }
        },
        onVisualizationLyricsDelayMsChange = { routeId, profileId, value ->
            profile(routeId, profileId) { it.copy(visualizationLyricsDelayMs = value) }
        },
        onNoDvcChange = { routeId, profileId, value ->
            profile(routeId, profileId) { it.copy(noDvc = value) }
        },
        onNoHeadroomGainChange = { routeId, profileId, value ->
            profile(routeId, profileId) { it.copy(noHeadroomGain = value) }
        },
        onNoEquToneChange = { routeId, profileId, value ->
            profile(routeId, profileId) { it.copy(noEquTone = value) }
        },
        onNoDuckChange = { routeId, profileId, value ->
            profile(routeId, profileId) { it.copy(noDuck = value) }
        },
        onEqualizerPresetIdChange = { routeId, profileId, value ->
            profile(routeId, profileId) { it.copy(equalizerPresetId = value) }
        },
        onPipeline64EnabledChange = { routeId, profileId, value ->
            bitPerfect(routeId, profileId) { it.copy(pipeline64Enabled = value) }
        },
        onFollowTrackSampleRateChange = { routeId, profileId, value ->
            bitPerfect(routeId, profileId) { it.copy(followTrackSampleRate = value) }
        },
        onDsdRemasteringEnabledChange = { routeId, profileId, value ->
            bitPerfect(routeId, profileId) { it.copy(dsdRemasteringEnabled = value) }
        },
        onDsdRateChange = { routeId, profileId, value ->
            bitPerfect(routeId, profileId) { it.copy(dsdRate = value) }
        },
        onDsdRemaster48kFamilyEnabledChange = { routeId, profileId, value ->
            bitPerfect(routeId, profileId) { it.copy(dsdRemaster48kFamilyEnabled = value) }
        },
        onDsdRemasterGainDbChange = { routeId, profileId, value ->
            bitPerfect(routeId, profileId) { it.copy(dsdRemasterGainDb = value) }
        },
        onPerfectBitPerfectEnabledChange = { routeId, profileId, value ->
            bitPerfect(routeId, profileId) { it.copy(perfectBitPerfectEnabled = value) }
        },
        onNamedDeviceNameChange = { value -> onUiStateChange(uiState.copy(namedDeviceName = value)) },
        onAddNamedDevice = { routeId, name ->
            onChange(AudiophileAudioReducer.addNamedDevice(state, routeId, name))
            if (name.isNotBlank()) onUiStateChange(uiState.copy(namedDeviceName = ""))
        },
        onRemoveOutputProfile = { routeId, profileId ->
            onChange(AudiophileAudioReducer.removeOutputProfile(state, routeId, profileId))
        },
        onRestoreRouteDefaults = { routeId ->
            onChange(AudiophileAudioReducer.resetOutputRoute(state, routeId))
        },
        onRestoreProfileDefaults = { routeId, profileId ->
            onChange(AudiophileAudioReducer.resetOutputProfile(state, routeId, profileId))
        },
        onRestoreAllOutputs = {
            onChange(AudiophileAudioReducer.resetSection(state, AudiophileSettingsSection.OUTPUTS))
        },
    )
}

private fun advancedTweaksCallbacks(
    state: AudiophileAudioState,
    onChange: (AudiophileAudioState) -> Unit,
    onResetEqualizerPresets: () -> Unit,
    onResetReverbPresets: () -> Unit,
): AdvancedTweaksCallbacks {
    fun update(update: (AdvancedTweaksState) -> AdvancedTweaksState) {
        onChange(AudiophileAudioReducer.updateAdvancedTweaks(state, update))
    }
    return AdvancedTweaksCallbacks(
        onReferenceModeEnabledChange = { value -> update { it.copy(referenceModeEnabled = value) } },
        onReferenceModeChange = { value -> update { it.copy(referenceMode = value) } },
        onUsbVolumeLockEnabledChange = { value -> update { it.copy(usbVolumeLockEnabled = value) } },
        onUsbSoftwareVolumeEnabledChange = { value ->
            update { it.copy(usbSoftwareVolumeEnabled = value) }
        },
        onUsbGainCompensationEnabledChange = { value ->
            update { it.copy(usbGainCompensationEnabled = value) }
        },
        onUsbGainCompensationDbChange = { value -> update { it.copy(usbGainCompensationDb = value) } },
        onUsbAsyncFeedbackModeChange = { value -> update { it.copy(usbAsyncFeedbackMode = value) } },
        onUsbRateSwitchSequenceChange = { value -> update { it.copy(usbRateSwitchSequence = value) } },
        onUsbPllSettleMsChange = { value -> update { it.copy(usbPllSettleMs = value) } },
        onDsdPackingModeChange = { value -> update { it.copy(dsdPackingMode = value) } },
        onVolumeLevelsChange = { value -> update { it.copy(volumeLevels = value) } },
        onVolumeStepsChange = { value -> update { it.copy(volumeSteps = value) } },
        onMusicFxEnabledChange = { value -> update { it.copy(musicFxEnabled = value) } },
        onPauseOnVolumeChange = { value -> update { it.copy(pauseOnVolume = value) } },
        onForceSpeakerOffChange = { value -> update { it.copy(forceSpeakerOff = value) } },
        onForceAudioOnFocusChange = { value -> update { it.copy(forceAudioOnFocusChange = value) } },
        onEmulatedMediaStreamChange = { value -> update { it.copy(emulatedMediaStream = value) } },
        onAudioThreadPriorityChange = { value -> update { it.copy(audioThreadPriority = value) } },
        onResetEqualizerPresets = onResetEqualizerPresets,
        onResetReverbPresets = onResetReverbPresets,
        onRestoreDefaults = {
            onChange(AudiophileAudioReducer.resetSection(state, AudiophileSettingsSection.ADVANCED_TWEAKS))
        },
    )
}
