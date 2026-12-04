package com.music.bitchord.ui.audiophile

import com.music.bitchord.playback.audio.drivers.OutputDriver

/**
 * Maps the single canonical output driver to its derived route presentation.
 *
 * Chromecast is deliberately absent from the driver mapping: it is an independent Cast route,
 * not another local output backend. USB_SYSTEM_BIT_PERFECT shares the USB route family in the
 * hierarchy, but remains a distinct scalar value so the UI can report the actual Android system
 * path instead of claiming that the userspace USB-exclusive driver is active.
 */
object AudiophileOutputRouting {
    fun driverFor(routeId: AudioOutputRouteId): OutputDriver? = when (routeId) {
        AudioOutputRouteId.OPEN_SL_ES -> OutputDriver.OPENSL_ES
        AudioOutputRouteId.HI_RES -> OutputDriver.HI_RES
        AudioOutputRouteId.AAUDIO -> OutputDriver.AAUDIO
        AudioOutputRouteId.USB_EXCLUSIVE -> OutputDriver.USB_EXCLUSIVE
        AudioOutputRouteId.AUDIO_TRACK -> OutputDriver.AUDIO_TRACK
        AudioOutputRouteId.CHROMECAST -> null
    }

    fun routeFor(driver: OutputDriver): AudioOutputRouteId = when (driver) {
        OutputDriver.OPENSL_ES -> AudioOutputRouteId.OPEN_SL_ES
        OutputDriver.HI_RES -> AudioOutputRouteId.HI_RES
        OutputDriver.AAUDIO -> AudioOutputRouteId.AAUDIO
        OutputDriver.USB_EXCLUSIVE,
        OutputDriver.USB_SYSTEM_BIT_PERFECT,
        -> AudioOutputRouteId.USB_EXCLUSIVE
        OutputDriver.AUDIO_TRACK -> AudioOutputRouteId.AUDIO_TRACK
    }

    /**
     * Rebuilds all local route flags from [driver], including after a cancelled policy request.
     * Runtime ACTIVE markers on routes which are no longer selected are retired; independent
     * device configuration and the separate Cast route are left intact.
     */
    /**
     * Fills the live availability the Outputs screens show on open.
     *
     * Every route and profile gets a measured status: ACTIVE for the reported
     * device, AVAILABLE for routes/devices that are supported but not the
     * reported sink. UNKNOWN is retired — the device-confirmed defect was rows
     * reading "Status unknown" until a track happened to start.
     */
    fun applyRuntimeOutputs(
        state: AudiophileAudioState,
        activeKind: OutputDeviceKind?,
        deviceName: String,
        actualRateHz: Int?,
        actualFormat: OutputSampleFormat?,
        connectedKinds: Set<OutputDeviceKind> = emptySet(),
    ): AudiophileAudioState {
        val reconciled = reconcile(state)
        val selectedRouteId = routeFor(reconciled.outputDriver)
        val reportedName = deviceName.ifBlank { "system default" }
        // The live route can be speaker even when the saved driver is a
        // disconnected USB selection. Point Active at the route that actually
        // owns the reported device, not merely at the saved preference.
        val activeRouteId = when (activeKind) {
            OutputDeviceKind.USB_DAC -> AudioOutputRouteId.USB_EXCLUSIVE
            OutputDeviceKind.CHROMECAST -> AudioOutputRouteId.CHROMECAST
            null -> null
            // Every local device row is rendered from the AUDIO_TRACK route,
            // whichever local driver is selected. Marking a driver-specific
            // route (AAudio, OpenSL ES, Hi-Res) active left the visible Speaker
            // row reading Available while sound was plainly coming out of it.
            else -> AudioOutputRouteId.AUDIO_TRACK
        }
        return reconciled.copy(
            outputs = reconciled.outputs.map { route ->
                val selected = route.id == selectedRouteId
                val activeRoute = route.id == activeRouteId
                val connected = route.profiles.any { it.kind in connectedKinds }
                val hasConnectionInfo = connectedKinds.isNotEmpty()
                val namedMatch = if (activeRoute) {
                    route.profiles.firstOrNull {
                        it.kind == OutputDeviceKind.NAMED && it.name == deviceName
                    }
                } else {
                    null
                }
                route.copy(
                    runtimeDeviceName = if (activeRoute) reportedName else "",
                    status = when {
                        route.id == AudioOutputRouteId.CHROMECAST && route.enabled ->
                            OutputConnectionStatus.CONNECTED
                        activeRoute && (!hasConnectionInfo || connected) -> OutputConnectionStatus.ACTIVE
                        selected && !connected && hasConnectionInfo -> OutputConnectionStatus.DISCONNECTED
                        !hasConnectionInfo -> OutputConnectionStatus.AVAILABLE
                        connected -> OutputConnectionStatus.AVAILABLE
                        else -> OutputConnectionStatus.DISCONNECTED
                    },
                    statusDetail = if (activeRoute && route.id != AudioOutputRouteId.CHROMECAST) {
                        "Active device: $reportedName"
                    } else {
                        ""
                    },
                    profiles = route.profiles.map { profile ->
                        val active = if (activeRoute) {
                            if (namedMatch != null) {
                                profile.id == namedMatch.id
                            } else {
                                profile.kind == activeKind
                            }
                        } else {
                            false
                        }
                        when {
                            active -> profile.copy(
                                connectionStatus = OutputConnectionStatus.ACTIVE,
                                statusDetail = runtimeRateDetail(profile.sampleRateHz, actualRateHz),
                                actualSampleRateHz = actualRateHz,
                                actualSampleFormat = actualFormat,
                            )
                            selected -> profile.copy(
                                connectionStatus = if (!hasConnectionInfo || profile.kind in connectedKinds) {
                                    OutputConnectionStatus.AVAILABLE
                                } else {
                                    OutputConnectionStatus.DISCONNECTED
                                },
                                statusDetail = if (profile.kind in connectedKinds) {
                                    "Connected; active device is $reportedName"
                                } else {
                                    ""
                                },
                                actualSampleRateHz = null,
                                actualSampleFormat = null,
                            )
                            else -> profile.copy(
                                connectionStatus = if (!hasConnectionInfo || profile.kind in connectedKinds) {
                                    OutputConnectionStatus.AVAILABLE
                                } else {
                                    OutputConnectionStatus.DISCONNECTED
                                },
                                statusDetail = "",
                                actualSampleRateHz = null,
                                actualSampleFormat = null,
                            )
                        }
                    },
                )
            },
        )
    }

