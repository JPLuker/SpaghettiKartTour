package com.izzy.kart

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import androidx.core.content.pm.PackageInfoCompat

/** Local, exact-build release notes. No network request or dependence on the tester feed. */
internal class VersionNotice(
    val code: Long,
    private val name: String,
    val updatedInstall: Boolean,
) {
    fun dialog(activity: Activity, closed: () -> Unit): AlertDialog {
        val notes = runCatching {
            activity.assets.open("release-notes/$code.txt").bufferedReader(Charsets.UTF_8).use { readNotes(it.readText()) }
        }.getOrDefault(emptyList())
        val title = if (name.isBlank()) "Build $code" else "Version $name · Build $code"
        val body = if (notes.isEmpty()) "You’re running the new build."
            else notes.joinToString("\n\n") { "• $it" }
        return AlertDialog.Builder(activity, R.style.TourDialog)
            .setTitle("What’s New")
            .setMessage("$title\n\n$body")
            .setPositiveButton("Continue", null)
            .create()
            .apply { setOnDismissListener { closed() } }
    }

    companion object {
        @Suppress("DEPRECATION")
        fun installed(context: Context): VersionNotice? = runCatching {
            val info = context.packageManager.getPackageInfo(context.packageName, 0)
            val version = PackageInfoCompat.getLongVersionCode(info)
            VersionNotice(version, info.versionName.orEmpty(), info.lastUpdateTime > info.firstInstallTime)
        }.getOrNull()

        /** One line per bullet, with blank lines ignored. */
        internal fun readNotes(raw: String): List<String> =
            raw.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.toList()
    }
}
