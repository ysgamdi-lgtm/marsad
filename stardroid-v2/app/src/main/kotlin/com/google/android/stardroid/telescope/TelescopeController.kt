/*
 * Copyright (c) 2026 YSGAMDI@ (Marsad).
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */

package com.google.android.stardroid.telescope

import android.app.Application
import android.content.Context
import android.os.SystemClock
import android.util.Log
import com.google.android.stardroid.location.LocationController
import com.google.android.stardroid.location.LocationState
import com.google.android.stardroid.telescope.TargetNotReachableException.Reason
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.IOException
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger
import javax.inject.Inject
import javax.inject.Singleton

/** [RECONNECTING] is a dropped link being restored; alignment and target are kept meanwhile. */
enum class Connection { DISCONNECTED, CONNECTING, CONNECTED, RECONNECTING }

enum class MountActivity { IDLE, SLEWING, TRACKING, MANUAL }

/** What the app knows of where the telescope stands. */
enum class SiteStatus { KNOWN, LOCATING, UNKNOWN }

/** One-shot notices; the UI shows each once, then calls [TelescopeController.consumeMessage]. */
enum class TelescopeMessage {
    CONNECT_FAILED,
    CONNECTION_LOST,
    RECONNECTED,
    POWER_LOST,
    BELOW_HORIZON,
    NEAR_ZENITH,
    NOT_ALIGNED,
    CENTRE_THEN_TRACK,
    SUN_REFUSED,
    STARS_TOO_CLOSE,
    SLEW_FAILED,
    STAR_ADDED,
    ALIGNMENT_COMPLETE,
    ARRIVED,
    TRACKING_ON,
    TRACKING_OFF,
    NO_SAVED_ALIGNMENT,
    ALIGNMENT_RESTORED,
}

data class TelescopeState(
    val connection: Connection = Connection.DISCONNECTED,
    val host: String = WifiAuxTransport.DEFAULT_HOST,
    val port: Int = WifiAuxTransport.DEFAULT_PORT,
    val firmware: String? = null,
    /** The last battery reading of this connection, if any. */
    val battery: BatteryStatus? = null,
    /** The mount was asked about its battery and keeps not answering: it may not have one. */
    val batterySilent: Boolean = false,
    val alignedStars: List<String> = emptyList(),
    val aligned: Boolean = false,
    val rmsArcmin: Double? = null,
    /** The star being centred during alignment, if any. */
    val aligningStar: AlignmentStar? = null,
    val activity: MountActivity = MountActivity.IDLE,
    /** What the telescope is on, going to, or being centred on by hand. */
    val target: TelescopeTarget? = null,
    val pointing: Equatorial? = null,
    val pointingAltAz: AltAz? = null,
    val latitudeDeg: Double = 0.0,
    val longitudeDeg: Double = 0.0,
    val siteStatus: SiteStatus = SiteStatus.LOCATING,
    val slewRate: Int = 6,
    val reverseAzimuth: Boolean = false,
    val reverseAltitude: Boolean = false,
    val hasSavedAlignment: Boolean = false,
    val message: TelescopeMessage? = null,
)

