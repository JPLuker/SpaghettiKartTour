package com.izzy.kart

import android.app.Activity
import android.app.AlertDialog

/**
 * The one-time tutorial offer (StartupPrompts): Start tutorial opens Practice
 * Drive by the same game action as Game Select's Practice Drive button
 * ([start]: TourState.GOAL_PRACTICE), so both ways in share one transition,
 * under the menus' loading cover. Not now just closes it.
 */
internal object TutorialOffer {
    const val TITLE = "New to Kart Tour?"
    const val START = "START TUTORIAL"
    const val LATER = "NOT NOW"

    fun dialog(activity: Activity, start: () -> Unit, closed: () -> Unit = {}): AlertDialog =
        AlertDialog.Builder(activity, R.style.TourDialog)
            .setTitle(TITLE)
            .setMessage("A short guided drive shows you steering, drifting and items. Nothing counts, and you can " +
                "stop any time.\n\nIt's always in Game Select as Practice Drive.")
            .setPositiveButton(START) { _, _ -> start() }
            .setNegativeButton(LATER, null)
            .create()
            .apply { setOnDismissListener { closed() } }
}
