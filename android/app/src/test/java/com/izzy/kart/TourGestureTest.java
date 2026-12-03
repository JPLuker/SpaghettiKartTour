package com.izzy.kart;

import static org.junit.Assert.*;
import org.junit.Test;

public class TourGestureTest {
    private final TourGesture gesture = new TourGesture();

    @Test public void assistedDriftHasHysteresisAndRecenters() {
        gesture.down(7, 0.3f, 0);
        gesture.move(7, -1f);
        assertEquals(-80, gesture.steer);
        assertTrue(gesture.assistedDrift);
        gesture.move(7, 0.15f);
        assertTrue(gesture.assistedDrift);
        gesture.move(7, 0.28f);
        assertFalse(gesture.assistedDrift);
        gesture.move(7, 1f);
        assertEquals(80, gesture.steer);
        assertEquals(TourGesture.NONE, gesture.up(7, 0));
        assertEquals(0, gesture.steer);
        assertFalse(gesture.assistedDrift);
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
