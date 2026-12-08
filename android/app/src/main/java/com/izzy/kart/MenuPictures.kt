package com.izzy.kart

import android.graphics.Bitmap
import android.graphics.Rect

/**
 * The menus' picture arithmetic, free of Android classes so PictureMathTest
 * runs it on the JVM: the rotating previews' clock, where the title's cover
 * picture goes, and where a cup symbol's visible pixels are.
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
     * Where the title's cover picture ([srcW] x [srcH]) goes on a [w] x [h]
     * screen. Returns [src] (left, top, right, bottom in the picture) and
     * [dst] (on the screen); where [dst] doesn't reach the top or bottom, the
     * picture's own edge colours are extended (ClassicMenuView).
     *
     * - Wide screens: the picture fills the screen edge to edge, trimmed top
     *   and bottom only, four parts sky to one part road (racers sit on the
     *   road in the lower half, the nearest at the very bottom; the sky can give).
     * - Screens a little taller than the picture: filled, trimmed equally at
     *   the sides, as long as most of its width stays.
     * - Tall screens (a phone held upright): the whole width, never stretched
     *   and no racer cut off at the sides; placed a little above the middle,
     *   with the sky colour carried up and the road colour carried down.
     */
    class Cover(val src: IntArray, val dst: FloatArray)

    /** Least share of the picture's width kept when a taller screen is filled by trimming the sides. */
    const val MIN_WIDTH_KEPT = 0.7f

    fun titleCover(srcW: Int, srcH: Int, w: Int, h: Int, anchorY: Float = 0.8f, middle: Float = 0.42f): Cover {
        if (srcW <= 0 || srcH <= 0 || w <= 0 || h <= 0) return Cover(intArrayOf(0, 0, 0, 0), floatArrayOf(0f, 0f, 0f, 0f))
        val screen = w.toFloat() / h
        val picture = srcW.toFloat() / srcH
        if (screen >= picture) {
            val keepH = (srcW / screen).coerceIn(1f, srcH.toFloat())
            val top = ((srcH - keepH) * anchorY).toInt().coerceIn(0, srcH - 1)
            return Cover(intArrayOf(0, top, srcW, (top + keepH).toInt().coerceAtMost(srcH)), floatArrayOf(0f, 0f, w.toFloat(), h.toFloat()))
        }
        val keepW = srcH * screen
        if (keepW / srcW >= MIN_WIDTH_KEPT) {
            val left = ((srcW - keepW) / 2).toInt()
            return Cover(intArrayOf(left, 0, (left + keepW).toInt(), srcH), floatArrayOf(0f, 0f, w.toFloat(), h.toFloat()))
        }
        val dstH = w / picture
        val top = (h * middle - dstH / 2).coerceIn(0f, h - dstH)
        return Cover(intArrayOf(0, 0, srcW, srcH), floatArrayOf(0f, top, w.toFloat(), top + dstH))
    }

    /** Frame the lead driver's helmet at x=36%, y=31% on the packaged photograph. */
    fun racingPhoto(srcW: Int, srcH: Int, w: Int, h: Int): Cover {
        val scale = maxOf(w.toFloat() / srcW, h.toFloat() / srcH)
        val cropW = (w / scale).toInt().coerceIn(1, srcW)
        val cropH = (h / scale).toInt().coerceIn(1, srcH)
        val left = (srcW * 0.36f - cropW * 0.42f).toInt().coerceIn(0, srcW - cropW)
        val top = (srcH * 0.31f - cropH * 0.30f).toInt().coerceIn(0, srcH - cropH)
        return Cover(intArrayOf(left, top, left + cropW, top + cropH), floatArrayOf(0f, 0f, w.toFloat(), h.toFloat()))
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

/** The menus' picture helpers: the preview clock, and the original cup symbols' visible bounds. */
internal object MenuPictures {
    const val HOLD_MS = PictureMath.HOLD_MS
    const val FADE_MS = PictureMath.FADE_MS

    fun slide(count: Int, elapsed: Long) = PictureMath.slide(count, elapsed)

    // ---- Drawing -------------------------------------------------------------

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
