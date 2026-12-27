/*
 * Copyright (c) 2026 YSGAMDI@ (Marsad).
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */

package com.google.android.stardroid.telescope

import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.google.android.stardroid.R

/** Four arrows that move the telescope while held. */
@Composable
internal fun DirectionPad(
    controller: TelescopeController,
    buttonSize: Dp,
    modifier: Modifier = Modifier,
) {
    // The pad mirrors the sky, not the reading direction: right is right in Arabic too.
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
            PadButton(Icons.Filled.KeyboardArrowUp, R.string.telescope_up, buttonSize) {
                controller.move(0, if (it) 1 else 0)
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                PadButton(ArrowLeft, R.string.telescope_left, buttonSize) {
                    controller.move(if (it) -1 else 0, 0)
                }
                Spacer(Modifier.width(buttonSize * 0.8f))
                PadButton(ArrowRight, R.string.telescope_right, buttonSize) {
                    controller.move(if (it) 1 else 0, 0)
                }
            }
            PadButton(Icons.Filled.KeyboardArrowDown, R.string.telescope_down, buttonSize) {
                controller.move(0, if (it) -1 else 0)
            }
        }
    }
}

private val ArrowLeft = Icons.AutoMirrored.Filled.KeyboardArrowLeft
private val ArrowRight = Icons.AutoMirrored.Filled.KeyboardArrowRight

/** A hold-to-move button: [onHold] gets true on press and false on release. */
@Composable
private fun PadButton(
    icon: ImageVector,
    label: Int,
    size: Dp,
    onHold: (Boolean) -> Unit,
) {
    Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.primaryContainer,
        modifier =
            Modifier
                .padding(2.dp)
                .size(size)
                .pointerInput(Unit) {
                    detectTapGestures(
                        onPress = {
                            onHold(true)
                            // Also when the button goes away mid-press (screen closed, call
                            // coming in): the telescope must never be left running.
                            try {
                                tryAwaitRelease()
                            } finally {
                                onHold(false)
                            }
                        },
                    )
                },
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                icon,
                contentDescription = stringResource(label),
                modifier = Modifier.size(size * 0.6f),
            )
        }
    }
}
