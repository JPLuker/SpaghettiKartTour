package com.izzy.kart

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import java.io.File
import java.io.FileInputStream
import java.io.IOException

/** The Android side of tester updates (TesterUpdates holds the rules). */
internal object TesterInstall {

    // ---- What's installed, and what an APK says about itself ------------------------

    @Suppress("DEPRECATION")
    private fun signers(info: PackageInfo?): Pair<Set<String>, Set<String>>? {
        if (info == null) return null
        fun digest(bytes: ByteArray) = TesterUpdates.toHex(java.security.MessageDigest.getInstance("SHA-256").digest(bytes))
        if (Build.VERSION.SDK_INT >= 28) {
            val signing = info.signingInfo ?: return null
            if (signing.hasMultipleSigners()) {
                return signing.apkContentsSigners.map { digest(it.toByteArray()) }.toSet() to emptySet()
            }
            val history = signing.signingCertificateHistory.orEmpty().map { digest(it.toByteArray()) }
            if (history.isEmpty()) return null
            return setOf(history.last()) to history.dropLast(1).toSet()
        }
        val all = info.signatures.orEmpty().map { digest(it.toByteArray()) }.toSet()
        return if (all.isEmpty()) null else all to emptySet()
    }

    @Suppress("DEPRECATION")
    private val signingFlags
        get() = if (Build.VERSION.SDK_INT >= 28) PackageManager.GET_SIGNING_CERTIFICATES else PackageManager.GET_SIGNATURES

    @Suppress("DEPRECATION")
    fun installed(context: Context): TesterUpdates.Installed? {
        val info = runCatching { context.packageManager.getPackageInfo(context.packageName, signingFlags) }.getOrNull()
            ?: return null
        val signer = signers(info)?.first?.singleOrNull() ?: return null
        return TesterUpdates.Installed(context.packageName, longVersion(info), signer)
    }

    @Suppress("DEPRECATION")
    fun inspect(context: Context, apk: File): TesterUpdates.ApkFacts? {
        val pm = context.packageManager
        val info = runCatching {
            if (Build.VERSION.SDK_INT >= 33) {
                pm.getPackageArchiveInfo(apk.path, PackageManager.PackageInfoFlags.of(signingFlags.toLong()))
            } else {
                pm.getPackageArchiveInfo(apk.path, signingFlags)
            }
        }.getOrNull() ?: return null
        val (current, past) = signers(info) ?: return null
        return TesterUpdates.ApkFacts(info.packageName, longVersion(info), current, past)
    }

    @Suppress("DEPRECATION")
    private fun longVersion(info: PackageInfo) =
        if (Build.VERSION.SDK_INT >= 28) info.longVersionCode else info.versionCode.toLong()

    // ---- Installing: Android asks the tester to confirm -----------------------------

    const val ACTION_STATUS = "com.izzy.kart.TESTER_INSTALL_STATUS"

    /**
     * Who wants to hear about each install session (by PackageInstaller
     * session id), so a closed dialog's session never talks to a new one.
     * Called on the main thread; null message = Android is asking the tester.
     */
    private val listeners = java.util.concurrent.ConcurrentHashMap<Int, (done: Boolean, message: String?) -> Unit>()

    fun listen(session: Int, listener: (done: Boolean, message: String?) -> Unit) { listeners[session] = listener }

    fun forget(session: Int) { listeners.remove(session) }

    internal fun listening(session: Int) = listeners.containsKey(session)

    /** False until the tester lets this app install updates (Android 8+ asks once, in its settings). */
    fun mayInstall(context: Context) = Build.VERSION.SDK_INT < 26 || context.packageManager.canRequestPackageInstalls()

    fun allowInstallsIntent(context: Context): Intent =
        Intent(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
            android.net.Uri.parse("package:${context.packageName}"))

    /**
     * Hands the verified [apk] to Android's installer. Its checksum is taken
     * again while it is copied into the install session, so a file changed after
     * it was checked is never committed.
     */
    fun install(context: Context, apk: File, sha256: String, cancelled: () -> Boolean = { false },
                listener: (done: Boolean, message: String?) -> Unit): Int {
        val installer = context.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
        params.setAppPackageName(context.packageName)
        if (Build.VERSION.SDK_INT >= 31) params.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_REQUIRED)
        params.setSize(apk.length())
        val id = installer.createSession(params)
        val session = installer.openSession(id)
        try {
            val digest = java.security.MessageDigest.getInstance("SHA-256")
            FileInputStream(apk).use { input ->
                session.openWrite("update.apk", 0, apk.length()).use { out ->
                    val buffer = ByteArray(1 shl 16)
                    while (true) {
                        val read = input.read(buffer)
                        if (read < 0) break
                        digest.update(buffer, 0, read)
                        out.write(buffer, 0, read)
                    }
                    session.fsync(out)
                }
            }
            if (TesterUpdates.toHex(digest.digest()) != sha256.lowercase()) {
                session.abandon()
                throw IOException("The download changed after it was checked.")
            }
            if (cancelled()) {
                session.abandon()
                throw java.util.concurrent.CancellationException("Closed before installing.")
            }
            listen(id, listener)
            val intent = Intent(context, TesterInstallReceiver::class.java).setAction(ACTION_STATUS)
            val flags = PendingIntent.FLAG_UPDATE_CURRENT or (if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0)
            session.commit(PendingIntent.getBroadcast(context, id, intent, flags).intentSender)
            return id
        } catch (e: Exception) {
            forget(id)
            runCatching { session.abandon() }
            throw e
        } finally {
            session.close()
        }
    }

    internal fun report(session: Int, done: Boolean, message: String?) {
        Handler(Looper.getMainLooper()).post {
            val listener = listeners[session] ?: return@post
            if (done) listeners.remove(session)
            listener(done, message)
        }
    }
}

/** Android's answers about a tester install: ask the tester, or say how it ended. */
class TesterInstallReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != TesterInstall.ACTION_STATUS) return
        val session = intent.getIntExtra(PackageInstaller.EXTRA_SESSION_ID, -1)
        when (val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                // Asked for by a dialog that has since closed: drop it rather than pop
                // Android's install screen for something nobody is waiting on.
                if (!TesterInstall.listening(session)) {
                    runCatching { context.packageManager.packageInstaller.abandonSession(session) }
                    return
                }
                @Suppress("DEPRECATION")
                val confirm = if (Build.VERSION.SDK_INT >= 33) {
                    intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
                } else {
                    intent.getParcelableExtra(Intent.EXTRA_INTENT)
                }
                if (confirm != null) {
                    confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    runCatching { context.startActivity(confirm) }
                        .onFailure { TesterInstall.report(session, true, "Android's install screen couldn't open: ${it.message}") }
                    TesterInstall.report(session, false, null)
                } else {
                    TesterInstall.report(session, true, "Android didn't offer its install screen.")
                }
            }
            PackageInstaller.STATUS_SUCCESS -> TesterInstall.report(session, true, "Installed.")
            else -> TesterInstall.report(session, true,
                intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)?.let { "Not installed ($status): $it" }
                    ?: "Not installed ($status).")
        }
    }
}
