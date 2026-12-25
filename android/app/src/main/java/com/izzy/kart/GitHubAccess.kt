package com.izzy.kart

import java.io.Closeable
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import javax.net.ssl.HttpsURLConnection

/**
 * The tester feed lives in one private GitHub repository and is read with
 * the tester's own fine-grained token (Contents: read on that repository
 * only, TesterToken). This is the only code that ever sends the token, and
 * it sends it only to:
 *
 *   https://api.github.com/repos/JPLuker/SpaghettiKartTour-TesterFeed/contents/feed.json
 *   https://api.github.com/repos/JPLuker/SpaghettiKartTour-TesterFeed/releases/assets/<id>
 *
 * Exact scheme, host, port and path; no user info, query or fragment. The
 * repository is fixed here, not configurable, so nothing a caller or a feed
 * says can widen what the token is used for. Redirects are never followed
 * for the feed; an asset's one redirect to GitHub's download host is
 * followed over HTTPS without the token (and without any header but
 * Accept), so it never leaves api.github.com.
 */
internal object GitHubAccess {
    const val OWNER = "JPLuker"
    const val REPO = BuildConfig.TESTER_REPOSITORY
    const val HOST = "api.github.com"
    const val FEED_URL = "https://$HOST/repos/$OWNER/$REPO/contents/feed.json"
    const val ASSET_PREFIX = "https://$HOST/repos/$OWNER/$REPO/releases/assets/"
    const val API_VERSION = "2022-11-28"
    const val RAW = "application/vnd.github.raw+json"
    const val OCTET = "application/octet-stream"
    private const val FEED_PATH = "/repos/$OWNER/$REPO/contents/feed.json"
    private val ASSET_PATH = Regex("^/repos/$OWNER/$REPO/releases/assets/[1-9][0-9]{0,18}$")
    private const val MAX_REDIRECTS = 3

    enum class Kind { FEED, ASSET }

    /** What [url] is, if it is exactly one of the two places the token may go; else null. */
    fun classify(url: String): Kind? {
        if (REPO.isEmpty()) return null
        val uri = runCatching { URI(url) }.getOrNull() ?: return null
        if (uri.scheme != "https" || uri.rawAuthority != HOST || uri.host != HOST) return null
        if (uri.port != -1 || uri.rawUserInfo != null || uri.rawQuery != null || uri.rawFragment != null) return null
        val path = uri.rawPath ?: return null
        return when {
            path == FEED_PATH -> Kind.FEED
            ASSET_PATH.matches(path) -> Kind.ASSET
            else -> null
        }
    }

    /** An asset reference a signed manifest may name. */
    fun isAsset(url: String) = classify(url) == Kind.ASSET

    // ---- Failures the tester can act on, apart from being offline ---------------------

    /** No token saved: nothing was sent. */
    class NoToken : IOException("No tester access token is saved.")
    /** 401: GitHub didn't accept the token (wrong, expired or revoked). */
    class AuthFailure(message: String) : IOException(message)
    /** 403 or 404: the token works but can't read this repository (or the file isn't there). */
    class AccessDenied(message: String) : IOException(message)
    /** A URL or redirect this code refuses to use. */
    class UrlRejected(message: String) : IOException(message)

    // ---- HTTP, one request at a time, never following redirects by itself ----------

    class Response(val code: Int, val location: String?, val rateLimited: Boolean, val length: Long,
                   val body: InputStream?, private val onClose: () -> Unit = {}) : Closeable {
        override fun close() {
            runCatching { body?.close() }
            onClose()
        }
    }

    fun interface Http {
        /** One GET with exactly [headers]; redirects are returned, not followed. */
        fun get(url: String, headers: Map<String, String>): Response
    }

    val https = Http { url, headers ->
        val connection = URL(url).openConnection() as? HttpsURLConnection ?: throw UrlRejected("Not HTTPS.")
        connection.instanceFollowRedirects = false
        connection.useCaches = false
        connection.connectTimeout = 15_000
        connection.readTimeout = 30_000
        headers.forEach { (k, v) -> connection.setRequestProperty(k, v) }
        val code = connection.responseCode
        val body = runCatching { if (code in 200..299) connection.inputStream else connection.errorStream }.getOrNull()
        Response(code, connection.getHeaderField("Location"),
            connection.getHeaderField("X-RateLimit-Remaining") == "0", connection.contentLengthLong, body) {
            connection.disconnect()
        }
    }

