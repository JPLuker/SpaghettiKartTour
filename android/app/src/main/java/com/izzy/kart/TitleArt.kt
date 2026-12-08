package com.izzy.kart

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream

/**
 * The title's cover picture, if the player chose one (Settings › Display ›
 * Title picture): a still from their own phone, copied into the app's private
 * files. It never leaves the phone and is never part of the APK or the
 * source. Without one, the title uses the bundled cover scene if the APK has
 * one ([BUNDLED], with its provenance beside it in [PROVENANCE]; CI refuses
 * one without), else the project's own branded cover (ClassicMenuView), so a
 * fresh install shows the same thing offline.
 *
 * The bundled slot is empty today: no project-owned or redistribution-cleared,
 * non-AI race scene exists yet (docs/ASSETS.md, "Title cover"). Dropping one in
 * with its provenance file is all it takes; no code changes.
 *
 * Nothing is fetched and nothing is captured: the only way in is the
 * player's own pick from Android's file chooser.
 */
internal object TitleArt {
    /** Pictures larger than this many bytes aren't taken (a still, not a video). */
    const val MAX_BYTES = 24L * 1024 * 1024
    /** Kept at most this wide or tall: the cover is the screen's size at most. */
    const val MAX_SIDE = 2400

    private const val DIR = "title"
    private const val NAME = "cover.png"

    fun file(context: Context) = File(File(context.filesDir, DIR), NAME)

    /** The cleared cover scene shipped in the APK, if any (assets). */
    const val BUNDLED = "title/cover.webp"
    /** Where it came from: author, source, licence, and that it isn't AI-made (required beside [BUNDLED]). */
    const val PROVENANCE = "title/PROVENANCE.md"

    @Volatile private var bundled: Bitmap? = null
    @Volatile private var bundledChecked = false

    /** The bundled cover scene, or null when the APK has none (or no provenance for it). */
    fun bundled(context: Context): Bitmap? {
        if (bundledChecked) return bundled
        val assets = context.assets
        fun has(name: String) = runCatching { assets.open(name).close(); true }.getOrDefault(false)
        bundled = if (has(BUNDLED) && has(PROVENANCE))
            runCatching { assets.open(BUNDLED).use { BitmapFactory.decodeStream(it) } }.getOrNull() else null
        bundledChecked = true
        return bundled
    }

    /** What the title shows: the player's own picture, else the bundled scene, else null (the branded cover). */
    fun cover(context: Context): Bitmap? = load(context) ?: bundled(context)

    @Volatile private var cached: Pair<Long, Bitmap>? = null

    /** The chosen picture, or null for the branded default. Decoded once per file change. */
    fun load(context: Context): Bitmap? {
        val f = file(context)
        if (!f.isFile) {
            cached = null
            return null
        }
        val stamp = f.lastModified() xor f.length()
        cached?.let { (at, bitmap) -> if (at == stamp) return bitmap }
        val bitmap = runCatching { BitmapFactory.decodeFile(f.path) }.getOrNull() ?: return null
        cached = stamp to bitmap
        return bitmap
    }

    /**
     * Takes the picture in [input]; false (and the old choice kept) if it isn't
     * a readable image or is too large. Runs off the UI thread.
     */
    fun save(context: Context, input: InputStream): Boolean = runCatching {
        val bytes = input.use { stream ->
            val out = java.io.ByteArrayOutputStream()
            val chunk = ByteArray(1 shl 16)
            var total = 0L
            while (true) {
                val n = stream.read(chunk)
                if (n < 0) break
                total += n
                if (total > MAX_BYTES) return@runCatching false
                out.write(chunk, 0, n)
            }
            out.toByteArray()
        }
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatching false
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= MAX_SIDE) sample *= 2
        val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size,
            BitmapFactory.Options().apply { inSampleSize = sample }) ?: return@runCatching false
        val longest = maxOf(decoded.width, decoded.height)
        val picture = if (longest <= MAX_SIDE) decoded else Bitmap.createScaledBitmap(decoded,
            decoded.width * MAX_SIDE / longest, decoded.height * MAX_SIDE / longest, true)
        val target = file(context)
        target.parentFile?.mkdirs()
        val part = File(target.path + ".part")
        FileOutputStream(part).use { picture.compress(Bitmap.CompressFormat.PNG, 100, it) }
        check(part.renameTo(target))
        cached = null
        true
    }.getOrDefault(false)

    /** Back to the default cover (the chosen picture's copy is removed; nothing else is touched). */
    fun clear(context: Context) {
        file(context).delete()
        cached = null
    }
}
