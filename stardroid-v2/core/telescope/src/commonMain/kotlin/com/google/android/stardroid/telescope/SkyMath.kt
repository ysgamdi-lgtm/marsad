/*
 * Copyright (c) 2026 YSGAMDI@ (Marsad).
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */

package com.google.android.stardroid.telescope

import kotlin.math.PI
import kotlin.math.acos
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

/** A small 3-vector; kept local so this module has no dependencies. */
data class Vec3(val x: Double, val y: Double, val z: Double) {
    operator fun plus(o: Vec3) = Vec3(x + o.x, y + o.y, z + o.z)

    operator fun minus(o: Vec3) = Vec3(x - o.x, y - o.y, z - o.z)

    operator fun times(s: Double) = Vec3(x * s, y * s, z * s)

    infix fun dot(o: Vec3) = x * o.x + y * o.y + z * o.z

    infix fun cross(o: Vec3) = Vec3(y * o.z - z * o.y, z * o.x - x * o.z, x * o.y - y * o.x)

    fun length() = sqrt(this dot this)

    fun normalized(): Vec3 = this * (1.0 / length())
}

/** Row-major 3×3 matrix. */
class Mat3(private val m: DoubleArray) {
    init {
        require(m.size == 9)
    }

    operator fun get(
        r: Int,
        c: Int,
    ) = m[r * 3 + c]

    operator fun times(v: Vec3) =
        Vec3(
            m[0] * v.x + m[1] * v.y + m[2] * v.z,
            m[3] * v.x + m[4] * v.y + m[5] * v.z,
            m[6] * v.x + m[7] * v.y + m[8] * v.z,
        )

    operator fun times(o: Mat3) =
        Mat3(DoubleArray(9) { i -> (0..2).sumOf { k -> this[i / 3, k] * o[k, i % 3] } })

    fun transposed() = Mat3(DoubleArray(9) { i -> this[i % 3, i / 3] })

    companion object {
        /** The matrix whose columns are [a], [b], [c]. */
        fun ofColumns(
            a: Vec3,
            b: Vec3,
            c: Vec3,
        ) = Mat3(doubleArrayOf(a.x, b.x, c.x, a.y, b.y, c.y, a.z, b.z, c.z))
    }
}

/** Alt-azimuth direction in degrees; azimuth from north through east. */
data class AltAz(val azDeg: Double, val altDeg: Double) {
    /** Unit vector: x north, y east, z up. */
    fun toVector(): Vec3 {
        val az = azDeg.toRad()
        val alt = altDeg.toRad()
        return Vec3(cos(alt) * cos(az), cos(alt) * sin(az), sin(alt))
    }

    companion object {
        fun fromVector(v: Vec3): AltAz {
            val n = v.normalized()
            return AltAz(wrap360(atan2(n.y, n.x).toDeg()), asin(n.z.coerceIn(-1.0, 1.0)).toDeg())
        }
    }
}

/**
 * Something the telescope can follow. Stars keep their J2000 place; the Moon and planets drift
 * against them (the Moon by its own width every hour), so tracking asks again at every step.
 */
interface SkyTarget {
    /** J2000 position at [epochMs] as seen from [site]. */
    fun positionAt(
        epochMs: Long,
        site: Site,
    ): Equatorial
}

/** Equatorial direction in degrees; as a target, one fixed among the stars. */
data class Equatorial(val raDeg: Double, val decDeg: Double) : SkyTarget {
    override fun positionAt(
        epochMs: Long,
        site: Site,
    ) = this

    fun toVector(): Vec3 {
        val ra = raDeg.toRad()
        val dec = decDeg.toRad()
        return Vec3(cos(dec) * cos(ra), cos(dec) * sin(ra), sin(dec))
    }

    companion object {
        fun fromVector(v: Vec3): Equatorial {
            val n = v.normalized()
            val dec = asin(n.z.coerceIn(-1.0, 1.0)).toDeg()
            return Equatorial(wrap360(atan2(n.y, n.x).toDeg()), dec)
        }
    }
}

/** Where the observer is. Longitude positive east. */
data class Site(val latitudeDeg: Double, val longitudeDeg: Double)

object SkyMath {
    private const val JD_UNIX_EPOCH = 2440587.5
    private const val JD_J2000 = 2451545.0

    fun julianDay(epochMs: Long): Double = epochMs / 86_400_000.0 + JD_UNIX_EPOCH

    /** Greenwich mean sidereal time (IAU 1982), degrees. */
    fun gmstDeg(epochMs: Long): Double {
        val jd = julianDay(epochMs)
        val t = (jd - JD_J2000) / 36525.0
        return wrap360(
            280.46061837 + 360.98564736629 * (jd - JD_J2000) + 0.000387933 * t * t -
                t * t * t / 38_710_000.0,
        )
    }

    fun localSiderealDeg(
        epochMs: Long,
        site: Site,
    ) = wrap360(gmstDeg(epochMs) + site.longitudeDeg)

