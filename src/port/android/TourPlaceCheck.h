#pragma once
// SpaghettiKartTour (Android): one Grand Prix finish, the place the HUD
// showed, the place the results give and the place the points paid stand
// for, side by side in one line of the opt-in race log (TourDiag.c).
//
// A Pixel report saw an apparent first place end as 2nd (and once 3rd). The
// ranking code itself never pays one place and shows another
// (android/tests/tour_gp_place_test.c), so this records what a device run
// actually showed, for a single finish:
//   - the HUD's place on the last frame before the line, at the line, and once
//     the results are in;
//   - the engine's place at the line and on the results;
//   - the points added, and the place they stand for (9/6/3/1).
// Pure C with no engine state, so the host tests run it unchanged.
#include <stdio.h>

// The place the HUD shows player one, 0-based, as the stock HUD
// (render_objects.c func_8004E800) and the app's top-centre place read it:
// during the race the HUD copy of the rank (refreshed every 16th frame by
// func_8005C980), and once the last lap is done the engine's frozen rank.
static inline int tour_hud_place(int hudLapCount, int shownRank, int rank) {
    return hudLapCount != 3 ? shownRank : rank;
}

// Points this race paid -> the place they stand for (1..4); 0 for none (5th or worse); -1 if no place pays that.
static inline int tour_points_place(int gained) {
    switch (gained) {
        case 9: return 1;
        case 6: return 2;
        case 3: return 3;
        case 1: return 4;
        case 0: return 0;
        default: return -1;
    }
}

typedef struct {
    int phase;           // 0 racing, 1 finished (waiting for the results), 2 reported
    int hudBefore;       // 1..8: HUD place on the last frame before the line (0 unknown)
    int hudAtLine;       // 1..8: HUD place on the frame the finish registered
    int hudAfter;        // 1..8: HUD place when the results are in
    int finishPlace;     // 1..8: engine place at the line
    int resultPlace;     // 1..8: engine place when the results are in
    int pointsBefore;    // cup total before this race's points (-1 unknown)
    int pointsAfter;     // cup total after
} TourPlaceCheck;

static inline void tour_place_check_reset(TourPlaceCheck* c) {
    c->phase = 0;
    c->hudBefore = c->hudAtLine = c->hudAfter = 0;
    c->finishPlace = c->resultPlace = 0;
    c->pointsBefore = c->pointsAfter = -1;
}

// One frame. hud, rank: 1..8; finished: player one has crossed the line for
// good; points: player one's cup total; resultsIn: the results have paid
// this race's points (the results screen is waiting for Next Race), or the
// race is being left. Returns 1 on the one frame the record is complete.
static inline int tour_place_check_step(TourPlaceCheck* c, int hud, int finished, int rank, int points,
                                        int resultsIn) {
    switch (c->phase) {
        case 0:
            if (!finished) {
                c->hudBefore = hud;
                c->pointsBefore = points;
                return 0;
            }
            c->hudAtLine = hud;
            c->finishPlace = rank;
            c->phase = 1;
            if (!resultsIn) return 0;
            // fallthrough: finished and reported on the same frame
        case 1:
            if (!resultsIn) return 0;
            c->hudAfter = hud;
            c->resultPlace = rank;
            c->pointsAfter = points;
            c->phase = 2;
            return 1;
        default:
            return 0;
    }
}

static inline int tour_place_check_gained(const TourPlaceCheck* c) {
    return (c->pointsBefore < 0 || c->pointsAfter < 0) ? -1 : c->pointsAfter - c->pointsBefore;
}

// The results and the points agree: the same place at the line, on the
// results, on the HUD afterwards, and in the points paid.
static inline int tour_place_check_agrees(const TourPlaceCheck* c) {
    const int pointsPlace = tour_points_place(tour_place_check_gained(c));
    const int paidFor = c->resultPlace <= 4 ? c->resultPlace : 0;
    return c->phase == 2 && c->finishPlace == c->resultPlace && c->hudAfter == c->resultPlace &&
           pointsPlace == paidFor;
}

// The HUD showed another place just before the line than the results gave.
static inline int tour_place_check_hud_moved(const TourPlaceCheck* c) {
    return c->hudBefore > 0 && c->hudBefore != c->resultPlace;
}

static inline int tour_place_check_format(const TourPlaceCheck* c, char* out, size_t size) {
    const int gained = tour_place_check_gained(c);
    const int pointsPlace = tour_points_place(gained);
    char paid[24];
    if (pointsPlace > 0) snprintf(paid, sizeof paid, "place %d", pointsPlace);
    else if (pointsPlace == 0) snprintf(paid, sizeof paid, "no place");
    else snprintf(paid, sizeof paid, "unknown");
    return snprintf(out, size,
                    "place check: HUD %d before the line, %d at the line, %d after; finish %d; results %d; "
                    "points %d -> %d (+%d = %s): %s%s",
                    c->hudBefore, c->hudAtLine, c->hudAfter, c->finishPlace, c->resultPlace, c->pointsBefore,
                    c->pointsAfter, gained, paid, tour_place_check_agrees(c) ? "agree" : "MISMATCH",
                    tour_place_check_hud_moved(c) ? " (HUD place changed at the line)" : "");
}
