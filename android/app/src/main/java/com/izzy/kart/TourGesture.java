package com.izzy.kart;

/**
 * Turns race touches into steering and item use. Distances are normalized to
 * the screen's short side; times are in milliseconds.
 *
 * The first finger steers with its horizontal drag. Any finger can use an
 * item when it lifts:
 * <ul>
 *   <li>a quick tap (short, nearly still) uses it neutrally;</li>
 *   <li>a flick, judged on the finger's last {@link #FLICK_WINDOW_MS} of
 *   motion, throws it forward (up) or behind (down) when that motion is
 *   clearly vertical and long enough. This works after steering too, so a
 *   steering thumb can flick down without lifting first.</li>
 * </ul>
 * Sideways motion never uses an item and never hops: steering, even a sharp
 * turn, only ever moves the stick. Drifting has its own controls (TourUi).
 *
 * The old rule, "no item once the finger has turned at all", is why a
 * natural backward flick (which always drifts a little sideways) did nothing.
 */
final class TourGesture {
    static final int NONE = 2;

    /** Drag, as a fraction of the short side, for full steering at sensitivity 1. */
    static final float FULL_LOCK = 0.25f;
    static final float TAP_SLOP = 0.04f;
    static final long TAP_MS = 300;
    static final float FLICK_DISTANCE = 0.07f;
    static final float FLICK_DOMINANCE = 1.6f;
    static final long FLICK_WINDOW_MS = 180;

    /** Steering sensitivity, 0.5 to 2: higher reaches full steering with a shorter drag. */
    float sensitivity = 1f;
    /** Stick value, -80..80. */
    int steer;

    private static final class Track {
        static final int SIZE = 32;
        final float[] xs = new float[SIZE], ys = new float[SIZE];
        final long[] ts = new long[SIZE];
        int count, head;
        float downX, downY, travel;
        long downTime;

        void start(float x, float y, long t) {
            count = 0;
            head = 0;
            downX = x;
            downY = y;
            downTime = t;
            travel = 0;
            add(x, y, t);
        }

        void add(float x, float y, long t) {
            xs[head] = x;
            ys[head] = y;
            ts[head] = t;
            head = (head + 1) % SIZE;
            if (count < SIZE) count++;
            travel = Math.max(travel, Math.max(Math.abs(x - downX), Math.abs(y - downY)));
        }

        /** Item direction for a finger lifting at (x, y, t): -1, 0, 1 or NONE. */
        int release(float x, float y, long t) {
            add(x, y, t);
            // Flick: the motion over the last window, clearly vertical.
            float fromX = x, fromY = y;
            for (int i = 1; i <= count; i++) {
                int at = (head - i + SIZE) % SIZE;
                if (t - ts[at] > FLICK_WINDOW_MS) break;
                fromX = xs[at];
                fromY = ys[at];
            }
            float dx = x - fromX, dy = fromY - y; // dy > 0 is upward
            if (Math.abs(dy) >= FLICK_DISTANCE && Math.abs(dy) >= FLICK_DOMINANCE * Math.abs(dx)) {
                return dy > 0 ? 1 : -1;
            }
            if (t - downTime <= TAP_MS && travel < TAP_SLOP) return 0;
            return NONE;
        }
    }

    private final Track steering = new Track(), item = new Track();
    private int steeringFinger = -1, itemFinger = -1;

    boolean isSteering(int id) { return steeringFinger == id; }

    void down(int id, float x, float y, long t) {
        if (steeringFinger == -1) {
            steeringFinger = id;
            steering.start(x, y, t);
        } else if (itemFinger == -1) {
            itemFinger = id;
            item.start(x, y, t);
        }
    }

    void move(int id, float x, float y, long t) {
        if (id == itemFinger) {
            item.add(x, y, t);
            return;
        }
        if (id != steeringFinger) return;
        steering.add(x, y, t);
        float lock = FULL_LOCK / Math.max(0.25f, sensitivity);
        float distance = x - steering.downX;
        steer = stick(distance / lock);
    }

    int up(int id, float x, float y, long t) {
        if (id == steeringFinger) {
            steeringFinger = -1;
            steer = 0;
            return steering.release(x, y, t);
        }
        if (id != itemFinger) return NONE;
        itemFinger = -1;
        return item.release(x, y, t);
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
        itemFinger = steeringFinger = -1;
        steer = 0;
    }
}