/**
 * The app's one telescope connection. Every mount operation runs on a single background thread,
 * which is also what keeps AUX requests strictly one at a time.
 *
 * The connection is meant to outlast the WiFi: whenever the mount stops answering, the link is
 * reopened in the background and work carries on where it was, until the user disconnects.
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
        private val network = TelescopeNetwork(application)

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

        // Touched only on the telescope thread.
        private var session: TelescopeSession? = null
        private var trackTarget: SkyTarget? = null
        private var lastEncoder: AltAz? = null

        /** Connecting, then polling, then reconnecting…: whichever keeps the link alive now. */
        private var linkJob: Job? = null

        /** Bumped to cancel the slew under way: each one runs only while its own number stands. */
        private val slewToken = AtomicInteger()

        init {
            // Followed from the start, not only once connected: the location is known long before.
            scope.launch {
                combine(locationController.state, locationController.locations, ::Pair)
                    .collect { (locationState, place) ->
                        val status =
                            when {
                                locationState is LocationState.Confirmed -> SiteStatus.KNOWN
                                // The last confirmed place, reloaded at startup. On the telescope's
                                // WiFi there is no internet to get a fresh fix from.
                                place != LocationController.DEFAULT_LOCATION -> SiteStatus.KNOWN
                                locationState is LocationState.Acquiring -> SiteStatus.LOCATING
                                else -> SiteStatus.UNKNOWN
                            }
                        _state.update {
                            it.copy(
                                siteStatus = status,
                                latitudeDeg = place.latitudeDeg,
                                longitudeDeg = place.longitudeDeg,
                            )
                        }
                    }
            }
        }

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
            network.hold()
            TelescopeService.start(application)
            linkJob =
                scope.launch {
                    val opened = open()
                    if (opened == null) {
                        hangUp(TelescopeMessage.CONNECT_FAILED)
                        return@launch
                    }
                    session = opened
                    _state.update {
                        it.copy(connection = Connection.CONNECTED).withAlignment(opened)
                    }
                    poll()
                }
        }

        fun disconnect() {
            slewToken.incrementAndGet()
            linkJob?.cancel()
            scope.launch {
                session?.close()
                hangUp(null)
            }
        }

        /** Opens a session and checks the mount answers; `null` if it can't be reached. */
        private suspend fun open(): TelescopeSession? {
            var opened: TelescopeSession? = null
            try {
                val s = state.value
                val transport =
                    WifiAuxTransport.open(network.await(NETWORK_WAIT_MS), s.host, s.port)
                val fresh =
                    TelescopeSession(
                        AuxMount(transport, clockMs = System::currentTimeMillis),
                        clockMs = System::currentTimeMillis,
                        sleepMs = { Thread.sleep(it) },
                    )
                opened = fresh
                fresh.site = currentSite()
                val firmware = fresh.firmware()
                // Opening blocks, so a Disconnect may have come in meanwhile.
                currentCoroutineContext().ensureActive()
                _state.update { it.copy(firmware = firmware) }
                return fresh
            } catch (e: CancellationException) {
                opened?.closeLink()
                throw e
            } catch (e: IOException) {
                Log.i(TAG, "Telescope not reachable", e)
            } catch (e: AuxTimeoutException) {
                Log.i(TAG, "Telescope not answering", e)
            }
            opened?.closeLink()
            return null
        }

        private fun hangUp(message: TelescopeMessage?) {
            session = null
            trackTarget = null
            lastEncoder = null
            network.release()
            _state.update { it.disconnected().copy(message = message ?: it.message) }
        }

        private fun TelescopeState.disconnected() =
            copy(
                connection = Connection.DISCONNECTED,
                activity = MountActivity.IDLE,
                target = null,
                aligningStar = null,
                pointing = null,
                pointingAltAz = null,
                battery = null,
                batterySilent = false,
            )

        /**
         * The mount stopped answering. Its motors keep the last tracking rate, so the target stays
         * close while the link is restored.
         */
        private fun linkLost(
            dropped: TelescopeSession,
            cause: Exception,
        ) {
            if (session !== dropped) return
            Log.w(TAG, "Telescope link lost, reconnecting", cause)
            session = null
            dropped.closeLink()
            linkJob?.cancel()
            _state.update { it.copy(connection = Connection.RECONNECTING) }
            linkJob = scope.launch { reconnect(dropped) }
        }

        private suspend fun reconnect(dropped: TelescopeSession) {
            val giveUpAt = SystemClock.elapsedRealtime() + GIVE_UP_MS
            var pause = FIRST_RETRY_MS
            while (SystemClock.elapsedRealtime() < giveUpAt) {
                val fresh = open()
                if (fresh != null && resume(fresh, dropped)) {
                    poll()
                    return
                }
                delay(pause)
                pause = (pause * 2).coerceAtMost(MAX_RETRY_MS)
            }
            hangUp(TelescopeMessage.CONNECTION_LOST)
        }

        /** Picks up in [fresh] where [dropped] left off; false if the link failed again. */
        private fun resume(
            fresh: TelescopeSession,
            dropped: TelescopeSession,
        ): Boolean {
            try {
                // First of all: a hand move or slew cut off by the drop must not run on.
                fresh.move(0, 0)
                fresh.resumeFrom(dropped)
                val before = lastEncoder
                val lostPower =
                    before != null && TelescopeSession.lostPower(before, fresh.encoder())
                if (lostPower) {
                    fresh.clearAlignment()
                    trackTarget = null
                }
                session = fresh
                val interrupted = state.value
                val following = trackTarget
                if (following != null && interrupted.activity == MountActivity.MANUAL) {
                    fresh.holdCurrentOffset(following)
                }
                val message =
                    if (lostPower) TelescopeMessage.POWER_LOST else TelescopeMessage.RECONNECTED
                val activity =
                    if (trackTarget != null) MountActivity.TRACKING else MountActivity.IDLE
                _state.update {
                    it
                        .copy(
                            connection = Connection.CONNECTED,
                            activity = activity,
                            message = message,
                        ).withAlignment(fresh)
                }
                val target = interrupted.target
                if (interrupted.activity == MountActivity.SLEWING && target != null && !lostPower) {
                    slewAndTrack(target)
                }
                return true
            } catch (e: IOException) {
                Log.i(TAG, "Link failed again", e)
            } catch (e: AuxTimeoutException) {
                Log.i(TAG, "Link failed again", e)
            }
            fresh.closeLink()
            return false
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
            val target = star.asTarget()
            _state.update { it.copy(aligningStar = star, target = target) }
            if (state.value.alignedStars.isNotEmpty()) slewAndTrack(target)
        }

        fun cancelAlignment() {
            slewToken.incrementAndGet()
            _state.update { it.copy(aligningStar = null, target = null) }
        }

        /** The user has centred the alignment star in the eyepiece. */
        fun confirmAlignmentStar() {
            val star = state.value.aligningStar ?: return
            onMount { s ->
                try {
                    alignOn(s, star.nameEn, star.position)
                    _state.update {
                        it.copy(aligningStar = null, activity = MountActivity.TRACKING)
                    }
                    post(
                        if (s.isAligned) {
                            TelescopeMessage.ALIGNMENT_COMPLETE
                        } else {
                            TelescopeMessage.STAR_ADDED
                        },
                    )
                } catch (_: IllegalArgumentException) {
                    _state.update { it.copy(aligningStar = null) }
                    post(TelescopeMessage.STARS_TOO_CLOSE)
                }
            }
        }

        /** Takes [sky], centred right now, as an alignment point and starts following it. */
        private fun alignOn(
            s: TelescopeSession,
            name: String,
            sky: SkyTarget,
        ) {
            s.addAlignmentStar(name, sky)
            saveAlignment(s)
            // The model now runs through this point exactly, so hold it with no nudge.
            s.holdCurrentOffset(sky)
            trackTarget = sky
            _state.update { it.withAlignment(s) }
        }

        fun clearAlignment() =
            onMount { s ->
                s.clearAlignment()
                trackTarget = null
                s.stopTracking()
                _state.update {
                    it
                        .copy(activity = MountActivity.IDLE, target = null, message = null)
                        .withAlignment(s)
                }
            }

        fun restoreAlignment() =
            onMount { s ->
                val saved = loadAlignment()
                if (saved.isEmpty()) {
                    post(TelescopeMessage.NO_SAVED_ALIGNMENT)
                } else {
                    s.restoreAlignment(saved)
                    _state.update { it.withAlignment(s) }
                    post(TelescopeMessage.ALIGNMENT_RESTORED)
                }
            }

        /** The targets well above the horizon now, in list order: Moon and planets first. */
        fun visibleTargets(): List<Pair<TelescopeTarget, AltAz>> {
            val now = System.currentTimeMillis()
            val site = currentSite()
            return (SolarSystemTargets.all + ShowpieceTargets.deepSky + ShowpieceTargets.stars)
                .map { it to SkyMath.apparentAltAz(it.sky.positionAt(now, site), now, site) }
                .filter { (_, altAz) -> altAz.altDeg >= MIN_TARGET_ALTITUDE_DEG }
        }

        /** The info card's GoTo: any catalogue object, J2000 degrees. */
        fun goTo(
            id: String,
            name: String,
            raDeg: Double,
            decDeg: Double,
        ) = goTo(
            SolarSystemTargets.all.firstOrNull { it.id == id }
                ?: TelescopeTarget(id, name, name, TargetKind.STAR, Equatorial(raDeg, decDeg)),
        )

        /**
         * Sends the telescope to [target] and follows it. Before any alignment it can't know the
         * way: the target is then only chosen, for the user to centre by hand and press Track.
         */
        fun goTo(target: TelescopeTarget) {
            if (target.id == SolarSystemTargets.SUN_ID) {
                post(TelescopeMessage.SUN_REFUSED)
                return
            }
            if (state.value.connection != Connection.CONNECTED) return
            if (state.value.alignedStars.isEmpty()) {
                onMount { s ->
                    trackTarget = null
                    s.stopTracking()
                    _state.update { it.copy(activity = MountActivity.IDLE, target = target) }
                    post(TelescopeMessage.CENTRE_THEN_TRACK)
                }
            } else {
                slewAndTrack(target)
            }
        }

        private fun slewAndTrack(target: TelescopeTarget) {
            val token = slewToken.incrementAndGet()
            _state.update { it.copy(activity = MountActivity.SLEWING, target = target) }
            onMount { s ->
                trackTarget = null
                try {
                    s.site = currentSite()
                    s.goTo(target.sky, requireAlignment = false) {
                        slewToken.get() != token
                    }
                    trackTarget = target.sky
                    _state.update { it.copy(activity = MountActivity.TRACKING) }
                    post(TelescopeMessage.ARRIVED)
                } catch (e: TargetNotReachableException) {
                    _state.update { it.copy(activity = MountActivity.IDLE, target = null) }
                    post(
                        when (e.reason) {
                            Reason.BELOW_HORIZON -> TelescopeMessage.BELOW_HORIZON
                            Reason.TOO_CLOSE_TO_ZENITH -> TelescopeMessage.NEAR_ZENITH
                            Reason.NOT_ALIGNED -> TelescopeMessage.NOT_ALIGNED
                        },
                    )
                } catch (_: CancelledException) {
                    // An arrow press may already be moving the mount: leave its activity alone.
                    _state.update {
                        if (it.activity == MountActivity.SLEWING) {
                            it.copy(activity = MountActivity.IDLE)
                        } else {
                            it
                        }
                    }
                } catch (_: SlewTimeoutException) {
                    s.abort()
                    _state.update { it.copy(activity = MountActivity.IDLE) }
                    post(TelescopeMessage.SLEW_FAILED)
                }
            }
        }

        /** The Track button: follow what is centred now, for as long as it takes; or stop. */
        fun toggleTracking() =
            onMount { s ->
                if (trackTarget != null) {
                    trackTarget = null
                    s.stopTracking()
                    _state.update { it.copy(activity = MountActivity.IDLE) }
                    post(TelescopeMessage.TRACKING_OFF)
                    return@onMount
                }
                val chosen = state.value.target
                if (s.model == MountModel.Unaligned) {
                    if (chosen == null) {
                        post(TelescopeMessage.NOT_ALIGNED)
                        return@onMount
                    }
                    // The user has centred it, which is all a first alignment point is.
                    alignOn(s, chosen.nameEn, chosen.sky)
                } else {
                    val offset = chosen?.let { s.offsetFrom(it.sky) }
                    val sky =
                        if (chosen != null && offset != null && offset < SAME_TARGET_DEG) {
                            chosen.sky
                        } else {
                            // Moved on by hand to something else: follow that spot of the sky.
                            _state.update { it.copy(target = null) }
                            s.pointing() ?: return@onMount
                        }
                    s.holdCurrentOffset(sky)
                    trackTarget = sky
                }
                _state.update { it.copy(activity = MountActivity.TRACKING) }
                post(TelescopeMessage.TRACKING_ON)
            }

        /**
         * Hand control: [dAz]/[dAlt] are -1, 0 or 1; all zero stops, and resumes any tracking from
         * wherever the user left the target.
         */
        fun move(
            dAz: Int,
            dAlt: Int,
        ) {
            val st = state.value
            if (st.connection != Connection.CONNECTED) return
            val az = dAz * st.slewRate * (if (st.reverseAzimuth) -1 else 1)
            val alt = dAlt * st.slewRate * (if (st.reverseAltitude) -1 else 1)
            if (dAz == 0 && dAlt == 0) {
                onMount { s ->
                    s.move(0, 0)
                    if (trackTarget == null && s.model != MountModel.Unaligned) {
                        trackTarget = state.value.aligningStar?.position
                    }
                    val target = trackTarget
                    if (target != null) s.holdCurrentOffset(target)
                    _state.update {
                        it.copy(
                            activity =
                                if (target != null) MountActivity.TRACKING else MountActivity.IDLE,
                        )
                    }
                }
            } else {
                slewToken.incrementAndGet()
                _state.update { it.copy(activity = MountActivity.MANUAL) }
                onMount { s ->
                    // Fine-centring right after a GoTo keeps following what it was sent to.
                    if (st.activity == MountActivity.TRACKING) s.stopTracking()
                    s.move(az, alt)
                }
            }
        }

        /** Stops everything: slews, tracking and hand control. */
        fun stop() {
            slewToken.incrementAndGet()
            onMount { s ->
                trackTarget = null
                s.abort()
                _state.update { it.copy(activity = MountActivity.IDLE) }
            }
        }

        /** Follows the target and refreshes the display once a second, while the link lasts. */
        private suspend fun poll() {
            var nextBatteryAt = 0L
            var batteryMisses = 0
            while (true) {
                val s = session ?: return
                try {
                    s.site = currentSite()
                    val target = trackTarget
                    if (target != null && state.value.activity == MountActivity.TRACKING) {
                        s.trackStep(target)
                    }
                    val encoder = s.encoder()
                    lastEncoder = encoder
                    val altAz =
                        s.model.takeIf { it != MountModel.Unaligned }?.encoderToSky(encoder)
                    val pointing =
                        altAz?.let {
                            SkyMath.j2000FromApparent(it, System.currentTimeMillis(), s.site)
                        }
                    _state.update { it.copy(pointing = pointing, pointingAltAz = altAz) }
                    if (SystemClock.elapsedRealtime() >= nextBatteryAt) {
                        val battery = s.battery()
                        batteryMisses = if (battery == null) batteryMisses + 1 else 0
                        val silent = batteryMisses >= BATTERY_MAX_MISSES
                        _state.update {
                            it.copy(
                                // One lost reply is no reason to drop a reading minutes old.
                                battery = battery ?: it.battery.takeUnless { silent },
                                batterySilent = silent,
                            )
                        }
                        val wait =
                            if (battery == null && !silent) BATTERY_RETRY_MS else BATTERY_POLL_MS
                        nextBatteryAt = SystemClock.elapsedRealtime() + wait
                    }
                } catch (e: IOException) {
                    linkLost(s, e)
                } catch (e: AuxTimeoutException) {
                    linkLost(s, e)
                }
                delay(POLL_MS)
            }
        }

        /** Runs [block] on the telescope thread if connected; a dead link starts reconnecting. */
        private fun onMount(block: (TelescopeSession) -> Unit) {
            scope.launch {
                val s = session ?: return@launch
                try {
                    block(s)
                } catch (e: IOException) {
                    linkLost(s, e)
                } catch (e: AuxTimeoutException) {
                    linkLost(s, e)
                }
            }
        }

        private fun currentSite(): Site {
            val loc = locationController.locations.value
            return Site(loc.latitudeDeg, loc.longitudeDeg)
        }

        private fun TelescopeState.withAlignment(s: TelescopeSession) =
            copy(
                alignedStars = s.alignmentPoints.map { it.name },
                aligned = s.isAligned,
                rmsArcmin = s.model.rmsArcmin,
                hasSavedAlignment = prefs.contains(KEY_ALIGNMENT),
            )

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
            const val TAG = "Telescope"
            const val KEY_HOST = "host"
            const val KEY_PORT = "port"
            const val KEY_RATE = "slew_rate"
            const val KEY_REV_AZ = "reverse_az"
            const val KEY_REV_ALT = "reverse_alt"
            const val KEY_ALIGNMENT = "alignment"
            const val POLL_MS = 1000L
            const val BATTERY_POLL_MS = 30_000L
            const val BATTERY_RETRY_MS = 3000L
            const val BATTERY_MAX_MISSES = 3
            const val NETWORK_WAIT_MS = 4000L
            const val FIRST_RETRY_MS = 500L
            const val MAX_RETRY_MS = 8000L
            const val GIVE_UP_MS = 10 * 60_000L
            const val MIN_TARGET_ALTITUDE_DEG = 5.0
            const val SAME_TARGET_DEG = 10.0
        }
    }
