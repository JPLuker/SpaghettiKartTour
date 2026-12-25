package com.izzy.kart

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.Signature

/**
 * Tester updates' rules (TesterUpdates.kt) with local fixtures: feed keys made
 * here for the test only, a fake HTTPS transport, and APK facts as
 * PackageManager would report them. Nothing touches a network or a real key.
 */
class TesterUpdatesTest {
    private val pkg = "com.izzy.kart.tour.debug"
    private val debugSigner = "6780caa63625977c27f0ede9713a721d009d2822c5e24b0aaf3d889cea2504ec"
    private val otherSigner = "1111111111111111111111111111111111111111111111111111111111111111"
    private val installed = TesterUpdates.Installed(pkg, 1000, debugSigner)
    private val feedKey: KeyPair = KeyPairGenerator.getInstance("EC").apply { initialize(256) }.generateKeyPair()
    private val apk = ByteArray(40_000) { (it * 31 + 7).toByte() }
    private val apkSha = TesterUpdates.toHex(MessageDigest.getInstance("SHA-256").digest(apk))
    private val feedUrl = GitHubAccess.FEED_URL
    private val apkUrl = GitHubAccess.ASSET_PREFIX + "184467"

    private fun config(url: String = feedUrl, key: KeyPair = feedKey) =
        TesterUpdates.Config(url, TesterUpdates.toHex(key.public.encoded), "tester")

    private fun manifest(
        versionCode: Long = 1001, packageName: String = pkg, channel: String = "tester", url: String = apkUrl,
        sha: String = apkSha, size: Long = apk.size.toLong(), signer: String = debugSigner,
        lineage: List<String> = emptyList(),
    ) = JSONObject().apply {
        put("schema", 1); put("channel", channel); put("packageName", packageName); put("versionCode", versionCode)
        put("versionName", "2.0.0"); put("gitSha", "abc1234"); put("apkUrl", url); put("apkSize", size)
        put("apkSha256", sha); put("signerSha256", signer); put("signerLineage", org.json.JSONArray(lineage))
        put("notes", "Step 2 review")
    }.toString()

    private fun envelope(text: String, key: KeyPair = feedKey, tamper: (String) -> String = { it }): ByteArray {
        val signature = Signature.getInstance("SHA256withECDSA").run {
            initSign(key.private); update(text.toByteArray(Charsets.UTF_8)); sign()
        }
        return JSONObject().put("manifest", tamper(text)).put("signature", TesterUpdates.toHex(signature))
            .toString().toByteArray()
    }

    /** Serves [files] by URL; anything else is "offline". Records what was asked. */
    private class FakeHttps(private val files: Map<String, ByteArray>) : TesterUpdates.Transport {
        val asked = mutableListOf<String>()
        override fun fetch(url: String, maxBytes: Long, sink: java.io.OutputStream, progress: (Long) -> Unit) {
            asked += url
            val body = files[url] ?: throw IOException("no network")
            if (body.size > maxBytes) throw IOException("too big")
            sink.write(body)
            progress(body.size.toLong())
        }
    }

    private fun facts(versionCode: Long = 1001, packageName: String = pkg, signers: Set<String> = setOf(debugSigner),
                      past: Set<String> = emptySet()) = TesterUpdates.ApkFacts(packageName, versionCode, signers, past)

    // ---- Fail closed -----------------------------------------------------------------

    @Test fun notConfiguredChecksNothing() {
        val net = FakeHttps(emptyMap())
        for (c in listOf(config(url = ""), TesterUpdates.Config(feedUrl, "", "tester"),
                config(url = "http://api.github.com/repos/JPLuker/SpaghettiKartTour-TesterFeed/contents/feed.json"),
                config(url = "https://example.github.io/feed.json"),
                config(url = "https://raw.githubusercontent.com/JPLuker/SpaghettiKartTour-TesterFeed/main/feed.json"),
                TesterUpdates.Config(feedUrl, "3059301306072a8648ce3d0201", "tester"),
                TesterUpdates.Config(feedUrl, "not hex", "tester"))) {
            val result = TesterUpdates.check(c, installed, net)
            assertTrue("$c -> $result", result is TesterUpdates.Check.NotConfigured)
        }
        assertTrue("nothing fetched when not set up", net.asked.isEmpty())
    }

