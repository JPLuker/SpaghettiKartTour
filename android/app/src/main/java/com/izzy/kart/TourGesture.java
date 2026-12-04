package com.izzy.kart;

/**
 * Turns race touches into steering. Distances are normalized to the screen's
 * short side; times are in milliseconds.
 *
 * The first finger steers with its horizontal drag; every other finger, and
 * every lift, does nothing here. Items are used only on the item box
 * (ItemBoxView, ItemGesture), with a gesture that starts inside it, so a
 * steering drag, however it ends or wherever it goes, never fires an item.
 * Drifting has its own controls (TourUi).
 */
final class TourGesture {
    static final int NONE = 2;

    /** Drag, as a fraction of the short side, for full steering at sensitivity 1. */
    static final float FULL_LOCK = 0.25f;

    /** Steering sensitivity, 0.5 to 2: higher reaches full steering with a shorter drag. */
    float sensitivity = 1f;
    /** Stick value, -80..80. */
    int steer;

    private int steeringFinger = -1;
    private float downX;

    boolean isSteering(int id) { return steeringFinger == id; }

    void down(int id, float x, float y, long t) {
        if (steeringFinger == -1) {
            steeringFinger = id;
            downX = x;
        }
    }

    void move(int id, float x, float y, long t) {
        if (id != steeringFinger) return;
        float lock = FULL_LOCK / Math.max(0.25f, sensitivity);
        float distance = x - downX;
        steer = stick(distance / lock);
    }

    /** A finger lifted. Always NONE: no lift uses an item (kept so callers stay simple). */
    int up(int id, float x, float y, long t) {
        if (id == steeringFinger) {
            steeringFinger = -1;
            steer = 0;
        }
        return NONE;
    }

    /**
     * Drag (as a fraction of full lock) to stick value. Slightly finer near
     * the middle, so small thumb moves trim a drift's line without jerking it,
     * and still full lock at the same drag.
     */
    static int stick(float t) {
        float a = Math.min(1f, Math.abs(t));
        float shaped = 0.6f * a + 0.4f * a * a;
        return Math.round(Math.signum(t) * shaped * 80);
    }

    void reset() {
        steeringFinger = -1;
        steer = 0;
    }
}
