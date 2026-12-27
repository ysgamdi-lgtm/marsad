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
import kotlin.math.sqrt

/**
 * One alignment star: where it really was ([sky], apparent alt-az when the user confirmed it was
 * centred) and where the mount's encoders said they were pointing ([encoder], raw degrees).
 */
data class AlignmentPoint(val name: String, val sky: AltAz, val encoder: AltAz)

/**
 * Maps the real sky to the mount's encoders and back. An alt-az mount set up in the field is
 * neither level nor pointed north, and its altitude encoder reads zero wherever the tube was at
 * power-on. So the model is a rotation between the sky's horizon frame and the mount's own frame,
 * plus a constant altitude-encoder offset: four unknowns, which two stars pin down exactly.
 * One star gives a rough azimuth/altitude offset only (good enough to find the second star).
 */
sealed interface MountModel {
    fun skyToEncoder(sky: AltAz): AltAz

    fun encoderToSky(encoder: AltAz): AltAz

    /** RMS pointing error over the alignment stars, arcminutes; `null` when not measurable. */
    val rmsArcmin: Double?

    data object Unaligned : MountModel {
        override fun skyToEncoder(sky: AltAz) = sky

        override fun encoderToSky(encoder: AltAz) = encoder

        override val rmsArcmin: Double? = null
    }

    data class Offset(val dAzDeg: Double, val dAltDeg: Double) : MountModel {
        override fun skyToEncoder(sky: AltAz) =
            AltAz(wrap360(sky.azDeg + dAzDeg), sky.altDeg + dAltDeg)

        override fun encoderToSky(encoder: AltAz) =
            AltAz(wrap360(encoder.azDeg - dAzDeg), encoder.altDeg - dAltDeg)

        override val rmsArcmin: Double? = null
    }

    /** mount = [rotation] · sky; encoder altitude = mount altitude + [altOffsetDeg]. */
    class Rotation(
        private val rotation: Mat3,
        val altOffsetDeg: Double,
        override val rmsArcmin: Double?,
    ) : MountModel {
        private val inverse = rotation.transposed()

        override fun skyToEncoder(sky: AltAz): AltAz {
            val mount = AltAz.fromVector(rotation * sky.toVector())
            return AltAz(mount.azDeg, mount.altDeg + altOffsetDeg)
        }

        override fun encoderToSky(encoder: AltAz): AltAz =
            AltAz.fromVector(
                inverse * AltAz(encoder.azDeg, encoder.altDeg - altOffsetDeg).toVector(),
            )
    }

    companion object {
        /** Two stars closer than this give a badly conditioned model. */
        const val MIN_SEPARATION_DEG = 15.0
        private const val MAX_ALT_OFFSET_DEG = 90.0

        fun fit(points: List<AlignmentPoint>): MountModel {
            if (points.isEmpty()) return Unaligned
            if (points.size == 1) {
                val p = points[0]
                return Offset(
                    wrap180(p.encoder.azDeg - p.sky.azDeg),
                    p.encoder.altDeg - p.sky.altDeg,
                )
            }
            val (i, j) = widestPair(points)
            val a = points[i]
            val b = points[j]
            if (SkyMath.separationDeg(a.sky.toVector(), b.sky.toVector()) < MIN_SEPARATION_DEG) {
                throw IllegalArgumentException("alignment stars too close together")
            }
            val candidates = altOffsetCandidates(a, b)
            return candidates
                .map { offset ->
                    val rotation = triad(a, b, offset)
                    Rotation(rotation, offset, rms(points, rotation, offset))
                }.minWith(
                    if (points.size >= 3) {
                        compareBy<Rotation> { it.rmsArcmin ?: 0.0 }.thenBy { abs(it.altOffsetDeg) }
                    } else {
                        compareBy { abs(it.altOffsetDeg) }
                    },
                )
        }

        private fun widestPair(points: List<AlignmentPoint>): Pair<Int, Int> {
            var best = 0 to 1
            var bestSep = -1.0
            for (i in points.indices) {
                for (j in i + 1 until points.size) {
                    val sep =
                        SkyMath.separationDeg(points[i].sky.toVector(), points[j].sky.toVector())
                    if (sep > bestSep) {
                        bestSep = sep
                        best = i to j
                    }
                }
            }
            return best
        }

        private fun mountVector(
            p: AlignmentPoint,
            altOffset: Double,
        ) = AltAz(p.encoder.azDeg, p.encoder.altDeg - altOffset).toVector()

        /**
         * Altitude-encoder offsets that make the two stars' separation as measured by the
         * encoders equal their true separation (a rotation preserves angles, an offset doesn't).
         */
        private fun altOffsetCandidates(
            a: AlignmentPoint,
            b: AlignmentPoint,
        ): List<Double> {
            val trueSep = SkyMath.separationDeg(a.sky.toVector(), b.sky.toVector())

            fun f(c: Double) = SkyMath.separationDeg(mountVector(a, c), mountVector(b, c)) - trueSep

            val step = 0.25
            val roots = mutableListOf<Double>()
            var c = -MAX_ALT_OFFSET_DEG
            var fc = f(c)
            var bestC = c
            var bestF = abs(fc)
            while (c < MAX_ALT_OFFSET_DEG) {
                val next = c + step
                val fn = f(next)
                if (abs(fn) < bestF) {
                    bestF = abs(fn)
                    bestC = next
                }
                if (fc == 0.0) {
                    roots += c
                } else if (fc * fn < 0) {
                    roots += bisect(::f, c, next)
                }
                c = next
                fc = fn
            }
            // Noisy centring can leave the curve just shy of zero: fall back to its minimum.
            return roots.ifEmpty { listOf(bestC) }
        }

        private fun bisect(
            f: (Double) -> Double,
            lo0: Double,
            hi0: Double,
        ): Double {
            var lo = lo0
            var hi = hi0
            var flo = f(lo)
            repeat(50) {
                val mid = (lo + hi) / 2
                val fm = f(mid)
                if (flo * fm <= 0) {
                    hi = mid
                } else {
                    lo = mid
                    flo = fm
                }
            }
            return (lo + hi) / 2
        }

        /** TRIAD: the rotation taking the two sky directions onto the two mount directions. */
        private fun triad(
            a: AlignmentPoint,
            b: AlignmentPoint,
            altOffset: Double,
        ): Mat3 {
            val s1 = a.sky.toVector().normalized()
            val s2 = (s1 cross b.sky.toVector()).normalized()
            val s3 = s1 cross s2
            val m1 = mountVector(a, altOffset).normalized()
            val m2 = (m1 cross mountVector(b, altOffset)).normalized()
            val m3 = m1 cross m2
            return Mat3.ofColumns(m1, m2, m3) * Mat3.ofColumns(s1, s2, s3).transposed()
        }

        private fun rms(
            points: List<AlignmentPoint>,
            rotation: Mat3,
            altOffset: Double,
        ): Double? {
            if (points.size < 3) return null
            val sumSq =
                points.sumOf { p ->
                    val predicted = rotation * p.sky.toVector()
                    val err = SkyMath.separationDeg(predicted, mountVector(p, altOffset)) * 60
                    err * err
                }
            return sqrt(sumSq / points.size)
        }
    }
}
