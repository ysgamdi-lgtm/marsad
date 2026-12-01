/*
 * Copyright (c) 2026 Penterakt LLC.
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */

package com.google.android.stardroid.telescope

import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.google.android.stardroid.R
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/** Connect, align and drive a Celestron WiFi telescope. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TelescopeScreen(
    controller: TelescopeController,
    onBack: () -> Unit,
) {
    val state by controller.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val context = LocalContext.current
    LaunchedEffect(state.message) {
        val message = state.message ?: return@LaunchedEffect
        controller.consumeMessage()
        snackbar.showSnackbar(context.getString(message.textRes()))
    }
    var picking by rememberSaveable { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.telescope_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.telescope_back),
                        )
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            ConnectionCard(state, controller)
            if (state.connection == Connection.CONNECTED) {
                StatusCard(state, controller)
                AlignmentCard(state, controller, onPickStar = { picking = true })
                HandControlCard(state, controller)
            }
            LocationCard(state)
        }
    }

    if (picking) {
        StarPicker(
            stars = remember { controller.visibleAlignmentStars() },
            onPick = {
                picking = false
                controller.beginAlignment(it)
            },
            onDismiss = { picking = false },
        )
    }
}

@Composable
private fun SectionCard(
    title: String,
    content: @Composable () -> Unit,
) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            content()
        }
    }
}

@Composable
private fun ConnectionCard(
    state: TelescopeState,
    controller: TelescopeController,
) {
    SectionCard(stringResource(R.string.telescope_connection)) {
        val status =
            when (state.connection) {
                Connection.CONNECTED -> R.string.telescope_connected
                Connection.CONNECTING -> R.string.telescope_connecting
                Connection.DISCONNECTED -> R.string.telescope_disconnected
            }
        Text(stringResource(status), style = MaterialTheme.typography.bodyLarge)
        state.firmware?.takeIf { state.connection == Connection.CONNECTED }?.let {
            Small(stringResource(R.string.telescope_firmware, it))
        }
        if (state.connection == Connection.DISCONNECTED) {
            Body(stringResource(R.string.telescope_connect_hint))
            var host by rememberSaveable(state.host) { mutableStateOf(state.host) }
            var port by rememberSaveable(state.port) { mutableStateOf(state.port.toString()) }
            // Addresses read left to right in any language.
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = host,
                        onValueChange = { host = it.trim() },
                        label = { Text(stringResource(R.string.telescope_host)) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                        modifier = Modifier.weight(2f),
                    )
                    OutlinedTextField(
                        value = port,
                        onValueChange = { port = it.filter(Char::isDigit).take(5) },
                        label = { Text(stringResource(R.string.telescope_port)) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f),
                    )
                }
            }
            Button(
                onClick = {
                    controller.setHost(
                        host.ifBlank { WifiAuxTransport.DEFAULT_HOST },
                        port.toIntOrNull() ?: WifiAuxTransport.DEFAULT_PORT,
                    )
                    controller.connect()
                },
                modifier = Modifier.fillMaxWidth(),
            ) { Text(stringResource(R.string.telescope_connect)) }
        } else if (state.connection == Connection.CONNECTED) {
            OutlinedButton(onClick = controller::disconnect, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.telescope_disconnect))
            }
        }
    }
}

@Composable
private fun StatusCard(
    state: TelescopeState,
    controller: TelescopeController,
) {
    SectionCard(stringResource(R.string.telescope_pointing)) {
        val target = state.targetName.orEmpty()
        val status =
            when (state.activity) {
                MountActivity.IDLE -> stringResource(R.string.telescope_status_idle)
                MountActivity.SLEWING -> stringResource(R.string.telescope_status_slewing, target)
                MountActivity.MANUAL -> stringResource(R.string.telescope_status_manual)
                MountActivity.TRACKING ->
                    if (target.isEmpty()) {
                        stringResource(R.string.telescope_status_tracking_nothing)
                    } else {
                        stringResource(R.string.telescope_status_tracking, target)
                    }
            }
        Text(status, style = MaterialTheme.typography.bodyLarge)
        state.pointing?.let { p ->
            Body(
                stringResource(
                    R.string.telescope_ra_dec,
                    formatHours(p.raDeg / 15),
                    formatDegrees(p.decDeg),
                ),
            )
        }
        state.pointingAltAz?.let { aa ->
            Body(stringResource(R.string.telescope_alt_az, aa.altDeg, aa.azDeg))
        }
        if (state.aligned) {
            Small(stringResource(R.string.telescope_goto_hint))
        }
        if (state.activity != MountActivity.IDLE) {
            Button(
                onClick = controller::stop,
                colors =
                    ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                modifier = Modifier.fillMaxWidth(),
            ) { Text(stringResource(R.string.telescope_stop)) }
        }
    }
}

@Composable
private fun AlignmentCard(
    state: TelescopeState,
    controller: TelescopeController,
    onPickStar: () -> Unit,
) {
    val arabic = isArabic()
    SectionCard(stringResource(R.string.telescope_alignment)) {
        val summary =
            when {
                state.aligned && state.rmsArcmin != null ->
                    stringResource(R.string.telescope_aligned_rms, state.rmsArcmin ?: 0.0)
                state.aligned -> stringResource(R.string.telescope_aligned)
                state.alignedStars.size == 1 -> stringResource(R.string.telescope_one_star)
                else -> stringResource(R.string.telescope_not_aligned)
            }
        Text(summary, style = MaterialTheme.typography.bodyLarge)
        if (state.alignedStars.isNotEmpty()) {
            val names =
                state.alignedStars.map { en ->
                    AlignmentStars.all.firstOrNull { it.nameEn == en }?.localName(arabic) ?: en
                }
            val separator = if (arabic) "، " else ", "
            Small(stringResource(R.string.telescope_aligned_stars, names.joinToString(separator)))
        }
        val aligning = state.aligningStar
        if (aligning != null) {
            Surface(
                color = MaterialTheme.colorScheme.secondaryContainer,
                shape = MaterialTheme.shapes.medium,
            ) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    val text =
                        if (state.alignedStars.isEmpty()) {
                            R.string.telescope_centre_star_first
                        } else {
                            R.string.telescope_centre_star
                        }
                    Text(stringResource(text, aligning.localName(arabic)))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(controller::confirmAlignmentStar, Modifier.weight(1f)) {
                            Text(stringResource(R.string.telescope_centred))
                        }
                        OutlinedButton(controller::cancelAlignment, Modifier.weight(1f)) {
                            Text(stringResource(R.string.telescope_cancel))
                        }
                    }
                }
            }
        } else {
            if (state.alignedStars.isEmpty()) {
                Body(stringResource(R.string.telescope_alignment_intro))
            }
            Button(onClick = onPickStar, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.telescope_add_star))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (state.alignedStars.isNotEmpty()) {
                    OutlinedButton(controller::clearAlignment, Modifier.weight(1f)) {
                        Text(stringResource(R.string.telescope_clear_alignment))
                    }
                }
                if (state.hasSavedAlignment && state.alignedStars.isEmpty()) {
                    OutlinedButton(controller::restoreAlignment, Modifier.weight(1f)) {
                        Text(stringResource(R.string.telescope_restore_alignment))
                    }
                }
            }
            if (state.hasSavedAlignment && state.alignedStars.isEmpty()) {
                Small(stringResource(R.string.telescope_restore_hint))
            }
        }
    }
}

@Composable
private fun HandControlCard(
    state: TelescopeState,
    controller: TelescopeController,
) {
    SectionCard(stringResource(R.string.telescope_hand_control)) {
        // The pad mirrors the sky, not the reading direction: right is right in Arabic too.
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            Column(
                Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                PadButton(Icons.Filled.KeyboardArrowUp, R.string.telescope_up) {
                    controller.move(0, if (it) 1 else 0)
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    PadButton(ArrowLeft, R.string.telescope_left) {
                        controller.move(if (it) -1 else 0, 0)
                    }
                    Spacer(Modifier.width(72.dp))
                    PadButton(ArrowRight, R.string.telescope_right) {
                        controller.move(if (it) 1 else 0, 0)
                    }
                }
                PadButton(Icons.Filled.KeyboardArrowDown, R.string.telescope_down) {
                    controller.move(0, if (it) -1 else 0)
                }
            }
        }
        Text(stringResource(R.string.telescope_speed, state.slewRate))
        Slider(
            value = state.slewRate.toFloat(),
            onValueChange = { controller.setSlewRate(it.roundToInt()) },
            valueRange = 1f..9f,
            steps = 7,
        )
        SwitchRow(stringResource(R.string.telescope_reverse_az), state.reverseAzimuth) {
            controller.setReversed(it, state.reverseAltitude)
        }
        SwitchRow(stringResource(R.string.telescope_reverse_alt), state.reverseAltitude) {
            controller.setReversed(state.reverseAzimuth, it)
        }
    }
}

@Composable
private fun Body(text: String) = Text(text, style = MaterialTheme.typography.bodyMedium)

@Composable
private fun Small(text: String) = Text(text, style = MaterialTheme.typography.bodySmall)

private val ArrowLeft = Icons.AutoMirrored.Filled.KeyboardArrowLeft
private val ArrowRight = Icons.AutoMirrored.Filled.KeyboardArrowRight

/** A hold-to-move button: [onHold] gets true on press and false on release. */
@Composable
private fun PadButton(
    icon: ImageVector,
    label: Int,
    onHold: (Boolean) -> Unit,
) {
    Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.primaryContainer,
        modifier =
            Modifier
                .padding(4.dp)
                .size(72.dp)
                .pointerInput(Unit) {
                    detectTapGestures(
                        onPress = {
                            onHold(true)
                            tryAwaitRelease()
                            onHold(false)
                        },
                    )
                },
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = stringResource(label), modifier = Modifier.size(40.dp))
        }
    }
}

