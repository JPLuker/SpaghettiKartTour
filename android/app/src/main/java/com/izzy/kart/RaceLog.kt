package com.izzy.kart

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Build
import android.widget.Toast
import java.io.File

/**
 * The opt-in race log (Settings, Advanced, Race diagnostics). The game writes
 * it (TourDiag.c): track, class, cup race, driver, throttle per lap, the
 * finish order with points, and each step of Next Race from the tap to the
 * next course loading. It stays in the app's private storage until the
 * player shares it, and it is plain text only: no game data, saves or
 * settings files go with it.
 */
internal object RaceLog {
    private const val FILE = "race_log.txt"

    private fun file(context: Context) = File(context.filesDir, FILE)

    fun header(): String =
        "Spaghetti Kart Tour ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE}, ${BuildConfig.GIT_SHA})\n" +
            "Device: ${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE}\n\n"

    /** Keeps the latest log, so the last race can still be shared after the app restarts. */
    fun save(context: Context, log: String) {
        if (log.isBlank()) return
        runCatching { file(context).writeText(header() + log) }
    }

    fun last(context: Context): String? =
        runCatching { file(context).takeIf { it.exists() }?.readText() }.getOrNull()?.takeIf { it.isNotBlank() }

    /** Opens the system share sheet with the log as text. */
    fun share(activity: Activity, text: String?) {
        if (text.isNullOrBlank()) {
            Toast.makeText(activity, "No race log yet. Turn on Race diagnostics, then race.", Toast.LENGTH_LONG).show()
            return
        }
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, "Spaghetti Kart Tour race log")
            putExtra(Intent.EXTRA_TEXT, text)
        }
        runCatching { activity.startActivity(Intent.createChooser(send, "Share race log")) }
    }
}
