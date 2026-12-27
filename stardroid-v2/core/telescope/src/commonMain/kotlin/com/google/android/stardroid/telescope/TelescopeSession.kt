/*
 * Copyright (c) 2026 YSGAMDI@ (Marsad).
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */

package com.google.android.stardroid.telescope

import kotlin.math.abs

/** Why a GoTo was refused. */
class TargetNotReachableException(val reason: Reason) : Exception(reason.name) {
    enum class Reason { BELOW_HORIZON, TOO_CLOSE_TO_ZENITH, NOT_ALIGNED }
}

class CancelledException : Exception("cancelled")

/** The mount answers, but has not reached the target in any reasonable time. */
class SlewTimeoutException : Exception("slew did not finish")

/**
 * A connected alt-az GoTo mount plus its alignment: everything the UI asks for, as blocking calls.
 * The app runs these on one background thread, which also serialises bus access.
 *
 * Positions come in as J2000 RA/Dec (what star catalogues and the sky map use) and are turned
 * into apparent alt-az for [site] at the current time, then into encoder angles by the [model].
 */
class TelescopeSession(
    private val mount: AuxMount,
    private val clockMs: () -> Long,
    private val sleepMs: (Long) -> Unit,
) {
    var site: Site = Site(0.0, 0.0)

    private val points = mutableListOf<AlignmentPoint>()

    var model: MountModel = MountModel.Unaligned
        private set

    val alignmentPoints: List<AlignmentPoint> get() = points.toList()

    val isAligned: Boolean get() = model is MountModel.Rotation

    /**
     * Encoder-space nudge applied while tracking: when the user centres the target by hand,
     * tracking must hold the new position rather than pull back to the model's.
     */
    private var trackOffset = AltAz(0.0, 0.0)

    fun firmware(): String = mount.version(Axis.AZM)

    /** `null` when the mount has no battery to report on, or did not answer this time. */
    fun battery(): BatteryStatus? = mount.battery()

    fun encoder(): AltAz = AltAz(mount.positionDeg(Axis.AZM), wrap180(mount.positionDeg(Axis.ALT)))

    /** Where the telescope points, as J2000 RA/Dec; `null` before any alignment star. */
    fun pointing(): Equatorial? {
        if (model == MountModel.Unaligned) return null
        val sky = model.encoderToSky(encoder())
        return SkyMath.j2000FromApparent(sky, clockMs(), site)
    }

    /** Apparent alt-az of [target] right now. */
    fun skyPosition(target: SkyTarget): AltAz = skyPosition(target, clockMs())

    private fun skyPosition(
        target: SkyTarget,
        epochMs: Long,
    ): AltAz = SkyMath.apparentAltAz(target.positionAt(epochMs, site), epochMs, site)

    /**
     * Adds an alignment star: the user has centred [target] in the eyepiece. Returns the new
     * model, or throws if the stars are too close to fit (the point is then discarded).
     */
    fun addAlignmentStar(
        name: String,
        target: SkyTarget,
    ): MountModel {
        stopTracking()
        val point = AlignmentPoint(name, skyPosition(target), encoder())
        val candidate = (points.filterNot { it.name == name } + point).takeLast(MAX_POINTS)
        val fitted = MountModel.fit(candidate)
        points.clear()
        points += candidate
        model = fitted
        return fitted
    }

    fun clearAlignment() {
        points.clear()
        model = MountModel.Unaligned
    }

    fun restoreAlignment(saved: List<AlignmentPoint>) {
        points.clear()
        points += saved.takeLast(MAX_POINTS)
        model = runCatching { MountModel.fit(points) }.getOrDefault(MountModel.Unaligned)
    }

    /**
     * Carries on from [previous] after the link dropped and came back: same alignment, same hand
     * nudge. The mount keeps its encoders while it has power, so both still hold.
     */
    fun resumeFrom(previous: TelescopeSession) {
        site = previous.site
        points.clear()
        points += previous.points
        model = previous.model
        trackOffset = previous.trackOffset
    }

    /**
     * Slews to [target] and leaves the mount tracking it via [trackStep]. A fast slew gets
     * close, then a slow one lands on where the target has moved to in the meantime.
     * [requireAlignment] is relaxed for alignment stars, which only need the rough model.
     */
    fun goTo(
        target: SkyTarget,
        requireAlignment: Boolean = true,
        cancelled: () -> Boolean = { false },
    ) {
        if (requireAlignment && !isAligned) {
            throw TargetNotReachableException(TargetNotReachableException.Reason.NOT_ALIGNED)
        }
        if (model == MountModel.Unaligned) {
            throw TargetNotReachableException(TargetNotReachableException.Reason.NOT_ALIGNED)
        }
        checkReachable(skyPosition(target))
        stopTracking()
        trackOffset = AltAz(0.0, 0.0)
        slewTo(model.skyToEncoder(skyPosition(target)), fast = true, cancelled)
        slewTo(model.skyToEncoder(skyPosition(target)), fast = false, cancelled)
    }

    fun checkReachable(sky: AltAz) {
        if (sky.altDeg < MIN_ALTITUDE_DEG) {
            throw TargetNotReachableException(TargetNotReachableException.Reason.BELOW_HORIZON)
        }
        if (sky.altDeg > MAX_ALTITUDE_DEG) {
            throw TargetNotReachableException(
                TargetNotReachableException.Reason.TOO_CLOSE_TO_ZENITH,
            )
        }
    }

    private fun slewTo(
        encoder: AltAz,
        fast: Boolean,
        cancelled: () -> Boolean,
    ) {
        mount.gotoDeg(Axis.AZM, encoder.azDeg, fast)
        mount.gotoDeg(Axis.ALT, encoder.altDeg, fast)
        val deadline = clockMs() + SLEW_TIMEOUT_MS
        while (true) {
            if (cancelled()) {
                abort()
                throw CancelledException()
            }
            if (mount.isSlewDone(Axis.AZM) && mount.isSlewDone(Axis.ALT)) return
            if (clockMs() > deadline) throw SlewTimeoutException()
            sleepMs(POLL_MS)
        }
    }

    /**
     * One tracking update for [target]: drives both axes at the rates that follow it, plus a
     * small correction toward where it should be now. Call about once a second.
     */
    fun trackStep(target: SkyTarget) {
        val now = clockMs()
        val here = encoderTarget(target, now)
        val later = encoderTarget(target, now + RATE_DT_MS)
        val dt = RATE_DT_MS / 1000.0
        var azRate = wrap180(later.azDeg - here.azDeg) / dt
        var altRate = (later.altDeg - here.altDeg) / dt
        val current = encoder()
        azRate += correction(wrap180(here.azDeg - current.azDeg))
        altRate += correction(here.altDeg - current.altDeg)
        mount.setRate(Axis.AZM, (azRate * 3600).coerceIn(-MAX_RATE_ARCSEC, MAX_RATE_ARCSEC))
        mount.setRate(Axis.ALT, (altRate * 3600).coerceIn(-MAX_RATE_ARCSEC, MAX_RATE_ARCSEC))
    }

    /** Keeps tracking [target] from where the scope now points (after a hand correction). */
    fun holdCurrentOffset(target: SkyTarget) {
        val modelled = model.skyToEncoder(skyPosition(target))
        val current = encoder()
        trackOffset =
            AltAz(wrap180(current.azDeg - modelled.azDeg), current.altDeg - modelled.altDeg)
    }

    /** Where the encoders should read for [target] at [epochMs], with the hand nudge. */
    private fun encoderTarget(
        target: SkyTarget,
        epochMs: Long,
    ): AltAz {
        val e = model.skyToEncoder(skyPosition(target, epochMs))
        return AltAz(wrap360(e.azDeg + trackOffset.azDeg), e.altDeg + trackOffset.altDeg)
    }

    private fun correction(errorDeg: Double) =
        (errorDeg / CORRECTION_SECONDS).coerceIn(-MAX_CORR, MAX_CORR)

    fun stopTracking() {
        mount.setRate(Axis.AZM, 0.0)
        mount.setRate(Axis.ALT, 0.0)
    }

    /** Hand-control style slew; [azRate]/[altRate] in -9..9, 0 stops that axis. */
    fun move(
        azRate: Int,
        altRate: Int,
    ) {
        mount.move(Axis.AZM, azRate)
        mount.move(Axis.ALT, altRate)
    }

    fun abort() = mount.stopAll()

    /** Stops the motors and hangs up. */
    fun close() {
        runCatching { abort() }
        mount.close()
    }

    /** Hangs up only: for a link that is already dead, or a mount that should keep tracking. */
    fun closeLink() = mount.close()

    /** Angular distance from [target] to where the scope points, degrees; `null` if unknown. */
    fun offsetFrom(target: SkyTarget): Double? {
        val p = pointing() ?: return null
        return SkyMath.separationDeg(p.toVector(), target.positionAt(clockMs(), site).toVector())
    }

    companion object {
        const val MAX_POINTS = 6
        const val MIN_ALTITUDE_DEG = 0.0
        const val MAX_ALTITUDE_DEG = 88.0
        private const val SLEW_TIMEOUT_MS = 180_000L
        private const val POLL_MS = 400L
        private const val RATE_DT_MS = 10_000L
        private const val CORRECTION_SECONDS = 4.0

        // Corrections above this are a slew, not tracking.
        private const val MAX_CORR = 0.25
        private const val MAX_RATE_ARCSEC = 3.0 * 3600

        /**
         * Whether the mount lost power while we were away: its encoders restart from zero, which
         * makes any earlier alignment meaningless.
         */
        fun lostPower(
            before: AltAz,
            after: AltAz,
        ): Boolean {
            val zero = AltAz(0.0, 0.0)
            return near(after, zero, 0.02) && !near(before, zero, 0.5)
        }

        /** True if [a] and [b] are within [toleranceDeg] in both axes. */
        fun near(
            a: AltAz,
            b: AltAz,
            toleranceDeg: Double,
        ) = abs(wrap180(a.azDeg - b.azDeg)) < toleranceDeg &&
            abs(a.altDeg - b.altDeg) < toleranceDeg
    }
}
