/*
 * Copyright (c) 2026 YSGAMDI@ (Marsad).
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */

package com.google.android.stardroid.telescope

enum class TargetKind { SOLAR_SYSTEM, STAR, DEEP_SKY }

/** Something to send the telescope to, with a name for the screen. */
data class TelescopeTarget(
    val id: String,
    val nameEn: String,
    val nameAr: String,
    val kind: TargetKind,
    val sky: SkyTarget,
)

/** The showpieces of the night sky, for the target list. Positions are J2000. */
object ShowpieceTargets {
    val stars: List<TelescopeTarget> =
        AlignmentStars.all
            .filter { it.magnitude < STAR_LIMIT }
            .map { star ->
                TelescopeTarget(
                    star.nameEn,
                    star.nameEn,
                    star.nameAr,
                    TargetKind.STAR,
                    star.position,
                )
            } +
            TelescopeTarget(
                "Albireo",
                "Albireo (double star)",
                "منقار الدجاجة (نجم مزدوج)",
                TargetKind.STAR,
                Equatorial(292.680, 27.960),
            )

    val deepSky: List<TelescopeTarget> =
        listOf(
            deepSky("M42", "Orion Nebula", "سديم الجبار", 83.82, -5.39),
            deepSky("M45", "Pleiades", "الثريا", 56.75, 24.12),
            deepSky("M31", "Andromeda Galaxy", "مجرة أندروميدا", 10.68, 41.27),
            deepSky("NGC 869", "Double Cluster", "العنقود المزدوج", 35.16, 57.13),
            deepSky("M44", "Beehive Cluster", "عنقود النثرة", 130.10, 19.67),
            deepSky("M13", "Hercules Cluster", "عنقود الجاثي", 250.42, 36.47),
            deepSky("M57", "Ring Nebula", "سديم الحلقة", 283.40, 33.03),
            deepSky("M27", "Dumbbell Nebula", "سديم الدمبل", 299.90, 22.72),
            deepSky("M8", "Lagoon Nebula", "سديم البحيرة", 270.95, -24.38),
            deepSky("M20", "Trifid Nebula", "السديم الثلاثي", 270.60, -23.03),
            deepSky("M17", "Omega Nebula", "سديم أوميغا", 275.20, -16.18),
            deepSky("M16", "Eagle Nebula", "سديم النسر", 274.70, -13.78),
            deepSky("M22", "Sagittarius Cluster", "عنقود القوس", 279.10, -23.90),
            deepSky("M11", "Wild Duck Cluster", "عنقود البط البري", 282.77, -6.27),
            deepSky("M7", "Ptolemy Cluster", "عنقود بطليموس", 268.47, -34.82),
            deepSky("M6", "Butterfly Cluster", "عنقود الفراشة", 265.02, -32.22),
            deepSky("M35", "Shoe-Buckle Cluster", "عنقود التوأمين", 92.22, 24.33),
            deepSky("M1", "Crab Nebula", "سديم السرطان", 83.63, 22.02),
            deepSky("M81", "Bode's Galaxy", "مجرة بودي", 148.90, 69.07),
            deepSky("M82", "Cigar Galaxy", "مجرة السيجار", 148.95, 69.68),
            deepSky("M51", "Whirlpool Galaxy", "مجرة الدوامة", 202.47, 47.20),
            deepSky("M104", "Sombrero Galaxy", "مجرة القبعة", 190.00, -11.62),
            deepSky("M33", "Triangulum Galaxy", "مجرة المثلث", 23.47, 30.65),
            deepSky("M5", "Globular Cluster", "عنقود كروي", 229.65, 2.08),
            deepSky("M3", "Globular Cluster", "عنقود كروي", 205.55, 28.38),
            deepSky("M15", "Globular Cluster", "عنقود كروي", 322.50, 12.17),
            deepSky("M4", "Globular Cluster", "عنقود كروي", 245.90, -26.53),
            deepSky("NGC 5139", "Omega Centauri", "أوميغا قنطورس", 201.69, -47.48),
        )

    private const val STAR_LIMIT = 1.7

    private fun deepSky(
        code: String,
        nameEn: String,
        nameAr: String,
        raDeg: Double,
        decDeg: Double,
    ) = TelescopeTarget(
        id = code,
        nameEn = "$nameEn ($code)",
        nameAr = "$nameAr ($code)",
        kind = TargetKind.DEEP_SKY,
        sky = Equatorial(raDeg, decDeg),
    )
}
