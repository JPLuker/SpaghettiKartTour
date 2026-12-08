package com.izzy.kart

import android.app.Activity
import android.app.AlertDialog
import android.content.Context

internal class AlphaNotice(context: Context, version: String = context.getString(R.string.alpha_notice_version)) {
    private val prefs = context.getSharedPreferences("public_alpha_notices", Context.MODE_PRIVATE)
    private val key = "acknowledged.$version"

    fun due(screen: Int, publicAlpha: Boolean = BuildConfig.PUBLIC_ALPHA) =
        publicAlpha && screen == TourState.TITLE && !prefs.getBoolean(key, false)

    fun dialog(activity: Activity, closed: () -> Unit): AlertDialog {
        val issues = activity.resources.getStringArray(R.array.alpha_known_issues)
        val message = if (issues.isEmpty()) activity.getString(R.string.alpha_notice_empty)
            else issues.joinToString("\n\n") { "• $it" }
        return AlertDialog.Builder(activity, R.style.TourDialog)
            .setTitle(R.string.alpha_notice_title)
            .setMessage(message)
            .setCancelable(false)
            .setPositiveButton(R.string.alpha_notice_continue) { _, _ -> prefs.edit().putBoolean(key, true).apply() }
            .setOnDismissListener { closed() }
            .create()
    }
}
