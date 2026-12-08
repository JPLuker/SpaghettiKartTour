#pragma once

// Geometry of the Tour driving guide, kept free of game headers so a host test
// can check it (android/tests/tour_guide_test.c).

#define TOUR_GUIDE_SECTIONS 8
#define TOUR_GUIDE_START 12.0f      // just past the kart's nose
#define TOUR_GUIDE_LENGTH 78.0f     // a few kart lengths ahead
#define TOUR_GUIDE_HALF_WIDTH 11.0f // about the kart's width at the base

typedef struct TourGuideSection {
    float distance; // along the kart's heading
    float half;     // half width across it
    float x, z;     // world position of the section's centre
    float leftX, leftZ, rightX, rightZ; // world positions of its two edges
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
    // Across the heading: (cos a, sin a) = (forwardZ, -forwardX), the kart's local +x.
    s.leftX = s.x - forwardZ * s.half;
    s.leftZ = s.z + forwardX * s.half;
    s.rightX = s.x + forwardZ * s.half;
    s.rightZ = s.z - forwardX * s.half;
    // Faint at the base, clearer toward the tip.
    s.alpha = (unsigned char) (index == TOUR_GUIDE_SECTIONS - 1 ? 70 : 38 + 52 * t);
    return s;
}

// Ground under a sampled point is usable only if it is close to the road the
// previous section lay on: a big step means a wall, a drop or a bridge above.
#define TOUR_GUIDE_MAX_STEP 12.0f
static inline int tour_guide_ground_ok(float ground, float previous) {
    return ground > previous - TOUR_GUIDE_MAX_STEP && ground < previous + TOUR_GUIDE_MAX_STEP;
}
