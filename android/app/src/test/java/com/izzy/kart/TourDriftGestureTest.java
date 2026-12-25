package com.izzy.kart;

import static org.junit.Assert.*;
import org.junit.Before;
import org.junit.Test;

/** Tour-style drift: a held horizontal swipe on the road drifts; the Steer control turns. */
public class TourDriftGestureTest {
    private final TourGesture gesture = new TourGesture();

    @Before public void tour() {
        gesture.tourDrift = true;
    }

    private void drag(int id, float x0, float y0, float x1, float y1) {
        for (int i = 1; i <= 10; i++) {
            float f = i / 10f;
            gesture.move(id, x0 + (x1 - x0) * f, y0 + (y1 - y0) * f, i * 16L);
        }
    }

    @Test public void classicDefaultStillSteersFromTheRoadAndNeverDrifts() {
        gesture.tourDrift = false;
        gesture.down(1, 0.5f, 0.5f, 0);
        drag(1, 0.5f, 0.5f, 0.7f, 0.5f);
        assertEquals(TourGesture.stick(0.2f / 0.25f), gesture.steer);
        assertFalse(gesture.drifting);
        gesture.up(1, 0.7f, 0.5f, 200);
        assertEquals(0, gesture.steer);
    }

    @Test public void horizontalSwipeEitherWayDriftsThatWayUntilLifted() {
        for (int sign = -1; sign <= 1; sign += 2) {
            gesture.down(3, 0.5f, 0.5f, 0);
            // Short of the swipe distance: nothing at all, not even steering.
            gesture.move(3, 0.5f + sign * (TourGesture.SWIPE - 0.01f), 0.5f, 16);
            assertFalse(gesture.drifting);
            assertEquals(0, gesture.steer);
            gesture.move(3, 0.5f + sign * (TourGesture.SWIPE + 0.001f), 0.51f, 32);
            assertTrue(gesture.drifting);
            int base = TourGesture.stick(sign * (TourGesture.DRIFT_BASE + 0.78f * 0.001f / 0.25f));
            assertEquals(base, gesture.steer);
            // Turned well past what a hop needs to become a drift (TourPad.ENGAGE 24).
            assertTrue(Math.abs(gesture.steer) >= 24);
            // Holding still holds the drift.
            gesture.move(3, 0.5f + sign * (TourGesture.SWIPE + 0.001f), 0.51f, 500);
            assertTrue(gesture.drifting);
            assertEquals(base, gesture.steer);
            gesture.up(3, 0.5f, 0.5f, 600);
            assertFalse(gesture.drifting);
            assertEquals(0, gesture.steer);
        }
    }

    @Test public void movingAlongTightensOrWidensTheLine() {
        gesture.down(1, 0.5f, 0.5f, 0);
        gesture.move(1, 0.57f, 0.5f, 16);
        int base = gesture.steer;
        gesture.move(1, 0.62f, 0.5f, 32);
        assertTrue("further in tightens", gesture.steer > base);
        gesture.move(1, 0.52f, 0.5f, 48);
        assertTrue("back out widens", gesture.steer < base);
        assertTrue("still drifting", gesture.drifting);
        gesture.move(1, 2f, 0.5f, 64);
        assertEquals(80, gesture.steer);
    }

    @Test public void verticalMovesNeverDriftEvenIfTheyTurnSidewaysLater() {
        gesture.down(2, 0.5f, 0.5f, 0);
        drag(2, 0.5f, 0.5f, 0.52f, 0.35f); // an upward flick
        assertFalse(gesture.drifting);
        drag(2, 0.52f, 0.35f, 0.8f, 0.35f); // then sideways: still that vertical finger
        assertFalse(gesture.drifting);
        assertEquals(0, gesture.steer);
        gesture.up(2, 0.8f, 0.35f, 300);
        // A diagonal that is not clearly horizontal does nothing either.
        gesture.down(4, 0.5f, 0.5f, 0);
        gesture.move(4, 0.56f, 0.45f, 16);
        assertFalse(gesture.drifting);
        gesture.up(4, 0.56f, 0.45f, 32);
    }

    @Test public void steerControlTurnsAndTheDriftFingerOwnsSteeringWhileItHolds() {
        gesture.padDown(9, 0.1f);
        gesture.padMove(9, 0.1f - 0.125f);
        int left = TourGesture.stick(-0.5f);
        assertEquals(left, gesture.steer);
        assertEquals(left, gesture.padSteer());
        // A second finger swipes right on the road: the drift steers.
        gesture.down(5, 0.5f, 0.5f, 0);
        gesture.move(5, 0.58f, 0.5f, 16);
        assertTrue(gesture.drifting);
        assertTrue(gesture.steer > 0);
        // Steer moves meanwhile change nothing until the drift ends...
        gesture.padMove(9, 0.1f - 0.25f);
        assertTrue(gesture.steer > 0);
        // ...then steering is the Steer control's again.
        gesture.up(5, 0.58f, 0.5f, 100);
        assertFalse(gesture.drifting);
        assertEquals(TourGesture.stick(-1f), gesture.steer);
        gesture.padUp(9);
        assertEquals(0, gesture.steer);
        // Only the first finger on the control steers.
        gesture.padDown(1, 0.1f);
        gesture.padDown(2, 0.3f);
        gesture.padMove(2, 0.5f);
        assertEquals(0, gesture.steer);
        gesture.padUp(1);
    }