    @Test fun thisBuildIsNotConfiguredUnlessItIsATesterBuild() {
        // Ordinary PR builds carry no feed: Settings says so and checks nothing. A tester
        // build (-PtesterFeed=true) carries the private feed and still sends nothing without a token.
        val net = FakeHttps(emptyMap())
        val config = TesterUpdates.buildConfig()
        val tokenless = GitHubAccess.Transport({ null }) { _, _ -> error("nothing may be sent") }
        val result = TesterUpdates.check(config, installed, tokenless)
        if (BuildConfig.TESTER_FEED_URL.isEmpty()) {
            assertTrue("$result", result is TesterUpdates.Check.NotConfigured)
        } else {
            assertEquals(GitHubAccess.FEED_URL, config.feedUrl)
            assertEquals(TesterUpdates.Check.NeedsToken, result)
        }
        assertTrue(net.asked.isEmpty())
    }

    @Test fun theTesterFeedsPublicKeyReads() {
        val props = java.util.Properties()
        val file = generateSequence(File("").absoluteFile) { it.parentFile }
            .map { File(it, "android/tester-feed.properties") }.first { it.isFile }
        file.inputStream().use { props.load(it) }
        assertEquals(GitHubAccess.FEED_URL, props.getProperty("feedUrl"))
        val (key, why) = TesterUpdates.feedKey(TesterUpdates.Config(props.getProperty("feedUrl"), props.getProperty("feedKey"), "tester"))
        assertNotNull(why ?: "", key)
    }

    @Test fun aSignedBootstrapMarkerMeansNothingPublished() {
        for (text in listOf(manifest(versionCode = 0), manifest(url = ""))) {
            val result = TesterUpdates.check(config(), installed, FakeHttps(mapOf(feedUrl to envelope(text))))
            assertEquals(TesterUpdates.Check.NothingPublished, result)
        }
    }

    // ---- Normal flow -----------------------------------------------------------------

    @Test fun aSignedNewerBuildIsOfferedDownloadedAndAccepted() {
        val net = FakeHttps(mapOf(feedUrl to envelope(manifest()), apkUrl to apk))
        val result = TesterUpdates.check(config(), installed, net)
        assertTrue("$result", result is TesterUpdates.Check.Available)
        val m = (result as TesterUpdates.Check.Available).manifest
        assertEquals(1001L, m.versionCode)
        val target = File.createTempFile("tester", ".apk").apply { deleteOnExit() }
        var last = 0L
        val sha = TesterUpdates.download(m, target, net) { last = it }
        assertEquals(apkSha, sha)
        assertEquals(apk.size.toLong(), last)
        assertNull(TesterUpdates.checkApk(m, installed, sha, facts()))
    }

    @Test fun theSameBuildIsUpToDate() {
        val result = TesterUpdates.check(config(), installed, FakeHttps(mapOf(feedUrl to envelope(manifest(versionCode = 1000)))))
        assertTrue("$result", result is TesterUpdates.Check.UpToDate)
    }

    // ---- Offline -----------------------------------------------------------------------

    @Test fun offlineIsSaidAndNothingElseHappens() {
        val result = TesterUpdates.check(config(), installed, FakeHttps(emptyMap()))
        assertTrue("$result", result is TesterUpdates.Check.Offline)
    }

    @Test fun aDownloadCutOffLeavesNoFile() {
        val m = (TesterUpdates.check(config(), installed, FakeHttps(mapOf(feedUrl to envelope(manifest()))))
            as TesterUpdates.Check.Available).manifest
        val target = File.createTempFile("tester", ".apk")
        val failed = runCatching { TesterUpdates.download(m, target, FakeHttps(emptyMap())) {} }
        assertTrue(failed.exceptionOrNull() is IOException)
        assertTrue("partial file removed", !target.exists())
    }

    // ---- Altered metadata ------------------------------------------------------------

