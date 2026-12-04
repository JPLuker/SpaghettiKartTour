// Host test for TourNextRace.h: one NEXT RACE tap advances exactly once, at
// the results' last step, however early or often it's tapped.
#include <stdio.h>
#include <stdlib.h>
#include "../../src/port/android/TourNextRace.h"

static int failures = 0;
#define CHECK(cond, msg) do { if (!(cond)) { printf("FAIL: %s\n", msg); failures++; } } while (0)

// A tiny model of TourMenu.c's loop: pending flag + decide + apply.
typedef struct { int pending, advances, state, hasItem, possible, ready; } Sim;

static void tap(Sim* s) { if (s->possible) s->pending = 1; }

static void frame(Sim* s) {
    switch (tour_next_race_decide(s->pending, s->possible, s->hasItem, s->state, s->ready)) {
        case TOUR_NEXT_ADVANCE: s->advances++; s->state = 12; s->pending = 0; break;
        case TOUR_NEXT_DROP: s->pending = 0; break;
        default: break;
    }
}

// The stock results walk: no item during the finish camera, then states 0..11.
static void results_sequence(Sim* s, int tapAtStep, int extraTaps) {
    int step = 0;
    s->hasItem = 0;
    for (int f = 0; f < 30; f++, step++) { if (step == tapAtStep) { tap(s); for (int i = 0; i < extraTaps; i++) tap(s); } frame(s); }
    s->hasItem = 1;
    for (int st = 0; st <= 11; st++) {
        s->state = st;
        for (int f = 0; f < 10; f++, step++) {
            if (step == tapAtStep) { tap(s); for (int i = 0; i < extraTaps; i++) tap(s); }
            frame(s);
            if (s->state == 12) return;
        }
    }
}

int main(void) {
    // Tapped during the finish camera, mid-count, and at the last step; with repeated taps.
    int taps[] = { 0, 15, 45, 90, 125 };
    for (unsigned i = 0; i < sizeof taps / sizeof taps[0]; i++) {
        for (int extra = 0; extra <= 5; extra += 5) {
            Sim s = { 0, 0, 0, 0, 1, 1 };
            results_sequence(&s, taps[i], extra);
            char msg[96];
            snprintf(msg, sizeof msg, "tap at step %d (+%d taps) advances exactly once", taps[i], extra);
            CHECK(s.advances == 1, msg);
            CHECK(s.pending == 0, "nothing left queued after the advance");
            // Frames after the advance do nothing more, even with more taps.
            tap(&s); frame(&s); frame(&s);
            CHECK(s.advances == 1, "no second advance once the game has moved on");
        }
    }
    // Never tapped: never advances.
    { Sim s = { 0, 0, 0, 0, 1, 1 }; results_sequence(&s, -1, 0); CHECK(s.advances == 0, "no tap, no advance"); }
    // The stock gate closed at state 11: wait, then go when it opens.
    { Sim s = { 1, 0, 11, 1, 1, 0 }; frame(&s); CHECK(s.advances == 0 && s.pending, "waits for D_800DDB24");
      s.ready = 1; frame(&s); CHECK(s.advances == 1, "goes when the gate opens"); }
    // Leaving the results (quit, Time Trials, practice) forgets the request.
    { Sim s = { 1, 0, 5, 1, 0, 1 }; frame(&s); CHECK(s.pending == 0 && s.advances == 0, "dropped when not possible"); }
    // A tap when results aren't up isn't remembered.
    { Sim s = { 0, 0, 0, 0, 0, 1 }; tap(&s); CHECK(s.pending == 0, "no request outside GP results"); }
    // Already past state 11 (stock A got there first): dropped, no double advance.
    { Sim s = { 1, 0, 13, 1, 1, 1 }; frame(&s); CHECK(s.pending == 0 && s.advances == 0, "dropped past the last step"); }

    if (failures) { printf("%d failure(s)\n", failures); return 1; }
    printf("tour_next_race_test: all passed\n");
    return 0;
}
