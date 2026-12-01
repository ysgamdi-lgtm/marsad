/*
 * Copyright (c) 2026 Penterakt LLC.
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */

package com.google.android.stardroid.telescope

import android.app.Application
import android.content.Context
import com.google.android.stardroid.location.LocationController
import com.google.android.stardroid.location.LocationState
import com.google.android.stardroid.telescope.TargetNotReachableException.Reason
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.concurrent.Executors
import javax.inject.Inject
import javax.inject.Singleton

enum class Connection { DISCONNECTED, CONNECTING, CONNECTED }

enum class MountActivity { IDLE, SLEWING, TRACKING, MANUAL }

/** One-shot notices; the UI shows each once, then calls [TelescopeController.consumeMessage]. */
enum class TelescopeMessage {
    CONNECT_FAILED,
    CONNECTION_LOST,
    BELOW_HORIZON,
    NEAR_ZENITH,
    NOT_ALIGNED,
    STARS_TOO_CLOSE,
    SLEW_FAILED,
    STAR_ADDED,
    ALIGNMENT_COMPLETE,
    ARRIVED,
    NO_SAVED_ALIGNMENT,
    ALIGNMENT_RESTORED,
}

data class TelescopeState(
    val connection: Connection = Connection.DISCONNECTED,
    val host: String = WifiAuxTransport.DEFAULT_HOST,
    val port: Int = WifiAuxTransport.DEFAULT_PORT,
    val firmware: String? = null,
    val alignedStars: List<String> = emptyList(),
    val aligned: Boolean = false,
    val rmsArcmin: Double? = null,
    /** The star being centred during alignment, if any. */
    val aligningStar: AlignmentStar? = null,
    val activity: MountActivity = MountActivity.IDLE,
    val targetName: String? = null,
    val pointing: Equatorial? = null,
    val pointingAltAz: AltAz? = null,
    val latitudeDeg: Double = 0.0,
    val longitudeDeg: Double = 0.0,
    val locationKnown: Boolean = false,
    val slewRate: Int = 6,
    val reverseAzimuth: Boolean = false,
    val reverseAltitude: Boolean = false,
    val hasSavedAlignment: Boolean = false,
    val message: TelescopeMessage? = null,
)

/**
 * The app's one telescope connection. Every mount operation runs on a single background thread,
 * which is also what keeps AUX requests strictly one at a time.
 */