    @Test fun anAlteredManifestIsRefused() {
        val text = manifest()
        val altered = envelope(text, tamper = { it.replace("\"versionCode\":1001", "\"versionCode\":1002") })
        val result = TesterUpdates.check(config(), installed, FakeHttps(mapOf(feedUrl to altered)))
        assertTrue("$result", result is TesterUpdates.Check.Refused)
    }

    @Test fun aFeedSignedByAnotherKeyIsRefused() {
        val stranger = KeyPairGenerator.getInstance("EC").apply { initialize(256) }.generateKeyPair()
        val result = TesterUpdates.check(config(), installed, FakeHttps(mapOf(feedUrl to envelope(manifest(), stranger))))
        assertTrue("$result", result is TesterUpdates.Check.Refused)
    }

    @Test fun anUnsignedOrBrokenFeedIsRefused() {
        val unsigned = JSONObject().put("manifest", manifest()).toString().toByteArray()
        val badHex = JSONObject().put("manifest", manifest()).put("signature", "zz").toString().toByteArray()
        for (body in listOf(unsigned, badHex, "<html>".toByteArray(), ByteArray(0))) {
            val result = TesterUpdates.check(config(), installed, FakeHttps(mapOf(feedUrl to body)))
            assertTrue("$result", result is TesterUpdates.Check.Refused)
        }
    }

    @Test fun signedButUnusableManifestsAreRefused() {
        for (text in listOf(
            manifest(packageName = "com.example.other"),
            manifest(channel = "alpha"),
            manifest(url = "http://tester.example.invalid/a.apk"),
            manifest(url = "https://example.com/public/build.apk"),
            manifest(url = "https://github.com/JPLuker/SpaghettiKartTour-TesterFeed/releases/download/t/a.apk"),
            manifest(url = "https://api.github.com/repos/someone/else/releases/assets/1"),
            manifest(sha = "1234"),
            manifest(size = 0),
            manifest().replace("\"schema\":1", "\"schema\":2"),
        )) {
            val result = TesterUpdates.check(config(), installed, FakeHttps(mapOf(feedUrl to envelope(text))))
            assertTrue("$text -> $result", result is TesterUpdates.Check.Refused)
        }
    }

    // ---- Altered APK --------------------------------------------------------------------

    @Test fun anAlteredApkIsNotInstalled() {
        val m = (TesterUpdates.check(config(), installed, FakeHttps(mapOf(feedUrl to envelope(manifest()))))
            as TesterUpdates.Check.Available).manifest
        val changed = apk.copyOf().also { it[100] = (it[100] + 1).toByte() }
        val target = File.createTempFile("tester", ".apk").apply { deleteOnExit() }
        val sha = TesterUpdates.download(m, target, FakeHttps(mapOf(apkUrl to changed))) {}
        assertNotNull("checksum", TesterUpdates.checkApk(m, installed, sha, facts()))
        // A longer file stops at the manifest's size.
        val longer = apk + ByteArray(10)
        val tooBig = runCatching { TesterUpdates.download(m, target, FakeHttps(mapOf(apkUrl to longer))) {} }
        assertTrue(tooBig.exceptionOrNull() is IOException)
        // Not an app at all, or another app.
        assertNotNull(TesterUpdates.checkApk(m, installed, apkSha, null))
        assertNotNull(TesterUpdates.checkApk(m, installed, apkSha, facts(packageName = "com.example.other")))
        // Not the version the feed promised.
        assertNotNull(TesterUpdates.checkApk(m, installed, apkSha, facts(versionCode = 1005)))
    }

    // ---- Downgrade ------------------------------------------------------------------------

    @Test fun anOlderBuildIsRefused() {
        val result = TesterUpdates.check(config(), installed, FakeHttps(mapOf(feedUrl to envelope(manifest(versionCode = 999)))))
        assertTrue("$result", result is TesterUpdates.Check.Refused)
        // An APK that says it is this build or older is refused even under a newer manifest.
        val m = TesterUpdates.parseManifest(manifest(versionCode = 1000))
        assertNotNull(TesterUpdates.checkApk(m, installed, apkSha, facts(versionCode = 1000)))
    }

    // ---- Wrong signer ---------------------------------------------------------------------

