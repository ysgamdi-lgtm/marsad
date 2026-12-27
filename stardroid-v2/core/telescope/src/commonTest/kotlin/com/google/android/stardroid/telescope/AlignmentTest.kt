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
import kotlin.math.cos
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/** A mount set up off-level, pointing anywhere, with its altitude encoder zeroed off-horizontal. */
class SimulatedSetup(
    tiltXDeg: Double = 2.5,
    tiltYDeg: Double = -1.5,
    azimuthDeg: Double = 117.0,
    val altOffsetDeg: Double = 23.0,
) {
    private val rotation = rotZ(azimuthDeg) * rotY(tiltYDeg) * rotX(tiltXDeg)

    fun encoderFor(sky: AltAz): AltAz {
        val m = AltAz.fromVector(rotation * sky.toVector())
        return AltAz(m.azDeg, m.altDeg + altOffsetDeg)
    }

    companion object {
        fun rotX(d: Double): Mat3 {
            val c = cos(d.toRad())
            val s = sin(d.toRad())
            return Mat3(doubleArrayOf(1.0, 0.0, 0.0, 0.0, c, -s, 0.0, s, c))
        }

        fun rotY(d: Double): Mat3 {
            val c = cos(d.toRad())
            val s = sin(d.toRad())
            return Mat3(doubleArrayOf(c, 0.0, s, 0.0, 1.0, 0.0, -s, 0.0, c))
        }

        fun rotZ(d: Double): Mat3 {
            val c = cos(d.toRad())
            val s = sin(d.toRad())
            return Mat3(doubleArrayOf(c, -s, 0.0, s, c, 0.0, 0.0, 0.0, 1.0))
        }
    }
}

fun assertNear(
    expected: AltAz,
    actual: AltAz,
    toleranceArcmin: Double,
) {
    val err = SkyMath.separationDeg(expected.toVector(), actual.toVector()) * 60
    assertTrue(err < toleranceArcmin, "expected $expected, got $actual ($err')")
}

class AlignmentTest {
    private val setup = SimulatedSetup()

    private fun point(
        name: String,
        sky: AltAz,
    ) = AlignmentPoint(name, sky, setup.encoderFor(sky))

    @Test
    fun twoStarsRecoverTiltRotationAndAltitudeOffset() {
        val model =
            MountModel.fit(
                listOf(point("a", AltAz(40.0, 30.0)), point("b", AltAz(250.0, 55.0))),
            )
        assertTrue(model is MountModel.Rotation)
        assertEquals(23.0, (model as MountModel.Rotation).altOffsetDeg, 0.01)
        for (sky in listOf(AltAz(10.0, 70.0), AltAz(180.0, 12.0), AltAz(300.0, 45.0))) {
            assertNear(setup.encoderFor(sky), model.skyToEncoder(sky), 0.1)
            assertNear(sky, model.encoderToSky(setup.encoderFor(sky)), 0.1)
        }
    }

    @Test
    fun threeStarsGiveAnRmsAndToleratePoorCentring() {
        val noisy =
            listOf(AltAz(40.0, 30.0), AltAz(250.0, 55.0), AltAz(140.0, 20.0)).mapIndexed { i, sky ->
                val e = setup.encoderFor(sky)
                // Up to ~3 arcminutes of centring error.
                AlignmentPoint("s$i", sky, AltAz(e.azDeg + 0.04 * (i - 1), e.altDeg - 0.03 * i))
            }
        val model = MountModel.fit(noisy)
        val rms = assertNotNullRms(model)
        assertTrue(rms < 6.0, "rms $rms")
        assertNear(setup.encoderFor(AltAz(80.0, 60.0)), model.skyToEncoder(AltAz(80.0, 60.0)), 10.0)
    }

    @Test
    fun levelMountWithTrueAltitudeEncoder() {
        val level = SimulatedSetup(0.0, 0.0, 0.0, 0.0)
        val model =
            MountModel.fit(
                listOf(
                    AlignmentPoint("a", AltAz(90.0, 40.0), level.encoderFor(AltAz(90.0, 40.0))),
                    AlignmentPoint("b", AltAz(200.0, 25.0), level.encoderFor(AltAz(200.0, 25.0))),
                ),
            )
        assertNear(AltAz(321.0, 33.0), model.skyToEncoder(AltAz(321.0, 33.0)), 0.1)
    }

    @Test
    fun oneStarIsARoughOffset() {
        val model = MountModel.fit(listOf(point("a", AltAz(40.0, 30.0))))
        assertTrue(model is MountModel.Offset)
        assertNear(setup.encoderFor(AltAz(40.0, 30.0)), model.skyToEncoder(AltAz(40.0, 30.0)), 0.01)
    }

    @Test
    fun rejectsStarsTooCloseTogether() {
        assertFailsWith<IllegalArgumentException> {
            MountModel.fit(listOf(point("a", AltAz(40.0, 30.0)), point("b", AltAz(45.0, 33.0))))
        }
    }

    private fun assertNotNullRms(model: MountModel): Double {
        val rms = model.rmsArcmin
        assertTrue(rms != null)
        return rms
    }

    private fun assertEquals(
        expected: Double,
        actual: Double,
        tolerance: Double,
    ) = assertTrue(abs(expected - actual) < tolerance, "expected $expected, got $actual")
}
