/*
 * Copyright (c) 2026 YSGAMDI@ (Marsad).
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */

package com.google.android.stardroid.telescope

import com.google.android.stardroid.astronomy.MeeusEphemeris
import com.google.android.stardroid.astronomy.SolarSystemBody
import com.google.android.stardroid.math.LatLong
import kotlinx.datetime.Instant

/** The Moon or a planet, where it really is at each moment, parallax included. */
private class BodyTarget(private val body: SolarSystemBody) : SkyTarget {
    override fun positionAt(
        epochMs: Long,
        site: Site,
    ): Equatorial {
        val position =
            MeeusEphemeris.topocentricPosition(
                body,
                Instant.fromEpochMilliseconds(epochMs),
                LatLong(site.latitudeDeg, site.longitudeDeg),
            )
        return Equatorial(position.raDeg, position.decDeg)
    }
}

/** The Moon and planets a telescope shows well. Never the Sun: unfiltered, it blinds. */
object SolarSystemTargets {
    const val SUN_ID = "planet/sun"

    val all: List<TelescopeTarget> =
        listOf(
            body(SolarSystemBody.MOON, "Moon", "القمر"),
            body(SolarSystemBody.JUPITER, "Jupiter", "المشتري"),
            body(SolarSystemBody.SATURN, "Saturn", "زحل"),
            body(SolarSystemBody.MARS, "Mars", "المريخ"),
            body(SolarSystemBody.VENUS, "Venus", "الزهرة"),
            body(SolarSystemBody.MERCURY, "Mercury", "عطارد"),
            body(SolarSystemBody.URANUS, "Uranus", "أورانوس"),
            body(SolarSystemBody.NEPTUNE, "Neptune", "نبتون"),
        )

    private fun body(
        body: SolarSystemBody,
        nameEn: String,
        nameAr: String,
    ) = TelescopeTarget(
        // The map's own object ids, so the info card's GoTo finds the moving target.
        id = "planet/${body.name.lowercase()}",
        nameEn = nameEn,
        nameAr = nameAr,
        kind = TargetKind.SOLAR_SYSTEM,
        sky = BodyTarget(body),
    )
}
