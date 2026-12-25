package com.izzy.kart;

import static org.junit.Assert.*;
import org.junit.Test;

public class TourGestureTest {
    private final TourGesture gesture = new TourGesture();

    /** Drags a finger in steps of 16 ms from (x0, y0) to (x1, y1), returning the end time. */
    private long drag(int id, float x0, float y0, float x1, float y1, long t, int steps) {
        for (int i = 1; i <= steps; i++) {
            float f = i / (float) steps;
            gesture.move(id, x0 + (x1 - x0) * f, y0 + (y1 - y0) * f, t + i * 16L);
        }
        return t + steps * 16L;
    }

    @Test public void gentleSharpAndSustainedDragsOnlySteerAndRecenter() {
        float[] ends = { 0.03f, 0.12f, 0.6f };
        for (int sign = -1; sign <= 1; sign += 2) {
            for (float end : ends) {
                gesture.down(7, 0.5f, 0.5f, 0);
                long t = drag(7, 0.5f, 0.5f, 0.5f + sign * end, 0.5f, 0, 10);
                int expected = TourGesture.stick(sign * end / 0.25f);
                assertEquals(expected, gesture.steer);
                // Holding at the end, then lifting: never an item.
                int item = gesture.up(7, 0.5f + sign * end, 0.5f, t + 400);
                assertEquals(0, gesture.steer);
                assertEquals(TourGesture.NONE, item);
            }
        }
    }

    @Test public void noLiftEverUsesAnItem() {
        // Taps, flicks up and down, after steering or with a second finger:
        // items are on the item box only (ItemGestureTest, ItemBoxTest).
        gesture.down(4, 0.8f, 0.4f, 0);
        long t = drag(4, 0.8f, 0.4f, 0.84f, 0.55f, 0, 6);
        assertEquals(TourGesture.NONE, gesture.up(4, 0.84f, 0.55f, t + 8));
        gesture.down(4, 0.8f, 0.6f, 1000);
        t = drag(4, 0.8f, 0.6f, 0.77f, 0.45f, 1000, 6);
        assertEquals(TourGesture.NONE, gesture.up(4, 0.77f, 0.45f, t + 8));
        gesture.down(12, 1.6f, 0.5f, 2000);
        assertEquals(TourGesture.NONE, gesture.up(12, 1.61f, 0.5f, 2120));
    }

    @Test public void secondFingerNeverStealsOrStopsSteering() {
        gesture.down(9, 0.3f, 0.5f, 0);
        drag(9, 0.3f, 0.5f, 0.6f, 0.5f, 0, 10);
        int steer = gesture.steer;
        assertTrue(steer > 0);
        gesture.down(2, 1.2f, 0.5f, 500);
        drag(2, 1.2f, 0.5f, 0.2f, 0.9f, 500, 5);   // the second finger moves a lot
        assertEquals(steer, gesture.steer);
        assertEquals(TourGesture.NONE, gesture.up(2, 0.2f, 0.9f, 600));
        assertEquals(steer, gesture.steer);
        gesture.move(9, 0.5f, 0.5f, 700);          // the first finger still steers
        assertEquals(TourGesture.stick(0.2f / 0.25f), gesture.steer);
    }

    @Test public void sensitivityChangesOnlyHowFarYouDrag() {
        gesture.sensitivity = 2f;
        gesture.down(1, 0.5f, 0.5f, 0);
        gesture.move(1, 0.5f + 0.125f, 0.5f, 16);
        assertEquals(80, gesture.steer);          // full lock at half the drag
        gesture.move(1, 0.5f + 1f, 0.5f, 32);
        assertEquals(80, gesture.steer);          // never past the original maximum
        gesture.up(1, 1.5f, 0.5f, 48);
        gesture.sensitivity = 0.5f;
        gesture.down(1, 0.5f, 0.5f, 100);
        gesture.move(1, 0.75f, 0.5f, 116);
        assertEquals(TourGesture.stick(0.5f), gesture.steer);
        assertTrue(gesture.steer < 40);            // finer near the middle
    }

    @Test public void stickCurveIsSmoothMonotonicAndReachesFullLock() {
        int prev = 0;
        for (int i = 0; i <= 100; i++) {
            int v = TourGesture.stick(i / 100f);
            assertTrue(v >= prev);
            assertTrue("no jumps", v - prev <= 2);
            prev = v;
        }
        assertEquals(80, TourGesture.stick(1f));
        assertEquals(-80, TourGesture.stick(-1.5f));
        assertEquals(0, TourGesture.stick(0f));
    }

    @Test public void cancelledAndUnownedFingersCannotFireOrSteer() {
        gesture.down(1, 0, 0, 0);
        gesture.down(2, 1, 0, 0);
        gesture.down(3, 1, 0, 0);
        assertEquals(TourGesture.NONE, gesture.up(3, 1, 1, 50));
        gesture.reset();
        gesture.move(1, 1, 0, 60);
        assertEquals(0, gesture.steer);
        assertEquals(TourGesture.NONE, gesture.up(2, 1, 1, 70));
    }

}
