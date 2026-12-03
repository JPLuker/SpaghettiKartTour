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
                if (end >= TourGesture.TAP_SLOP) assertEquals(TourGesture.NONE, item);
            }
        }
    }

    @Test public void sharpSteeringFlicksSidewaysNeverUseAnItem() {
        // A fast, hard swipe left or right (even with some vertical wobble) is steering.
        for (int sign = -1; sign <= 1; sign += 2) {
            gesture.down(3, 0.9f, 0.5f, 0);
            long t = drag(3, 0.9f, 0.5f, 0.9f + sign * 0.5f, 0.56f, 0, 6);
            assertEquals(TourGesture.NONE, gesture.up(3, 0.9f + sign * 0.5f, 0.56f, t + 8));
        }
    }

    @Test public void backwardFlickWithSidewaysDriftThrowsBehind() {
        // A natural thumb flick down drifts sideways a bit and is quick.
        gesture.down(4, 0.8f, 0.4f, 0);
        long t = drag(4, 0.8f, 0.4f, 0.84f, 0.55f, 0, 6);
        assertEquals(-1, gesture.up(4, 0.84f, 0.55f, t + 8));
        // And forward.
        gesture.down(4, 0.8f, 0.6f, 1000);
        t = drag(4, 0.8f, 0.6f, 0.77f, 0.45f, 1000, 6);
        assertEquals(1, gesture.up(4, 0.77f, 0.45f, t + 8));
    }

    @Test public void steeringFingerCanFlickBackAfterTurning() {
        gesture.down(5, 0.5f, 0.5f, 0);
        long t = drag(5, 0.5f, 0.5f, 0.8f, 0.5f, 0, 20);  // steer right
        assertEquals(80, gesture.steer);
        t = drag(5, 0.8f, 0.5f, 0.82f, 0.62f, t + 200, 5); // then flick down
        assertEquals(-1, gesture.up(5, 0.82f, 0.62f, t + 8));
    }

    @Test public void secondFingerFlicksBackWhileFirstSteers() {
        gesture.down(9, 0.3f, 0.5f, 0);
        drag(9, 0.3f, 0.5f, 0.6f, 0.5f, 0, 10);
        for (int direction = -1; direction <= 1; direction++) {
            gesture.down(2, 1.2f, 0.5f, 500);
            long t = 500;
            if (direction != 0) t = drag(2, 1.2f, 0.5f, 1.21f, 0.5f - direction * 0.15f, 500, 5);
            float endY = direction == 0 ? 0.5f : 0.5f - direction * 0.15f;
            assertEquals(direction, gesture.up(2, direction == 0 ? 1.2f : 1.21f, endY, t + 40));
            assertTrue(gesture.steer > 0);
        }
    }

    @Test public void slowVerticalDragAndLongPressDoNothing() {
        gesture.down(6, 0.5f, 0.3f, 0);
        long t = drag(6, 0.5f, 0.3f, 0.5f, 0.6f, 0, 60);  // a second of slow sliding
        assertEquals(TourGesture.NONE, gesture.up(6, 0.5f, 0.6f, t + 300));
        gesture.down(6, 0.5f, 0.3f, 5000);
        assertEquals(TourGesture.NONE, gesture.up(6, 0.5f, 0.3f, 5800));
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

    @Test public void quickTapUsesTheItemNeutrally() {
        gesture.down(12, 1.6f, 0.5f, 0);
        assertEquals(0, gesture.up(12, 1.61f, 0.5f, 120));
    }
}
