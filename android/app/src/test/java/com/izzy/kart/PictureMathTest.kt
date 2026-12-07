package com.izzy.kart

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PictureMathTest {
    @Test fun previewsHoldTwoToThreeSecondsEach() {
        assertTrue("hold ${PictureMath.HOLD_MS} ms", PictureMath.HOLD_MS in 2000L..3000L)
        assertTrue(PictureMath.FADE_MS in 1L until PictureMath.HOLD_MS / 2)
        val hold = PictureMath.HOLD_MS
        assertEquals(0, PictureMath.slide(4, 0).index)
        assertEquals(0, PictureMath.slide(4, hold - PictureMath.FADE_MS - 1).index)
        assertEquals(0f, PictureMath.slide(4, hold - PictureMath.FADE_MS - 1).fade)
        assertEquals(1, PictureMath.slide(4, hold).index)
        assertEquals(3, PictureMath.slide(4, hold * 3).index)
        assertEquals("wraps to the first", 0, PictureMath.slide(4, hold * 4).index)
        // Fading into the next one over the last FADE_MS.
        val fading = PictureMath.slide(4, hold - PictureMath.FADE_MS / 2)
        assertEquals(0, fading.index)
        assertEquals(1, fading.next)
        assertEquals(0.5f, fading.fade, 0.01f)
        assertEquals("redraws smoothly while fading", 33L, fading.delay)
        // Asleep until the fade starts.
        assertEquals(hold - PictureMath.FADE_MS, PictureMath.slide(4, 0).delay)
    }

    @Test fun oneOrNoSlideNeverRedraws() {
        for (count in listOf(0, 1)) {
            val s = PictureMath.slide(count, 123_456)
            assertEquals(0, s.index)
            assertEquals(0f, s.fade)
            assertEquals(-1L, s.delay)
        }
    }

    @Test fun aStillFillsItsCardFromTheMiddleWithoutStretching() {
        // A 20:9 phone capture in a 16:9 card: trimmed equally left and right, full height.
        assertArrayEquals(intArrayOf(240, 0, 2160, 1080), PictureMath.cover(2400, 1080, 1600, 900))
        // Same shape: the whole picture.
        assertArrayEquals(intArrayOf(0, 0, 1920, 1080), PictureMath.cover(1920, 1080, 800, 450))
        // A tall capture (the art pass couldn't draw off screen): the middle band.
        val tall = PictureMath.cover(1080, 2400, 1600, 900)
        assertEquals(0, tall[0]); assertEquals(1080, tall[2])
        assertEquals("centred (to the pixel)", (2400 - tall[3]).toDouble(), tall[1].toDouble(), 1.0)
        assertEquals(1080.0 / (tall[3] - tall[1]), 16.0 / 9.0, 0.01)
        // Degenerate sizes don't throw.
        assertArrayEquals(intArrayOf(0, 0, 0, 0), PictureMath.cover(0, 0, 10, 10))
    }

    /** A 65x40 tile, transparent except for [art] (left, top, right, bottom). */
    private fun tile(vararg art: IntArray): IntArray {
        val px = IntArray(65 * 40)
        for (a in art) for (y in a[1] until a[3]) for (x in a[0] until a[2]) px[y * 65 + x] = 0xff3366cc.toInt()
        return px
    }

    @Test fun visibleBoundsIgnoreUnevenTransparentPadding() {
        // The crop box the menus take: 36..64% across, 10..50% down.
        val crop = intArrayOf(65 * 36 / 100, 40 * 10 / 100, 65 * 64 / 100, 40 * 50 / 100)
        val art = intArrayOf(24, 5, 33, 17) // hugs the left of the box
        val found = PictureMath.opaqueBounds(tile(art), 65, crop[0], crop[1], crop[2], crop[3])
        assertArrayEquals(art, found)
        // Pixels outside the box (the stock label, the bezel) don't count.
        val withLabel = tile(art, intArrayOf(5, 25, 60, 38))
        assertArrayEquals(art, PictureMath.opaqueBounds(withLabel, 65, crop[0], crop[1], crop[2], crop[3]))
        // Faint edge pixels below the threshold are padding too.
        val faint = tile(art).also { it[10 * 65 + 39] = 0x40ffffff }
        assertArrayEquals(art, PictureMath.opaqueBounds(faint, 65, crop[0], crop[1], crop[2], crop[3]))
        // Nothing visible: null (the caller keeps the box).
        assertNull(PictureMath.opaqueBounds(IntArray(65 * 40), 65, crop[0], crop[1], crop[2], crop[3]))
    }
}
