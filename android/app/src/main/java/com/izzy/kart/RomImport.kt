package com.izzy.kart

import java.security.MessageDigest

/**
 * Checks a ROM the player picked and turns it into the canonical big-endian
 * (.z64) bytes the extractor reads. The verified baseline is the USA release;
 * .v64 (16-bit byte-swapped) and .n64 (32-bit little-endian) dumps of that same
 * release are accepted once their byte order is detected from the header and
 * the normalized bytes match the same SHA-1. The picked file itself is never
 * changed. Regional revisions are not accepted yet.
 */
internal object RomImport {
    const val MAX_BYTES = 64 shl 20

    enum class Order(val label: String) { Z64("z64"), V64("v64"), N64("n64") }

    sealed class Result {
        class Ok(val bytes: ByteArray, val order: Order) : Result()
        class Rejected(val message: String) : Result()
    }

    /** Byte order from the first word of the header (0x80371240 in canonical order). */
    fun detect(header: ByteArray): Order? {
        if (header.size < 4) return null
        val b = header.take(4).map { it.toInt() and 0xff }
        return when (b) {
            listOf(0x80, 0x37, 0x12, 0x40) -> Order.Z64
            listOf(0x37, 0x80, 0x40, 0x12) -> Order.V64
            listOf(0x40, 0x12, 0x37, 0x80) -> Order.N64
            else -> null
        }
    }

    /** A copy of [bytes] in canonical big-endian order. */
    fun normalize(bytes: ByteArray, order: Order): ByteArray {
        val out = bytes.copyOf()
        when (order) {
            Order.Z64 -> {}
            Order.V64 -> {
                var i = 0
                while (i + 1 < out.size) {
                    val t = out[i]; out[i] = out[i + 1]; out[i + 1] = t
                    i += 2
                }
            }
            Order.N64 -> {
                var i = 0
                while (i + 3 < out.size) {
                    var t = out[i]; out[i] = out[i + 3]; out[i + 3] = t
                    t = out[i + 1]; out[i + 1] = out[i + 2]; out[i + 2] = t
                    i += 4
                }
            }
        }
        return out
    }

    fun sha1(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-1").digest(bytes).joinToString("") { "%02x".format(it) }

    /** The internal name in the canonical header (0x20..0x33), trimmed. */
    fun internalName(canonical: ByteArray): String =
        if (canonical.size < 0x34) "" else String(canonical, 0x20, 0x14, Charsets.US_ASCII).trim { it <= ' ' }

    fun check(bytes: ByteArray, expectedSha1: String = GameAssets.ROM_SHA1): Result {
        if (bytes.size < 0x1000 || bytes.size % 4 != 0) {
            return Result.Rejected("That file isn't a complete N64 ROM dump.")
        }
        val order = detect(bytes) ?: return Result.Rejected("That file isn't an N64 ROM dump.")
        val canonical = normalize(bytes, order)
        val name = internalName(canonical)
        if (sha1(canonical) != expectedSha1) {
            return Result.Rejected(
                if (name.replace(" ", "").equals("MARIOKART64", ignoreCase = true))
                    "That's Mario Kart 64, but not the supported release. For now only the USA release works " +
                        "(.z64, .v64 or .n64)."
                else "That ROM isn't Mario Kart 64${if (name.isNotEmpty()) " (it says \"$name\")" else ""}."
            )
        }
        return Result.Ok(canonical, order)
    }
}
