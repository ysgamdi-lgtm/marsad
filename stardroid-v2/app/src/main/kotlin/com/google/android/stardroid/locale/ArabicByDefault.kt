/*
 * Copyright (c) 2026 Penterakt LLC.
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */

package com.google.android.stardroid.locale

import android.app.LocaleManager
import android.content.Context
import android.content.res.Configuration
import android.os.Build
import android.os.LocaleList
import java.util.Locale

/**
 * This build speaks Arabic whatever the phone's language is.
 *
 * On Android 13+ it sets the system's per-app language once, so the user can still change it in
 * Settings → Apps → Language. Older versions have no per-app language, so every context the app
 * creates is wrapped in an Arabic configuration instead.
 */
object ArabicByDefault {
    private const val TAG = "ar"

    /** Call from Application.onCreate. */
    fun applyOnce(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val manager = context.getSystemService(LocaleManager::class.java) ?: return
            if (manager.applicationLocales.isEmpty) {
                manager.applicationLocales = LocaleList.forLanguageTags(TAG)
            }
        }
    }

    /** Call from attachBaseContext of the Application and of every Activity. */
    fun wrap(base: Context): Context {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) return base
        val arabic = Locale.forLanguageTag(TAG)
        Locale.setDefault(arabic)
        val config = Configuration(base.resources.configuration)
        config.setLocales(LocaleList(arabic))
        config.setLayoutDirection(arabic)
        return base.createConfigurationContext(config)
    }
}
