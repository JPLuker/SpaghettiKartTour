package com.izzy.kart

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.Signature

/**
 * The private tester feed's transport (GitHubAccess) against a fake GitHub:
 * where the token may go, what each request carries, redirects, and how
 * GitHub's answers are reported. The token here is a made-up fixture.
 */
class GitHubAccessTest {
    private val token = "github_pat_" + "A".repeat(22) + "_fixture"
    private val asset = GitHubAccess.ASSET_PREFIX + "184467"

    private class Request(val url: String, val headers: Map<String, String>)

    /** Answers by URL; records every request with its exact headers. */
    private class FakeGitHub(private val answers: Map<String, () -> GitHubAccess.Response>) : GitHubAccess.Http {
        val requests = mutableListOf<Request>()
        override fun get(url: String, headers: Map<String, String>): GitHubAccess.Response {
            requests += Request(url, headers)
            return answers[url]?.invoke() ?: throw IOException("no route to $url")
        }
    }

    private fun ok(body: ByteArray) = { GitHubAccess.Response(200, null, false, body.size.toLong(), body.inputStream()) }
    private fun status(code: Int, rateLimited: Boolean = false) = { GitHubAccess.Response(code, null, rateLimited, -1, null) }
    private fun redirect(to: String, code: Int = 302) = { GitHubAccess.Response(code, to, false, -1, null) }

    private fun fetch(transport: TesterUpdates.Transport, url: String, max: Long = 1 shl 20): ByteArray {
        val out = ByteArrayOutputStream()
        transport.fetch(url, max, out) {}
        return out.toByteArray()
    }

    private fun failure(block: () -> Unit): Throwable? = runCatching(block).exceptionOrNull()

    // ---- Where the token may go --------------------------------------------------------

    @Test fun onlyTheTwoExactPlacesAreAccepted() {
        assertEquals(GitHubAccess.Kind.FEED, GitHubAccess.classify(GitHubAccess.FEED_URL))
        assertEquals(GitHubAccess.Kind.ASSET, GitHubAccess.classify(asset))
        val refused = listOf(
            "http://api.github.com/repos/JPLuker/SpaghettiKartTour-TesterFeed/contents/feed.json",
            "https://api.github.com:443/repos/JPLuker/SpaghettiKartTour-TesterFeed/contents/feed.json",
            "https://api.github.com:8443/repos/JPLuker/SpaghettiKartTour-TesterFeed/contents/feed.json",
            "https://user@api.github.com/repos/JPLuker/SpaghettiKartTour-TesterFeed/contents/feed.json",
            "https://api.github.com.evil.example/repos/JPLuker/SpaghettiKartTour-TesterFeed/contents/feed.json",
            "https://evil.example/api.github.com/repos/JPLuker/SpaghettiKartTour-TesterFeed/contents/feed.json",
            "https://API.GITHUB.COM/repos/JPLuker/SpaghettiKartTour-TesterFeed/contents/feed.json",
            "https://uploads.github.com/repos/JPLuker/SpaghettiKartTour-TesterFeed/contents/feed.json",
            "https://api.github.com/repos/JPLuker/SpaghettiKartTour/contents/feed.json",
            "https://api.github.com/repos/jpluker/spaghettikarttour-testerfeed/contents/feed.json",
            "https://api.github.com/repos/JPLuker/SpaghettiKartTour-TesterFeed/contents/other.json",
            "https://api.github.com/repos/JPLuker/SpaghettiKartTour-TesterFeed/contents/feed.json?ref=x",
            "https://api.github.com/repos/JPLuker/SpaghettiKartTour-TesterFeed/contents/feed.json#x",
            "https://api.github.com/repos/JPLuker/SpaghettiKartTour-TesterFeed/contents/../contents/feed.json",
            "https://api.github.com/repos/JPLuker/SpaghettiKartTour-TesterFeed/contents/feed%2Ejson",
            "https://api.github.com/repos/JPLuker/SpaghettiKartTour-TesterFeed/releases/assets/",
            "https://api.github.com/repos/JPLuker/SpaghettiKartTour-TesterFeed/releases/assets/0",
            "https://api.github.com/repos/JPLuker/SpaghettiKartTour-TesterFeed/releases/assets/12a",
            "https://api.github.com/repos/JPLuker/SpaghettiKartTour-TesterFeed/releases/assets/12/../13",
            "https://api.github.com/repos/someone/else/releases/assets/12",
            "https://api.github.com/user",
            "https://github.com/JPLuker/SpaghettiKartTour-TesterFeed/releases/download/t/a.apk",
            "https://objects.githubusercontent.com/github-production-release-asset/1",
            "not a url",
            "",
        )
        for (url in refused) assertNull(url, GitHubAccess.classify(url))
    }

