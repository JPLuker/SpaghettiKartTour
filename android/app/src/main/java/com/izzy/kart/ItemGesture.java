package com.izzy.kart;

/**
 * One gesture on the item box (ItemBoxView): it starts inside the box, and when
 * the finger lifts it is a tap (use), a swipe up (throw forward) or a swipe down
 * (throw behind), judged once. Distances are in pixels; the box gives the scale.
 *
 * A swipe is never also a tap: a finger that moved beyond the tap slop is a
 * swipe or nothing. Steering never reaches here: a drag that starts outside the
 * box belongs to the steering surface for its whole life (Android gives a
 * pointer to the view it went down on), so sliding over the box can't fire.
 *
 * {@link #resolve} keeps to what the game's own item code does with the stick
 * (src/racing/actors_extended.c, src/actors/green_shell/update.inc.c): a banana or banana bunch is thrown forward only
 * with the stick up and otherwise dropped behind; a green shell goes behind only
 * with the stick down and otherwise forward; every other item ignores the stick.
 * A swipe the item can't use is just a use, never an invented direction.
 */
final class ItemGesture {
    static final int NONE = TourGesture.NONE;

    static final int ITEM_BANANA = 1;
    static final int ITEM_BANANA_BUNCH = 2;
    static final int ITEM_GREEN_SHELL = 3;

    /** Swipe length, as a fraction of the box's shorter side. */
    static final float SWIPE = 0.35f;
    /** A swipe is mostly vertical: |dy| at least this many times |dx|. */
    static final float DOMINANCE = 1.2f;
    /** Movement still counted as a tap, as a fraction of the box's shorter side. */
    static final float TAP_SLOP = 0.2f;
    /** Longer than this is a press, not a tap. */
    static final long TAP_MS = 450;

    private int finger = -1;
    private float downX, downY, travel, size = 1f;
    private long downTime;

    boolean tracking() { return finger != -1; }

    /** A finger went down inside the box; [boxSize] is the box's shorter side in px. */
    void down(int id, float x, float y, long t, float boxSize) {
        if (finger != -1) return; // one gesture at a time
        finger = id;
        downX = x;
        downY = y;
        downTime = t;
        travel = 0;
        size = Math.max(1f, boxSize);
    }

    void move(int id, float x, float y) {
        if (id != finger) return;
        travel = Math.max(travel, Math.max(Math.abs(x - downX), Math.abs(y - downY)));
    }

    /** The finger lifted: 1 forward, -1 behind, 0 use, or NONE. Once per gesture. */
    int up(int id, float x, float y, long t) {
        if (id != finger) return NONE;
        move(id, x, y);
        finger = -1;
        float dx = x - downX, dy = downY - y; // dy > 0 is upward
        if (Math.abs(dy) >= SWIPE * size && Math.abs(dy) >= DOMINANCE * Math.abs(dx)) return dy > 0 ? 1 : -1;
        if (travel <= TAP_SLOP * size && t - downTime <= TAP_MS) return 0;
        return NONE;
    }

    void cancel() { finger = -1; }

    /** The direction sent to the game for this gesture with [held] in the box. */
    static int resolve(int direction, int held) {
        if (direction == NONE) return NONE;
        switch (held) {
            case ITEM_BANANA:
            case ITEM_BANANA_BUNCH:
                return direction == 1 ? 1 : 0;   // stock: forward only with the stick up
            case ITEM_GREEN_SHELL:
                return direction == -1 ? -1 : 0; // stock: behind only with the stick down
            default:
                return 0;                        // the stick doesn't matter
        }
    }
}