    /** The tester feed's transport: the token from [token], only to the two exact places above. */
    class Transport(private val token: () -> String?, private val http: Http = https) : TesterUpdates.Transport {
        override fun fetch(url: String, maxBytes: Long, sink: OutputStream, progress: (Long) -> Unit) {
            val kind = classify(url) ?: throw UrlRejected("Refusing an address outside the tester feed's repository.")
            val secret = token()?.takeIf { it.isNotEmpty() } ?: throw NoToken()
            val headers = mapOf(
                "Authorization" to "Bearer $secret",
                "Accept" to if (kind == Kind.FEED) RAW else OCTET,
                "X-GitHub-Api-Version" to API_VERSION,
                "User-Agent" to "SpaghettiKartTour-tester",
            )
            http.get(url, headers).use { r ->
                when {
                    r.code == HttpURLConnection.HTTP_OK -> copy(r, maxBytes, sink, progress)
                    r.code in 300..399 && kind == Kind.ASSET -> follow(r.location, url, maxBytes, sink, progress, 1)
                    r.code in 300..399 -> throw UrlRejected("The feed was redirected; not following it.")
                    else -> fail(r, kind)
                }
            }
        }

        /** An asset's download host: HTTPS, never api.github.com, no token, no other headers. */
        private fun follow(location: String?, from: String, maxBytes: Long, sink: OutputStream,
                           progress: (Long) -> Unit, hop: Int) {
            if (location.isNullOrEmpty()) throw UrlRejected("A redirect with nowhere to go.")
            if (hop > MAX_REDIRECTS) throw UrlRejected("Too many redirects.")
            val next = runCatching { URI(from).resolve(location) }.getOrNull()
                ?: throw UrlRejected("A redirect that isn't an address.")
            if (next.scheme != "https" || next.host.isNullOrEmpty() || next.rawUserInfo != null) {
                throw UrlRejected("Refusing a download redirect that isn't plain HTTPS.")
            }
            if (next.host.equals(HOST, ignoreCase = true)) throw UrlRejected("Refusing a redirect back to the API.")
            http.get(next.toString(), mapOf("Accept" to OCTET, "User-Agent" to "SpaghettiKartTour-tester")).use { r ->
                when {
                    r.code == HttpURLConnection.HTTP_OK -> copy(r, maxBytes, sink, progress)
                    r.code in 300..399 -> follow(r.location, next.toString(), maxBytes, sink, progress, hop + 1)
                    else -> throw IOException("The download host answered ${r.code}.")
                }
            }
        }

        private fun fail(r: Response, kind: Kind): Nothing = when {
            r.code == HttpURLConnection.HTTP_UNAUTHORIZED ->
                throw AuthFailure("GitHub didn't accept the tester access token (it may be wrong, expired or revoked).")
            r.code == HttpURLConnection.HTTP_FORBIDDEN && r.rateLimited ->
                throw IOException("GitHub's rate limit was reached; try again later.")
            r.code == HttpURLConnection.HTTP_FORBIDDEN ->
                throw AccessDenied("The token can't read the tester feed's repository (it needs Contents: read on $OWNER/$REPO).")
            r.code == HttpURLConnection.HTTP_NOT_FOUND -> throw AccessDenied(
                if (kind == Kind.FEED) "The tester feed wasn't found, or the token can't see $OWNER/$REPO."
                else "The tester build's download wasn't found, or the token can't see it.")
            else -> throw IOException("GitHub answered ${r.code}.")
        }

        private fun copy(r: Response, maxBytes: Long, sink: OutputStream, progress: (Long) -> Unit) {
            if (r.length > maxBytes) throw IOException("The file is bigger than expected.")
            val input = r.body ?: throw IOException("An empty answer.")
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
    }
}