    @Test fun nothingIsSentAnywhereElse() {
        val net = FakeGitHub(emptyMap())
        val transport = GitHubAccess.Transport({ token }, net)
        for (url in listOf("https://example.com/feed.json", "https://api.github.com/user",
                "https://api.github.com/repos/JPLuker/SpaghettiKartTour/contents/feed.json")) {
            assertTrue(failure { fetch(transport, url) } is GitHubAccess.UrlRejected)
        }
        assertTrue("no request was made", net.requests.isEmpty())
    }

    @Test fun withoutATokenNothingIsSent() {
        val net = FakeGitHub(mapOf(GitHubAccess.FEED_URL to ok(ByteArray(1))))
        for (missing in listOf(null, "")) {
            val transport = GitHubAccess.Transport({ missing }, net)
            assertTrue(failure { fetch(transport, GitHubAccess.FEED_URL) } is GitHubAccess.NoToken)
        }
        assertTrue(net.requests.isEmpty())
        // ...and a check reports it as its own case.
        val config = TesterUpdates.Config(GitHubAccess.FEED_URL, keyHex(), "tester")
        assertEquals(TesterUpdates.Check.NeedsToken,
            TesterUpdates.check(config, TesterUpdates.Installed("p", 1, "s"), GitHubAccess.Transport({ null }, net)))
    }

    // ---- What each request carries --------------------------------------------------

    @Test fun theFeedIsAskedForRawWithTheToken() {
        val net = FakeGitHub(mapOf(GitHubAccess.FEED_URL to ok("{}".toByteArray())))
        assertEquals("{}", String(fetch(GitHubAccess.Transport({ token }, net), GitHubAccess.FEED_URL)))
        val r = net.requests.single()
        assertEquals("Bearer $token", r.headers["Authorization"])
        assertEquals(GitHubAccess.RAW, r.headers["Accept"])
        assertEquals(GitHubAccess.API_VERSION, r.headers["X-GitHub-Api-Version"])
        assertFalse("the token is never in the URL", token in r.url)
    }

    @Test fun theFeedIsNeverFollowedThroughARedirect() {
        val net = FakeGitHub(mapOf(GitHubAccess.FEED_URL to redirect("https://api.github.com/repositories/1/contents/feed.json", 301),
            "https://api.github.com/repositories/1/contents/feed.json" to ok(ByteArray(1))))
        assertTrue(failure { fetch(GitHubAccess.Transport({ token }, net), GitHubAccess.FEED_URL) } is GitHubAccess.UrlRejected)
        assertEquals(1, net.requests.size)
    }

    @Test fun anAssetRedirectDropsTheTokenAndEveryOtherCredential() {
        val cdn = "https://objects.githubusercontent.com/github-production-release-asset/184467?X-Amz-Signature=abc"
        val apk = ByteArray(5000) { it.toByte() }
        val net = FakeGitHub(mapOf(asset to redirect(cdn), cdn to ok(apk)))
        assertTrue(apk.contentEquals(fetch(GitHubAccess.Transport({ token }, net), asset)))
        assertEquals(2, net.requests.size)
        val (api, download) = net.requests
        assertEquals("Bearer $token", api.headers["Authorization"])
        assertEquals(GitHubAccess.OCTET, api.headers["Accept"])
        assertEquals(cdn, download.url)
        assertFalse("no token to the download host", download.headers.keys.any { it.equals("Authorization", true) })
        assertFalse(download.headers.values.any { token in it })
        assertEquals(setOf("Accept", "User-Agent"), download.headers.keys)
    }

    @Test fun anAssetAnsweredDirectlyIsAccepted() {
        val apk = ByteArray(300) { 3 }
        val net = FakeGitHub(mapOf(asset to ok(apk)))
        assertTrue(apk.contentEquals(fetch(GitHubAccess.Transport({ token }, net), asset)))
    }

    @Test fun badAssetRedirectsAreRefused() {
        for (to in listOf("http://objects.githubusercontent.com/a", "https://api.github.com/repos/x/y/releases/assets/1",
                "https://API.github.com/x", "https://user:pw@objects.githubusercontent.com/a", "", "ftp://x/a")) {
            val net = FakeGitHub(mapOf(asset to redirect(to)))
            val error = failure { fetch(GitHubAccess.Transport({ token }, net), asset) }
            assertTrue("$to -> $error", error is GitHubAccess.UrlRejected)
            assertEquals("never followed: $to", 1, net.requests.size)
        }
        // A chain stays HTTPS and token-free, and ends.
        val a = "https://objects.githubusercontent.com/a"
        val b = "https://objects.githubusercontent.com/b"
        val loop = FakeGitHub(mapOf(asset to redirect(a), a to redirect(b), b to redirect(a)))
        assertTrue(failure { fetch(GitHubAccess.Transport({ token }, loop), asset) } is GitHubAccess.UrlRejected)
        assertTrue(loop.requests.drop(1).none { it.headers.containsKey("Authorization") })
    }

    // ---- GitHub's answers -----------------------------------------------------------------

