package com.izzy.kart

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.ZipFile

/**
 * The game's own menu art, read from the mk64.o2r this device built from the
 * player's ROM. Nothing here is bundled: if the archive or an entry is missing,
 * callers get null and fall back to the game's font or plain shapes.
 *
 * Resources use libultraship's binary layout: a 64-byte header (byte 0 is the
 * header's byte order, bytes 8-11 the resource version), then for textures
 * type, width, height[, flags, two scales], size and the raw N64 pixel data,
 * which is always big-endian.
 */
internal class MenuArt private constructor(private val zip: ZipFile?) {
    private val cache = HashMap<String, Bitmap?>()

    /** A texture by its archive path, e.g. "textures/texture_tkmk00/texture_game_select". */
    fun texture(path: String): Bitmap? = synchronized(cache) {
        cache.getOrPut(path) { runCatching { decode(read(path)) }.getOrNull() }
    }

    /** Mario Raceway's cloud strip, from the user's imported game data only. */
    fun marioRacewayCloud(variant: Int): Bitmap? = synchronized(cache) {
        cache.getOrPut("raceway-cloud:$variant") {
            runCatching { decodeRacewayCloud(read("textures/other_textures/exhaust_5"), variant) }.getOrNull()
        }
    }

    fun tkmk(name: String) = texture("textures/texture_tkmk00/$name")

    private val tintCache = HashMap<String, Bitmap?>()

    /**
     * The menus' backgrounds, as the game draws them: the picture turned to
     * grey and coloured (gSPGrayscale with gBackgroundColor) — pink for Game
     * Select, green for Player Select, blue for Map Select.
     */
    fun tintedBackground(name: String, tint: Int): Bitmap? = synchronized(tintCache) {
        tintCache.getOrPut("$name:$tint") {
            val base = tkmk(name) ?: return@getOrPut null
            val pixels = IntArray(base.width * base.height)
            base.getPixels(pixels, 0, base.width, 0, 0, base.width, base.height)
            for (i in pixels.indices) {
                val p = pixels[i]
                val luma = (Color.red(p) * 299 + Color.green(p) * 587 + Color.blue(p) * 114) / 1000
                pixels[i] = Color.argb(255, luma * Color.red(tint) / 255, luma * Color.green(tint) / 255,
                    luma * Color.blue(tint) / 255)
            }
            Bitmap.createBitmap(pixels, base.width, base.height, Bitmap.Config.ARGB_8888)
        }
    }
    fun selection(name: String) = texture("textures/player_selection/$name")

    /**
     * A kart sprite from the race (CI8, 64x64): its 192-colour body palette
     * plus a 64-colour wheel palette, the way the game loads them into TMEM.
     * Frame 0 is the kart seen from behind, as in a race.
     */
    fun kart(name: String = "mario_kart", frame: Int = 0): Bitmap? = synchronized(cache) {
        val key = "kart:$name:$frame"
        cache.getOrPut(key) {
            runCatching {
                val base = "textures/karts/$name/$name"
                val f = "%03d".format(frame)
                val indices = rawPixels(read("${base}_frame${f}_wheel0")) ?: return@runCatching null
                val body = texture("${base}_palette") ?: return@runCatching null
                val wheel = texture("${base}_${f}_tlut_wheel_0") ?: return@runCatching null
                val colors = IntArray(256)
                body.getPixels(colors, 0, body.width, 0, 0, body.width, body.height)
                wheel.getPixels(colors, 192, wheel.width, 0, 0, wheel.width, wheel.height)
                val (w, h, data) = indices
                Bitmap.createBitmap(IntArray(w * h) { i -> colors[data[i].toInt() and 0xff] }, w, h,
                    Bitmap.Config.ARGB_8888)
            }.getOrNull()
        }
    }

    private fun read(path: String): ByteArray? {
        val entry = zip?.getEntry(path) ?: return null
        return zip.getInputStream(entry).use { it.readBytes() }
    }

    // ---- The game's menu font (print_text_mode_1) -------------------------

