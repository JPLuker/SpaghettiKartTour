package com.izzy.kart

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Pause, LAP and TIME share one top row, inside the safe area, without overlapping. */
class HudRowTest {
    private data class Screen(val w: Int, val h: Int, val density: Float, val insetLeft: Int, val insetTop: Int)

    private val screens = listOf(
        Screen(1080, 2400, 2.625f, 0, 132),   // Pixel portrait, cutout at the top
        Screen(1280, 2856, 3.5f, 0, 155),
        Screen(720, 1600, 2f, 0, 80),
        Screen(2400, 1080, 2.625f, 132, 0),   // landscape, cutout on the left
        Screen(2856, 1280, 3.5f, 110, 0),
    )

    @Test fun pauseSitsLeftOfLapAndLevelWithTheText() {
        for (s in screens) {
            val m = (10 * s.density).toInt()
            val size = (52 * s.density).toInt()
            val row = HudRow.layout(s.w, s.h, s.insetLeft, s.insetTop, m, size)
            val portrait = s.h > s.w
            val unit = if (portrait) s.w / 320f else s.h / 240f
            // Inside the safe area.
            assertTrue(row.pauseLeft >= s.insetLeft + m)
            assertEquals(s.insetTop + m, row.pauseTop)
            // Clear of LAP's label.
            assertTrue("$s pause overlaps LAP", row.pauseLeft + size <= HudRow.LAP_LEFT * unit)
            // Text centre (rowY + 8 units) on the pause control's centre, to a pixel.
            val y0 = if (portrait) row.safeTop.toFloat() else 0f
            val textCentre = y0 + (row.rowY + HudRow.TEXT_HEIGHT / 2f) * unit
            assertEquals("$s", row.pauseTop + size / 2f, textCentre, 1f)
            // The 16-unit text fits within the pause control's height band.
            assertTrue(HudRow.TEXT_HEIGHT * unit <= size * 1.2f)
        }
    }
}
