/*
 * Copyright (c) 2026 Penterakt LLC.
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */

package com.google.android.stardroid.ui.telescope

import androidx.compose.runtime.compositionLocalOf

/**
 * What the shared screens may ask of a connected GoTo telescope. Provided by the Android app;
 * absent (null) on platforms without telescope control, so the menu row and the card button
 * simply don't appear there.
 */
class TelescopeHooks(
    /** Opens the telescope screen (connect, align, hand control). */
    val openTelescope: () -> Unit,
    /**
     * Slews to an object and tracks it, by catalogue id for what moves (the Moon, planets) and
     * by J2000 position for the rest; `null` while no telescope is connected, which hides the
     * info card's button.
     */
    val goTo: ((id: String, name: String, raDeg: Double, decDeg: Double) -> Unit)?,
    val battery: TelescopeBattery = TelescopeBattery(TelescopeBatteryState.DISCONNECTED),
)

/** [DISCONNECTED], [READING] and [SILENT] have nothing to show yet; the rest are readings. */
enum class TelescopeBatteryState {
    DISCONNECTED,
    READING,
    SILENT,
    GOOD,
    MEDIUM,
    LOW,
    CHARGING,
    FULL,
}

/** The telescope's battery for the menu; [percent] is an estimate, `null` where it can't be made. */
data class TelescopeBattery(
    val state: TelescopeBatteryState,
    val percent: Int? = null,
)

val LocalTelescopeHooks = compositionLocalOf<TelescopeHooks?> { null }
