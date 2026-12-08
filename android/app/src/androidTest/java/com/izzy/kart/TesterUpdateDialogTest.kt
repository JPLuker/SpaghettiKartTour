package com.izzy.kart

import android.content.pm.ActivityInfo
import android.os.SystemClock
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.io.IOException
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.Signature
import java.util.concurrent.CopyOnWriteArrayList

/**
 * The update dialog's own state (TesterUpdateDialog), with a fake feed and
 * a fake installer: each dialog is its own attempt, closing one cancels its
 * download and drops its install, a reopened dialog starts clean, and a
 * rotation (the activity handles it, nothing is recreated) keeps the attempt.
 */
@RunWith(AndroidJUnit4::class)
class TesterUpdateDialogTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val signer = "6780caa63625977c27f0ede9713a721d009d2822c5e24b0aaf3d889cea2504ec"
    private val asset = GitHubAccess.ASSET_PREFIX + "42"
    private val apk = ByteArray(400_000) { (it * 7).toByte() }
    private val sha = TesterUpdates.toHex(MessageDigest.getInstance("SHA-256").digest(apk))
    private val key = KeyPairGenerator.getInstance("EC").apply { initialize(256) }.generateKeyPair()
    private val installed = TesterUpdates.Installed(context.packageName, 1000, signer)

    private fun feed(): ByteArray {
        val manifest = JSONObject().apply {
            put("schema", 1); put("channel", "tester"); put("packageName", context.packageName); put("versionCode", 1001)
            put("apkUrl", asset); put("apkSize", apk.size); put("apkSha256", sha); put("signerSha256", signer)
        }.toString()
        val sig = Signature.getInstance("SHA256withECDSA").run { initSign(key.private); update(manifest.toByteArray()); sign() }
        return JSONObject().put("manifest", manifest).put("signature", TesterUpdates.toHex(sig)).toString().toByteArray()
    }

    /** A feed that serves the APK slowly (in 1 KB steps) unless [fast]. */
    private inner class Fixture(val fast: Boolean = false) {
        val installs = CopyOnWriteArrayList<String>()
        val forgotten = CopyOnWriteArrayList<Int>()
        val transport = TesterUpdates.Transport { url, max, sink, progress ->
            when (url) {
                GitHubAccess.FEED_URL -> sink.write(feed())
                asset -> {
                    var sent = 0
                    while (sent < apk.size) {
                        val n = minOf(1024, apk.size - sent)
                        sink.write(apk, sent, n)
                        sent += n
                        progress(sent.toLong())
                        if (!fast) SystemClock.sleep(20)
                    }
                }
                else -> throw IOException("no route")
            }
        }
        val deps = TesterUpdateDialog.Deps(
            config = { TesterUpdates.Config(GitHubAccess.FEED_URL, TesterUpdates.toHex(key.public.encoded), "tester") },
            installed = { installed },
            transport = transport,
            inspect = { TesterUpdates.ApkFacts(context.packageName, 1001, setOf(signer), emptySet()) },
            mayInstall = { true },
            install = { _, got, _, _ -> installs += got; 77 },
            forget = { forgotten += it },
        )
    }

    private fun waitFor(what: String, limitMs: Long = 15_000, condition: () -> Boolean) {
        val until = SystemClock.uptimeMillis() + limitMs
        while (!condition()) {
            if (SystemClock.uptimeMillis() > until) throw AssertionError("timed out waiting for $what")
            SystemClock.sleep(50)
        }
    }

    private fun main(block: () -> Unit) = InstrumentationRegistry.getInstrumentation().runOnMainSync(block)

    @Test fun aValidBuildIsDownloadedVerifiedAndHandedToTheInstallerOnce() {
        ActivityScenario.launch(LauncherActivity::class.java).use { scenario ->
            val f = Fixture(fast = true)
            var dialog: TesterUpdateDialog? = null
            scenario.onActivity { dialog = TesterUpdateDialog(it, f.deps).also { d -> d.show() } }
            waitFor("the offer") { dialog!!.positiveLabel == "DOWNLOAD AND INSTALL" }
            main { dialog!!.pressPositive() }
            waitFor("the install") { f.installs.isNotEmpty() && dialog!!.attempt.session == 77 }
            assertEquals(listOf(sha), f.installs.toList())
            assertTrue("the session stays while the dialog is open", f.forgotten.isEmpty())
            main { dialog!!.dismiss() }
            waitFor("the session to be dropped") { f.forgotten.isNotEmpty() }
            SystemClock.sleep(300)
            assertEquals("its session is dropped on close, once", listOf(77), f.forgotten.toList())
        }
    }

    /**
     * The quiet startup check's offer: the dialog opens on the build it already
     * verified, without asking the feed again, and nothing downloads or installs
     * until the tester says so (then Android still asks them to confirm).
     */
    @Test fun aStartupOfferWaitsForTheTesterAndDoesntRefetchTheFeed() {
        ActivityScenario.launch(LauncherActivity::class.java).use { scenario ->
            val f = Fixture(fast = true)
            val fetched = CopyOnWriteArrayList<String>()
            val counting = TesterUpdateDialog.Deps(f.deps.config, f.deps.installed,
                TesterUpdates.Transport { url, max, sink, progress -> fetched += url; f.transport.fetch(url, max, sink, progress) },
                f.deps.inspect, f.deps.mayInstall, f.deps.install, f.deps.forget)
            val checked = TesterUpdates.check(f.deps.config(), installed, counting.transport)
            assertTrue("fixture feed offers 1001: $checked", checked is TesterUpdates.Check.Available)
            fetched.clear()
            var dialog: TesterUpdateDialog? = null
            scenario.onActivity {
                dialog = TesterUpdateDialog(it, counting).also { d -> d.offer(checked as TesterUpdates.Check.Available) }
            }
            waitFor("the offer") { dialog!!.positiveLabel == "DOWNLOAD AND INSTALL" }
            SystemClock.sleep(300)
            assertTrue("no second feed request: $fetched", fetched.isEmpty())
            assertTrue("nothing installs unasked", f.installs.isEmpty())
            main { dialog!!.pressPositive() }
            waitFor("the install") { f.installs.isNotEmpty() }
            assertEquals(listOf(asset), fetched.toList())
            assertEquals(listOf(sha), f.installs.toList())
            main { dialog!!.dismiss() }
        }
    }

    @Test fun closingMidDownloadCancelsAndCleansUpAndAReopenedDialogStartsClean() {
        ActivityScenario.launch(LauncherActivity::class.java).use { scenario ->
            val f = Fixture()
            var first: TesterUpdateDialog? = null
            scenario.onActivity { first = TesterUpdateDialog(it, f.deps).also { d -> d.show() } }
            waitFor("the offer") { first!!.positiveLabel == "DOWNLOAD AND INSTALL" }
            main { first!!.pressPositive() }
            waitFor("the download to start") { first!!.message.startsWith("Downloading") && first!!.attempt.dir.listFiles()?.isNotEmpty() == true }
            val firstDir = first!!.attempt.dir
            main { first!!.dismiss() }
            waitFor("the first attempt to stop") { first!!.attempt.worker?.isAlive != true }
            assertTrue(first!!.attempt.cancelled.get())
            assertFalse("its files are gone", firstDir.exists())
            assertTrue("nothing was installed", f.installs.isEmpty())

            // Reopened: its own folder and state, and the old attempt never reaches it.
            var second: TesterUpdateDialog? = null
            scenario.onActivity { second = TesterUpdateDialog(it, f.deps).also { d -> d.show() } }
            assertNotEquals(firstDir, second!!.attempt.dir)
            assertFalse(second!!.attempt.cancelled.get())
            waitFor("the second offer") { second!!.positiveLabel == "DOWNLOAD AND INSTALL" }
            main { second!!.pressPositive() }
            waitFor("the second install", 60_000) { f.installs.isNotEmpty() }
            assertEquals(listOf(sha), f.installs.toList())
            main { second!!.dismiss() }
            waitFor("cleanup") { !second!!.attempt.dir.exists() }
            val root = File(context.cacheDir, TesterUpdateDialog.CACHE)
            assertTrue("no attempt folders left: ${root.list()?.toList()}", root.list().isNullOrEmpty())
        }
    }

    @Test fun rotationKeepsTheAttemptAndClosingTheScreenEndsIt() {
        val scenario = ActivityScenario.launch(LauncherActivity::class.java)
        val f = Fixture()
        var dialog: TesterUpdateDialog? = null
        scenario.onActivity { dialog = TesterUpdateDialog(it, f.deps).also { d -> d.show() } }
        waitFor("the offer") { dialog!!.positiveLabel == "DOWNLOAD AND INSTALL" }
        main { dialog!!.pressPositive() }
        waitFor("the download to start") { dialog!!.message.startsWith("Downloading") }
        scenario.onActivity { it.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE }
        SystemClock.sleep(1500)
        scenario.onActivity { it.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT }
        SystemClock.sleep(1500)
        assertTrue("still open after rotating", dialog!!.showing)
        assertFalse("the same attempt carries on", dialog!!.attempt.cancelled.get())
        val dir = dialog!!.attempt.dir
        // The screen going away ends the attempt instead of leaving it running.
        scenario.close()
        waitFor("the attempt to end") { dialog!!.attempt.cancelled.get() && dialog!!.attempt.worker?.isAlive != true }
        assertFalse(dir.exists())
        assertTrue(f.installs.isEmpty())
    }
}
