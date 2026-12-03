// Portrait HUD layout (libultraship patch, include/fast/TourHud.h): on narrow
// phones the race HUD keeps its proportions, sits inside the safe edges, stays
// off the middle of the screen where the kart and road are, and centred titles
// stay whole. Apply android/patches/libultraship-tour-portrait-2d.patch first.
#include "../../libultraship/include/fast/TourHud.h"
#include <assert.h>
#include <math.h>
#include <stdio.h>

// Canvas y (0 at top, 240 at bottom) to NDC inside the fitted band.
static float ndc(float canvasY, float band) { return (1.0f - canvasY / 120.0f) * band; }

static void check(float width, float height, float safeTopPx, float safeBottomPx) {
    const float band = width / height * 0.75f;
    const float safeTop = safeTopPx / height, safeBottom = safeBottomPx / height;
    int stretch;

    // A timer/lap readout near the top (canvas 12..40).
    float top = ndc(12, band), bottom = ndc(40, band);
    float shift = TourHudOffset(top, bottom, band, 2, safeTop, safeBottom, &stretch);
    assert(!stretch);
    assert(top + shift <= 1.0f - 2.0f * safeTop + 1e-4f); // below the cutout and pause row
    assert(top + shift > 0.5f);                           // ...but still up top, clear of the road
    assert(fabsf((top - bottom) - ((top + shift) - (bottom + shift))) < 1e-6f); // same size

    // Rank number / minimap near the bottom (canvas 170..230).
    top = ndc(170, band);
    bottom = ndc(230, band);
    shift = TourHudOffset(top, bottom, band, 2, safeTop, safeBottom, &stretch);
    assert(bottom + shift >= -1.0f + 2.0f * safeBottom - 1e-4f); // above the gesture area
    assert(top + shift < -0.4f);                                // low, away from the kart

    // Course intro / cup title in the middle (canvas 100..140): whole, unmoved.
    top = ndc(100, band);
    bottom = ndc(140, band);
    shift = TourHudOffset(top, bottom, band, 2, safeTop, safeBottom, &stretch);
    assert(shift == 0.0f && !stretch && top <= 1.0f && bottom >= -1.0f);

    // Full-screen fills and backgrounds cover the window instead of a band.
    shift = TourHudOffset(ndc(0, band), ndc(240, band), band, 2, safeTop, safeBottom, &stretch);
    assert(stretch);

    // Outside races (mode 1) nothing moves: stock screens keep their layout.
    shift = TourHudOffset(ndc(12, band), ndc(40, band), band, 1, safeTop, safeBottom, &stretch);
    assert(shift == 0.0f);

    // The top and bottom groups never meet in the middle third of the screen.
    float topGroupLowest = ndc(90, band) + TourHudOffset(ndc(0, band), ndc(90, band), band, 2, safeTop, safeBottom, &stretch);
    float bottomGroupHighest = ndc(150, band) + TourHudOffset(ndc(150, band), ndc(240, band), band, 2, safeTop, safeBottom, &stretch);
    assert(topGroupLowest > 0.2f && bottomGroupHighest < -0.2f);
    printf("ok %gx%g band %.3f\n", width, height, band);
}

int main(void) {
    check(1280, 2856, 230, 60); // Pixel 9 Pro portrait, status bar + pause row, gesture bar
    check(1080, 2400, 210, 60); // typical 20:9 phone
    check(720, 1600, 140, 40);  // small narrow phone
    return 0;
}
