package com.izzy.kart

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.pm.ActivityInfo

internal class TourSettings(private val activity: Activity) {
    private val prefs = activity.getSharedPreferences("com.izzy.kart.prefs", Activity.MODE_PRIVATE)
    val touchRacing get() = prefs.getBoolean("touchRacing", true)
    val manual get() = prefs.getInt("tourMode", 1) == 2
    val touchMenus get() = prefs.getBoolean("touchMenus", true)
    private val orientations = intArrayOf(ActivityInfo.SCREEN_ORIENTATION_USER_LANDSCAPE,
        ActivityInfo.SCREEN_ORIENTATION_USER_PORTRAIT, ActivityInfo.SCREEN_ORIENTATION_FULL_USER)

    fun orient() {
        activity.requestedOrientation = orientations[prefs.getInt("orientation", 0).coerceIn(0, 2)]
    }

    fun show(portMenu: (() -> Unit)? = null) {
        val options = mutableListOf("Screen orientation", "Drifting", "Touch menu navigation", "Mods", "Saves", "Race input")
        if (portMenu != null) options.add("Port settings")
        AlertDialog.Builder(activity).setTitle("Tour settings").setItems(options.toTypedArray()) { _, index ->
            when (index) {
                0 -> choose(options[index], arrayOf("Landscape", "Portrait", "Follow device"), prefs.getInt("orientation", 0)) {
                    prefs.edit().putInt("orientation", it).apply()
                    orient()
                }
                1 -> choose(options[index], arrayOf("Assisted drift", "Manual drift"), if (manual) 1 else 0) {
                    prefs.edit().putInt("tourMode", it + 1).apply()
                }
                2 -> choose(options[index], arrayOf("Swipe to move, tap to select", "Physical controller"), if (touchMenus) 0 else 1) {
                    prefs.edit().putBoolean("touchMenus", it == 0).apply()
                }
                3 -> activity.startActivity(Intent(activity, ModsActivity::class.java))
                4 -> activity.startActivity(Intent(activity, SavesActivity::class.java))
                5 -> choose(options[index], arrayOf("Tour gestures", "Physical controller"), if (touchRacing) 0 else 1) {
                    prefs.edit().putBoolean("touchRacing", it == 0).apply()
                }
                6 -> portMenu?.invoke()
            }
        }.setNegativeButton("Close", null).show()
    }

    private fun choose(title: String, items: Array<String>, selected: Int, change: (Int) -> Unit) {
        AlertDialog.Builder(activity).setTitle(title).setSingleChoiceItems(items, selected) { dialog, index ->
            change(index)
            dialog.dismiss()
        }.show()
    }
}