    /** Draws text in the game's menu font. Returns the width drawn, in game pixels. */
    fun drawText(canvas: Canvas, text: String, x: Float, y: Float, scale: Float, color: Int, paint: Paint): Float {
        var cursor = 0f
        for (ch in text) {
            val glyph = glyphIndex(ch)
            if (glyph < 0) {
                cursor += 7f
                continue
            }
            val bitmap = glyph(glyph, color)
            if (bitmap != null) {
                val left = x + cursor * scale
                canvas.drawBitmap(bitmap, null, RectF(left, y, left + bitmap.width * scale, y + bitmap.height * scale), paint)
            }
            cursor += GLYPH_WIDTHS[glyph]
        }
        return cursor
    }

    fun textWidth(text: String): Float = text.sumOf { ch ->
        val glyph = glyphIndex(ch)
        (if (glyph < 0) 7 else GLYPH_WIDTHS[glyph]).toInt()
    }.toFloat()

    private val glyphCache = HashMap<Long, Bitmap?>()

    private fun glyph(index: Int, color: Int): Bitmap? = synchronized(glyphCache) {
        glyphCache.getOrPut((index.toLong() shl 32) or (color.toLong() and 0xffffffffL)) {
            val base = texture("textures/texture_data_2/${GLYPH_NAMES[index]}") ?: return@getOrPut null
            tint(base, color)
        }
    }

    private fun glyphIndex(ch: Char): Int = when (ch) {
        in 'a'..'z' -> ch - 'a'
        in 'A'..'Z' -> ch - 'A'
        in '0'..'9' -> 32 + (ch - '0')
        '!' -> 26
        '-' -> 27
        '?' -> 28
        '\'' -> 29
        '.' -> 31
        else -> -1
    }

