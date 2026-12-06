package com.izzy.kart

import android.app.Activity
import android.app.AlertDialog
import android.content.DialogInterface
import android.os.Handler
import android.os.Looper
import android.view.View
import java.io.File
import kotlin.concurrent.thread

/**
 * Settings > Check for updates: one check when asked, then, if a newer tester
 * build is offered and every check in TesterUpdates passes, a download and
 * Android's own install confirmation. Saves, settings and game files are the
 * app's data and stay as they are; an update installs over the app.
 */
internal class TesterUpdateDialog(private val activity: Activity) {
    private val main = Handler(Looper.getMainLooper())
    private val dialog: AlertDialog = AlertDialog.Builder(activity)
        .setTitle("Check for updates")
        .setMessage("Checking the tester feed…")
        .setPositiveButton("OK", null)
        .setNegativeButton("Close", null)
        .create()
    @Volatile private var closed = false

    fun show() {
        dialog.setOnDismissListener {
            closed = true
            TesterInstall.listener = null
        }
        dialog.show()
        buttons(null, null)
        check()
    }

    /** What the dialog says now (also for tests). */
    @Volatile var message: String = ""
        private set

    private fun say(message: String) {
        this.message = message
        if (!closed) dialog.setMessage(message)
    }

    /** The positive button's label and action; null hides it. */
    private fun buttons(label: String?, action: (() -> Unit)?) {
        val positive = dialog.getButton(DialogInterface.BUTTON_POSITIVE) ?: return
        positive.visibility = if (label == null) View.GONE else View.VISIBLE
        positive.text = label.orEmpty()
        positive.setOnClickListener { action?.invoke() }
    }

    private fun ui(block: () -> Unit) = main.post { if (!closed) block() }

    private fun check() {
        thread(name = "tester-update-check") {
            val installed = TesterInstall.installed(activity)
            val result = if (installed == null) {
                TesterUpdates.Check.Refused("This app's own signature couldn't be read.")
            } else {
                TesterUpdates.check(TesterUpdates.buildConfig(), installed, TesterInstall.https)
            }
            ui { show(result, installed) }
        }
    }

    private fun show(result: TesterUpdates.Check, installed: TesterUpdates.Installed?) {
        when (result) {
            is TesterUpdates.Check.NotConfigured -> {
                say("Tester updates aren't set up in this build, so nothing was checked.\n\n${result.why}")
                buttons(null, null)
            }
            is TesterUpdates.Check.Offline -> {
                say("Couldn't reach the update feed: ${result.why}\n\nCheck the connection and try again.")
                buttons("TRY AGAIN") { say("Checking the tester feed…"); buttons(null, null); check() }
            }
            is TesterUpdates.Check.Refused -> {
                say("This update can't be trusted, so nothing was downloaded.\n\n${result.why}")
                buttons(null, null)
            }
            is TesterUpdates.Check.UpToDate -> {
                say("This is the latest tester build (${result.installed}).")
                buttons(null, null)
            }
            is TesterUpdates.Check.Available -> {
                val m = result.manifest
                say("Tester build ${m.versionCode}" + (m.versionName.takeIf { it.isNotEmpty() }?.let { " ($it)" } ?: "") +
                    (m.gitSha.takeIf { it.isNotEmpty() }?.let { ", ${it.take(10)}" } ?: "") + " is available; this is " +
                    "${installed?.versionCode}.\n\n" + (m.notes.takeIf { it.isNotEmpty() }?.let { "$it\n\n" } ?: "") +
                    "About ${(m.apkSize + 999_999) / 1_000_000} MB. It installs over this app, so your ROM, saves, " +
                    "settings and mods stay. Android asks you to confirm.")
                buttons("DOWNLOAD AND INSTALL") { download(m, installed ?: return@buttons) }
            }
        }
    }

    private fun download(m: TesterUpdates.Manifest, installed: TesterUpdates.Installed) {
        if (!TesterInstall.mayInstall(activity)) {
            say("Android needs your permission for this app to install updates. Allow it on the next screen, " +
                "then come back here and tap Download and install again.")
            buttons("OPEN SETTINGS") {
                runCatching { activity.startActivity(TesterInstall.allowInstallsIntent(activity)) }
                buttons("DOWNLOAD AND INSTALL") { download(m, installed) }
            }
            return
        }
        buttons(null, null)
        say("Downloading…")
        val dir = File(activity.cacheDir, "tester-update").apply { mkdirs() }
        dir.listFiles()?.forEach { it.delete() }
        val apk = File(dir, "update-${m.versionCode}.apk")
        thread(name = "tester-update-download") {
            var shown = -1
            val outcome = runCatching {
                val sha = TesterUpdates.download(m, apk, TesterInstall.https) { bytes ->
                    val percent = (bytes * 100 / m.apkSize).toInt()
                    if (percent != shown) {
                        shown = percent
                        ui { say("Downloading… $percent%") }
                    }
                }
                ui { say("Checking the download…") }
                val reason = TesterUpdates.checkApk(m, installed, sha, TesterInstall.inspect(activity, apk))
                if (reason != null) throw TesterUpdates.Refusal(reason)
                sha
            }
            ui {
                outcome.fold(
                    onSuccess = { sha -> install(apk, sha) },
                    onFailure = {
                        apk.delete()
                        say(if (it is TesterUpdates.Refusal) "Not installing it.\n\n${it.message}"
                            else "The download failed: ${it.message ?: "connection lost"}.\n\nNothing was changed.")
                        buttons("TRY AGAIN") { download(m, installed) }
                    },
                )
            }
        }
    }

    private fun install(apk: File, sha256: String) {
        say("Waiting for Android's install screen…")
        TesterInstall.listener = { done, message ->
            if (!done) say("Confirm the update on Android's screen.") else say(message ?: "Done.")
        }
        runCatching { TesterInstall.install(activity, apk, sha256) }
            .onFailure { say("Android couldn't start the install: ${it.message}"); apk.delete() }
    }
}
