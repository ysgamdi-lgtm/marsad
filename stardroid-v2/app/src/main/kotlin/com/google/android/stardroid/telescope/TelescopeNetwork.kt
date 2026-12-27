/*
 * Copyright (c) 2026 YSGAMDI@ (Marsad).
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */

package com.google.android.stardroid.telescope

import android.annotation.SuppressLint
import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.wifi.WifiManager
import android.os.PowerManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Keeps the phone on the telescope's WiFi. That network has no internet, so left alone Android
 * routes traffic to mobile data and lets the radio doze between packets, and the connection
 * drops every few minutes. Holding a request for the network, a WiFi lock and a CPU wake lock
 * from [hold] to [release] prevents that.
 */
class TelescopeNetwork(context: Context) {
    private val connectivity = context.getSystemService(ConnectivityManager::class.java)

    @Suppress("DEPRECATION")
    private val wifiLock =
        context
            .getSystemService(WifiManager::class.java)
            .createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF, "marsad:telescope")
            .apply { setReferenceCounted(false) }

    private val wakeLock =
        context
            .getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "marsad:telescope")
            .apply { setReferenceCounted(false) }

    private val wifi = MutableStateFlow<Network?>(null)
    private var callback: ConnectivityManager.NetworkCallback? = null

    // Released by the user's Disconnect, or by the controller giving up on a lost telescope.
    @SuppressLint("WakelockTimeout")
    @Synchronized
    fun hold() {
        if (callback != null) return
        wifiLock.acquire()
        wakeLock.acquire()
        val request =
            NetworkRequest
                .Builder()
                .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
                // Without this the request would only accept WiFi that reaches the internet.
                .removeCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                .build()
        val watcher =
            object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    wifi.value = network
                }

                override fun onLost(network: Network) {
                    wifi.compareAndSet(network, null)
                }
            }
        connectivity.requestNetwork(request, watcher)
        callback = watcher
    }

    @Synchronized
    fun release() {
        callback?.let { connectivity.unregisterNetworkCallback(it) }
        callback = null
        wifi.value = null
        if (wifiLock.isHeld) wifiLock.release()
        if (wakeLock.isHeld) wakeLock.release()
    }

    /** The WiFi network, waiting up to [timeoutMs] for the phone to join one. */
    suspend fun await(timeoutMs: Long): Network? =
        withTimeoutOrNull(timeoutMs) { wifi.first { it != null } }
}