@Composable
private fun SwitchRow(
    label: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
private fun LocationCard(state: TelescopeState) {
    SectionCard(stringResource(R.string.telescope_location)) {
        if (state.locationKnown) {
            Text(
                stringResource(
                    R.string.telescope_location_value,
                    state.latitudeDeg,
                    state.longitudeDeg,
                ),
            )
        } else {
            Text(
                stringResource(R.string.telescope_location_unknown),
                color = MaterialTheme.colorScheme.error,
            )
        }
    }
}

@Composable
private fun StarPicker(
    stars: List<Pair<AlignmentStar, AltAz>>,
    onPick: (AlignmentStar) -> Unit,
    onDismiss: () -> Unit,
) {
    val arabic = isArabic()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.telescope_pick_star)) },
        text = {
            if (stars.isEmpty()) {
                Text(stringResource(R.string.telescope_pick_star_none))
            } else {
                LazyColumn {
                    items(stars, key = { it.first.nameEn }) { (star, altAz) ->
                        ListItem(
                            headlineContent = { Text(star.localName(arabic)) },
                            supportingContent = {
                                Text(
                                    stringResource(
                                        R.string.telescope_star_direction,
                                        altAz.altDeg.roundToInt(),
                                        stringResource(compassPoint(altAz.azDeg)),
                                    ),
                                )
                            },
                            modifier =
                                Modifier.pointerInput(star) { detectTapGestures { onPick(star) } },
                        )
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.telescope_cancel)) }
        },
    )
}

