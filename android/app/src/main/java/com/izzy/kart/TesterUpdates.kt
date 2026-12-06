package com.izzy.kart

import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.security.KeyFactory
import java.security.MessageDigest
import java.security.PublicKey
import java.security.Signature
import java.security.interfaces.ECPublicKey
import java.security.spec.X509EncodedKeySpec

/**
 * Tester updates: Settings > Check for updates (opt-in; nothing is checked
 * unless asked). Only for builds handed to testers, never the public alpha:
 * the feed is its own channel ("tester") and is only set at build time.
 *
 * Trust. The APKs are signed with the repository's public debug key, which
 * anyone can use, so an APK's signature proves nothing about who made it. The
 * trust anchor is a separate feed-signing key (ECDSA P-256) whose private half
 * never enters the repository; only its public half is built into the app
 * (BuildConfig.TESTER_FEED_KEY). A build without a feed URL or key refuses to
 * check at all (fail closed). An update is offered only if:
 *  - the feed's manifest carries a valid signature by that key;
 *  - it is for this package and channel, its APK URL is HTTPS, and its
 *    version is newer than the one installed (an older one is refused);
 * and installed only if the downloaded APK
 *  - has the SHA-256 the signed manifest names (any change to the file fails);
 *  - really is this package, at exactly the manifest's version, newer than
 *    the installed one;
 *  - is signed by the certificate the manifest names, which is the installed
 *    app's own or one it rotated to (Android refuses anything else anyway).
 * Android then asks the tester to confirm the install (PackageInstaller).
 *
 * Feed format (docs/TESTER_UPDATES.md):
 *   {"manifest": "<manifest JSON as a string>", "signature": "<hex DER ECDSA SHA-256 over its UTF-8 bytes>"}
 * The manifest: schema 1, channel, packageName, versionCode, versionName,
 * gitSha, apkUrl, apkSize, apkSha256, signerSha256, optional signerLineage
 * (hex digests of earlier signing certificates) and notes.
 */
internal object TesterUpdates {
    const val SCHEMA = 1
    const val MAX_FEED_BYTES = 64L * 1024
    const val MAX_APK_BYTES = 1L shl 30

    data class Config(val feedUrl: String, val publicKeyHex: String, val channel: String)

    fun buildConfig() = Config(BuildConfig.TESTER_FEED_URL, BuildConfig.TESTER_FEED_KEY, BuildConfig.TESTER_CHANNEL)

    data class Manifest(
        val channel: String,
        val packageName: String,
        val versionCode: Long,
        val versionName: String,
        val gitSha: String,
        val apkUrl: String,
        val apkSize: Long,
        val apkSha256: String,
        val signerSha256: String,
        val signerLineage: List<String>,
        val notes: String,
    )

    /** What is installed now: this app. Signers as SHA-256 hex of the certificates. */
    data class Installed(val packageName: String, val versionCode: Long, val signer: String)

    /** What an APK file says about itself (ApkInspector). [pastSigners]: its proof of rotation. */
    data class ApkFacts(val packageName: String, val versionCode: Long, val signers: Set<String>,
                        val pastSigners: Set<String>)

    sealed class Check {
        /** Updates aren't set up in this build (no feed or no key): nothing was fetched. */
        data class NotConfigured(val why: String) : Check()
        data class Offline(val why: String) : Check()
        /** The feed was reached but can't be trusted or used. */
        data class Refused(val why: String) : Check()
        data class UpToDate(val installed: Long) : Check()
        data class Available(val manifest: Manifest) : Check()
    }

    /** Fetches [url] into [sink], at most [maxBytes]; IOException when it can't. */
    fun interface Transport {
        fun fetch(url: String, maxBytes: Long, sink: OutputStream, progress: (Long) -> Unit)
    }

    class Refusal(message: String) : Exception(message)

    // ---- Configuration --------------------------------------------------------------

    /** The pinned feed key, or why there is none. */
    fun feedKey(config: Config): Pair<PublicKey?, String?> {
        if (config.feedUrl.isBlank()) return null to "This build has no tester update feed."
        if (!isHttps(config.feedUrl)) return null to "This build's update feed isn't HTTPS."
        if (config.publicKeyHex.isBlank()) return null to "This build has no key to check updates with."
        val key = runCatching {
            KeyFactory.getInstance("EC").generatePublic(X509EncodedKeySpec(hex(config.publicKeyHex)))
        }.getOrNull() as? ECPublicKey ?: return null to "This build's update key can't be read."
        if (key.params.curve.field.fieldSize != 256) return null to "This build's update key isn't P-256."
        return key to null
    }

    fun isHttps(url: String) = url.startsWith("https://", ignoreCase = true) && url.length > "https://".length

    // ---- The feed ---------------------------------------------------------------------

    /** Checks the feed: fetched, signature, then the manifest against what's installed. */
    fun check(config: Config, installed: Installed, transport: Transport): Check {
        val (key, why) = feedKey(config)
        if (key == null) return Check.NotConfigured(why ?: "Tester updates aren't set up.")
        val bytes = try {
            val out = java.io.ByteArrayOutputStream()
            transport.fetch(config.feedUrl, MAX_FEED_BYTES, out) {}
            out.toByteArray()
        } catch (e: IOException) {
            return Check.Offline(e.message ?: "The update feed couldn't be reached.")
        }
        return try {
            val manifest = parseManifest(verifyEnvelope(bytes, key))
            decide(config, installed, manifest)
        } catch (e: Refusal) {
            Check.Refused(e.message ?: "The update feed can't be used.")
        }
    }

