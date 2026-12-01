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
     * Slews to a J2000 position and tracks it; `null` while no aligned telescope is connected,
     * which hides the info card's button.
     */
    val goTo: ((name: String, raDeg: Double, decDeg: Double) -> Unit)?,
)

val LocalTelescopeHooks = compositionLocalOf<TelescopeHooks?> { null }
