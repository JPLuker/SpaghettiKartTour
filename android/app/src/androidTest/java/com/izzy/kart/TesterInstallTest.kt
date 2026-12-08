package com.izzy.kart

import android.os.SystemClock
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * Tester updates on a real Android: what PackageManager reports for this app
 * and for APK files (the facts TesterUpdates.checkApk judges), and the
 * Settings dialog failing closed in a build with no feed. Android's install
 * confirmation itself needs a real update and a person: Pixel checklist.
 */
@RunWith(AndroidJUnit4::class)
class TesterInstallTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val debugSigner = "6780caa63625977c27f0ede9713a721d009d2822c5e24b0aaf3d889cea2504ec"

    @Test fun thisAppAndItsOwnApkAreReadTheSameWay() {
        val installed = TesterInstall.installed(context)
        assertNotNull(installed)
        assertEquals(context.packageName, installed!!.packageName)
        assertEquals("review builds are signed with the repository's debug key", debugSigner, installed.signer)
        assertEquals(BuildConfig.VERSION_CODE.toLong(), installed.versionCode)

        val own = File(context.applicationInfo.sourceDir)
        val facts = TesterInstall.inspect(context, own)
        assertNotNull(facts)
        assertEquals(context.packageName, facts!!.packageName)
        assertEquals(installed.versionCode, facts.versionCode)
        assertEquals(setOf(debugSigner), facts.signers)

        // The installed build offered again, with a matching checksum: not newer, so refused.
        val sha = own.inputStream().use { TesterUpdates.sha256(it) }
        val m = TesterUpdates.Manifest("tester", context.packageName, installed.versionCode, "", "", GitHubAccess.ASSET_PREFIX + "1",
            own.length(), sha, debugSigner, emptyList(), "")
        assertNotNull(TesterUpdates.checkApk(m, installed, sha, facts))
        assertTrue(TesterUpdates.decide(TesterUpdates.Config(GitHubAccess.FEED_URL, "00", "tester"), installed, m)
            is TesterUpdates.Check.UpToDate)
    }

    @Test fun anotherAppsApkIsRefused() {
        val installed = TesterInstall.installed(context)!!
        // The test APK: another package, same debug key.
        val testApk = File(InstrumentationRegistry.getInstrumentation().context.applicationInfo.sourceDir)
        val facts = TesterInstall.inspect(context, testApk)
        assertNotNull(facts)
        val sha = testApk.inputStream().use { TesterUpdates.sha256(it) }
        val m = TesterUpdates.Manifest("tester", context.packageName, installed.versionCode + 1, "", "",
            GitHubAccess.ASSET_PREFIX + "1", testApk.length(), sha, debugSigner, emptyList(), "")
        assertNotNull(TesterUpdates.checkApk(m, installed, sha, facts))
        // A file that isn't an APK at all.
        val junk = File(context.cacheDir, "not-an-apk.apk").apply { writeBytes(ByteArray(4096) { 7 }) }
        assertNull(TesterInstall.inspect(context, junk))
        junk.delete()
    }

    private fun dialogSays(deps: (android.app.Activity) -> TesterUpdateDialog.Deps, words: String): Pair<String, String?> {
        TesterToken.clear(context)
        ActivityScenario.launch(LauncherActivity::class.java).use { scenario ->
            var dialog: TesterUpdateDialog? = null
            scenario.onActivity { dialog = TesterUpdateDialog(it, deps(it)).also { d -> d.show() } }
            val deadline = SystemClock.uptimeMillis() + 10_000
            while (words !in dialog!!.message && SystemClock.uptimeMillis() < deadline) SystemClock.sleep(100)
            var label: String? = null
            InstrumentationRegistry.getInstrumentation().runOnMainSync { label = dialog!!.positiveLabel; dialog!!.dismiss() }
            return dialog!!.message to label
        }
    }

    @Test fun testerAccessReplacesTheUpdateDialog() {
        ActivityScenario.launch(LauncherActivity::class.java).use { scenario ->
            scenario.onActivity {
                val update = TesterUpdateDialog(it, deps(it, TesterUpdates.Config("", "", "tester"), Recording()))
                update.show()
                assertTrue(update.showing)
                val access = TesterTokenDialog(it)
                access.show()
                assertTrue(access.dialog.isShowing)
                assertTrue("the update must not sit beneath tester access", !update.showing)
                access.dialog.dismiss()
            }
        }
    }

    /** The dialog with this build's own settings, as Settings opens it. */
    @Test fun theBuildsOwnDialogMatchesItsConfiguration() {
        if (BuildConfig.TESTER_FEED_URL.isEmpty()) {
            val (message, button) = dialogSays({ TesterUpdateDialog.Deps.real(it) }, "aren't set up")
            assertTrue("unconfigured build: $message", "aren't set up" in message)
            assertNull(button)
        } else {
            // A tester build with no token saved: asks for one and sends nothing (GitHubAccess throws
            // NoToken before any request is made).
            val (message, button) = dialogSays({ TesterUpdateDialog.Deps.real(it) }, "none is saved")
            assertTrue("feed-enabled build, no token: $message", "none is saved" in message && "nothing was sent" in message)
            assertEquals("ADD TOKEN", button)
        }
    }

    private class Recording : GitHubAccess.Http {
        val asked = java.util.concurrent.CopyOnWriteArrayList<String>()
        override fun get(url: String, headers: Map<String, String>): GitHubAccess.Response {
            asked += url
            throw java.io.IOException("no network in this test")
        }
    }

    private fun deps(activity: android.app.Activity, config: TesterUpdates.Config, http: GitHubAccess.Http) =
        TesterUpdateDialog.Deps(
            config = { config },
            installed = { TesterInstall.installed(activity) },
            transport = GitHubAccess.Transport({ TesterToken.read(activity) }, http),
            inspect = { TesterInstall.inspect(activity, it) },
            mayInstall = { true },
            install = { _, _, _, _ -> error("nothing may be installed") },
            forget = {},
        )

    /** Both states in any build: unconfigured, and feed-enabled without a token. Neither sends anything. */
    @Test fun unconfiguredAndTokenlessStatesSendNothing() {
        val http = Recording()
        val (unconfigured, none) = dialogSays({ deps(it, TesterUpdates.Config("", "", "tester"), http) }, "aren't set up")
        assertTrue(unconfigured, "aren't set up" in unconfigured)
        assertNull(none)
        val key = BuildConfig.TESTER_FEED_KEY.ifEmpty {
            TesterUpdates.toHex(java.security.KeyPairGenerator.getInstance("EC").apply { initialize(256) }
                .generateKeyPair().public.encoded)
        }
        val enabled = TesterUpdates.Config(GitHubAccess.FEED_URL, key, "tester")
        val (tokenless, add) = dialogSays({ deps(it, enabled, http) }, "none is saved")
        assertTrue(tokenless, "none is saved" in tokenless && "nothing was sent" in tokenless)
        assertEquals("ADD TOKEN", add)
        assertTrue("no request in either state: ${http.asked}", http.asked.isEmpty())
    }
}