    /** The manifest text, if the envelope's signature is the pinned key's; else Refusal. */
    fun verifyEnvelope(bytes: ByteArray, key: PublicKey): String {
        val envelope = runCatching { JSONObject(String(bytes, Charsets.UTF_8)) }.getOrNull()
            ?: throw Refusal("The update feed isn't readable.")
        val manifest = envelope.optString("manifest", "")
        val signature = runCatching { hex(envelope.optString("signature", "")) }.getOrNull()
        if (manifest.isEmpty() || signature == null || signature.isEmpty()) throw Refusal("The update feed isn't signed.")
        val ok = runCatching {
            Signature.getInstance("SHA256withECDSA").run {
                initVerify(key)
                update(manifest.toByteArray(Charsets.UTF_8))
                verify(signature)
            }
        }.getOrDefault(false)
        if (!ok) throw Refusal("The update feed's signature doesn't match this build's key.")
        return manifest
    }

    fun parseManifest(text: String): Manifest {
        val m = runCatching { JSONObject(text) }.getOrNull() ?: throw Refusal("The update manifest isn't readable.")
        if (m.optInt("schema", -1) != SCHEMA) throw Refusal("The update manifest is a format this build doesn't know.")
        fun str(name: String) = m.optString(name, "").trim()
        val lineage = m.optJSONArray("signerLineage")
        return Manifest(
            channel = str("channel"),
            packageName = str("packageName"),
            versionCode = m.optLong("versionCode", -1),
            versionName = str("versionName"),
            gitSha = str("gitSha"),
            apkUrl = str("apkUrl"),
            apkSize = m.optLong("apkSize", -1),
            apkSha256 = str("apkSha256").lowercase(),
            signerSha256 = str("signerSha256").lowercase().replace(":", ""),
            signerLineage = (0 until (lineage?.length() ?: 0)).map { lineage!!.optString(it).lowercase().replace(":", "") },
            notes = str("notes"),
        )
    }

    private val SHA256_HEX = Regex("^[0-9a-f]{64}$")

    /** A signed manifest against this build and what's installed. */
    fun decide(config: Config, installed: Installed, m: Manifest): Check {
        if (m.channel != config.channel) return Check.Refused("The feed is for the \"${m.channel}\" channel, not \"${config.channel}\".")
        if (m.packageName != installed.packageName) return Check.Refused("The feed is for another app (${m.packageName}).")
        if (!isHttps(m.apkUrl)) return Check.Refused("The update's download isn't HTTPS.")
        if (!SHA256_HEX.matches(m.apkSha256)) return Check.Refused("The update has no valid checksum.")
        if (!SHA256_HEX.matches(m.signerSha256)) return Check.Refused("The update doesn't name its signer.")
        if (m.apkSize <= 0 || m.apkSize > MAX_APK_BYTES) return Check.Refused("The update's size isn't valid.")
        if (m.versionCode <= 0) return Check.Refused("The update has no valid version.")
        if (m.signerSha256 != installed.signer && installed.signer !in m.signerLineage) {
            return Check.Refused("The update is signed by a different key than this app; Android wouldn't install it.")
        }
        return when {
            m.versionCode < installed.versionCode -> Check.Refused(
                "The feed offers an older build (${m.versionCode}) than this one (${installed.versionCode}); not downgrading.")
            m.versionCode == installed.versionCode -> Check.UpToDate(installed.versionCode)
            else -> Check.Available(m)
        }
    }

    // ---- The download ---------------------------------------------------------------

    /**
     * Downloads the manifest's APK to [target] and returns its SHA-256 (hex).
     * Never more bytes than the manifest says; a partial file is removed.
     */
    fun download(m: Manifest, target: File, transport: Transport, progress: (Long) -> Unit): String {
        if (!isHttps(m.apkUrl)) throw Refusal("The update's download isn't HTTPS.")
        target.parentFile?.mkdirs()
        val digest = MessageDigest.getInstance("SHA-256")
        try {
            FileOutputStream(target).use { file ->
                val sink = java.security.DigestOutputStream(file, digest)
                transport.fetch(m.apkUrl, m.apkSize, sink, progress)
                sink.flush()
                file.fd.sync()
            }
        } catch (e: IOException) {
            target.delete()
            throw e
        }
        if (target.length() != m.apkSize) {
            target.delete()
            throw Refusal("The download is a different size than the feed says.")
        }
        return toHex(digest.digest())
    }

    /** Why the downloaded APK must not be installed, or null if it may be. */
    fun checkApk(m: Manifest, installed: Installed, sha256: String, facts: ApkFacts?): String? = when {
        sha256.lowercase() != m.apkSha256 -> "The download doesn't match the feed's checksum."
        facts == null -> "The download isn't an Android app."
        facts.packageName != installed.packageName -> "The download is another app (${facts.packageName})."
        facts.versionCode != m.versionCode -> "The download's version (${facts.versionCode}) isn't the feed's (${m.versionCode})."
        facts.versionCode <= installed.versionCode -> "The download isn't newer than this build; not downgrading."
        m.signerSha256 !in facts.signers -> "The download isn't signed by the key the feed names."
        installed.signer !in facts.signers && installed.signer !in facts.pastSigners ->
            "The download is signed by a different key than this app; Android wouldn't install it."
        else -> null
    }

    fun sha256(input: InputStream): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(1 shl 16)
        while (true) {
            val read = input.read(buffer)
            if (read < 0) break
            digest.update(buffer, 0, read)
        }
        return toHex(digest.digest())
    }

    fun hex(text: String): ByteArray {
        val clean = text.trim().replace(":", "")
        require(clean.length % 2 == 0 && clean.all { it in "0123456789abcdefABCDEF" }) { "not hex" }
        return ByteArray(clean.length / 2) { clean.substring(it * 2, it * 2 + 2).toInt(16).toByte() }
    }

    fun toHex(bytes: ByteArray): String = bytes.joinToString("") { "%02x".format(it.toInt() and 0xff) }
}
