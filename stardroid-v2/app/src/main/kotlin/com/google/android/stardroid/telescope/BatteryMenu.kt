/*
 * Copyright (c) 2026 YSGAMDI@ (Marsad).
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */

package com.google.android.stardroid.telescope

import com.google.android.stardroid.ui.telescope.TelescopeBattery
import com.google.android.stardroid.ui.telescope.TelescopeBatteryState

/** What the map's menu says about the telescope's battery. */
fun TelescopeState.batteryForMenu(): TelescopeBattery {
    val reading = battery
    return when {
        connection != Connection.CONNECTED -> TelescopeBattery(TelescopeBatteryState.DISCONNECTED)
        reading != null -> reading.forMenu()
        batterySilent -> TelescopeBattery(TelescopeBatteryState.SILENT)
        else -> TelescopeBattery(TelescopeBatteryState.READING)
    }
}

private fun BatteryStatus.forMenu(): TelescopeBattery =
    when {
        power == BatteryPower.FULL -> TelescopeBattery(TelescopeBatteryState.FULL, percent)
        // The charger lifts the voltage, so any percentage made from it would read too high.
        power == BatteryPower.CHARGING -> TelescopeBattery(TelescopeBatteryState.CHARGING)
        level == BatteryLevel.LOW || percent <= BatteryStatus.LOW_PERCENT ->
            TelescopeBattery(TelescopeBatteryState.LOW, percent)
        level == BatteryLevel.MEDIUM -> TelescopeBattery(TelescopeBatteryState.MEDIUM, percent)
        else -> TelescopeBattery(TelescopeBatteryState.GOOD, percent)
    }