    @Test fun aWrongSignerIsRefused() {
        // The feed names a key this app wasn't signed with, without a rotation from it.
        val result = TesterUpdates.check(config(), installed, FakeHttps(mapOf(feedUrl to envelope(manifest(signer = otherSigner)))))
        assertTrue("$result", result is TesterUpdates.Check.Refused)
        // The APK isn't signed by the key the feed names.
        val m = TesterUpdates.parseManifest(manifest())
        assertNotNull(TesterUpdates.checkApk(m, installed, apkSha, facts(signers = setOf(otherSigner))))
        // The feed names a rotated key, but the APK carries no proof of rotation from this app's key.
        val rotated = TesterUpdates.parseManifest(manifest(signer = otherSigner, lineage = listOf(debugSigner)))
        assertNotNull(TesterUpdates.checkApk(rotated, installed, apkSha, facts(signers = setOf(otherSigner))))
    }

    @Test fun aKeyRotationFromThisAppsKeyIsAccepted() {
        val text = manifest(signer = otherSigner, lineage = listOf(debugSigner))
        val result = TesterUpdates.check(config(), installed, FakeHttps(mapOf(feedUrl to envelope(text))))
        assertTrue("$result", result is TesterUpdates.Check.Available)
        val m = (result as TesterUpdates.Check.Available).manifest
        assertNull(TesterUpdates.checkApk(m, installed, apkSha, facts(signers = setOf(otherSigner), past = setOf(debugSigner))))
    }

    @Test fun thePublicDebugKeyAloneProvesNothing() {
        // A debug-signed APK that matches nothing the signed feed says is still refused.
        val m = TesterUpdates.parseManifest(manifest())
        val attacker = apk.copyOf().also { it[0] = 9 }
        val sha = TesterUpdates.sha256(attacker.inputStream())
        assertNotNull(TesterUpdates.checkApk(m, installed, sha, facts()))
    }

    // ---- The feed tool (tools/tester-feed/make_feed.py) agrees with the app ------------

    @Test fun feedsMadeByTheToolVerify() {
        val script = generateSequence(File("").absoluteFile) { it.parentFile }
            .map { File(it, "tools/tester-feed/make_feed.py") }.firstOrNull { it.isFile }
        val tools = script != null && listOf("python3", "openssl").all {
            runCatching { ProcessBuilder(it, if (it == "openssl") "version" else "--version").start().waitFor() == 0 }
                .getOrDefault(false)
        }
        assumeTrue("python3, openssl and the feed tool are needed", tools)
        val dir = kotlin.io.path.createTempDirectory("feed").toFile()
        fun run(vararg args: String): String {
            val p = ProcessBuilder(*args).directory(dir).redirectErrorStream(true).start()
            val out = p.inputStream.bufferedReader().readText()
            assertEquals(out, 0, p.waitFor())
            return out
        }
        // A throwaway key for this test only.
        run("openssl", "ecparam", "-name", "prime256v1", "-genkey", "-noout", "-out", "key.pem")
        File(dir, "app.apk").writeBytes(apk)
        val publicKey = run("python3", script!!.path, "public-key", "--key", "key.pem").trim()
        run("python3", script.path, "sign", "--key", "key.pem", "--apk", "app.apk", "--apk-url", apkUrl,
            "--package", pkg, "--version-code", "1001", "--signer-sha256", debugSigner, "--out", "feed.json")
        val feed = File(dir, "feed.json").readBytes()
        val c = TesterUpdates.Config(feedUrl, publicKey, "tester")
        val result = TesterUpdates.check(c, installed, FakeHttps(mapOf(feedUrl to feed)))
        assertTrue("$result", result is TesterUpdates.Check.Available)
        assertEquals(apkSha, (result as TesterUpdates.Check.Available).manifest.apkSha256)
        dir.deleteRecursively()
    }

    @Test fun hexRoundTrips() {
        val bytes = ByteArray(256) { it.toByte() }
        assertTrue(bytes.contentEquals(TesterUpdates.hex(TesterUpdates.toHex(bytes))))
        val out = ByteArrayOutputStream()
        out.write(bytes)
        assertEquals(TesterUpdates.toHex(MessageDigest.getInstance("SHA-256").digest(bytes)),
            TesterUpdates.sha256(bytes.inputStream()))
    }
}