@Singleton
class TelescopeController
    @Inject
    constructor(
        private val application: Application,
        private val locationController: LocationController,
    ) {
        private val dispatcher =
            Executors
                .newSingleThreadExecutor { Thread(it, "telescope").apply { isDaemon = true } }
                .asCoroutineDispatcher()
        private val scope = CoroutineScope(SupervisorJob() + dispatcher)
        private val prefs = application.getSharedPreferences("telescope", Context.MODE_PRIVATE)

        private val _state =
            MutableStateFlow(
                TelescopeState(
                    host = prefs.getString(KEY_HOST, null) ?: WifiAuxTransport.DEFAULT_HOST,
                    port = prefs.getInt(KEY_PORT, WifiAuxTransport.DEFAULT_PORT),
                    slewRate = prefs.getInt(KEY_RATE, 6),
                    reverseAzimuth = prefs.getBoolean(KEY_REV_AZ, false),
                    reverseAltitude = prefs.getBoolean(KEY_REV_ALT, false),
                    hasSavedAlignment = prefs.contains(KEY_ALIGNMENT),
                ),
            )
        val state: StateFlow<TelescopeState> = _state.asStateFlow()

        private var session: TelescopeSession? = null
        private var pollJob: Job? = null
        private var trackTarget: Equatorial? = null

        @Volatile private var cancelSlew = false

        fun consumeMessage() = _state.update { it.copy(message = null) }

        private fun post(message: TelescopeMessage) = _state.update { it.copy(message = message) }

        fun setHost(
            host: String,
            port: Int,
        ) {
            prefs.edit().putString(KEY_HOST, host).putInt(KEY_PORT, port).apply()
            _state.update { it.copy(host = host, port = port) }
        }

        fun setSlewRate(rate: Int) {
            prefs.edit().putInt(KEY_RATE, rate).apply()
            _state.update { it.copy(slewRate = rate.coerceIn(1, 9)) }
        }

        fun setReversed(
            azimuth: Boolean,
            altitude: Boolean,
        ) {
            prefs.edit().putBoolean(KEY_REV_AZ, azimuth).putBoolean(KEY_REV_ALT, altitude).apply()
            _state.update { it.copy(reverseAzimuth = azimuth, reverseAltitude = altitude) }
        }

        fun connect() {
            if (_state.value.connection != Connection.DISCONNECTED) return
            _state.update { it.copy(connection = Connection.CONNECTING) }
            scope.launch {
                val s = state.value
                var opened: TelescopeSession? = null
                try {
                    val transport = WifiAuxTransport.open(application, s.host, s.port)
                    val newSession =
                        TelescopeSession(
                            AuxMount(transport, clockMs = System::currentTimeMillis),
                            clockMs = System::currentTimeMillis,
                            sleepMs = { Thread.sleep(it) },
                        )
                    opened = newSession
                    newSession.site = currentSite()
                    val firmware = newSession.firmware()
                    session = newSession
                    _state.update {
                        it
                            .copy(connection = Connection.CONNECTED, firmware = firmware)
                            .withAlignment(newSession)
                    }
                    startPolling()
                } catch (_: Exception) {
                    opened?.close()
                    session = null
                    _state.update { it.copy(connection = Connection.DISCONNECTED) }
                    post(TelescopeMessage.CONNECT_FAILED)
                }
            }
        }

        fun disconnect() {
            cancelSlew = true
            pollJob?.cancel()
            scope.launch {
                session?.close()
                session = null
                trackTarget = null
                _state.update {
                    it.copy(
                        connection = Connection.DISCONNECTED,
                        activity = MountActivity.IDLE,
                        targetName = null,
                        aligningStar = null,
                        pointing = null,
                        pointingAltAz = null,
                    )
                }
            }
        }

        /** Alignment stars well placed right now, brightest first. */
        fun visibleAlignmentStars(): List<Pair<AlignmentStar, AltAz>> =
            AlignmentStars
                .visible(System.currentTimeMillis(), currentSite())
                .filter { (star, _) -> star.nameEn !in state.value.alignedStars }

        /**
         * Starts aligning on [star]: slews roughly to it when a model exists already, and tracks it
         * while the user centres it with the hand control.
         */
        fun beginAlignment(star: AlignmentStar) {
            _state.update { it.copy(aligningStar = star, targetName = star.nameAr) }
            val s = session ?: return
            if (s.model == MountModel.Unaligned) return
            slewAndTrack(star.nameAr, star.position, requireAlignment = false)
        }

        fun cancelAlignment() {
            cancelSlew = true
            _state.update { it.copy(aligningStar = null, targetName = null) }
        }

        /** The user has centred the alignment star in the eyepiece. */
        fun confirmAlignmentStar() {
            val star = state.value.aligningStar ?: return
            onMount { s ->
                try {
                    s.addAlignmentStar(star.nameEn, star.position)
                    saveAlignment(s)
                    // The model now runs through this star exactly, so hold it with no nudge.
                    s.holdCurrentOffset(star.position)
                    trackTarget = star.position
                    val message =
                        if (s.isAligned) {
                            TelescopeMessage.ALIGNMENT_COMPLETE
                        } else {
                            TelescopeMessage.STAR_ADDED
                        }
                    _state.update {
                        it
                            .copy(aligningStar = null, activity = MountActivity.TRACKING)
                            .withAlignment(s)
                    }
                    post(message)
                } catch (_: IllegalArgumentException) {
                    _state.update { it.copy(aligningStar = null) }
                    post(TelescopeMessage.STARS_TOO_CLOSE)
                }
            }
        }

        fun clearAlignment() =
            onMount { s ->
                s.clearAlignment()
                stopTrackingLocked(s)
                _state.update { it.copy(message = null).withAlignment(s) }
            }

        fun restoreAlignment() =
            onMount { s ->
                val saved = loadAlignment()
                if (saved.isEmpty()) {
                    _state.update { it.copy(message = TelescopeMessage.NO_SAVED_ALIGNMENT) }
                } else {
                    s.restoreAlignment(saved)
                    _state.update { it.withAlignment(s) }
                    post(TelescopeMessage.ALIGNMENT_RESTORED)
                }
            }

        /** The info card's GoTo: any catalogue object, J2000 degrees. */
        fun goTo(
            name: String,
            raDeg: Double,
            decDeg: Double,
        ) = slewAndTrack(name, Equatorial(raDeg, decDeg), requireAlignment = true)

        private fun slewAndTrack(
            name: String,
            target: Equatorial,
            requireAlignment: Boolean,
        ) {
            cancelSlew = false
            _state.update { it.copy(activity = MountActivity.SLEWING, targetName = name) }
            onMount { s ->
                trackTarget = null
                try {
                    s.site = currentSite()
                    s.goTo(target, requireAlignment) { cancelSlew }
                    trackTarget = target
                    _state.update { it.copy(activity = MountActivity.TRACKING) }
                    post(TelescopeMessage.ARRIVED)
                } catch (e: TargetNotReachableException) {
                    val message =
                        when (e.reason) {
                            Reason.BELOW_HORIZON -> TelescopeMessage.BELOW_HORIZON
                            Reason.TOO_CLOSE_TO_ZENITH -> TelescopeMessage.NEAR_ZENITH
                            Reason.NOT_ALIGNED -> TelescopeMessage.NOT_ALIGNED
                        }
                    _state.update { it.copy(activity = MountActivity.IDLE, targetName = null) }
                    post(message)
                } catch (_: CancelledException) {
                    _state.update { it.copy(activity = MountActivity.IDLE, targetName = null) }
                } catch (_: AuxTimeoutException) {
                    _state.update { it.copy(activity = MountActivity.IDLE) }
                    post(TelescopeMessage.SLEW_FAILED)
                }
            }
        }

        /** Hand control: [dAz]/[dAlt] are -1, 0 or 1; all zero stops. */
        fun move(
            dAz: Int,
            dAlt: Int,
        ) {
            val st = state.value
            val rate = st.slewRate
            val az = dAz * rate * (if (st.reverseAzimuth) -1 else 1)
            val alt = dAlt * rate * (if (st.reverseAltitude) -1 else 1)
            if (dAz == 0 && dAlt == 0) {
                onMount { s ->
                    s.move(0, 0)
                    val target =
                        trackTarget
                            ?: state.value.aligningStar
                                ?.takeIf { s.model != MountModel.Unaligned }
                                ?.position
                                ?.also { trackTarget = it }
                    if (target != null) {
                        // Keep following the object from wherever the user left it.
                        s.holdCurrentOffset(target)
                        _state.update { it.copy(activity = MountActivity.TRACKING) }
                    } else {
                        _state.update { it.copy(activity = MountActivity.IDLE) }
                    }
                }
            } else {
                cancelSlew = true
                _state.update { it.copy(activity = MountActivity.MANUAL) }
                onMount { s ->
                    s.stopTracking()
                    s.move(az, alt)
                }
            }
        }

        /** Stops everything: slews, tracking and hand control. */
        fun stop() {
            cancelSlew = true
            onMount { s ->
                s.abort()
                trackTarget = null
                _state.update { it.copy(activity = MountActivity.IDLE, targetName = null) }
            }
        }

        private fun stopTrackingLocked(s: TelescopeSession) {
            trackTarget = null
            runCatching { s.stopTracking() }
            _state.update { it.copy(activity = MountActivity.IDLE, targetName = null) }
        }

        private fun startPolling() {
            pollJob?.cancel()
            pollJob =
                scope.launch {
                    var failures = 0
                    while (isActive) {
                        val s = session ?: break
                        try {
                            s.site = currentSite()
                            val target = trackTarget
                            if (target != null && state.value.activity == MountActivity.TRACKING) {
                                s.trackStep(target)
                            }
                            val pointing = s.pointing()
                            val altAz =
                                s.model
                                    .takeIf { it != MountModel.Unaligned }
                                    ?.encoderToSky(s.encoder())
                            _state.update {
                                it.copy(pointing = pointing, pointingAltAz = altAz).withSite()
                            }
                            failures = 0
                        } catch (_: Exception) {
                            if (++failures >= MAX_FAILURES) {
                                s.close()
                                session = null
                                trackTarget = null
                                _state.update {
                                    it.copy(
                                        connection = Connection.DISCONNECTED,
                                        activity = MountActivity.IDLE,
                                        message = TelescopeMessage.CONNECTION_LOST,
                                    )
                                }
                                break
                            }
                        }
                        delay(POLL_MS)
                    }
                }
        }

        /** Runs [block] on the telescope thread if connected; I/O errors end up as messages. */
        private fun onMount(block: (TelescopeSession) -> Unit) {
            scope.launch {
                val s = session ?: return@launch
                try {
                    block(s)
                } catch (_: AuxTimeoutException) {
                    _state.update { it.copy(message = TelescopeMessage.SLEW_FAILED) }
                } catch (_: java.io.IOException) {
                    _state.update { it.copy(message = TelescopeMessage.CONNECTION_LOST) }
                } catch (_: Exception) {
                    // Never let a mount hiccup take the app down.
                    _state.update { it.copy(activity = MountActivity.IDLE) }
                    post(TelescopeMessage.SLEW_FAILED)
                }
            }
        }

        private fun currentSite(): Site {
            val loc = locationController.locations.value
            return Site(loc.latitudeDeg, loc.longitudeDeg)
        }

        private fun TelescopeState.withSite(): TelescopeState {
            val loc = locationController.locations.value
            return copy(
                latitudeDeg = loc.latitudeDeg,
                longitudeDeg = loc.longitudeDeg,
                locationKnown = locationController.state.value is LocationState.Confirmed,
            )
        }

        private fun TelescopeState.withAlignment(s: TelescopeSession) =
            copy(
                alignedStars = s.alignmentPoints.map { it.name },
                aligned = s.isAligned,
                rmsArcmin = s.model.rmsArcmin,
                hasSavedAlignment = prefs.contains(KEY_ALIGNMENT),
            ).withSite()

        private fun saveAlignment(s: TelescopeSession) {
            val encoded =
                s.alignmentPoints.joinToString(";") { p ->
                    listOf(p.name, p.sky.azDeg, p.sky.altDeg, p.encoder.azDeg, p.encoder.altDeg)
                        .joinToString("|")
                }
            prefs.edit().putString(KEY_ALIGNMENT, encoded).apply()
        }

        private fun loadAlignment(): List<AlignmentPoint> =
            prefs.getString(KEY_ALIGNMENT, null).orEmpty().split(';').mapNotNull { entry ->
                val f = entry.split('|')
                if (f.size != 5) return@mapNotNull null
                val n = f.drop(1).map { it.toDoubleOrNull() ?: return@mapNotNull null }
                AlignmentPoint(f[0], AltAz(n[0], n[1]), AltAz(n[2], n[3]))
            }

        private companion object {
            const val KEY_HOST = "host"
            const val KEY_PORT = "port"
            const val KEY_RATE = "slew_rate"
            const val KEY_REV_AZ = "reverse_az"
            const val KEY_REV_ALT = "reverse_alt"
            const val KEY_ALIGNMENT = "alignment"
            const val POLL_MS = 1000L
            const val MAX_FAILURES = 3
        }
    }
