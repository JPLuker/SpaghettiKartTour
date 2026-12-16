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
 *
 * Tour-style drift ({@link #tourDrift}): the driving surface no longer
 * steers. A deliberate horizontal swipe anywhere on it starts a drift that
 * way and holds it while that finger stays down; moving the finger along
 * tightens or widens the line, and lifting it (or a cancel) ends the drift.
 * Ordinary turns come from the small Steer control ({@link #padDown}...),
 * which has its own finger. A mostly vertical move never drifts.
 */
final class TourGesture {
    static final int NONE = 2;

    /** Drag, as a fraction of the short side, for full steering at sensitivity 1. */
    static final float FULL_LOCK = 0.25f;

    /** Steering sensitivity, 0.5 to 2: higher reaches full steering with a shorter drag. */
    float sensitivity = 1f;
    /** Stick value, -80..80. */
    int steer;

    /** Tour-style drift: a horizontal swipe on the surface drifts; turns come from the Steer control. */
    boolean tourDrift;
    /** Alternate Tour layout: the road steers and the pad starts a drift. */
    boolean tourSteering;
    /** Tour-style drift: held by the surface finger that swiped. */
    boolean drifting;

    /** Tour drift: a swipe this far sideways (fraction of the short side) commits... */
    static final float SWIPE = 0.035f;
    /** ...when it is at least this many times its vertical travel. */
    static final float SWIPE_RATIO = 1.5f;
    /** Stick a drift starts with (as a fraction of full lock): turned well past the hop's need. */
    static final float DRIFT_BASE = 0.50f;

    private int steeringFinger = -1;
    private float downX;
    private float downY;
    /** Tour drift: the surface finger moved mostly vertically first; it does nothing until lifted. */
    private boolean vertical;
    private int driftDirection;
    private float anchorX;
    private int driftSteer;
    private int roadSteer;

    // The Steer control's finger (Tour drift only), in the same normalized units.
    private int padFinger = -1;
    private float padDownX;
    private float padDownY;
    private float padAnchorX;
    private int padDriftDirection;
    private boolean padVertical;
    private int padSteer;

    boolean isSteering(int id) { return steeringFinger == id; }

    private float lock() {
        return FULL_LOCK / Math.max(0.25f, sensitivity);
    }

    void down(int id, float x, float y, long t) {
        if (steeringFinger == -1) {
            steeringFinger = id;
            downX = x;
            downY = y;
            vertical = false;
        }
    }

    void move(int id, float x, float y, long t) {
        if (id != steeringFinger) return;
        if (!tourDrift) {
            roadSteer = stick((x - downX) / lock());
            if (!drifting) steer = roadSteer;
            return;
        }
        if (!drifting) {
            if (vertical) return;
            float dx = x - downX, dy = y - downY;
            float ax = Math.abs(dx), ay = Math.abs(dy);
            if (ax >= SWIPE && ax >= SWIPE_RATIO * ay) {
                drifting = true;
                driftDirection = dx > 0 ? 1 : -1;
                anchorX = downX + driftDirection * SWIPE;
            } else if (ay >= SWIPE && ay > ax) {
                vertical = true;
                return;
            } else {
                return;
            }
        }
        // Further along the swipe tightens the drift; back the other way widens it.
        driftSteer = driftStick(driftDirection, x - anchorX);
        steer = driftSteer;
    }

    /** A finger lifted. Always NONE: no lift uses an item (kept so callers stay simple). */
    int up(int id, float x, float y, long t) {
        if (id == steeringFinger) {
            steeringFinger = -1;
            clearRoad();
        }
        return NONE;
    }

    private void endDrift() {
        drifting = false;
        vertical = false;
        driftSteer = 0;
        steer = tourDrift ? padSteer : 0;
    }

    /** The surface's touch stream was cancelled: its finger is gone (the Steer control's is not). */
    void cancelSurface() {
        steeringFinger = -1;
        clearRoad();
    }

    private void clearRoad() {
        roadSteer = 0;
        if (!tourSteering) endDrift();
        else if (!drifting) steer = 0;
    }

    // Initial turn is enough to engage the stock hop without snapping to full lock.
    // Thumb travel after that trims the line more gently than ordinary steering.
    private int driftStick(int direction, float offset) {
        return stick(direction * DRIFT_BASE + 0.78f * offset / lock());
    }

    // ---- The Steer control (Tour drift) ----------------------------------

    /** A finger landed on the Steer control. Coordinates in the surface's normalized units. */
    void padDown(int id, float x) { padDown(id, x, 0f); }

    void padDown(int id, float x, float y) {
        if (padFinger != -1) return;
        padFinger = id;
        padDownX = x;
        padDownY = y;
        padVertical = false;
        padDriftDirection = 0;
    }

    void padMove(int id, float x) { padMove(id, x, 0f); }

    void padMove(int id, float x, float y) {
        if (id != padFinger) return;
        if (!tourSteering) {
            padSteer = stick((x - padDownX) / lock());
            if (!drifting) steer = padSteer;
            return;
        }
        if (padDriftDirection == 0) {
            if (padVertical) return;
            float dx = x - padDownX, ax = Math.abs(dx), ay = Math.abs(y - padDownY);
            if (ax >= SWIPE && ax >= SWIPE_RATIO * ay) {
                padDriftDirection = dx > 0 ? 1 : -1;
                padAnchorX = padDownX + padDriftDirection * SWIPE;
            } else {
                if (ay >= SWIPE && ay > ax) padVertical = true;
                return;
            }
        }
        drifting = true;
        padSteer = driftStick(padDriftDirection, x - padAnchorX);
        steer = padSteer;
    }

    void padUp(int id) {
        if (id != padFinger) return;
        padFinger = -1;
        padSteer = 0;
        padDriftDirection = 0;
        padVertical = false;
        if (tourSteering) {
            drifting = false;
            steer = roadSteer;
        } else if (!drifting) steer = 0;
    }

    /** The Steer control's own value, -80..80 (for its knob). */
    int padSteer() { return padSteer; }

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
        padFinger = -1;
        padSteer = 0;
        padDriftDirection = 0;
        padVertical = false;
        roadSteer = 0;
        drifting = false;
        vertical = false;
        driftSteer = 0;
        steer = 0;
    }
}
