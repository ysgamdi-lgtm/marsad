/*
 * Copyright (c) 2026 YSGAMDI@ (Marsad).
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */

package com.google.android.stardroid.telescope

/** A bright, easy-to-recognise star for aligning the mount. J2000 position. */
data class AlignmentStar(
    val nameEn: String,
    val nameAr: String,
    val raHours: Double,
    val decDeg: Double,
    val magnitude: Double,
) {
    val position: Equatorial get() = Equatorial(raHours * 15.0, decDeg)
}

/** The classic alignment stars of both hemispheres (Hipparcos J2000 positions). */
object AlignmentStars {
    val all: List<AlignmentStar> =
        listOf(
            AlignmentStar("Sirius", "الشعرى اليمانية", 6.75248, -16.71612, -1.46),
            AlignmentStar("Canopus", "سهيل", 6.39920, -52.69566, -0.74),
            AlignmentStar("Arcturus", "السماك الرامح", 14.26103, 19.18241, -0.05),
            AlignmentStar("Rigil Kentaurus", "رجل القنطور", 14.66014, -60.83399, -0.01),
            AlignmentStar("Vega", "النسر الواقع", 18.61565, 38.78369, 0.03),
            AlignmentStar("Capella", "العيوق", 5.27816, 45.99799, 0.08),
            AlignmentStar("Rigel", "رجل الجبار", 5.24230, -8.20164, 0.13),
            AlignmentStar("Procyon", "الشعرى الشامية", 7.65503, 5.22499, 0.34),
            AlignmentStar("Achernar", "آخر النهر", 1.62857, -57.23675, 0.46),
            AlignmentStar("Betelgeuse", "منكب الجوزاء", 5.91953, 7.40706, 0.50),
            AlignmentStar("Hadar", "حضار", 14.06372, -60.37304, 0.61),
            AlignmentStar("Altair", "النسر الطائر", 19.84639, 8.86832, 0.76),
            AlignmentStar("Acrux", "ألفا الصليب الجنوبي", 12.44330, -63.09909, 0.76),
            AlignmentStar("Aldebaran", "الدبران", 4.59868, 16.50930, 0.86),
            AlignmentStar("Antares", "قلب العقرب", 16.49013, -26.43200, 0.96),
            AlignmentStar("Spica", "السماك الأعزل", 13.41988, -11.16132, 0.97),
            AlignmentStar("Pollux", "رأس التوأم المؤخر", 7.75526, 28.02620, 1.14),
            AlignmentStar("Fomalhaut", "فم الحوت", 22.96085, -29.62224, 1.16),
            AlignmentStar("Deneb", "ذنب الدجاجة", 20.69053, 45.28034, 1.25),
            AlignmentStar("Mimosa", "بيتا الصليب الجنوبي", 12.79536, -59.68877, 1.25),
            AlignmentStar("Regulus", "قلب الأسد", 10.13953, 11.96721, 1.40),
            AlignmentStar("Adhara", "العذارى", 6.97710, -28.97208, 1.50),
            AlignmentStar("Castor", "رأس التوأم المقدم", 7.57663, 31.88828, 1.58),
            AlignmentStar("Shaula", "الشولة", 17.56015, -37.10382, 1.62),
            AlignmentStar("Gacrux", "غاما الصليب الجنوبي", 12.51943, -57.11321, 1.64),
            AlignmentStar("Bellatrix", "الناجذ", 5.41885, 6.34970, 1.64),
            AlignmentStar("Elnath", "الناطح", 5.43820, 28.60745, 1.65),
            AlignmentStar("Alnilam", "النظام", 5.60356, -1.20192, 1.69),
            AlignmentStar("Alnair", "النير", 22.13722, -46.96097, 1.74),
            AlignmentStar("Alnitak", "النطاق", 5.67931, -1.94257, 1.77),
            AlignmentStar("Alioth", "الجون", 12.90049, 55.95982, 1.77),
            AlignmentStar("Dubhe", "الدب الأكبر (الظهر)", 11.06213, 61.75103, 1.79),
            AlignmentStar("Mirfak", "مرفق الثريا", 3.40538, 49.86118, 1.79),
            AlignmentStar("Wezen", "الوزن", 7.13986, -26.39320, 1.83),
            AlignmentStar("Kaus Australis", "القوس الجنوبي", 18.40287, -34.38462, 1.85),
            AlignmentStar("Alkaid", "القائد", 13.79234, 49.31327, 1.86),
            AlignmentStar("Menkalinan", "منكب ذي العنان", 5.99215, 44.94743, 1.90),
            AlignmentStar("Alhena", "الهنعة", 6.62853, 16.39928, 1.93),
            AlignmentStar("Peacock", "الطاووس", 20.42746, -56.73509, 1.94),
            AlignmentStar("Polaris", "الجدي (نجم القطب)", 2.53030, 89.26411, 1.97),
            AlignmentStar("Mirzam", "المرزم", 6.37833, -17.95592, 1.98),
            AlignmentStar("Alphard", "الفرد", 9.45979, -8.65860, 1.99),
            AlignmentStar("Hamal", "الحمل", 2.11956, 23.46242, 2.01),
            AlignmentStar("Diphda", "ذنب قيطس", 0.72649, -17.98661, 2.04),
            AlignmentStar("Nunki", "النعائم", 18.92109, -26.29672, 2.05),
            AlignmentStar("Alpheratz", "سرة الفرس", 0.13979, 29.09043, 2.06),
            AlignmentStar("Rasalhague", "رأس الحواء", 17.58224, 12.56004, 2.07),
            AlignmentStar("Kochab", "كوكب الدب الأصغر", 14.84509, 74.15550, 2.08),
            AlignmentStar("Saiph", "السيف", 5.79594, -9.66960, 2.09),
            AlignmentStar("Denebola", "الصرفة", 11.81766, 14.57206, 2.13),
            AlignmentStar("Algol", "رأس الغول", 3.13615, 40.95565, 2.12),
            AlignmentStar("Mizar", "المئزر", 13.39876, 54.92536, 2.23),
            AlignmentStar("Markab", "متن الفرس", 23.07935, 15.20527, 2.48),
            AlignmentStar("Enif", "أنف الفرس", 21.73643, 9.87501, 2.38),
            AlignmentStar("Unukalhai", "عنق الحية", 15.73780, 6.42563, 2.63),
            AlignmentStar("Menkar", "المنخر", 3.03799, 4.08973, 2.54),
        )

    /** Stars well placed for alignment now, between [minAlt] and [maxAlt]; brightest first. */
    fun visible(
        epochMs: Long,
        site: Site,
        minAlt: Double = 15.0,
        maxAlt: Double = 75.0,
    ): List<Pair<AlignmentStar, AltAz>> =
        all
            .map { it to SkyMath.apparentAltAz(it.position, epochMs, site) }
            .filter { (_, altAz) -> altAz.altDeg in minAlt..maxAlt }
            .sortedBy { (star, _) -> star.magnitude }
}