    /** J2000 mean place to the mean equator and equinox of the date (IAU 1976 precession). */
    fun precessFromJ2000(
        j2000: Equatorial,
        epochMs: Long,
    ): Equatorial {
        val t = (julianDay(epochMs) - JD_J2000) / 36525.0
        val zeta = arcsec(2306.2181 * t + 0.30188 * t * t + 0.017998 * t * t * t)
        val z = arcsec(2306.2181 * t + 1.09468 * t * t + 0.018203 * t * t * t)
        val theta = arcsec(2004.3109 * t - 0.42665 * t * t - 0.041833 * t * t * t)
        val ra0 = j2000.raDeg.toRad()
        val dec0 = j2000.decDeg.toRad()
        val a = cos(dec0) * sin(ra0 + zeta)
        val b = cos(theta) * cos(dec0) * cos(ra0 + zeta) - sin(theta) * sin(dec0)
        val c = sin(theta) * cos(dec0) * cos(ra0 + zeta) + cos(theta) * sin(dec0)
        val ra = atan2(a, b) + z
        val dec = asin(c.coerceIn(-1.0, 1.0))
        return Equatorial(wrap360(ra.toDeg()), dec.toDeg())
    }

    /** Inverse of [precessFromJ2000] (to well under an arcsecond over centuries). */
    fun precessToJ2000(
        ofDate: Equatorial,
        epochMs: Long,
    ): Equatorial {
        var guess = ofDate
        repeat(3) {
            val forward = precessFromJ2000(guess, epochMs)
            guess =
                Equatorial(
                    wrap360(guess.raDeg + wrap180(ofDate.raDeg - forward.raDeg)),
                    guess.decDeg + (ofDate.decDeg - forward.decDeg),
                )
        }
        return guess
    }

    /** Geometric (airless) alt-az of an of-date position. */
    fun toHorizontal(
        ofDate: Equatorial,
        lstDeg: Double,
        latitudeDeg: Double,
    ): AltAz {
        val h = (lstDeg - ofDate.raDeg).toRad()
        val dec = ofDate.decDeg.toRad()
        val lat = latitudeDeg.toRad()
        val sinAlt = sin(lat) * sin(dec) + cos(lat) * cos(dec) * cos(h)
        val alt = asin(sinAlt.coerceIn(-1.0, 1.0))
        val az = atan2(-cos(dec) * sin(h), sin(dec) * cos(lat) - cos(dec) * cos(h) * sin(lat))
        return AltAz(wrap360(az.toDeg()), alt.toDeg())
    }

    fun toEquatorial(
        horizontal: AltAz,
        lstDeg: Double,
        latitudeDeg: Double,
    ): Equatorial {
        val alt = horizontal.altDeg.toRad()
        val az = horizontal.azDeg.toRad()
        val lat = latitudeDeg.toRad()
        val sinDec = sin(lat) * sin(alt) + cos(lat) * cos(alt) * cos(az)
        val dec = asin(sinDec.coerceIn(-1.0, 1.0))
        val h = atan2(-cos(alt) * sin(az), sin(alt) * cos(lat) - cos(alt) * cos(az) * sin(lat))
        return Equatorial(wrap360(lstDeg - h.toDeg()), dec.toDeg())
    }

    /** Bennett's refraction for a geometric altitude, degrees to add. */
    fun refractionDeg(geometricAltDeg: Double): Double {
        if (geometricAltDeg < -1.0) return 0.0
        val a = geometricAltDeg + 10.3 / (geometricAltDeg + 5.11)
        return (1.02 / tan(a.toRad())) / 60.0
    }

    /** J2000 catalogue position to the apparent alt-az an observer at [site] sees at [epochMs]. */
    fun apparentAltAz(
        j2000: Equatorial,
        epochMs: Long,
        site: Site,
    ): AltAz {
        val geometric =
            toHorizontal(
                precessFromJ2000(j2000, epochMs),
                localSiderealDeg(epochMs, site),
                site.latitudeDeg,
            )
        return geometric.copy(altDeg = geometric.altDeg + refractionDeg(geometric.altDeg))
    }

    /** Inverse of [apparentAltAz]. */
    fun j2000FromApparent(
        apparent: AltAz,
        epochMs: Long,
        site: Site,
    ): Equatorial {
        // Refraction is a function of the geometric altitude; one fixed-point step is plenty.
        var geometricAlt = apparent.altDeg - refractionDeg(apparent.altDeg)
        geometricAlt = apparent.altDeg - refractionDeg(geometricAlt)
        val ofDate =
            toEquatorial(
                apparent.copy(altDeg = geometricAlt),
                localSiderealDeg(epochMs, site),
                site.latitudeDeg,
            )
        return precessToJ2000(ofDate, epochMs)
    }

    /** Great-circle angle between two unit vectors, degrees. */
    fun separationDeg(
        a: Vec3,
        b: Vec3,
    ): Double = acos((a.normalized() dot b.normalized()).coerceIn(-1.0, 1.0)).toDeg()

    private fun arcsec(value: Double) = (value / 3600.0).toRad()
}

internal fun Double.toRad() = this * PI / 180.0

internal fun Double.toDeg() = this * 180.0 / PI

fun wrap360(deg: Double): Double = ((deg % 360.0) + 360.0) % 360.0

fun wrap180(deg: Double): Double {
    val w = wrap360(deg)
    return if (w > 180.0) w - 360.0 else w
}
