package com.izzy.kart

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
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

    fun show(portMenu: (() -> Unit)? = null) {
        val options = mutableListOf("Screen orientation", "Drifting", "Touch menus", "Mods", "Saves", "Race input",
            "Driving guide")
        if (portMenu != null) options.add("Port settings")
        AlertDialog.Builder(activity).setTitle("Tour settings").setItems(options.toTypedArray()) { _, index ->
            when (index) {
                0 -> choose(options[index], arrayOf("Landscape", "Portrait", "Follow device"), orientation) {
                    prefs.edit().putInt("orientation", it).apply()
                    orient()
                }
                1 -> choose(options[index], arrayOf("Drift button", "Off (steer only)"), if (driftButton) 0 else 1) {
                    prefs.edit().putBoolean("driftButton", it == 0).apply()
                }
                2 -> choose(options[index], arrayOf("Touch menus", "Physical controller"), if (touchMenus) 0 else 1) {
                    prefs.edit().putBoolean("touchMenus", it == 0).apply()
                }
                3 -> activity.startActivity(Intent(activity, ModsActivity::class.java))
                4 -> activity.startActivity(Intent(activity, SavesActivity::class.java))
                5 -> choose(options[index], arrayOf("Tour gestures", "Physical controller"), if (touchRacing) 0 else 1) {
                    prefs.edit().putBoolean("touchRacing", it == 0).apply()
                }
                6 -> choose(options[index], arrayOf("Show the arrow on the road ahead", "Hide it"), if (drivingGuide) 0 else 1) {
                    prefs.edit().putBoolean("drivingGuide", it == 0).apply()
                    (activity as? MainActivity)?.onSettingsChanged()
                }
                7 -> portMenu?.invoke()
            }
        }.setNegativeButton("Close", null).show()
    }

    private fun choose(title: String, items: Array<String>, selected: Int, change: (Int) -> Unit) {
        AlertDialog.Builder(activity).setTitle(title).setSingleChoiceItems(items, selected) { dialog, index ->
            change(index)
            dialog.dismiss()
        }.show()
    }

    companion object {
        const val FOLLOW_DEVICE = 2
    }
}