private fun AlignmentStar.localName(arabic: Boolean): String = if (arabic) nameAr else nameEn

@Composable
private fun isArabic() = LocalConfiguration.current.locales[0].language == "ar"

private fun compassPoint(azDeg: Double): Int {
    val points =
        listOf(
            R.string.telescope_dir_n,
            R.string.telescope_dir_ne,
            R.string.telescope_dir_e,
            R.string.telescope_dir_se,
            R.string.telescope_dir_s,
            R.string.telescope_dir_sw,
            R.string.telescope_dir_w,
            R.string.telescope_dir_nw,
        )
    return points[(((azDeg % 360 + 360) % 360 + 22.5) / 45).toInt() % 8]
}

private fun formatHours(hours: Double): String {
    val total = ((hours % 24 + 24) % 24 * 3600).roundToInt()
    return String.format(
        Locale.ROOT,
        "%02dh %02dm %02ds",
        total / 3600,
        total / 60 % 60,
        total % 60,
    )
}

private fun formatDegrees(deg: Double): String {
    val sign = if (deg < 0) "−" else "+"
    val total = (abs(deg) * 3600).roundToInt()
    return String.format(
        Locale.ROOT,
        "%s%02d° %02d′ %02d″",
        sign,
        total / 3600,
        total / 60 % 60,
        total % 60,
    )
}

private fun TelescopeMessage.textRes(): Int =
    when (this) {
        TelescopeMessage.CONNECT_FAILED -> R.string.telescope_msg_connect_failed
        TelescopeMessage.CONNECTION_LOST -> R.string.telescope_msg_connection_lost
        TelescopeMessage.BELOW_HORIZON -> R.string.telescope_msg_below_horizon
        TelescopeMessage.NEAR_ZENITH -> R.string.telescope_msg_near_zenith
        TelescopeMessage.NOT_ALIGNED -> R.string.telescope_msg_not_aligned
        TelescopeMessage.STARS_TOO_CLOSE -> R.string.telescope_msg_stars_too_close
        TelescopeMessage.SLEW_FAILED -> R.string.telescope_msg_slew_failed
        TelescopeMessage.STAR_ADDED -> R.string.telescope_msg_star_added
        TelescopeMessage.ALIGNMENT_COMPLETE -> R.string.telescope_msg_alignment_complete
        TelescopeMessage.ARRIVED -> R.string.telescope_msg_arrived
        TelescopeMessage.NO_SAVED_ALIGNMENT -> R.string.telescope_msg_no_saved
        TelescopeMessage.ALIGNMENT_RESTORED -> R.string.telescope_msg_restored
    }
