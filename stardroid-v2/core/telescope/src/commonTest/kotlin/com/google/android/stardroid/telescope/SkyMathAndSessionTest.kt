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
import kotlin.test.Test
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class SkyMathAndSessionTest {
    // Riyadh, 2026-12-01 21:00 local (18:00 UT).
    private val site = Site(24.7136, 46.6753)
    private val epoch = 1_796_148_000_000L

    private fun near(
        a: Double,
        b: Double,
        tol: Double,
    ) = assertTrue(abs(a - b) < tol, "expected $b, got $a")

    @Test
    fun gmstAtJ2000Epoch() {
        // 2000-01-01 12:00 UT.
        near(SkyMath.gmstDeg(946_728_000_000L), 280.46061837, 1e-6)
    }

    @Test
    fun meeusExample12a() {
        // 1987-04-10 00:00 UT: GMST 13h10m46.3668s.
        near(SkyMath.gmstDeg(545_011_200_000L), (13 + 10 / 60.0 + 46.3668 / 3600) * 15, 1e-4)
    }

    @Test
    fun precessionMovesTheEquinoxPointAsExpected() {
        // A century of general precession at RA 0, Dec 0 is ~1.281 deg in RA.
        val later = SkyMath.precessFromJ2000(Equatorial(0.0, 0.0), 4_102_444_800_000L)
        near(later.raDeg, 1.281, 0.01)
        val back = SkyMath.precessToJ2000(later, 4_102_444_800_000L)
        near(wrap180(back.raDeg), 0.0, 1e-5)
        near(back.decDeg, 0.0, 1e-5)
    }

    @Test
    fun horizontalRoundTripAndPole() {
        val lst = SkyMath.localSiderealDeg(epoch, site)
        val polaris = SkyMath.toHorizontal(Equatorial(0.0, 90.0), lst, site.latitudeDeg)
        near(polaris.altDeg, site.latitudeDeg, 1e-6)
        near(wrap180(polaris.azDeg), 0.0, 1e-6)
        val star = Equatorial(101.287, -16.716)
        val aa = SkyMath.apparentAltAz(star, epoch, site)
        val back = SkyMath.j2000FromApparent(aa, epoch, site)
        near(back.raDeg, star.raDeg, 1e-4)
        near(back.decDeg, star.decDeg, 1e-4)
    }

    @Test
    fun stationaryObjectsDueSouthTransit() {
        // An object on the meridian south of the zenith has azimuth 180.
        val lst = SkyMath.localSiderealDeg(epoch, site)
        val aa = SkyMath.toHorizontal(Equatorial(lst, 0.0), lst, site.latitudeDeg)
        near(aa.azDeg, 180.0, 1e-6)
        near(aa.altDeg, 90.0 - site.latitudeDeg, 1e-6)
    }

    private fun session(
        fake: FakeMount,
        clock: () -> Long,
    ) = TelescopeSession(AuxMount(fake, clockMs = clock), clock, sleepMs = {})
        .also { it.site = site }

    @Test
    fun alignThenGoToLandsOnTheTarget() {
        val setup = SimulatedSetup()
        val fake = FakeMount()
        val now = epoch
        val s = session(fake) { now }
        val visible = AlignmentStars.visible(now, site)
        assertTrue(visible.size >= 3, "only ${visible.size} stars up")

        // First star: the user slews by hand and centres it.
        val (first, firstSky) = visible[0]
        fake.pointAt(setup.encoderFor(firstSky))
        assertTrue(s.addAlignmentStar(first.nameEn, first.position) is MountModel.Offset)

        // Second star: pick one well separated, centre it, confirm.
        val (second, secondSky) =
            visible.first { (_, aa) ->
                SkyMath.separationDeg(aa.toVector(), firstSky.toVector()) > 40
            }
        fake.pointAt(setup.encoderFor(secondSky))
        s.addAlignmentStar(second.nameEn, second.position)
        assertTrue(s.isAligned)

        // GoTo a third object: the encoders must land where the simulated sky has it.
        val (target, targetSky) = visible.first { it.first != first && it.first != second }
        s.goTo(target.position)
        assertNear(setup.encoderFor(targetSky), fake.encoderDeg(), 0.5)
        val pointing = s.pointing()!!
        near(SkyMath.separationDeg(pointing.toVector(), target.position.toVector()) * 60, 0.0, 0.5)
    }

    @Test
    fun trackingDrivesBothAxesAtSensibleRates() {
        val setup = SimulatedSetup(0.0, 0.0, 0.0, 0.0)
        val fake = FakeMount()
        val s = session(fake) { epoch }
        val visible = AlignmentStars.visible(epoch, site)
        val (a, aSky) = visible[0]
        val (b, bSky) =
            visible.first { (_, aa) -> SkyMath.separationDeg(aa.toVector(), aSky.toVector()) > 40 }
        fake.pointAt(setup.encoderFor(aSky))
        s.addAlignmentStar(a.nameEn, a.position)
        fake.pointAt(setup.encoderFor(bSky))
        s.addAlignmentStar(b.nameEn, b.position)
        s.goTo(b.position)
        s.trackStep(b.position)
        val az = fake.rates.getValue(AuxDevice.AZM)
        val alt = fake.rates.getValue(AuxDevice.ALT)
        // Sidereal motion is at most ~15"/s per axis away from the zenith.
        assertTrue(abs(az) < 60 && abs(alt) < 20, "rates $az $alt")
        assertTrue(abs(az) + abs(alt) > 1, "not tracking: $az $alt")
    }

    @Test
    fun refusesTargetsBelowTheHorizon() {
        val setup = SimulatedSetup()
        val fake = FakeMount()
        val s = session(fake) { epoch }
        val visible = AlignmentStars.visible(epoch, site)
        val (a, aSky) = visible[0]
        val (b, bSky) =
            visible.first { (_, aa) -> SkyMath.separationDeg(aa.toVector(), aSky.toVector()) > 40 }
        fake.pointAt(setup.encoderFor(aSky))
        s.addAlignmentStar(a.nameEn, a.position)
        fake.pointAt(setup.encoderFor(bSky))
        s.addAlignmentStar(b.nameEn, b.position)
        val below =
            AlignmentStars.all.first {
                SkyMath.apparentAltAz(it.position, epoch, site).altDeg < -10
            }
        assertFailsWith<TargetNotReachableException> { s.goTo(below.position) }
    }

    @Test
    fun handCorrectionIsHeldWhileTracking() {
        val setup = SimulatedSetup(0.0, 0.0, 0.0, 0.0)
        val fake = FakeMount()
        val s = session(fake) { epoch }
        val visible = AlignmentStars.visible(epoch, site)
        val (a, aSky) = visible[0]
        val (b, bSky) =
            visible.first { (_, aa) -> SkyMath.separationDeg(aa.toVector(), aSky.toVector()) > 40 }
        fake.pointAt(setup.encoderFor(aSky))
        s.addAlignmentStar(a.nameEn, a.position)
        fake.pointAt(setup.encoderFor(bSky))
        s.addAlignmentStar(b.nameEn, b.position)
        s.goTo(b.position)
        // Nudge the scope half a degree up by hand; tracking must not pull it back down.
        val nudged = fake.encoderDeg().let { AltAz(it.azDeg, it.altDeg + 0.5) }
        fake.pointAt(nudged)
        s.holdCurrentOffset(b.position)
        s.trackStep(b.position)
        val before = fake.rates.getValue(AuxDevice.ALT)
        // Without the hold, the correction term would drive about -0.125 deg/s (-450"/s).
        assertTrue(abs(before) < 30, "alt rate $before")
    }

    /** Drifts in right ascension at [degPerSec], as the Moon does against the stars. */
    private class Drifting(
        val start: Equatorial,
        val degPerSec: Double,
    ) : SkyTarget {
        override fun positionAt(
            epochMs: Long,
            site: Site,
        ) = Equatorial(start.raDeg + (epochMs - EPOCH_BASE) / 1000.0 * degPerSec, start.decDeg)
    }

    @Test
    fun trackingFollowsATargetThatMovesAmongTheStars() {
        val fake = FakeMount()
        var now = EPOCH_BASE
        val s = session(fake) { now }
        val (star, sky) = AlignmentStars.visible(now, site).first()
        val moon = Drifting(star.position, 0.5 / 3600)
        fake.pointAt(sky)
        s.addAlignmentStar("Moon", moon)
        s.holdCurrentOffset(moon)
        // An hour of one-second steps, with the mount obeying the rates it is given.
        repeat(3600) {
            s.trackStep(moon)
            val at = fake.encoderDeg()
            fake.pointAt(
                AltAz(
                    at.azDeg + fake.rates.getValue(AuxDevice.AZM) / 3600,
                    at.altDeg + fake.rates.getValue(AuxDevice.ALT) / 3600,
                ),
            )
            now += 1000
        }
        near(s.offsetFrom(moon)!! * 60, 0.0, 0.5)
        // Following the stars instead would have left it half a degree behind.
        assertTrue(s.offsetFrom(star.position)!! > 0.3)
    }

    @Test
    fun aNewLinkKeepsTheAlignmentAndTheHandNudge() {
        val fake = FakeMount()
        val before = session(fake) { epoch }
        val (star, sky) = AlignmentStars.visible(epoch, site).first()
        fake.pointAt(sky)
        before.addAlignmentStar(star.nameEn, star.position)
        fake.pointAt(AltAz(sky.azDeg, sky.altDeg + 0.5))
        before.holdCurrentOffset(star.position)
        before.closeLink()

        val after = session(fake) { epoch }
        after.resumeFrom(before)
        assertTrue(after.model is MountModel.Offset)
        after.trackStep(star.position)
        assertTrue(abs(fake.rates.getValue(AuxDevice.ALT)) < 30, "nudge lost")
    }

    @Test
    fun aPowerCycleIsToldFromAWiFiDrop() {
        val pointing = AltAz(120.0, 45.0)
        assertTrue(TelescopeSession.lostPower(pointing, AltAz(0.0, 0.0)))
        assertTrue(!TelescopeSession.lostPower(pointing, AltAz(121.0, 44.0)))
        // Never moved since power-on: nothing to lose, so nothing to report.
        assertTrue(!TelescopeSession.lostPower(AltAz(0.0, 0.0), AltAz(0.0, 0.0)))
    }

    @Test
    fun showpiecesHaveUniqueIdsAndRealPositions() {
        val all = ShowpieceTargets.stars + ShowpieceTargets.deepSky
        assertTrue(all.map { it.id }.toSet().size == all.size)
        for (target in all) {
            val at = target.sky.positionAt(epoch, site)
            assertTrue(at.raDeg in 0.0..360.0 && at.decDeg in -90.0..90.0, target.id)
        }
    }

    private companion object {
        const val EPOCH_BASE = 1_798_000_000_000L
    }
}
