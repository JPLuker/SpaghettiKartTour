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
import java.io.OutputStream
import java.net.HttpURLConnection
import java.net.URL
import javax.net.ssl.HttpsURLConnection

/** The Android side of tester updates (TesterUpdates holds the rules). */
internal object TesterInstall {

    /** HTTPS only, every hop of a redirect included; never more than asked for. */
    val https = TesterUpdates.Transport { url, maxBytes, sink, progress -> fetch(url, maxBytes, sink, progress, 0) }

    private fun fetch(url: String, maxBytes: Long, sink: OutputStream, progress: (Long) -> Unit, hops: Int) {
        if (!TesterUpdates.isHttps(url)) throw IOException("Refusing a download that isn't HTTPS.")
        if (hops > 5) throw IOException("Too many redirects.")
        val connection = URL(url).openConnection() as? HttpsURLConnection ?: throw IOException("Not HTTPS.")
        try {
            connection.instanceFollowRedirects = false
            connection.connectTimeout = 15_000
            connection.readTimeout = 30_000
            connection.setRequestProperty("Accept", "application/json, application/vnd.android.package-archive, */*")
            val code = connection.responseCode
            if (code in 300..399) {
                val next = connection.getHeaderField("Location") ?: throw IOException("Redirect without a place to go.")
                return fetch(URL(URL(url), next).toString(), maxBytes, sink, progress, hops + 1)
            }
            if (code != HttpURLConnection.HTTP_OK) throw IOException("The server answered $code.")
            val length = connection.contentLengthLong
            if (length > maxBytes) throw IOException("The file is bigger than expected.")
            connection.inputStream.use { input ->
                val buffer = ByteArray(1 shl 16)
                var total = 0L
                while (true) {
                    val read = input.read(buffer)
                    if (read < 0) break
                    total += read
                    if (total > maxBytes) throw IOException("The file is bigger than expected.")
                    sink.write(buffer, 0, read)
                    progress(total)
                }
            }
        } finally {
            connection.disconnect()
        }
    }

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

    /** Told on the main thread how the install went; null message = Android is asking the tester. */
    @Volatile var listener: ((done: Boolean, message: String?) -> Unit)? = null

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
    fun install(context: Context, apk: File, sha256: String) {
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
            val intent = Intent(context, TesterInstallReceiver::class.java).setAction(ACTION_STATUS)
            val flags = PendingIntent.FLAG_UPDATE_CURRENT or (if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0)
            session.commit(PendingIntent.getBroadcast(context, id, intent, flags).intentSender)
        } catch (e: Exception) {
            runCatching { session.abandon() }
            throw e
        } finally {
            session.close()
        }
    }

    internal fun report(done: Boolean, message: String?) {
        Handler(Looper.getMainLooper()).post { listener?.invoke(done, message) }
    }
}

/** Android's answers about a tester install: ask the tester, or say how it ended. */
class TesterInstallReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != TesterInstall.ACTION_STATUS) return
        when (val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                @Suppress("DEPRECATION")
                val confirm = if (Build.VERSION.SDK_INT >= 33) {
                    intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
                } else {
                    intent.getParcelableExtra(Intent.EXTRA_INTENT)
                }
                if (confirm != null) {
                    confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    runCatching { context.startActivity(confirm) }
                        .onFailure { TesterInstall.report(true, "Android's install screen couldn't open: ${it.message}") }
                    TesterInstall.report(false, null)
                } else {
                    TesterInstall.report(true, "Android didn't offer its install screen.")
                }
            }
            PackageInstaller.STATUS_SUCCESS -> TesterInstall.report(true, "Installed.")
            else -> TesterInstall.report(true,
                intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)?.let { "Not installed ($status): $it" }
                    ?: "Not installed ($status).")
        }
    }
}
