package com.izzy.kart

import android.app.Activity
import android.content.pm.ActivityInfo

internal class TourSettings(private val activity: Activity) {
    private val prefs = activity.getSharedPreferences("com.izzy.kart.prefs", Activity.MODE_PRIVATE)
    val touchRacing get() = prefs.getBoolean("touchRacing", true)
    /**
     * Drifting on touch is a deliberate Drift button; dragging never hops or
     * drifts. The old "assisted drift" (hop on a sharp swipe) is gone, so the
     * earlier tourMode preference no longer applies.
     */
    val driftButton get() = prefs.getBoolean("driftButton", true)
    val touchMenus get() = prefs.getBoolean("touchMenus", true)
    val drivingGuide get() = prefs.getBoolean("drivingGuide", true)
    private val orientations = intArrayOf(ActivityInfo.SCREEN_ORIENTATION_USER_LANDSCAPE,
        ActivityInfo.SCREEN_ORIENTATION_USER_PORTRAIT, ActivityInfo.SCREEN_ORIENTATION_FULL_USER)

    /** 0 Landscape, 1 Portrait, 2 Follow device. A saved choice always wins over the default. */
    val orientation get() = prefs.getInt("orientation", FOLLOW_DEVICE).coerceIn(0, 2)

    fun orient() {
        activity.requestedOrientation = orientations[orientation]
    }

    /** Opens the one native Settings screen. There is no route to the old port menu. */
    fun show() = SettingsScreen(activity, this).show()

    companion object {
        const val FOLLOW_DEVICE = 2
    }
}
