package com.izzy.kart;

/** Distances are normalized to the short screen dimension. */
final class TourGesture {
    static final int NONE = 2;
    private int steeringFinger = -1, itemFinger = -1;
    private float steeringStart, itemStart;
    int steer;
    boolean assistedDrift;

    void down(int id, float x, float y, boolean itemSide) {
        if (itemSide && itemFinger == -1) {
            itemFinger = id;
            itemStart = y;
        } else if (!itemSide && steeringFinger == -1) {
            steeringFinger = id;
            steeringStart = x;
        }
    }

    void move(int id, float x) {
        if (id != steeringFinger) return;
        float distance = x - steeringStart;
        steer = Math.round(Math.max(-1f, Math.min(1f, distance / 0.25f)) * 80);
        if (Math.abs(steer) >= 60) assistedDrift = true;
        if (Math.abs(steer) <= 30) assistedDrift = false;
    }

    int up(int id, float y) {
        if (id == steeringFinger) {
            steeringFinger = -1;
            steer = 0;
            assistedDrift = false;
        }
        if (id != itemFinger) return NONE;
        itemFinger = -1;
        float distance = itemStart - y;
        return Math.abs(distance) < 0.08f ? 0 : (distance > 0 ? 1 : -1);
    }

    void reset() {
        itemFinger = steeringFinger = -1;
        steer = 0;
        assistedDrift = false;
    }
}
