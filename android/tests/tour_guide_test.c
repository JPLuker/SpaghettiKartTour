// The road guide follows the kart's heading: as the kart turns, the tip of the
// arrow swings to the same side, and its shape (broad base, sharp tip) holds.
#include "../../src/port/android/TourGuideMath.h"
#include <assert.h>
#include <math.h>

static void forward(float degrees, float* fx, float* fz) {
    // MK64: forward on the ground is (-sin a, cos a) for heading a.
    float a = degrees * 3.14159265f / 180.0f;
    *fx = -sinf(a);
    *fz = cosf(a);
}

int main(void) {
    float fx, fz;
    forward(0, &fx, &fz);
    TourGuideSection base = tour_guide_section(0, 100, 200, fx, fz);
    TourGuideSection tip = tour_guide_section(TOUR_GUIDE_SECTIONS - 1, 100, 200, fx, fz);
    assert(base.half > 10.0f && tip.half == 0.0f);          // tapered to a point
    assert(tip.distance > base.distance + 70.0f);            // ahead of the kart
    assert(fabsf(tip.x - 100) < 0.01f && tip.z > 200 + 80);  // straight ahead when heading 0
    assert(tip.alpha > base.alpha);                          // faint base, clearer tip

    // Turning: the tip moves to the side the kart turns, and back.
    forward(30, &fx, &fz);
    TourGuideSection left = tour_guide_section(TOUR_GUIDE_SECTIONS - 1, 100, 200, fx, fz);
    forward(-30, &fx, &fz);
    TourGuideSection right = tour_guide_section(TOUR_GUIDE_SECTIONS - 1, 100, 200, fx, fz);
    assert(left.x < 100 - 40 && right.x > 100 + 40);
    assert(fabsf(left.z - right.z) < 0.01f);

    // It is anchored to the kart, not the screen: moving the kart moves it.
    forward(0, &fx, &fz);
    TourGuideSection moved = tour_guide_section(2, 500, -300, fx, fz);
    TourGuideSection still = tour_guide_section(2, 100, 200, fx, fz);
    assert(fabsf((moved.x - still.x) - 400) < 0.01f && fabsf((moved.z - still.z) + 500) < 0.01f);
    // Edges sit across the heading, half a width either side of the centre.
    forward(30, &fx, &fz);
    TourGuideSection s = tour_guide_section(1, 0, 0, fx, fz);
    float ax = s.rightX - s.leftX, az = s.rightZ - s.leftZ;
    assert(fabsf(ax * fx + az * fz) < 1e-3f);                     // perpendicular to the heading
    assert(fabsf(sqrtf(ax * ax + az * az) - 2.0f * s.half) < 1e-3f);
    assert(fabsf((s.leftX + s.rightX) / 2 - s.x) < 1e-4f);

    // Terrain: a gentle slope continues the arrow; a wall, drop or bridge stops it.
    assert(tour_guide_ground_ok(105.0f, 100.0f));
    assert(tour_guide_ground_ok(94.0f, 100.0f));
    assert(!tour_guide_ground_ok(140.0f, 100.0f));  // wall or bridge above
    assert(!tour_guide_ground_ok(-3000.0f, 100.0f)); // no ground below (off the edge)
    return 0;
}
