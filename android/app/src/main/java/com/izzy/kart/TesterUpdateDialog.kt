package com.izzy.kart

import android.app.Activity
import android.app.AlertDialog
import android.app.Application
import android.content.DialogInterface
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import java.io.File
import java.io.IOException
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread

/**
 * Settings > Check for updates: one check when asked, then, if a newer tester
 * build is offered and every check in TesterUpdates passes, a download and
 * Android's own install confirmation. Saves, settings and game files are the
 * app's data and stay as they are; an update installs over the app.
 *
 * Each dialog is one attempt with its own state: its own folder in the cache,
 * its own cancel flag and its own install session listener. Closing the
 * dialog (or its activity going away) cancels the download, drops an install
 * Android hasn't asked about yet, and deletes the attempt's files; a dialog
 * opened later never sees an older one's download or install.
 */
internal class TesterUpdateDialog(private val activity: Activity, private val deps: Deps = Deps.real(activity)) {

    /** Everything the dialog uses from outside, so tests can stand in for the network and installer. */
    class Deps(
        val config: () -> TesterUpdates.Config,
        val installed: () -> TesterUpdates.Installed?,
        val transport: TesterUpdates.Transport,
        val inspect: (File) -> TesterUpdates.ApkFacts?,
        val mayInstall: () -> Boolean,
        /** Commits [apk]; returns the install session id. */
        val install: (apk: File, sha256: String, cancelled: () -> Boolean, listener: (Boolean, String?) -> Unit) -> Int,
        val forget: (session: Int) -> Unit,
    ) {
        companion object {
            fun real(activity: Activity) = Deps(
                config = TesterUpdates::buildConfig,
                installed = { TesterInstall.installed(activity) },
                transport = GitHubAccess.Transport({ TesterToken.read(activity) }),
                inspect = { TesterInstall.inspect(activity, it) },
                mayInstall = { TesterInstall.mayInstall(activity) },
                install = { apk, sha, cancelled, listener -> TesterInstall.install(activity, apk, sha, cancelled, listener) },
                forget = TesterInstall::forget,
            )
        }
    }

    /** One dialog's work: its files, whether it was closed, its install session. */
    internal class Attempt(val dir: File) {
        val cancelled = AtomicBoolean(false)
        @Volatile var session = -1
        @Volatile var worker: Thread? = null
        val forgotten = AtomicBoolean(false)
    }

    private class Cancelled : IOException("Closed.")

    private val main = Handler(Looper.getMainLooper())
    private val dialog: AlertDialog = AlertDialog.Builder(activity, R.style.TourDialog)
        .setTitle("Check for updates")
        .setMessage("Checking the tester feed…")
        .setPositiveButton("OK", null)
        .setNegativeButton("Close", null)
        .create()
    internal val attempt = Attempt(File(File(activity.cacheDir, CACHE), "attempt-${System.nanoTime()}"))

    /** What the dialog says now (also for tests). */
    @Volatile var message: String = ""
        private set

    private val lifecycle = object : Application.ActivityLifecycleCallbacks {
        override fun onActivityDestroyed(a: Activity) { if (a === activity) dialog.dismiss() }
        override fun onActivityCreated(a: Activity, b: Bundle?) {}
        override fun onActivityStarted(a: Activity) {}
        override fun onActivityResumed(a: Activity) {}
        override fun onActivityPaused(a: Activity) {}
        override fun onActivityStopped(a: Activity) {}
        override fun onActivitySaveInstanceState(a: Activity, b: Bundle) {}
    }

    /** Settings > Check for updates: checks the feed now, and says what it found. */
    fun show() {
        open()
        buttons(null, null)
        check()
    }

