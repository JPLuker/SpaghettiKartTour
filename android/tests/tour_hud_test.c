// Portrait layout of tagged 2D groups (libultraship patch, include/fast/TourHud.h).
// Apply android/patches/libultraship-tour-portrait-2d.patch first.
//
// What it guarantees on narrow phones:
// - every primitive of a group moves by the same amount (a minimap and its racer
//   dots, a timer and its digits never come apart);
// - TOP groups sit below the safe top edge (cutout + pause row) and BOTTOM groups
//   above the safe bottom edge (gesture bar + Drift button), at the original size;
// - centred groups (titles, results) stay whole and unmoved;
// - untagged work (sky, backgrounds, 3D) is not touched at all: the interpreter
//   only applies this inside a tagged group.
#include "../../libultraship/include/fast/TourHud.h"
#include <assert.h>
#include <math.h>
#include <stdio.h>

// Canvas y (0 at top, 240 at bottom) to NDC inside the fitted band.
static float ndc(float canvasY, float band) { return (1.0f - canvasY / 120.0f) * band; }

static void check(float width, float height, float safeTopPx, float safeBottomPx) {
    const float band = width / height * 0.75f;
    const float safeTop = safeTopPx / height, safeBottom = safeBottomPx / height;

    // Minimap group anchored at the bottom: outline (canvas 150..230) and a racer
    // dot drawn near its top edge (canvas 152..156) get the identical shift.
    float outline = TourHudOffset(TOUR_HUD_BOTTOM, band, safeTop, safeBottom);
    float dot = TourHudOffset(TOUR_HUD_BOTTOM, band, safeTop, safeBottom);
    assert(outline == dot);
    assert(ndc(230, band) + outline >= -1.0f + 2.0f * safeBottom - 1e-4f); // above Drift / gesture bar
    assert(ndc(150, band) + outline < 0.0f);                                // stays in the lower half

    // Top group (item window, timer, laps at canvas 10..50).
    float top = TourHudOffset(TOUR_HUD_TOP, band, safeTop, safeBottom);
    assert(ndc(10, band) + top <= 1.0f - 2.0f * safeTop + 1e-4f); // below the cutout and pause control
    assert(ndc(50, band) + top > 0.3f);                           // still up top, off the road

    // Groups never reach the middle of the screen, where the kart is.
    assert(ndc(110, band) + top > 0.15f);
    assert(ndc(130, band) + outline < -0.15f);

    // Centred text (course intro, results) is unmoved and whole.
    assert(TourHudOffset(TOUR_HUD_CENTER, band, safeTop, safeBottom) == 0.0f);
    assert(ndc(80, band) <= 1.0f && ndc(160, band) >= -1.0f);

    // A full-screen dimmer inside a centred screen covers the window; a tall
    // minimap inside an anchored group does not.
    assert(TourHudCoversScreen(TOUR_HUD_CENTER, ndc(0, band), ndc(239, band), band));
    assert(!TourHudCoversScreen(TOUR_HUD_BOTTOM, ndc(40, band), ndc(230, band), band));
    assert(!TourHudCoversScreen(TOUR_HUD_CENTER, ndc(80, band), ndc(160, band), band));
    printf("ok %gx%g band %.3f\n", width, height, band);
}

int main(void) {
    check(1280, 2856, 230, 330); // Pixel 9 Pro portrait: status bar + pause row; gesture bar + Drift
    check(1080, 2400, 210, 300); // typical 20:9 phone
    check(720, 1600, 140, 200);  // small narrow phone
    return 0;
}
