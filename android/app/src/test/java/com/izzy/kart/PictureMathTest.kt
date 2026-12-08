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

    /** Joseph's 640x480 title still on a landscape phone: edge to edge, trimmed top and bottom, more from the sky. */
    @Test fun aLandscapeCoverFillsTheScreenAndKeepsTheRoad() {
        val c = PictureMath.titleCover(640, 480, 2400, 1080)
        assertArrayEquals(floatArrayOf(0f, 0f, 2400f, 1080f), c.dst, 0f)
        assertEquals("full width", 0, c.src[0]); assertEquals(640, c.src[2])
        val kept = c.src[3] - c.src[1]
        assertEquals("not stretched", 640.0 / kept, 2400.0 / 1080.0, 0.01)
        val trimmedTop = c.src[1]
        val trimmedBottom = 480 - c.src[3]
        assertTrue("more sky than road trimmed ($trimmedTop / $trimmedBottom)", trimmedTop > trimmedBottom)
        assertTrue("the road and the nearest racers at the bottom stay (${c.src[3]})", c.src[3] >= 440)
    }

    /** Upright phone: the whole width (no racer cut off at the sides), never stretched, a little above the middle. */
    @Test fun aPortraitCoverKeepsEveryRacerAndExtendsTheColours() {
        val c = PictureMath.titleCover(640, 480, 1080, 2400)
        assertArrayEquals(intArrayOf(0, 0, 640, 480), c.src)
        assertEquals(0f, c.dst[0]); assertEquals(1080f, c.dst[2])
        val h = c.dst[3] - c.dst[1]
        assertEquals("not stretched", 1080.0 / h, 640.0 / 480.0, 0.01)
        assertTrue("sky to extend above", c.dst[1] > 0f)
        assertTrue("road to extend below", c.dst[3] < 2400f)
        assertTrue("a little above the middle", (c.dst[1] + c.dst[3]) / 2 < 1200f)
    }

    /** A screen only a little taller than the picture: filled, trimmed at the sides, most of the width kept. */
    @Test fun aSquarishScreenIsFilledFromTheMiddle() {
        val c = PictureMath.titleCover(640, 480, 1000, 900)
        assertArrayEquals(floatArrayOf(0f, 0f, 1000f, 900f), c.dst, 0f)
        assertTrue((c.src[2] - c.src[0]) / 640f >= PictureMath.MIN_WIDTH_KEPT)
        assertEquals("centred", c.src[0].toDouble(), (640 - c.src[2]).toDouble(), 1.0)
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
