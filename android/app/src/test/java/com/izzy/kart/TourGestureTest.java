package com.izzy.kart;

import static org.junit.Assert.*;
import org.junit.Test;

public class TourGestureTest {
    private final TourGesture gesture = new TourGesture();

    @Test public void gentleSharpAndSustainedDragsOnlySteerAndRecenter() {
        // Gentle, sharp and held-at-full-lock drags in both directions: the
        // gesture reports a steering value and nothing else, and lifting the
        // finger after turning never fires an item.
        float[][] drags = { { 0.03f }, { 0.12f }, { 0.6f, 0.6f, 0.6f, 0.6f } };
        for (int sign = -1; sign <= 1; sign += 2) {
            for (float[] path : drags) {
                gesture.down(7, 0.5f, 0.5f);
                for (float step : path) gesture.move(7, 0.5f + sign * step);
                int expected = Math.round(Math.min(1f, path[path.length - 1] / 0.25f) * 80) * sign;
                assertEquals(expected, gesture.steer);
                int item = gesture.up(7, 0.5f);
                assertEquals(0, gesture.steer);
                if (path[path.length - 1] >= 0.04f) assertEquals(TourGesture.NONE, item);
            }
        }
        gesture.down(7, 0.3f, 0);
        gesture.move(7, -1f);
        assertEquals(-80, gesture.steer);
        gesture.move(7, 1f);
        assertEquals(80, gesture.steer);
        assertEquals(TourGesture.NONE, gesture.up(7, 0));
    }

    @Test public void tapAndDirectionalSwipesLeaveSteeringFingerInControl() {
        gesture.down(9, 0, 0);
        gesture.move(9, 0.5f);
        for (int direction = -1; direction <= 1; direction++) {
            gesture.down(2, 1, 0.5f);
            gesture.move(2, 0);
            assertEquals(direction, gesture.up(2, 0.5f - direction * 0.2f));
            assertEquals(80, gesture.steer);
        }
    }

    @Test public void cancelledAndUnownedFingersCannotFireOrSteer() {
        gesture.down(1, 0, 0);
        gesture.down(2, 1, 0);
        gesture.down(3, 1, 0);
        assertEquals(TourGesture.NONE, gesture.up(3, 1));
        gesture.reset();
        gesture.move(1, 1);
        assertEquals(0, gesture.steer);
        assertEquals(TourGesture.NONE, gesture.up(2, 1));
    }

    @Test public void firstFingerSteersFromEitherEdgeWithoutFiringOnRelease() {
        for (float start : new float[] {0.1f, 1.8f}) {
            gesture.down(0, start, 0.5f);
            gesture.move(0, start - 0.2f);
            assertTrue(gesture.steer < 0);
            gesture.move(0, start + 0.2f);
            assertTrue(gesture.steer > 0);
            assertEquals(TourGesture.NONE, gesture.up(0, 0.5f));
        }
    }
    @Test public void singleFingerTapAndVerticalFlickUseItems() {
        for (int direction = -1; direction <= 1; direction++) {
            gesture.down(12, 1.6f, 0.5f);
            assertEquals(direction, gesture.up(12, 0.5f - direction * 0.2f));
        }
    }
}
