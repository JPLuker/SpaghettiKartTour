#include "tour_cpu_difficulty.h"
#include <assert.h>

int main(void) {
    assert(tour_cpu_level(-1) == TOUR_CPU_STANDARD);
    assert(tour_cpu_level(4) == TOUR_CPU_STANDARD);
    assert(tour_cpu_item_cooldown(0) > tour_cpu_item_cooldown(1));
    assert(tour_cpu_item_cooldown(1) > tour_cpu_item_cooldown(2));
    for (int level = 0; level <= 2; ++level) {
        assert(tour_cpu_item_limit(level) == level + 2);
        for (int cc = 0; cc < 4; ++cc) {
            float base = 4.5f + cc * .5f;
            float field = tour_cpu_target(base, 8.0f, level, -1, 0.0f);
            if (level == 0) assert(field < base);
            if (level == 1) assert(field == base);
            if (level == 2) assert(field > base);
            assert(tour_cpu_target(base, 8.0f, level, -1, 0.5f) == field);
            for (int slot = 0; slot < 2; ++slot) {
                float close = tour_cpu_target(base, 8.0f, level, slot, 0.0f);
                float prev = close;
                assert(close > field && close <= base * 1.076f);
                assert(tour_cpu_target(base, 8.0f, level, slot, -0.5f) == close);
                for (int i = 0; i <= 1000; ++i) {
                    float pace = tour_cpu_target(base, 8.0f, level, slot, i / 1000.0f);
                    assert(pace <= prev && pace >= field);
                    prev = pace;
                }
                assert(tour_cpu_target(base, 8.0f, level, slot, 0.5f) == field);
                assert(tour_cpu_target(base, 4.0f, level, slot, 0.0f) == 4.0f);
            }
        }
        assert(tour_cpu_target(1.0f, 8.0f, level, 0, 0.0f) == 1.0f);
    }
    return 0;
}