    companion object {
        /** gGlyphDisplayWidth for the letters, punctuation and digits the touch screens use. */
        private val GLYPH_WIDTHS = floatArrayOf(
            12f, 13f, 11f, 11f, 10f, 11f, 11f, 13f, 7f, 10f, 12f, 10f, 18f, 13f, 12f, 12f, 12f, 12f, 11f, 13f,
            12f, 12f, 18f, 13f, 12f, 12f, 10f, 10f, 10f, 6f, 30f, 6f, 10f, 8f, 11f, 12f, 12f, 13f, 10f, 11f,
            10f, 10f)
        private val GLYPH_NAMES: List<String> = ('A'..'Z').map { "font_letter_$it" } + listOf(
            "font_exclamation_mark", "font_minus", "font_question_mark", "font_apostrophe", "font_empty", "font_dot") +
            listOf("zero", "one", "two", "three", "four", "five", "six", "seven", "eight", "nine").map { "font_number_$it" }

        @Volatile private var shared: MenuArt? = null
        private var sharedFile: File? = null

        fun get(context: Context): MenuArt = synchronized(this) {
            val archive = GameAssets.gameArchive(context)
            val current = shared
            if (current != null && sharedFile == archive && archive.isFile) return current
            val art = MenuArt(runCatching { if (archive.isFile) ZipFile(archive) else null }.getOrNull())
            shared = art
            sharedFile = archive
            art
        }

        /** Width, height and the raw 8-bit data of a palette (CI8) texture resource. */
        fun rawPixels(bytes: ByteArray?): Triple<Int, Int, ByteArray>? {
            if (bytes == null || bytes.size < 64 + 16) return null
            val order = if (bytes[0].toInt() == 1) ByteOrder.BIG_ENDIAN else ByteOrder.LITTLE_ENDIAN
            val version = ByteBuffer.wrap(bytes).order(order).getInt(8)
            val body = ByteBuffer.wrap(bytes, 64, bytes.size - 64).order(order)
            val type = body.int
            val width = body.int
            val height = body.int
            if (version >= 1) {
                body.int
                body.float
                body.float
            }
            val size = body.int
            // 4 is Palette8bpp; anything else isn't a CI8 kart frame.
            if (type != 4 || width <= 0 || height <= 0 || size < width * height) return null
            val start = body.position()
            if (start + width * height > bytes.size) return null
            return Triple(width, height, bytes.copyOfRange(start, start + width * height))
        }

        /** Pixel-art scaling: no filtering, so the original pixels stay crisp. */
        fun crisp() = Paint().apply { isFilterBitmap = false; isAntiAlias = false }

        /**
         * Stock SkyCloud slices this 32x128 IA8 container into four 1024-byte pieces,
         * then the N64 renderer reads each unchanged piece as a 64x32 I4 sprite.
         */
        internal fun decodeRacewayCloud(bytes: ByteArray?, variant: Int): Bitmap? {
            if (bytes == null || bytes.size < 80 || variant !in 0..3) return null
            val order = if (bytes[0].toInt() == 1) ByteOrder.BIG_ENDIAN else ByteOrder.LITTLE_ENDIAN
            val version = ByteBuffer.wrap(bytes).order(order).getInt(8)
            val offset = 64 + if (version >= 1) 28 else 16
            if (bytes.size < offset + 4096) return null
            val meta = ByteBuffer.wrap(bytes).order(order)
            if (meta.getInt(64) != 8 || meta.getInt(68) != 32 || meta.getInt(72) != 128 ||
                meta.getInt(offset - 4) < 4096) return null
            val start = offset + variant * 1024
            val pixels = IntArray(64 * 32) { i ->
                val packed = bytes[start + i / 2].toInt() and 255
                Color.argb((packed shr (if (i % 2 == 0) 4 else 0) and 15) * 17, 255, 255, 255)
            }
            val bitmap = Bitmap.createBitmap(pixels, 64, 32, Bitmap.Config.ARGB_8888)
            var left = 64; var right = 0; var top = 32; var bottom = 0
            for (i in pixels.indices) if (Color.alpha(pixels[i]) != 0) {
                val x = i % 64; val y = i / 64
                left = minOf(left, x); right = maxOf(right, x + 1)
                top = minOf(top, y); bottom = maxOf(bottom, y + 1)
            }
            if (right <= left || bottom <= top) { bitmap.recycle(); return null }
            // Keep a clear texel around the mask where available for filtered scaling.
            left = maxOf(0, left - 1); right = minOf(64, right + 1)
            top = maxOf(0, top - 1); bottom = minOf(32, bottom + 1)
            val cropped = Bitmap.createBitmap(bitmap, left, top, right - left, bottom - top)
            if (cropped !== bitmap) bitmap.recycle()
            return cropped
        }

        fun decode(bytes: ByteArray?): Bitmap? {
            if (bytes == null || bytes.size < 64 + 16) return null
            val order = if (bytes[0].toInt() == 1) ByteOrder.BIG_ENDIAN else ByteOrder.LITTLE_ENDIAN
            val header = ByteBuffer.wrap(bytes).order(order)
            val version = header.getInt(8)
            val body = ByteBuffer.wrap(bytes, 64, bytes.size - 64).order(order)
            val type = body.int
            val width = body.int
            val height = body.int
            if (version >= 1) {
                body.int // flags
                body.float
                body.float
            }
            val size = body.int
            if (width <= 0 || height <= 0 || width > 1024 || height > 1024) return null
            val start = body.position()
            if (start + size > bytes.size) return null
            val pixels = IntArray(width * height)
            val data = ByteBuffer.wrap(bytes, start, size).order(ByteOrder.BIG_ENDIAN)
            fun u8(i: Int) = bytes[start + i].toInt() and 0xff
            when (type) {
                1 -> for (i in pixels.indices) { // RGBA32
                    if (i * 4 + 3 >= size) break
                    pixels[i] = Color.argb(u8(i * 4 + 3), u8(i * 4), u8(i * 4 + 1), u8(i * 4 + 2))
                }
                2 -> for (i in pixels.indices) { // RGBA16 5551
                    if (i * 2 + 1 >= size) break
                    val c = data.getShort(start + i * 2).toInt() and 0xffff
                    val r = (c shr 11 and 31) * 255 / 31
                    val g = (c shr 6 and 31) * 255 / 31
                    val b = (c shr 1 and 31) * 255 / 31
                    pixels[i] = Color.argb(if (c and 1 != 0) 255 else 0, r, g, b)
                }
                5 -> for (i in pixels.indices) { // I4: intensity is also alpha
                    if (i / 2 >= size) break
                    val v = (u8(i / 2) shr (if (i % 2 == 0) 4 else 0) and 15) * 17
                    pixels[i] = Color.argb(v, v, v, v)
                }
                6 -> for (i in pixels.indices) { // I8
                    if (i >= size) break
                    val v = u8(i)
                    pixels[i] = Color.argb(v, v, v, v)
                }
                7 -> for (i in pixels.indices) { // IA4
                    if (i / 2 >= size) break
                    val n = u8(i / 2) shr (if (i % 2 == 0) 4 else 0) and 15
                    val v = (n shr 1) * 255 / 7
                    pixels[i] = Color.argb(if (n and 1 != 0) 255 else 0, v, v, v)
                }
                8 -> for (i in pixels.indices) { // IA8
                    if (i >= size) break
                    val v = (u8(i) shr 4) * 17
                    pixels[i] = Color.argb((u8(i) and 15) * 17, v, v, v)
                }
                9 -> for (i in pixels.indices) { // IA16
                    if (i * 2 + 1 >= size) break
                    pixels[i] = Color.argb(u8(i * 2 + 1), u8(i * 2), u8(i * 2), u8(i * 2))
                }
                else -> return null // palette textures need their TLUT; the menus don't use them
            }
            return Bitmap.createBitmap(pixels, width, height, Bitmap.Config.ARGB_8888)
        }

        /** The game colours its i4 font with a primitive colour: texel × colour, texel as alpha. */
        fun tint(base: Bitmap, color: Int): Bitmap {
            val pixels = IntArray(base.width * base.height)
            base.getPixels(pixels, 0, base.width, 0, 0, base.width, base.height)
            for (i in pixels.indices) {
                val p = pixels[i]
                val v = Color.red(p)
                pixels[i] = Color.argb(Color.alpha(p), Color.red(color) * v / 255, Color.green(color) * v / 255,
                    Color.blue(color) * v / 255)
            }
            return Bitmap.createBitmap(pixels, base.width, base.height, Bitmap.Config.ARGB_8888)
        }

        /** Draws [bitmap] to fill [dst] without distortion, cropping the overflow (backgrounds). */
        fun drawCover(canvas: Canvas, bitmap: Bitmap, dst: Rect, paint: Paint) {
            val scale = maxOf(dst.width().toFloat() / bitmap.width, dst.height().toFloat() / bitmap.height)
            val w = (dst.width() / scale).toInt().coerceAtMost(bitmap.width)
            val h = (dst.height() / scale).toInt().coerceAtMost(bitmap.height)
            val left = (bitmap.width - w) / 2
            val top = (bitmap.height - h) / 2
            canvas.drawBitmap(bitmap, Rect(left, top, left + w, top + h), dst, paint)
        }

        /**
         * Fills [dst] from [bitmap] without distortion, like [drawCover], but
         * from a window that ends at [bottom] (a fraction of the bitmap's height)
         * and is as large as possible: the title uses it to leave the player's
         * own kart, low in a starting-grid capture, out of frame and keep the
         * scale near 1:1. The window is centred horizontally.
         */
        fun drawCrop(canvas: Canvas, bitmap: Bitmap, dst: Rect, bottom: Float, paint: Paint) {
            val aspect = dst.width().toFloat() / dst.height()
            val maxH = (bitmap.height * bottom.coerceIn(0.3f, 1f)).toInt()
            var w = bitmap.width
            var h = (w / aspect).toInt()
            if (h > maxH) {
                h = maxH
                w = (h * aspect).toInt().coerceAtMost(bitmap.width)
            }
            val left = (bitmap.width - w) / 2
            val top = maxH - h
            canvas.drawBitmap(bitmap, Rect(left, top, left + w, top + h), dst, paint)
        }

        /** Draws [bitmap] whole inside [dst], centred, without distortion (icons). */
        fun drawContain(canvas: Canvas, bitmap: Bitmap, dst: RectF, paint: Paint) {
            val scale = minOf(dst.width() / bitmap.width, dst.height() / bitmap.height)
            val w = bitmap.width * scale
            val h = bitmap.height * scale
            canvas.drawBitmap(bitmap, null, RectF(dst.centerX() - w / 2, dst.centerY() - h / 2,
                dst.centerX() + w / 2, dst.centerY() + h / 2), paint)
        }
    }
}
