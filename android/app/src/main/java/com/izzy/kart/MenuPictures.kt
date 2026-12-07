package com.izzy.kart

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF

/**
 * The menus' picture arithmetic, free of Android classes so PictureMathTest
 * runs it on the JVM: the rotating previews' clock, how a still fills a card,
 * and where a cup symbol's visible pixels are.
 */
internal object PictureMath {
    /** Each course still stays up this long in a rotating preview (title, cup picker). */
    const val HOLD_MS = 2500L
    /** ...and the next one fades in over the last part of it. */
    const val FADE_MS = 300L

    /** Which slide of [count] is up after [elapsed] ms, how far the next has faded in, and when to draw again. */
    class Slide(val index: Int, val next: Int, val fade: Float, val delay: Long)

    fun slide(count: Int, elapsed: Long, hold: Long = HOLD_MS, fadeMs: Long = FADE_MS): Slide {
        if (count <= 1) return Slide(0, 0, 0f, -1)
        val e = elapsed.coerceAtLeast(0L)
        val index = ((e / hold) % count).toInt()
        val into = e % hold
        return if (into >= hold - fadeMs) {
            Slide(index, (index + 1) % count, ((into - (hold - fadeMs)).toFloat() / fadeMs).coerceIn(0f, 1f), 33)
        } else {
            Slide(index, index, 0f, (hold - fadeMs - into).coerceAtLeast(16))
        }
    }

    /**
     * The part of a [srcW] x [srcH] picture that fills a [dstW] x [dstH] card
     * without stretching: the whole picture where the shapes match, otherwise
     * the middle of it (the showcase camera puts the course's subject in the
     * middle of the frame). Left, top, right, bottom.
     */
    fun cover(srcW: Int, srcH: Int, dstW: Int, dstH: Int): IntArray {
        if (srcW <= 0 || srcH <= 0 || dstW <= 0 || dstH <= 0) return intArrayOf(0, 0, srcW.coerceAtLeast(0), srcH.coerceAtLeast(0))
        // Compare srcW/srcH with dstW/dstH without rounding.
        return if (srcW.toLong() * dstH > srcH.toLong() * dstW) {
            val w = (srcH.toLong() * dstW / dstH).toInt().coerceIn(1, srcW)
            val left = (srcW - w) / 2
            intArrayOf(left, 0, left + w, srcH)
        } else {
            val h = (srcW.toLong() * dstH / dstW).toInt().coerceIn(1, srcH)
            val top = (srcH - h) / 2
            intArrayOf(0, top, srcW, top + h)
        }
    }

    /**
     * The visible part of a symbol: the bounds of the pixels in
     * [left]..[right] x [top]..[bottom] (exclusive ends) of an ARGB [pixels]
     * image [width] wide whose alpha is at least [minAlpha]. Null when none
     * are. The cup tiles carry uneven transparent padding, so centring the
     * crop box itself leaves the cups off centre; centring these bounds doesn't.
     */
    fun opaqueBounds(pixels: IntArray, width: Int, left: Int, top: Int, right: Int, bottom: Int,
                     minAlpha: Int = 128): IntArray? {
        var l = Int.MAX_VALUE
        var t = Int.MAX_VALUE
        var r = Int.MIN_VALUE
        var b = Int.MIN_VALUE
        for (y in top until bottom) {
            for (x in left until right) {
                val i = y * width + x
                if (i < 0 || i >= pixels.size) continue
                if ((pixels[i] ushr 24) >= minAlpha) {
                    if (x < l) l = x
                    if (x > r) r = x
                    if (y < t) t = y
                    if (y > b) b = y
                }
            }
        }
        return if (r < l || b < t) null else intArrayOf(l, t, r + 1, b + 1)
    }
}

/** The menus' pictures: course stills in their cards, and the original cup symbols' visible bounds. */
internal object MenuPictures {
    const val HOLD_MS = PictureMath.HOLD_MS
    const val FADE_MS = PictureMath.FADE_MS

    fun slide(count: Int, elapsed: Long) = PictureMath.slide(count, elapsed)

    // ---- Drawing -------------------------------------------------------------

    private val filtered = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG)

    /**
     * Draws [still] filling [dst] (the middle of it where the shapes differ,
     * see PictureMath.cover), filtered, [alpha] 0..255. Stills are stored about
     * a card's size (SceneStore.MAX_WIDTH), so this is never more than a slight
     * scale either way and stays sharp.
     */
    fun drawStill(canvas: Canvas, still: Bitmap, dst: RectF, alpha: Int = 255) {
        if (dst.width() < 2f || dst.height() < 2f) return
        val c = PictureMath.cover(still.width, still.height, Math.round(dst.width()), Math.round(dst.height()))
        filtered.alpha = alpha.coerceIn(0, 255)
        canvas.drawBitmap(still, Rect(c[0], c[1], c[2], c[3]), dst, filtered)
        filtered.alpha = 255
    }

    private val bounds = HashMap<Bitmap, Rect>()

    /** The visible bounds of [tile] inside [crop] (see PictureMath.opaqueBounds); [crop] itself if all of it is clear. */
    fun visible(tile: Bitmap, crop: Rect): Rect = synchronized(bounds) {
        bounds.getOrPut(tile) {
            val pixels = IntArray(tile.width * tile.height)
            tile.getPixels(pixels, 0, tile.width, 0, 0, tile.width, tile.height)
            PictureMath.opaqueBounds(pixels, tile.width, crop.left, crop.top, crop.right, crop.bottom)
                ?.let { Rect(it[0], it[1], it[2], it[3]) } ?: Rect(crop)
        }
    }
}
