#ifndef TOUR_CPU_DIFFICULTY_H
#define TOUR_CPU_DIFFICULTY_H

enum TourCpuLevel { TOUR_CPU_EASY, TOUR_CPU_STANDARD, TOUR_CPU_HARD };

static inline int tour_cpu_level(int saved) {
    return saved >= TOUR_CPU_EASY && saved <= TOUR_CPU_HARD ? saved : TOUR_CPU_STANDARD;
}

static inline int tour_cpu_item_cooldown(int level) {
    const int ticks[] = {760, 601, 540};
    return ticks[tour_cpu_level(level)];
}

static inline int tour_cpu_item_limit(int level) {
    const int limits[] = {2, 3, 4};
    return limits[tour_cpu_level(level)];
}

// Targets use the course's stock CC and corner speeds. No assigned finishing
// places or extra chase speed. Scripted slow sections retain their own targets.
static inline float tour_cpu_target(float base, float top, int level, int rival, float lead) {
    if (base < 4.0f || top <= 0.0f) return base;
    const float paceScale[] = {0.92f, 1.0f, 1.045f};
    float edge = rival == 0 ? 0.03f : rival == 1 ? 0.02f : 0.0f;
    if ((rival == 0 || rival == 1) && lead > 0.125f) {
        float blend = (lead - 0.125f) / 0.25f;
        if (blend > 1.0f) blend = 1.0f;
        // Lose the rival-specific edge; don't slow a driver below field pace.
        edge *= 1.0f - blend;
    }
    float pace = base * (paceScale[tour_cpu_level(level)] + edge);
    return pace < top ? pace : top;
}

#endif