    /**
     * The quiet startup check found [available] (TesterStartupCheck): opens on
     * that verified offer, without asking the feed again. Installing is the
     * same as from Settings: downloaded, checked, then confirmed by the tester.
     */
    fun offer(available: TesterUpdates.Check.Available) {
        dialog.setTitle("Tester update available")
        dialog.setButton(DialogInterface.BUTTON_NEGATIVE, "Not now") { _, _ -> }
        open()
        buttons(null, null)
        say("Getting the update ready…")
        work("tester-update-offer") {
            val installed = deps.installed()
            ui {
                if (installed == null) show(TesterUpdates.Check.Refused("This app's own signature couldn't be read."), null)
                else show(available, installed)
            }
        }
    }

    private fun open() {
        synchronized(active) { active += attempt.dir }
        sweep()
        activity.application.registerActivityLifecycleCallbacks(lifecycle)
        dialog.setOnDismissListener {
            TesterDialogSlot.release(activity, dialog)
            close()
        }
        TesterDialogSlot.replace(activity, dialog)
        dialog.show()
    }

    internal val showing get() = dialog.isShowing

    internal fun dismiss() = dialog.dismiss()

    /** The shown positive button's label, and pressing it (tests). */
    internal val positiveLabel: String?
        get() = dialog.getButton(DialogInterface.BUTTON_POSITIVE)?.takeIf { it.visibility == View.VISIBLE }?.text?.toString()

    internal fun pressPositive() { dialog.getButton(DialogInterface.BUTTON_POSITIVE)?.performClick() }

    /** Ends this attempt: stop its work, drop its install listener, delete its files. */
    private fun close() {
        if (!attempt.cancelled.compareAndSet(false, true)) return
        activity.application.unregisterActivityLifecycleCallbacks(lifecycle)
        forgetSession()
        attempt.worker?.interrupt()
        // A running worker deletes the folder when it stops; with none running, do it now.
        if (attempt.worker?.isAlive != true) finishAttempt()
    }

    /** Once, whichever comes last: the dialog closing or the session being created. */
    private fun forgetSession() {
        val session = attempt.session
        if (session >= 0 && attempt.cancelled.get() && attempt.forgotten.compareAndSet(false, true)) deps.forget(session)
    }

    private fun finishAttempt() {
        attempt.dir.deleteRecursively()
        synchronized(active) { active -= attempt.dir }
    }

    private fun say(text: String) {
        message = text
        if (!attempt.cancelled.get()) dialog.setMessage(text)
    }

    /** The positive button's label and action; null hides it. */
    private fun buttons(label: String?, action: (() -> Unit)?) {
        val positive = dialog.getButton(DialogInterface.BUTTON_POSITIVE) ?: return
        positive.visibility = if (label == null) View.GONE else View.VISIBLE
        positive.text = label.orEmpty()
        positive.setOnClickListener { action?.invoke() }
    }

    private fun ui(block: () -> Unit) = main.post { if (!attempt.cancelled.get()) block() }

    private fun work(name: String, block: () -> Unit) {
        attempt.worker = thread(name = name) {
            try {
                block()
            } finally {
                if (attempt.cancelled.get()) finishAttempt()
            }
        }
    }

    private fun check() {
        work("tester-update-check") {
            val installed = deps.installed()
            val result = if (installed == null) {
                TesterUpdates.Check.Refused("This app's own signature couldn't be read.")
            } else {
                TesterUpdates.check(deps.config(), installed, deps.transport)
            }
            ui { show(result, installed) }
        }
    }

    private fun recheck() {
        say("Checking the tester feed…")
        buttons(null, null)
        check()
    }

    private fun tokenButton(label: String) = buttons(label) {
        // End this attempt before opening access. Coming back starts a fresh
        // attempt with the new credentials, never a dialog beneath another.
        dialog.dismiss()
        TesterTokenDialog(activity, onSavedAndClosed = {
            if (!activity.isFinishing && !activity.isDestroyed) TesterUpdateDialog(activity, deps).show()
        }).show()
    }

