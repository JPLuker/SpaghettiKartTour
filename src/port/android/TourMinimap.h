#pragma once

// SpaghettiKartTour (Android): where the race minimap goes. Pure, host-tested
// (android/tests/tour_minimap_test.c).
//
// With the app's layout the minimap goes to the left, under Pause and LAP
// (tour_minimap_place). Without it (before the app has reported a spot),
// landscape lifts the right-edge minimap clear of the bottom-right controls
// (tour_minimap_y). On the results the minimap is hidden in both orientations:
// the app's results need that space.

// Set only while emitting the placed map, finish line, and racer markers.
#ifdef __ANDROID__
extern int gTourMinimapDrawFromLeft;
#endif

#define TOUR_MINIMAP_HIDDEN (-1000)
#define TOUR_MINIMAP_CANVAS_H 240.0f
#define TOUR_MINIMAP_GAP 4.0f

// y: the stock centre (0-240); height: the map's height in canvas units;
// safeTop/safeBottom: window fractions kept clear (top HUD row, control
// cluster); wide: window wider than 4:3; results: the race's results are up.
static inline int tour_minimap_y(int y, int height, float safeTop, float safeBottom, int wide, int results) {
    if (results) {
        return TOUR_MINIMAP_HIDDEN;
    }
    if (!wide || safeBottom <= 0.0f) {
        return y;
    }
    const float half = height * 0.5f;
    const float lowest = TOUR_MINIMAP_CANVAS_H * (1.0f - safeBottom) - TOUR_MINIMAP_GAP - half;
    if ((float) y <= lowest) {
        return y;
    }
    // Lifted until it clears the controls; never off the top of the screen.
    // On an unusually short window that can reach the top row: the controls
    // win, they are what the thumb is on. safeTop is reported for that case
    // but not used to push the map back down.
    (void) safeTop;
    float moved = lowest;
    if (moved < half) {
        moved = half;
    }
    return (int) moved;
}

// The minimap at the left (TourUi.kt reserves its spot under Pause and LAP;
// the right edge belongs to Item, Drift and Reverse). Map, finish line and
// racer dots share the centre this returns, so they move together.
//
// width/height: the map in canvas units; left/top: where the app wants the
// map's top-left corner, as fractions of the window (negative: stock place);
// aspect: window width/height; safeTop: the window fraction the portrait
// layout keeps clear at the top. Writes the centre to *x / *y in the stock
// coordinates the game draws the map from, and returns 1 (0: stock place).
//
// Portrait (narrower than 4:3): tagged groups are fitted to the width (canvas
// 0-320 across the window) and a TOP group's canvas y 0 meets the safe top
// edge, one canvas unit being width/320 pixels. Landscape: the stock 240-high
// canvas spans the window's height. Use coordinates relative to the left
// edge for all map primitives. Feeding negative right-edge-relative x into
// the legacy texture helpers clips the map before wide rendering can place it.
static inline int tour_minimap_round(float v) {
    return v >= 0.0f ? (int) (v + 0.5f) : -(int) (-v + 0.5f);
}

static inline int tour_minimap_place(int width, int height, float left, float top, float aspect, float safeTop,
                                     int* x, int* y) {
    if (left < 0.0f || top < 0.0f || left > 1.0f || top > 1.0f || !(aspect > 0.1f)) {
        return 0;
    }
    if (aspect < 4.0f / 3.0f) {
        *x = tour_minimap_round(left * 320.0f + width * 0.5f);
        *y = tour_minimap_round((top - safeTop) * 320.0f / aspect + height * 0.5f);
    } else {
        *x = tour_minimap_round(left * TOUR_MINIMAP_CANVAS_H * aspect + width * 0.5f);
        *y = tour_minimap_round(top * TOUR_MINIMAP_CANVAS_H + height * 0.5f);
    }
    return 1;
}
