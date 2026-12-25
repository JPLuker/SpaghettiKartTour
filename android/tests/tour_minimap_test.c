// Host test for TourMinimap.h: the minimap at the left where the app reserves
// it, in both orientations; the stock-place fallback clears the controls in
// landscape; it is hidden on the results.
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
    // The minimap at the left, where the app reserves it (tour_minimap_place):
    // back from the game's coordinates to the window, the map's top-left
    // lands on the requested spot in both orientations, and stays on screen.
    {
        struct { float w, h; } screens[] = {
            { 1080, 2400 }, { 2400, 1080 }, { 1080, 1920 }, { 1920, 1080 },
            { 1600, 2560 }, { 3200, 1440 }, { 2560, 1080 }, { 1440, 1080 },
        };
        const int sizes[][2] = { { 48, 48 }, { 64, 56 }, { 80, 64 } };
        for (size_t i = 0; i < sizeof screens / sizeof *screens; i++) {
            const float W = screens[i].w, H = screens[i].h, aspect = W / H;
            const float safeTop = 0.02f, left = 0.03f, top = aspect < 1.0f ? 0.07f : 0.16f;
            for (int k = 0; k < 3; k++) {
                const int mw = sizes[k][0], mh = sizes[k][1];
                int x = 0, y = 0;
                CHECK(tour_minimap_place(mw, mh, left, top, aspect, safeTop, &x, &y) == 1, "placed");
                // The legacy HUD clips negative texture coordinates *before*
                // widescreen placement. Verify the actual input to that clip.
                CHECK(x - mw / 2 >= 0, "map reaches the texture renderer without being clipped");
                float leftPx, topPx, rightPx, bottomPx;
                if (aspect < 4.0f / 3.0f) {
                    const float unit = W / 320.0f; // fitted to the width
                    leftPx = (x - mw * 0.5f) * unit;
                    rightPx = (x + mw * 0.5f) * unit;
                    topPx = safeTop * H + (y - mh * 0.5f) * unit; // TOP group: canvas 0 at the safe top
                    bottomPx = safeTop * H + (y + mh * 0.5f) * unit;
                    CHECK(y < 120, "portrait: a top group");
                } else {
                    const float unit = H / 240.0f;
                    const float edge = 160.0f - 120.0f * aspect; // the window's left edge in canvas x
                    const float cx = edge + x; // all map primitives share the left edge
                    leftPx = (cx - mw * 0.5f - edge) * unit;
                    rightPx = (cx + mw * 0.5f - edge) * unit;
                    topPx = (y - mh * 0.5f) * unit;
                    bottomPx = (y + mh * 0.5f) * unit;
                }
                char msg[160];
                snprintf(msg, sizeof msg, "%gx%g map %dx%d: top-left at the spot (%.1f,%.1f vs %.1f,%.1f)", W, H, mw, mh,
                         leftPx, topPx, left * W, top * H);
                CHECK(leftPx > left * W - 3.0f && leftPx < left * W + 3.0f, msg);
                CHECK(topPx > top * H - 3.0f && topPx < top * H + 3.0f, msg);
                CHECK(rightPx < W * 0.5f && bottomPx < H, "on the left half, on screen");
            }
        }
        int x = 7, y = 7;
        CHECK(tour_minimap_place(64, 64, -1.0f, 0.1f, 2.2f, 0.0f, &x, &y) == 0 && x == 7, "no spot: stock place");
    }
    if (failures) { printf("%d failure(s)\n", failures); return 1; }
    printf("tour_minimap_test: all checks passed\n");
    return 0;
}