    @Test public void onlyTheFirstRoadFingerDriftsAndALaterOneCanAfterItLifts() {
        gesture.down(1, 0.3f, 0.5f, 0);
        gesture.down(2, 0.6f, 0.5f, 0);
        gesture.move(2, 0.75f, 0.5f, 16);
        assertFalse(gesture.drifting);
        gesture.up(1, 0.3f, 0.5f, 32);
        gesture.up(2, 0.75f, 0.5f, 48);
        gesture.down(2, 0.6f, 0.5f, 64);
        gesture.move(2, 0.52f, 0.5f, 80);
        assertTrue(gesture.drifting);
        assertTrue(gesture.steer < 0);
    }

    @Test public void cancelEndsTheDriftButKeepsTheSteerControlAndResetDropsBoth() {
        gesture.padDown(9, 0.1f);
        gesture.padMove(9, 0.2f);
        int padSteer = gesture.steer;
        gesture.down(1, 0.5f, 0.5f, 0);
        gesture.move(1, 0.4f, 0.5f, 16);
        assertTrue(gesture.drifting);
        gesture.cancelSurface();
        assertFalse(gesture.drifting);
        assertEquals(padSteer, gesture.steer);
        // The cancelled finger's later moves do nothing.
        gesture.move(1, 0.2f, 0.5f, 32);
        assertFalse(gesture.drifting);
        // Rotation, pause, background, leaving the race: everything lets go.
        gesture.down(3, 0.5f, 0.5f, 0);
        gesture.move(3, 0.6f, 0.5f, 16);
        gesture.reset();
        assertFalse(gesture.drifting);
        assertEquals(0, gesture.steer);
        assertEquals(0, gesture.padSteer());
        gesture.move(3, 0.8f, 0.5f, 32);
        gesture.padMove(9, 0.5f);
        assertEquals(0, gesture.steer);
    }

    @Test public void tourSteeringUsesRoadToSteerAndPadSwipeToDrift() {
        gesture.tourDrift = false;
        gesture.tourSteering = true;
        gesture.down(1, 0.5f, 0.5f, 0);
        gesture.move(1, 0.35f, 0.5f, 16);
        assertFalse(gesture.drifting);
        int road = gesture.steer;
        assertTrue(road < 0);
        gesture.padDown(2, 0.1f, 0.1f);
        assertFalse("Tapping the pad does not hop or drift", gesture.drifting);
        assertEquals(road, gesture.steer);
        gesture.padMove(2, 0.15f, 0.1f);
        assertTrue(gesture.drifting);
        int entry = gesture.steer;
        assertTrue(entry >= 24 && entry < 50);
        gesture.padMove(2, 0.20f, 0.1f);
        assertTrue(gesture.steer > entry);
        gesture.padMove(2, 0.12f, 0.1f);
        assertTrue(gesture.drifting);
        assertTrue(gesture.steer < entry);
        gesture.padUp(2);
        assertFalse(gesture.drifting);
        assertEquals(road, gesture.steer);
        gesture.cancelSurface();
        assertEquals(0, gesture.steer);
    }

    @Test public void padIgnoresVerticalSwipeAndRoadLiftDoesNotEndPadDrift() {
        gesture.tourDrift = false;
        gesture.tourSteering = true;
        gesture.padDown(2, 0.10f, 0.10f);
        gesture.padMove(2, 0.11f, 0.22f);
        gesture.padMove(2, 0.22f, 0.22f);
        assertFalse(gesture.drifting);
        gesture.padUp(2);
        gesture.down(1, 0.50f, 0.50f, 0);
        gesture.padDown(2, 0.10f, 0.10f);
        gesture.padMove(2, 0.04f, 0.10f);
        assertTrue(gesture.steer < 0);
        gesture.up(1, 0.50f, 0.50f, 16);
        assertTrue(gesture.drifting);
        gesture.padUp(2);
        assertFalse(gesture.drifting);
        assertEquals(0, gesture.steer);
    }

    @Test public void sensitivityScalesTheTrimNotTheStart() {
        gesture.sensitivity = 2f;
        gesture.down(1, 0.5f, 0.5f, 0);
        float start = 0.5f + TourGesture.SWIPE + 0.001f;
        gesture.move(1, start, 0.5f, 16);
        assertEquals(TourGesture.stick(TourGesture.DRIFT_BASE + 0.78f * 0.001f / 0.125f), gesture.steer);
        gesture.move(1, start + 0.025f, 0.5f, 32);
        assertEquals(TourGesture.stick(TourGesture.DRIFT_BASE + 0.78f * 0.026f / 0.125f), gesture.steer);
    }
}
