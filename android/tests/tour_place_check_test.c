// The opt-in race log's place check (src/port/android/TourPlaceCheck.h):
// one report per finish, with the HUD, finish, results and points places
// side by side, and a MISMATCH whenever any of them disagree.
#include <stdio.h>
#include <string.h>
#include "../../src/port/android/TourPlaceCheck.h"

static int failures;
#define CHECK(c, ...) do { if (!(c)) { printf("FAIL: " __VA_ARGS__); printf("\n"); failures++; } } while (0)

typedef struct { int hud, finished, rank, points, resultsIn; } Frame;

static int run(TourPlaceCheck* c, const Frame* f, int n) {
    int reports = 0;
    tour_place_check_reset(c);
    for (int i = 0; i < n; i++) reports += tour_place_check_step(c, f[i].hud, f[i].finished, f[i].rank, f[i].points, f[i].resultsIn);
    return reports;
}

int main(void) {
    TourPlaceCheck c;
    char line[256];

    // A clean 1st: HUD, finish, results and +9 all say 1st.
    const Frame first[] = { { 2, 0, 2, 10, 0 }, { 1, 0, 1, 10, 0 }, { 1, 1, 1, 10, 0 }, { 1, 1, 1, 14, 0 },
                            { 1, 1, 1, 19, 1 }, { 1, 1, 1, 19, 1 } };
    CHECK(run(&c, first, 6) == 1, "a finish is reported exactly once");
    CHECK(tour_place_check_agrees(&c), "clean 1st agrees");
    CHECK(!tour_place_check_hud_moved(&c), "clean 1st: HUD didn't move");
    tour_place_check_format(&c, line, sizeof line);
    CHECK(strstr(line, "HUD 1 before the line, 1 at the line, 1 after; finish 1; results 1; points 10 -> 19 (+9 = place 1): agree"),
          "line reads: %s", line);

    // The HUD's stale copy showed 1st just before the line; the engine says 2nd and pays 6.
    const Frame stale[] = { { 1, 0, 2, 0, 0 }, { 2, 1, 2, 0, 0 }, { 2, 1, 2, 6, 1 } };
    run(&c, stale, 3);
    CHECK(tour_place_check_agrees(&c), "results and points agree on 2nd");
    CHECK(tour_place_check_hud_moved(&c), "the HUD showed 1st before the line");
    tour_place_check_format(&c, line, sizeof line);
    CHECK(strstr(line, "(+6 = place 2): agree (HUD place changed at the line)"), "line reads: %s", line);

    // Points paid for another place than the results show: a mismatch.
    const Frame wrongPoints[] = { { 1, 0, 1, 0, 0 }, { 1, 1, 1, 0, 0 }, { 1, 1, 1, 6, 1 } };
    run(&c, wrongPoints, 3);
    CHECK(!tour_place_check_agrees(&c), "1st paid as 2nd is a mismatch");
    tour_place_check_format(&c, line, sizeof line);
    CHECK(strstr(line, "MISMATCH"), "line reads: %s", line);

    // The place moving after the line (finish 1st, results 2nd): a mismatch.
    const Frame moved[] = { { 1, 0, 1, 0, 0 }, { 1, 1, 1, 0, 0 }, { 2, 1, 2, 6, 1 } };
    run(&c, moved, 3);
    CHECK(!tour_place_check_agrees(&c), "finish and results differing is a mismatch");

    // The HUD still showing another place once the results are in: a mismatch.
    const Frame hudAfter[] = { { 1, 0, 2, 0, 0 }, { 1, 1, 2, 0, 0 }, { 1, 1, 2, 6, 1 } };
    run(&c, hudAfter, 3);
    CHECK(!tour_place_check_agrees(&c), "HUD after the results differing is a mismatch");

    // A lost race (6th): no points, and that agrees.
    const Frame lost[] = { { 6, 0, 6, 3, 0 }, { 6, 1, 6, 3, 0 }, { 6, 1, 6, 3, 1 } };
    run(&c, lost, 3);
    CHECK(tour_place_check_agrees(&c), "6th with no points agrees");
    // ...but points for a lost race don't.
    const Frame lostPaid[] = { { 6, 0, 6, 3, 0 }, { 6, 1, 6, 3, 0 }, { 6, 1, 6, 4, 1 } };
    run(&c, lostPaid, 3);
    CHECK(!tour_place_check_agrees(&c), "6th paid a point is a mismatch");

    // No finish yet, or the results never came: no report.
    const Frame racing[] = { { 3, 0, 3, 0, 0 }, { 3, 0, 3, 0, 0 } };
    CHECK(run(&c, racing, 2) == 0, "nothing before the line");
    const Frame waiting[] = { { 3, 0, 3, 0, 0 }, { 3, 1, 3, 0, 0 }, { 3, 1, 3, 3, 0 } };
    CHECK(run(&c, waiting, 3) == 0, "nothing until the results are in");

    // The HUD's place: the stale copy until the last lap is done, then the rank.
    CHECK(tour_hud_place(2, 0, 1) == 0 && tour_hud_place(3, 0, 1) == 1, "HUD place switches at the last lap");
    CHECK(tour_points_place(9) == 1 && tour_points_place(6) == 2 && tour_points_place(3) == 3 &&
          tour_points_place(1) == 4 && tour_points_place(0) == 0 && tour_points_place(5) == -1, "points to places");

    if (failures) { printf("%d failure(s)\n", failures); return 1; }
    printf("tour_place_check_test: all checks passed\n");
    return 0;
}
