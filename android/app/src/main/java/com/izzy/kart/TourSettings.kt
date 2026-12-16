package com.izzy.kart

import android.app.Activity
import android.content.pm.ActivityInfo

internal class TourSettings(private val activity: Activity) {
    private val prefs = activity.getSharedPreferences("com.izzy.kart.prefs", Activity.MODE_PRIVATE)
    /**
     * Drifting on touch is a deliberate Drift button; dragging never hops or
     * drifts. The old "assisted drift" (hop on a sharp swipe) is gone, so the
     * earlier tourMode preference no longer applies.
     */
    val driftButton get() = prefs.getBoolean("driftButton", true)
    /** Swipe down beside the Drift button for a drift that ends when the kart straightens out. */
    val driftSwipe get() = prefs.getBoolean("driftSwipe", true)
    /**
     * Drift style: 0 Classic (the Drift button and swipe-down area, steering
     * anywhere; the default), 1 Tour (a held horizontal swipe on the road
     * drifts, a small Steer control turns).
     */
    val driftStyle get() = prefs.getInt("driftStyle", DRIFT_CLASSIC).coerceIn(DRIFT_CLASSIC, DRIFT_TILT)
    val tourDrift get() = driftStyle == DRIFT_TOUR
    val tourSteering get() = driftStyle == DRIFT_TOUR_STEERING
    val tiltSteering get() = driftStyle == DRIFT_TILT
    val drivingGuide get() = prefs.getBoolean("drivingGuide", true)
    /** Developer: log what the game receives each poll to logcat (tag TourInput). */
    val inputTrace get() = prefs.getBoolean("inputTrace", false)
    /** Opt-in race log the player can share (RaceLog.kt). Off until they turn it on. */
    val raceDiagnostics get() = prefs.getBoolean("raceDiagnostics", false)
    /** Drag-to-steering response, 50..200 (percent); 100 is the original feel. */
    val steeringSensitivity get() = prefs.getInt("steeringSensitivity", 100).coerceIn(50, 200)
    private val orientations = intArrayOf(ActivityInfo.SCREEN_ORIENTATION_USER_LANDSCAPE,
        ActivityInfo.SCREEN_ORIENTATION_USER_PORTRAIT, ActivityInfo.SCREEN_ORIENTATION_FULL_USER)

    /** 0 Landscape, 1 Portrait, 2 Follow device. A saved choice always wins over the default. */
    val orientation get() = prefs.getInt("orientation", FOLLOW_DEVICE).coerceIn(0, 2)

    fun orient() {
        activity.requestedOrientation = orientations[orientation]
    }

    /** Opens the one native Settings screen. There is no route to the old port menu. */
    fun show() = SettingsScreen(activity, this).show()
    fun showHelp() = SettingsScreen(activity, this).show(GameSettings.HELP_SECTION)

    companion object {
        const val FOLLOW_DEVICE = 2
        const val DRIFT_CLASSIC = 0
        const val DRIFT_TOUR = 1
        const val DRIFT_TOUR_STEERING = 2
        const val DRIFT_TILT = 3
    }
}
