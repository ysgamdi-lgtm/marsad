/*
 * Copyright (c) 2026 YSGAMDI@ (Marsad).
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */

package com.google.android.stardroid.telescope

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.google.android.stardroid.R
import com.google.android.stardroid.ui.MainActivity
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Lives as long as the telescope connection, so Android leaves the app running (and tracking)
 * with the screen off or a camera app in front. The connection itself is [TelescopeController]'s.
 */
@AndroidEntryPoint
class TelescopeService : Service() {
    @Inject lateinit var controller: TelescopeController

    private val scope = CoroutineScope(Dispatchers.Main + SupervisorJob())

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(
                CHANNEL,
                getString(R.string.telescope_title),
                NotificationManager.IMPORTANCE_LOW,
            ),
        )
        // Here rather than in onStartCommand: Android insists on it even if a connection that
        // failed at once has already stopped this service again.
        ServiceCompat.startForeground(
            this,
            NOTIFICATION_ID,
            notification(),
            ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE,
        )
        scope.launch {
            controller.state
                .map { Triple(it.connection, it.activity, it.target) }
                .distinctUntilChanged()
                .collect { (connection, _, _) ->
                    if (connection == Connection.DISCONNECTED) {
                        stopSelf()
                    } else {
                        getSystemService(NotificationManager::class.java)
                            .notify(NOTIFICATION_ID, notification())
                    }
                }
        }
    }

    override fun onStartCommand(
        intent: Intent?,
        flags: Int,
        startId: Int,
    ): Int {
        if (intent?.action == ACTION_DISCONNECT) controller.disconnect()
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private fun notification(): Notification {
        val open =
            PendingIntent.getActivity(
                this,
                0,
                Intent(this, MainActivity::class.java),
                PendingIntent.FLAG_IMMUTABLE,
            )
        val disconnect =
            PendingIntent.getService(
                this,
                1,
                Intent(this, TelescopeService::class.java).setAction(ACTION_DISCONNECT),
                PendingIntent.FLAG_IMMUTABLE,
            )
        return NotificationCompat
            .Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_skymap)
            .setContentTitle(getString(R.string.telescope_title))
            .setContentText(controller.state.value.statusText(this))
            .setContentIntent(open)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .addAction(0, getString(R.string.telescope_disconnect), disconnect)
            .build()
    }

    companion object {
        private const val CHANNEL = "telescope"
        private const val NOTIFICATION_ID = 4_020
        private const val ACTION_DISCONNECT = "app.marsad.sky.telescope.DISCONNECT"

        /** Called from the user's tap on Connect, while the app is in front. */
        fun start(context: Context) {
            try {
                val intent = Intent(context, TelescopeService::class.java)
                ContextCompat.startForegroundService(context, intent)
            } catch (e: IllegalStateException) {
                // The connection works without it, just not in the background.
                Log.w("TelescopeService", "Could not start in the foreground", e)
            }
        }
    }
}
