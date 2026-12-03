#pragma once

// Geometry of the Tour driving guide, kept free of game headers so a host test
// can check it (android/tests/tour_guide_test.c).

#define TOUR_GUIDE_SECTIONS 6
#define TOUR_GUIDE_START 12.0f      // just past the kart's nose
#define TOUR_GUIDE_LENGTH 78.0f     // a few kart lengths ahead
#define TOUR_GUIDE_HALF_WIDTH 11.0f // about the kart's width at the base

typedef struct TourGuideSection {
    float distance; // along the kart's heading
    float half;     // half width across it
    float x, z;     // world position of the section's centre
    unsigned char alpha;
} TourGuideSection;

// forwardX/forwardZ: the kart's ground heading, (-sin a, cos a) for MK64's
// rotation[1] (see func_802B64C4). The arrow is laid out along it, so it
// pivots exactly as the kart turns; it never feeds back into the simulation.
static inline TourGuideSection tour_guide_section(int index, float kartX, float kartZ, float forwardX,
                                                  float forwardZ) {
    TourGuideSection s;
    float t = (float) index / (TOUR_GUIDE_SECTIONS - 1);
    s.distance = TOUR_GUIDE_START + t * TOUR_GUIDE_LENGTH;
    s.half = TOUR_GUIDE_HALF_WIDTH * (1.0f - t); // broad at the kart, a point at the tip
    s.x = kartX + forwardX * s.distance;
    s.z = kartZ + forwardZ * s.distance;
    // Faint at the base, clearer toward the tip.
    s.alpha = (unsigned char) (index == TOUR_GUIDE_SECTIONS - 1 ? 70 : 38 + 52 * t);
    return s;
}
