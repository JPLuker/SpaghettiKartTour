package com.izzy.kart;

import static org.junit.Assert.*;
import org.junit.Test;

/**
 * The item box's gesture: one result per gesture, judged when the finger
 * lifts, and only the directions the held item really has in the game.
 */
public class ItemGestureTest {
    private static final float BOX = 280f; // the box's shorter side, px (108 dp at 2.625)
    private final ItemGesture gesture = new ItemGesture();

    private int stroke(float dx, float dy, long ms) {
        gesture.down(1, 100, 100, 0, BOX);
        for (int i = 1; i <= 5; i++) gesture.move(1, 100 + dx * i / 5, 100 + dy * i / 5);
        return gesture.up(1, 100 + dx, 100 + dy, ms);
    }

    @Test public void tapUsesSwipeUpThrowsForwardSwipeDownThrowsBehind() {
        assertEquals(0, stroke(4, 3, 120));
        assertEquals(1, stroke(10, -BOX * 0.5f, 160));
        assertEquals(-1, stroke(-12, BOX * 0.5f, 160));
    }

    @Test public void aSwipeIsNeverAlsoATap() {
        // Moved past the tap slop but not far enough to be a swipe: nothing.
        assertEquals(ItemGesture.NONE, stroke(0, -BOX * 0.28f, 150));
        // Mostly sideways: nothing.
        assertEquals(ItemGesture.NONE, stroke(BOX * 0.6f, -BOX * 0.4f, 150));
        // There and back again (moved, ended near the start): not a tap.
        gesture.down(1, 100, 100, 0, BOX);
        gesture.move(1, 100, 100 - BOX * 0.5f);
        assertEquals(ItemGesture.NONE, gesture.up(1, 100, 102, 200));
        // A long press: not a tap.
        assertEquals(ItemGesture.NONE, stroke(2, 2, 900));
    }

    @Test public void oneResultPerGestureAndOneGestureAtATime() {
        gesture.down(1, 100, 100, 0, BOX);
        gesture.down(2, 150, 100, 10, BOX);             // a second finger is ignored
        assertEquals(ItemGesture.NONE, gesture.up(2, 150, 100, 60));
        assertEquals(0, gesture.up(1, 100, 100, 80));
        assertEquals(ItemGesture.NONE, gesture.up(1, 100, 100, 90)); // a repeated lift can't fire again
        gesture.down(3, 100, 100, 100, BOX);
        gesture.cancel();
        assertEquals(ItemGesture.NONE, gesture.up(3, 100, 100, 150));
    }

    @Test public void directionsOnlyWhereTheGameHasThem() {
        // Banana and banana bunch: thrown forward with the stick up, otherwise dropped behind.
        for (int banana : new int[] { ItemGesture.ITEM_BANANA, ItemGesture.ITEM_BANANA_BUNCH }) {
            assertEquals(1, ItemGesture.resolve(1, banana));
            assertEquals(0, ItemGesture.resolve(0, banana));
            assertEquals(0, ItemGesture.resolve(-1, banana));
        }
        // Green shell: behind with the stick down, otherwise ahead.
        assertEquals(-1, ItemGesture.resolve(-1, ItemGesture.ITEM_GREEN_SHELL));
        assertEquals(0, ItemGesture.resolve(0, ItemGesture.ITEM_GREEN_SHELL));
        assertEquals(0, ItemGesture.resolve(1, ItemGesture.ITEM_GREEN_SHELL));
        // Everything else ignores the stick: triple shells, red, blue, lightning,
        // fake box, star, boo, mushrooms. No invented directions.
        for (int item = 4; item <= 15; item++) {
            for (int d = -1; d <= 1; d++) assertEquals(0, ItemGesture.resolve(d, item));
        }
        assertEquals(ItemGesture.NONE, ItemGesture.resolve(ItemGesture.NONE, ItemGesture.ITEM_BANANA));
    }
}
