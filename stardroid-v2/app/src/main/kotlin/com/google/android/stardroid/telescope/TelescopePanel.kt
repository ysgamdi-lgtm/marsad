/*
 * Copyright (c) 2026 YSGAMDI@ (Marsad).
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */

package com.google.android.stardroid.telescope

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.google.android.stardroid.R
import com.google.android.stardroid.ui.map.isLandscapeWindow
import kotlin.math.roundToInt

/**
 * The telescope's controls over the sky map: arrows to centre the target, the target list, and
 * the Track button. Folds down to its status line to leave the map clear.
 */
@Composable
fun TelescopePanel(
    controller: TelescopeController,
    snackbar: SnackbarHostState,
    onOpenTelescope: () -> Unit,
) {
    val state by controller.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    LaunchedEffect(state.message) {
        val message = state.message ?: return@LaunchedEffect
        controller.consumeMessage()
        snackbar.showSnackbar(context.getString(message.textRes()))
    }
    var expanded by rememberSaveable { mutableStateOf(true) }
    var choosing by rememberSaveable { mutableStateOf(false) }

    // Clear of the map's own buttons: the layer rail, and the actions, which are a bottom row in
    // portrait and a column on the right edge in landscape.
    val besideActions = isLandscapeWindow()
    Box(Modifier.fillMaxSize().safeDrawingPadding()) {
        Surface(
            shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
            // A see-through colour is none the theme knows, so it can't pick the text colour.
            contentColor = MaterialTheme.colorScheme.onSurface,
            modifier =
                Modifier
                    .align(Alignment.BottomEnd)
                    .padding(
                        start = 72.dp,
                        end = if (besideActions) 72.dp else 8.dp,
                        bottom = if (besideActions) 8.dp else 68.dp,
                    ).widthIn(max = 320.dp),
        ) {
            Column(Modifier.padding(horizontal = 12.dp, vertical = 4.dp)) {
                if (state.connection == Connection.DISCONNECTED) {
                    DisconnectedRow(controller, onOpenTelescope)
                } else {
                    StatusRow(state, expanded, onOpenTelescope) { expanded = !expanded }
                    if (expanded && state.connection == Connection.CONNECTED) {
                        Controls(state, controller, onChoose = { choosing = true })
                    }
                }
            }
        }
    }

    if (choosing) {
        TargetSheet(
            targets = remember { controller.visibleTargets() },
            onPick = {
                choosing = false
                controller.goTo(it)
            },
            onDismiss = { choosing = false },
        )
    }
}

@Composable
private fun DisconnectedRow(
    controller: TelescopeController,
    onOpenTelescope: () -> Unit,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            stringResource(R.string.telescope_title),
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.clickable(onClick = onOpenTelescope).padding(end = 12.dp),
        )
        Button(onClick = controller::connect) {
            Text(stringResource(R.string.telescope_connect))
        }
    }
}

/** What the telescope is doing; tapping it opens the full telescope screen. */
@Composable
private fun StatusRow(
    state: TelescopeState,
    expanded: Boolean,
    onOpenTelescope: () -> Unit,
    onToggle: () -> Unit,
) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(
            state.statusText(LocalContext.current),
            style = MaterialTheme.typography.bodyMedium,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).clickable(onClick = onOpenTelescope),
        )
        IconButton(onClick = onToggle) {
            Icon(
                if (expanded) Icons.Filled.KeyboardArrowDown else Icons.Filled.KeyboardArrowUp,
                contentDescription =
                    stringResource(
                        if (expanded) {
                            R.string.telescope_panel_hide
                        } else {
                            R.string.telescope_panel_show
                        },
                    ),
            )
        }
    }
}

@Composable
private fun Controls(
    state: TelescopeState,
    controller: TelescopeController,
    onChoose: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        DirectionPad(controller, buttonSize = 52.dp)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            FilledTonalButton(onChoose, Modifier.fillMaxWidth(), contentPadding = Tight) {
                Text(stringResource(R.string.telescope_targets), maxLines = 1)
            }
            val tracking = state.activity == MountActivity.TRACKING
            Button(
                onClick = controller::toggleTracking,
                enabled = tracking || state.activity == MountActivity.IDLE,
                contentPadding = Tight,
                modifier = Modifier.fillMaxWidth(),
            ) {
                val label =
                    if (tracking) R.string.telescope_track_stop else R.string.telescope_track
                Text(stringResource(label), maxLines = 1)
            }
            Button(
                onClick = controller::stop,
                enabled = state.activity != MountActivity.IDLE,
                colors =
                    ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                contentPadding = Tight,
                modifier = Modifier.fillMaxWidth(),
            ) { Text(stringResource(R.string.telescope_stop), maxLines = 1) }
        }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        for ((label, rate) in SPEEDS) {
            FilterChip(
                selected = state.slewRate == rate,
                onClick = { controller.setSlewRate(rate) },
                label = { Text(stringResource(label), maxLines = 1) },
            )
        }
    }
}

private val Tight = ButtonDefaults.TextButtonContentPadding

/** Hand-control rates: centring at high power, small hops, and crossing the sky. */
private val SPEEDS =
    listOf(
        R.string.telescope_speed_fine to 3,
        R.string.telescope_speed_medium to 6,
        R.string.telescope_speed_fast to 9,
    )

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TargetSheet(
    targets: List<Pair<TelescopeTarget, AltAz>>,
    onPick: (TelescopeTarget) -> Unit,
    onDismiss: () -> Unit,
) {
    val arabic = LocalContext.current.isArabic()
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Text(
            stringResource(R.string.telescope_targets_title),
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.padding(horizontal = 16.dp),
        )
        LazyColumn {
            for ((kind, group) in targets.groupBy { (target, _) -> target.kind }) {
                item(key = kind) {
                    Text(
                        stringResource(kind.titleRes()),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(start = 16.dp, top = 12.dp),
                    )
                }
                items(group, key = { (target, _) -> target.id }) { (target, altAz) ->
                    ListItem(
                        headlineContent = { Text(target.localName(arabic)) },
                        supportingContent = {
                            Text(
                                stringResource(
                                    R.string.telescope_star_direction,
                                    altAz.altDeg.roundToInt(),
                                    stringResource(compassPoint(altAz.azDeg)),
                                ),
                            )
                        },
                        trailingContent = {
                            Button(onClick = { onPick(target) }) {
                                Text(stringResource(R.string.telescope_go))
                            }
                        },
                    )
                }
            }
        }
    }
}

private fun TargetKind.titleRes() =
    when (this) {
        TargetKind.SOLAR_SYSTEM -> R.string.telescope_kind_solar_system
        TargetKind.STAR -> R.string.telescope_kind_stars
        TargetKind.DEEP_SKY -> R.string.telescope_kind_deep_sky
    }