    private fun show(result: TesterUpdates.Check, installed: TesterUpdates.Installed?) {
        when (result) {
            is TesterUpdates.Check.NotConfigured -> {
                say("Tester updates aren't set up in this build, so nothing was checked.\n\n${result.why}")
                buttons(null, null)
            }
            TesterUpdates.Check.NeedsToken -> {
                say("Tester updates are read from a private GitHub repository with your own access token, and none " +
                    "is saved on this phone, so nothing was sent.")
                tokenButton("ADD TOKEN")
            }
            is TesterUpdates.Check.AuthFailed -> {
                say("Sign-in problem: ${result.why}\n\nReplace the token in Tester access.")
                tokenButton("REPLACE TOKEN")
            }
            is TesterUpdates.Check.NoAccess -> {
                say("Permission problem: ${result.why}")
                tokenButton("REPLACE TOKEN")
            }
            is TesterUpdates.Check.Offline -> {
                say("Couldn't reach the update feed: ${result.why}\n\nCheck the connection and try again.")
                buttons("TRY AGAIN") { recheck() }
            }
            is TesterUpdates.Check.Refused -> {
                say("This update can't be trusted, so nothing was downloaded.\n\n${result.why}")
                buttons(null, null)
            }
            TesterUpdates.Check.NothingPublished -> {
                say("The tester feed is reachable and signed, but no tester build has been published to it yet.")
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
        if (!deps.mayInstall()) {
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
        attempt.dir.mkdirs()
        val apk = File(attempt.dir, "update-${m.versionCode}.apk")
        work("tester-update-download") {
            var shown = -1
            val outcome = runCatching {
                val sha = TesterUpdates.download(m, apk, deps.transport) { bytes ->
                    if (attempt.cancelled.get()) throw Cancelled()
                    val percent = (bytes * 100 / m.apkSize).toInt()
                    if (percent != shown) {
                        shown = percent
                        ui { say("Downloading… $percent%") }
                    }
                }
                if (attempt.cancelled.get()) throw Cancelled()
                ui { say("Checking the download…") }
                val reason = TesterUpdates.checkApk(m, installed, sha, deps.inspect(apk))
                if (reason != null) throw TesterUpdates.Refusal(reason)
                sha
            }
            if (outcome.isFailure) apk.delete()
            // Copying into Android's install session reads the whole file: off the main thread.
            outcome.getOrNull()?.let { sha -> install(apk, sha); return@work }
            ui {
                outcome.fold(
                    onSuccess = {},
                    onFailure = {
                        say(when (it) {
                            is TesterUpdates.Refusal -> "Not installing it.\n\n${it.message}"
                            is GitHubAccess.AuthFailure -> "Sign-in problem: ${it.message}"
                            is GitHubAccess.AccessDenied -> "Permission problem: ${it.message}"
                            is GitHubAccess.NoToken -> "No tester access token is saved."
                            else -> "The download failed: ${it.message ?: "connection lost"}.\n\nNothing was changed."
                        })
                        when (it) {
                            is GitHubAccess.AuthFailure, is GitHubAccess.AccessDenied, is GitHubAccess.NoToken ->
                                tokenButton("REPLACE TOKEN")
                            else -> buttons("TRY AGAIN") { download(m, installed) }
                        }
                    },
                )
            }
        }
    }

    /** On the worker thread. */
    private fun install(apk: File, sha256: String) {
        ui { say("Waiting for Android's install screen…") }
        runCatching {
            attempt.session = deps.install(apk, sha256, { attempt.cancelled.get() }) { done, text ->
                if (!done) say("Confirm the update on Android's screen.") else say(text ?: "Done.")
                if (done) apk.delete()
            }
            // Closed while the session was being made: drop it now.
            forgetSession()
        }.onFailure {
            apk.delete()
            ui { say("Android couldn't start the install: ${it.message}") }
        }
    }

    /** Removes folders of attempts that are no longer open (an app closed mid-download). */
    private fun sweep() {
        val root = File(activity.cacheDir, CACHE)
        val keep = synchronized(active) { active.toSet() }
        root.listFiles()?.filter { it !in keep }?.forEach { it.deleteRecursively() }
    }

    companion object {
        const val CACHE = "tester-update"
        /** Folders of attempts whose dialogs are still open. */
        private val active = mutableSetOf<File>()
    }
}
