#pragma once

// Time Trial splits (the app's SplitBook compares them with the best run).
// Pure: host-tested in android/tests/tour_splits_test.c.

#include <stdint.h>

// Player one's lap splits: the game clock, in hundredths, when each of laps
// 1..3 was completed (the game's own lapCompletionTimes), for the laps
// completed so far (completed, 0..3); -1 for the rest. times may be NULL
// when completed is 0 (outside a race).
static inline void tour_lap_splits(int completed, const uint32_t* times, int out[3]) {
    for (int i = 0; i < 3; i++) {
        out[i] = (times != 0 && i < completed) ? (int) times[i] : -1;
    }
}

// The race rules that change how fast a lap can be: Race style (Modern or
// Classic), a custom engine class and its value, no wall collision and its
// minimum height, and moon jump. Two runs compare only under the same
// signature; anything that leaves the lap untouched (display, audio) is not
// in it. Never negative, so the app can tell it from "unknown".
static inline int tour_rules_signature(int classicRules, int customCC, float customCCValue, int noWalls,
                                       float minHeight, int moonJump) {
    unsigned sig = (classicRules ? 1u : 0u) | (moonJump ? 2u : 0u);
    if (customCC) sig |= 4u | (((unsigned) (int) customCCValue & 0x3FFu) << 8);
    if (noWalls) sig |= 8u | (((unsigned) ((int) minHeight + 512) & 0x3FFu) << 18);
    return (int) (sig & 0x0FFFFFFFu);
}
