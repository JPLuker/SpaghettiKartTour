// Time Trial splits: what the snapshot hands the app (TourSplits.h, shipped as is).
#include <stdio.h>
#include "../../src/port/android/TourSplits.h"

static int failures;
#define CHECK(c, ...) do { if (!(c)) { printf("FAIL: " __VA_ARGS__); printf("\n"); failures++; } } while (0)

int main(void) {
    uint32_t times[3] = { 3012, 6150, 9230 };
    int out[3];
    for (int done = 0; done <= 3; done++) {
        tour_lap_splits(done, times, out);
        for (int i = 0; i < 3; i++)
            CHECK(out[i] == (i < done ? (int) times[i] : -1), "%d laps done: split %d", done, i);
    }
    tour_lap_splits(3, 0, out);
    CHECK(out[0] == -1 && out[1] == -1 && out[2] == -1, "outside a race: none");

    int base = tour_rules_signature(0, 0, 150.0f, 0, 0.0f, 0);
    CHECK(base == 0, "default rules are 0");
    // Anything that changes a lap changes the signature...
    int seen[8], n = 0;
    seen[n++] = base;
    seen[n++] = tour_rules_signature(1, 0, 150.0f, 0, 0.0f, 0);
    seen[n++] = tour_rules_signature(0, 1, 150.0f, 0, 0.0f, 0);
    seen[n++] = tour_rules_signature(0, 1, 200.0f, 0, 0.0f, 0);
    seen[n++] = tour_rules_signature(0, 0, 150.0f, 1, 0.0f, 0);
    seen[n++] = tour_rules_signature(0, 0, 150.0f, 1, -20.0f, 0);
    seen[n++] = tour_rules_signature(0, 0, 150.0f, 0, 0.0f, 1);
    for (int i = 0; i < n; i++) {
        CHECK(seen[i] >= 0, "signature %d never negative", i);
        for (int j = 0; j < i; j++) CHECK(seen[i] != seen[j], "signatures %d and %d differ", i, j);
    }
    // ...and what doesn't, doesn't: a custom class value or a minimum height that is switched off.
    CHECK(tour_rules_signature(0, 0, 999.0f, 0, 40.0f, 0) == base, "unused values ignored");
    if (failures) return 1;
    printf("tour_splits_test: splits and rule signatures as the app expects\n");
    return 0;
}
