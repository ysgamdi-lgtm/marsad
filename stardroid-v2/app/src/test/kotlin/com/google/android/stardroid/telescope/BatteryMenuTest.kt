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
import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test

class BatteryMenuTest {
    private fun connected(
        power: BatteryPower,
        level: BatteryLevel,
        volts: Double,
    ) = TelescopeState(
        connection = Connection.CONNECTED,
        battery = BatteryStatus(power, level, volts),
    ).batteryForMenu()

    @Test
    fun nothingIsClaimedWithoutAReading() {
        assertThat(TelescopeState().batteryForMenu())
            .isEqualTo(TelescopeBattery(TelescopeBatteryState.DISCONNECTED))
        val fresh = TelescopeState(connection = Connection.CONNECTED)
        assertThat(fresh.batteryForMenu())
            .isEqualTo(TelescopeBattery(TelescopeBatteryState.READING))
        assertThat(fresh.copy(batterySilent = true).batteryForMenu())
            .isEqualTo(TelescopeBattery(TelescopeBatteryState.SILENT))
    }

    @Test
    fun onBatteryItSaysWhetherToCarryOn() {
        assertThat(connected(BatteryPower.DISCHARGING, BatteryLevel.HIGH, 9.9))
            .isEqualTo(TelescopeBattery(TelescopeBatteryState.GOOD, 70))
        assertThat(connected(BatteryPower.DISCHARGING, BatteryLevel.MEDIUM, 9.75))
            .isEqualTo(TelescopeBattery(TelescopeBatteryState.MEDIUM, 40))
        assertThat(connected(BatteryPower.DISCHARGING, BatteryLevel.MEDIUM, 9.0))
            .isEqualTo(TelescopeBattery(TelescopeBatteryState.LOW, 10))
    }

    @Test
    fun noPercentageWhileCharging() {
        assertThat(connected(BatteryPower.CHARGING, BatteryLevel.HIGH, 10.4))
            .isEqualTo(TelescopeBattery(TelescopeBatteryState.CHARGING))
        assertThat(connected(BatteryPower.FULL, BatteryLevel.HIGH, 10.486))
            .isEqualTo(TelescopeBattery(TelescopeBatteryState.FULL, 100))
    }
}