    @Test fun authPermissionAndMissingAreReportedApart() {
        val config = TesterUpdates.Config(GitHubAccess.FEED_URL, keyHex(), "tester")
        val installed = TesterUpdates.Installed("com.izzy.kart.tour.debug", 1000, "aa".repeat(32))
        fun check(code: Int, rateLimited: Boolean = false) = TesterUpdates.check(config, installed,
            GitHubAccess.Transport({ token }, FakeGitHub(mapOf(GitHubAccess.FEED_URL to status(code, rateLimited)))))
        assertTrue(check(401) is TesterUpdates.Check.AuthFailed)
        assertTrue(check(403) is TesterUpdates.Check.NoAccess)
        assertTrue(check(404) is TesterUpdates.Check.NoAccess)
        assertTrue("rate limit is not a permission problem", check(403, rateLimited = true) is TesterUpdates.Check.Offline)
        assertTrue(check(500) is TesterUpdates.Check.Offline)
        val offline = TesterUpdates.check(config, installed, GitHubAccess.Transport({ token }, FakeGitHub(emptyMap())))
        assertTrue(offline is TesterUpdates.Check.Offline)
        // The same on the APK download.
        for ((code, kind) in listOf(401 to GitHubAccess.AuthFailure::class, 403 to GitHubAccess.AccessDenied::class,
                404 to GitHubAccess.AccessDenied::class)) {
            val error = failure { fetch(GitHubAccess.Transport({ token }, FakeGitHub(mapOf(asset to status(code)))), asset) }
            assertTrue("$code -> $error", kind.isInstance(error))
            assertFalse("the token is never in a message", token in (error?.message ?: ""))
        }
    }

    // ---- A whole update, signed, through the fake GitHub ------------------------------

    @Test fun aValidSignedBuildDownloadsAndPassesEveryCheck() {
        val feedKey = KeyPairGenerator.getInstance("EC").apply { initialize(256) }.generateKeyPair()
        val signer = "6780caa63625977c27f0ede9713a721d009d2822c5e24b0aaf3d889cea2504ec"
        val apk = ByteArray(70_000) { (it * 13).toByte() }
        val sha = TesterUpdates.toHex(MessageDigest.getInstance("SHA-256").digest(apk))
        val manifest = JSONObject().apply {
            put("schema", 1); put("channel", "tester"); put("packageName", "com.izzy.kart.tour.debug")
            put("versionCode", 1060); put("versionName", "2.0.0"); put("gitSha", "c5cc4f2"); put("apkUrl", asset)
            put("apkSize", apk.size); put("apkSha256", sha); put("signerSha256", signer); put("notes", "fixture")
        }.toString()
        val signature = Signature.getInstance("SHA256withECDSA").run {
            initSign(feedKey.private); update(manifest.toByteArray()); sign()
        }
        val feed = JSONObject().put("manifest", manifest).put("signature", TesterUpdates.toHex(signature)).toString()
        val cdn = "https://objects.githubusercontent.com/github-production-release-asset/184467?sig=x"
        val net = FakeGitHub(mapOf(GitHubAccess.FEED_URL to ok(feed.toByteArray()), asset to redirect(cdn), cdn to ok(apk)))
        val transport = GitHubAccess.Transport({ token }, net)
        val installed = TesterUpdates.Installed("com.izzy.kart.tour.debug", 1058, signer)
        val config = TesterUpdates.Config(GitHubAccess.FEED_URL, TesterUpdates.toHex(feedKey.public.encoded), "tester")

        val result = TesterUpdates.check(config, installed, transport)
        assertTrue("$result", result is TesterUpdates.Check.Available)
        val m = (result as TesterUpdates.Check.Available).manifest
        val target = File.createTempFile("tester", ".apk").apply { deleteOnExit() }
        val got = TesterUpdates.download(m, target, transport) {}
        assertEquals(sha, got)
        assertNull(TesterUpdates.checkApk(m, installed, got,
            TesterUpdates.ApkFacts("com.izzy.kart.tour.debug", 1060, setOf(signer), emptySet())))
        // Three requests: the feed and the asset with the token, the download host without.
        assertEquals(listOf(true, true, false), net.requests.map { it.headers.containsKey("Authorization") })
        // The same build changed in transit is refused.
        val tampered = apk.copyOf().also { it[10] = 99 }
        val bad = FakeGitHub(mapOf(asset to redirect(cdn), cdn to ok(tampered)))
        val badSha = TesterUpdates.download(m, target, GitHubAccess.Transport({ token }, bad)) {}
        assertTrue(TesterUpdates.checkApk(m, installed, badSha,
            TesterUpdates.ApkFacts("com.izzy.kart.tour.debug", 1060, setOf(signer), emptySet())) != null)
    }

    private fun keyHex() = TesterUpdates.toHex(
        KeyPairGenerator.getInstance("EC").apply { initialize(256) }.generateKeyPair().public.encoded)
}
