package com.izzy.kart

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The drift area's swipe: clearly downward, far enough, at any screen density. */
class DriftSwipeTest {
    @Test fun downwardSwipesDrift() {
        for (density in listOf(2f, 2.625f, 3.5f)) {
            assertTrue(DriftSwipe.isSwipeDown(0f, 28 * density, density))
            assertTrue(DriftSwipe.isSwipeDown(10 * density, 40 * density, density))
        }
    }

    @Test fun shortSidewaysAndUpwardTouchesDoNot() {
        val d = 2.625f
        assertFalse(DriftSwipe.isSwipeDown(0f, 0f, d))            // a tap
        assertFalse(DriftSwipe.isSwipeDown(0f, 22 * d, d))        // too short (a thumb rolling on a press)
        assertFalse(DriftSwipe.isSwipeDown(60 * d, 40 * d, d))    // mostly sideways
        assertFalse(DriftSwipe.isSwipeDown(-80 * d, 30 * d, d))   // a sharp turn
        assertFalse(DriftSwipe.isSwipeDown(0f, -40 * d, d))       // upward
    }
}
