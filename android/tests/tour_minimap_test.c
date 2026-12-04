// Host test for TourMinimap.h: in landscape the minimap clears the Drift and
// Reverse cluster; portrait is untouched; it is hidden on the results.
#include <stdio.h>
#include "../../src/port/android/TourMinimap.h"

static int failures = 0;
#define CHECK(cond, msg) do { if (!(cond)) { printf("FAIL: %s\n", msg); failures++; } } while (0)

// A Pixel in landscape: 1080 px tall at 2.625 = 411 dp. The cluster top is
// 24 (nav) + 16 + 56 (Reverse) + 14 + 76 (Drift) + 8 = 194 dp; the top row 74 dp.
#define PIXEL_H 411.4f

int main(void) {
    const float bottom = 194.0f / PIXEL_H, top = 74.0f / PIXEL_H;
    const int heights[] = { 48, 56, 64, 72 };
    for (int i = 0; i < 4; i++) {
        int h = heights[i];
        int y = tour_minimap_y(170, h, top, bottom, 1, 0);
        float mapBottomDp = (y + h * 0.5f) / 240.0f * PIXEL_H;
        float clusterTopDp = PIXEL_H - 194.0f;
        CHECK(mapBottomDp <= clusterTopDp, "landscape minimap bottom clears the control cluster");
        CHECK(y - h * 0.5f >= 0.0f, "landscape minimap stays on screen");
        CHECK(y < 170, "landscape minimap is lifted");
    }
    CHECK(tour_minimap_y(170, 64, top, bottom, 0, 0) == 170, "portrait position unchanged");
    CHECK(tour_minimap_y(170, 64, top, 0.0f, 1, 0) == 170, "no safe area reported: unchanged");
    CHECK(tour_minimap_y(60, 64, top, bottom, 1, 0) == 60, "already clear: unchanged");
    CHECK(tour_minimap_y(170, 64, top, bottom, 1, 1) == TOUR_MINIMAP_HIDDEN, "hidden on results (landscape)");
    CHECK(tour_minimap_y(170, 64, top, bottom, 0, 1) == TOUR_MINIMAP_HIDDEN, "hidden on results (portrait)");
    // A very short window: the controls still win, and it stays on screen.
    int y = tour_minimap_y(170, 64, 0.3f, 0.6f, 1, 0);
    CHECK(y + 32 <= 240 * 0.4f || y == 32, "short window: clear of controls or pinned on screen");
    // Landscape item box (TourUi.kt) at the right safe edge: the minimap moves
    // left until its right edge clears the box. A Pixel is 2400x1080 (2.22).
    {
        const float aspect = 2400.0f / 1080.0f;
        const float pixelW = 914.3f;
        // Box 136 dp wide, 10 dp from the right edge (no side inset).
        const float itemLeft = (pixelW - 10.0f - 136.0f) / pixelW;
        const int widths[] = { 48, 64, 80 };
        for (int i = 0; i < 3; i++) {
            int w = widths[i];
            int x = tour_minimap_x(265, w, itemLeft, aspect, 1);
            float rightCanvas = x + w * 0.5f + (240.0f * aspect - 320.0f) / 2.0f; // right-edge anchored
            float rightFraction = 0.5f + (rightCanvas - 160.0f) / (240.0f * aspect);
            CHECK(rightFraction <= itemLeft, "landscape minimap's right edge clears the item box");
            CHECK(rightFraction > itemLeft - 0.06f, "landscape minimap stays next to the item box");
        }
        CHECK(tour_minimap_x(265, 64, -1.0f, aspect, 1) == 265, "no item box: unchanged");
        CHECK(tour_minimap_x(265, 64, itemLeft, 0.45f, 0) == 265, "portrait: unchanged");
    }
    if (failures) { printf("%d failure(s)\n", failures); return 1; }
    printf("tour_minimap_test: all checks passed\n");
    return 0;
}
