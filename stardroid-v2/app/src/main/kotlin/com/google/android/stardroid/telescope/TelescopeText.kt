/*
 * Copyright (c) 2026 YSGAMDI@ (Marsad).
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */

package com.google.android.stardroid.telescope

import android.content.Context
import com.google.android.stardroid.R

/** Wording shared by the telescope screen, the map's control panel and the notification. */
internal fun Context.isArabic() = resources.configuration.locales[0].language == "ar"

internal fun TelescopeTarget.localName(arabic: Boolean) = if (arabic) nameAr else nameEn

internal fun AlignmentStar.localName(arabic: Boolean) = if (arabic) nameAr else nameEn

internal fun AlignmentStar.asTarget() =
    TelescopeTarget(nameEn, nameEn, nameAr, TargetKind.STAR, position)

/** One line on what the telescope is doing. */
internal fun TelescopeState.statusText(context: Context): String {
    val name = target?.localName(context.isArabic())
    return when (connection) {
        Connection.DISCONNECTED -> context.getString(R.string.telescope_disconnected)
        Connection.CONNECTING -> context.getString(R.string.telescope_connecting)
        Connection.RECONNECTING -> context.getString(R.string.telescope_reconnecting)
        Connection.CONNECTED ->
            when (activity) {
                MountActivity.IDLE ->
                    if (name != null && alignedStars.isEmpty()) {
                        context.getString(R.string.telescope_status_centre, name)
                    } else {
                        context.getString(R.string.telescope_status_idle)
                    }
                MountActivity.MANUAL -> context.getString(R.string.telescope_status_manual)
                MountActivity.SLEWING ->
                    context.getString(R.string.telescope_status_slewing, name.orEmpty())
                MountActivity.TRACKING ->
                    if (name == null) {
                        context.getString(R.string.telescope_status_tracking_nothing)
                    } else {
                        context.getString(R.string.telescope_status_tracking, name)
                    }
            }
    }
}

internal fun TelescopeMessage.textRes(): Int =
    when (this) {
        TelescopeMessage.CONNECT_FAILED -> R.string.telescope_msg_connect_failed
        TelescopeMessage.CONNECTION_LOST -> R.string.telescope_msg_connection_lost
        TelescopeMessage.RECONNECTED -> R.string.telescope_msg_reconnected
        TelescopeMessage.POWER_LOST -> R.string.telescope_msg_power_lost
        TelescopeMessage.BELOW_HORIZON -> R.string.telescope_msg_below_horizon
        TelescopeMessage.NEAR_ZENITH -> R.string.telescope_msg_near_zenith
        TelescopeMessage.NOT_ALIGNED -> R.string.telescope_msg_not_aligned
        TelescopeMessage.CENTRE_THEN_TRACK -> R.string.telescope_msg_centre_then_track
        TelescopeMessage.SUN_REFUSED -> R.string.telescope_msg_sun_refused
        TelescopeMessage.STARS_TOO_CLOSE -> R.string.telescope_msg_stars_too_close
        TelescopeMessage.SLEW_FAILED -> R.string.telescope_msg_slew_failed
        TelescopeMessage.STAR_ADDED -> R.string.telescope_msg_star_added
        TelescopeMessage.ALIGNMENT_COMPLETE -> R.string.telescope_msg_alignment_complete
        TelescopeMessage.ARRIVED -> R.string.telescope_msg_arrived
        TelescopeMessage.TRACKING_ON -> R.string.telescope_msg_tracking_on
        TelescopeMessage.TRACKING_OFF -> R.string.telescope_msg_tracking_off
        TelescopeMessage.NO_SAVED_ALIGNMENT -> R.string.telescope_msg_no_saved
        TelescopeMessage.ALIGNMENT_RESTORED -> R.string.telescope_msg_restored
    }

internal fun compassPoint(azDeg: Double): Int {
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
    return points[((wrap360(azDeg) + 22.5) / 45).toInt() % 8]
}
