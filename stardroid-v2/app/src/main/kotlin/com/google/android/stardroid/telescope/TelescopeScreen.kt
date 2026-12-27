/*
 * Copyright (c) 2026 YSGAMDI@ (Marsad).
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */

package com.google.android.stardroid.telescope

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import android.util.Log
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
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
import androidx.compose.ui.input.pointer.pointerInput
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
    content: @Composable ColumnScope.() -> Unit,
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
                Connection.RECONNECTING -> R.string.telescope_reconnecting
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
            val context = LocalContext.current
            TextButton(
                onClick = { context.openWifiSettings() },
                modifier = Modifier.fillMaxWidth(),
            ) { Text(stringResource(R.string.telescope_wifi_settings)) }
        } else if (state.connection != Connection.CONNECTING) {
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
        Text(
            state.statusText(LocalContext.current),
            style = MaterialTheme.typography.bodyLarge,
        )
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
    val arabic = LocalContext.current.isArabic()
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
        DirectionPad(controller, buttonSize = 72.dp, Modifier.align(Alignment.CenterHorizontally))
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
        when (state.siteStatus) {
            SiteStatus.KNOWN ->
                Text(
                    stringResource(
                        R.string.telescope_location_value,
                        state.latitudeDeg,
                        state.longitudeDeg,
                    ),
                )
            SiteStatus.LOCATING -> Text(stringResource(R.string.telescope_location_finding))
            SiteStatus.UNKNOWN ->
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
    val arabic = LocalContext.current.isArabic()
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

/** Android's own WiFi panel, over the app; the full settings page before Android 10. */
private fun Context.openWifiSettings() {
    val action =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            Settings.Panel.ACTION_WIFI
        } else {
            Settings.ACTION_WIFI_SETTINGS
        }
    try {
        startActivity(Intent(action))
    } catch (e: ActivityNotFoundException) {
        Log.w("TelescopeScreen", "No WiFi settings on this device", e)
    }
}
