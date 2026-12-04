#pragma once

// SpaghettiKartTour (Android): where the race minimap goes. Pure, host-tested
// (android/tests/tour_minimap_test.c).
//
// Landscape keeps the stock 0-240 canvas height and anchors the minimap to the
// right edge, which put it right behind the Drift button (Reverse below it).
// There it is lifted as a whole (map, finish line and racer dots) until its
// bottom clears the bottom-right control cluster, whose top Android reports as
// the safe bottom fraction. Portrait is left alone: the portrait 2D layout
// already moves the tagged group above that band. On the results the minimap
// is hidden in both orientations: the place, standings and the Next Race and
// Back controls need that space.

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
