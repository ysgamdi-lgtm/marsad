/*
 * Copyright (c) 2026 Penterakt LLC.
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */

package com.google.android.stardroid.telescope

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import java.io.IOException
import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketTimeoutException

/**
 * TCP to the telescope's own WiFi (a NexStar Evolution's built-in access point, or a SkyPortal
 * WiFi module), 1.2.3.4:2000 by default.
 *
 * That network has no internet, so Android would happily send our traffic over mobile data
 * instead. The socket is therefore created from the WiFi network's own socket factory.
 */
class WifiAuxTransport private constructor(private val socket: Socket) : AuxTransport {
    private val input = socket.getInputStream()
    private val output = socket.getOutputStream()

    override fun write(bytes: ByteArray) {
        output.write(bytes)
        output.flush()
    }

    override fun read(
        into: ByteArray,
        timeoutMs: Int,
    ): Int {
        socket.soTimeout = timeoutMs.coerceAtLeast(1)
        return try {
            val n = input.read(into)
            if (n < 0) throw IOException("telescope closed the connection")
            n
        } catch (_: SocketTimeoutException) {
            0
        }
    }

    override fun close() {
        runCatching { socket.close() }
    }

    companion object {
        const val DEFAULT_HOST = "1.2.3.4"
        const val DEFAULT_PORT = 2000
        private const val CONNECT_TIMEOUT_MS = 6000

        fun open(
            context: Context,
            host: String,
            port: Int,
        ): WifiAuxTransport {
            val socket = wifiSocket(context) ?: Socket()
            try {
                socket.tcpNoDelay = true
                socket.connect(InetSocketAddress(host, port), CONNECT_TIMEOUT_MS)
            } catch (e: IOException) {
                runCatching { socket.close() }
                throw e
            }
            return WifiAuxTransport(socket)
        }

        @Suppress("DEPRECATION")
        private fun wifiSocket(context: Context): Socket? {
            val cm = context.getSystemService(ConnectivityManager::class.java) ?: return null
            val wifi =
                cm.allNetworks.firstOrNull { network ->
                    val caps = cm.getNetworkCapabilities(network)
                    caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
                } ?: return null
            return runCatching { wifi.socketFactory.createSocket() }.getOrNull()
        }
    }
}