    private fun runtimeRateDetail(requestedRateHz: Int, actualRateHz: Int?): String =
        if (actualRateHz != null && requestedRateHz != actualRateHz) {
            "Requested $requestedRateHz Hz; actual stream $actualRateHz Hz. No rate conversion is claimed."
        } else if (actualRateHz != null) {
            "Actual output stream reported by the active driver"
        } else {
            "Active device; stream rate not reported"
        }

    fun reconcile(
        state: AudiophileAudioState,
        driver: OutputDriver = state.outputDriver,
    ): AudiophileAudioState {
        val selectedRouteId = routeFor(driver)
        val selectionChanged = routeFor(state.outputDriver) != selectedRouteId
        return state.copy(
            outputDriver = driver,
            outputs = state.outputs.map { route ->
                if (route.id == AudioOutputRouteId.CHROMECAST) return@map route
                val selected = route.id == selectedRouteId
                val wasActive = route.status == OutputConnectionStatus.ACTIVE
                route.copy(
                    enabled = selected,
                    status = when {
                        selected && route.available -> OutputConnectionStatus.ACTIVE
                        selected -> OutputConnectionStatus.UNSUPPORTED
                        wasActive && route.available -> OutputConnectionStatus.AVAILABLE
                        wasActive -> OutputConnectionStatus.UNSUPPORTED
                        else -> route.status
                    },
                    statusDetail = if (!selected && wasActive) "" else route.statusDetail,
                    profiles = route.profiles.map { profile ->
                        val retireActive = profile.connectionStatus == OutputConnectionStatus.ACTIVE &&
                            (!selected || selectionChanged)
                        if (!retireActive) {
                            profile
                        } else {
                            profile.copy(
                                connectionStatus = OutputConnectionStatus.AVAILABLE,
                                statusDetail = "",
                                actualSampleRateHz = null,
                                actualSampleFormat = null,
                            )
                        }
                    },
                )
            },
        )
    }
}
