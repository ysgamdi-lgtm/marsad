/*
 * Copyright (c) 2026 YSGAMDI@ (Marsad).
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */

package com.google.android.stardroid.telescope

import kotlin.math.roundToInt

/** Whether the mount runs on its battery or on external power, as it reports it. */
enum class BatteryPower { DISCHARGING, CHARGING, FULL }

/** The mount's own three-step judgement of its battery. */
enum class BatteryLevel { LOW, MEDIUM, HIGH }

/**
 * What the battery controller of a NexStar Evolution says. It reports a voltage, never a
 * percentage, so [percent] is an estimate; [level] is the mount's own word.
 */
data class BatteryStatus(
    val power: BatteryPower,
    val level: BatteryLevel,
    val volts: Double,
) {
    /**
     * Charge left, to the nearest 5%. Rough by nature: a LiFePO4 pack holds nearly the same
     * voltage through most of its charge. Meaningless while charging, which raises the voltage.
     */
    val percent: Int
        get() {
            if (power == BatteryPower.FULL) return 100
            val estimate = (percentAt(volts) / 5).roundToInt() * 5
            return if (level == BatteryLevel.LOW) estimate.coerceAtMost(LOW_PERCENT) else estimate
        }

    companion object {
        const val LOW_PERCENT = 20
        private const val REPLY_SIZE = 6
        private val PLAUSIBLE_VOLTS = 5.0..16.0

        /** Volts to percent for the Evolution's 9.6 V (three-cell) LiFePO4 pack, on battery. */
        private val CURVE =
            listOf(
                7.5 to 0.0,
                9.0 to 10.0,
                9.6 to 20.0,
                9.66 to 30.0,
                9.75 to 40.0,
                9.9 to 70.0,
                10.05 to 90.0,
                10.2 to 100.0,
            )

        /**
         * Reads the reply: power state, level, then the voltage as big-endian microvolts. `null`
         * for anything that is not a believable reading.
         */
        fun parse(data: ByteArray): BatteryStatus? {
            if (data.size != REPLY_SIZE) return null
            val power = BatteryPower.entries.getOrNull(data[0].toInt()) ?: return null
            val level = BatteryLevel.entries.getOrNull(data[1].toInt()) ?: return null
            val microvolts =
                data.drop(2).fold(0L) { value, b -> (value shl 8) or (b.toLong() and 0xFF) }
            val volts = microvolts / 1_000_000.0
            return if (volts in PLAUSIBLE_VOLTS) BatteryStatus(power, level, volts) else null
        }

        private fun percentAt(volts: Double): Double {
            val above = CURVE.indexOfFirst { (v, _) -> v >= volts }
            if (above == 0) return 0.0
            if (above < 0) return 100.0
            val (v0, p0) = CURVE[above - 1]
            val (v1, p1) = CURVE[above]
            return p0 + (p1 - p0) * (volts - v0) / (v1 - v0)
        }
    }
}
