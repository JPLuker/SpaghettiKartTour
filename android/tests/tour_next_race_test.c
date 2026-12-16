// Host test for TourNextRace.h: NEXT RACE is offered only when one tap can
// move on, a tap then acts at once and exactly once, and a tap at any other
// moment is ignored rather than remembered.
#include <stdio.h>
#include <stdlib.h>
#include "../../src/port/android/TourNextRace.h"

static int failures = 0;
#define CHECK(cond, msg) do { if (!(cond)) { printf("FAIL: %s\n", msg); failures++; } } while (0)

// TourMenu.c in miniature: the results item, the tap, and what the app shows.
typedef struct { int state, hasItem, possible, ready, advanced, advances; } Sim;

static int phase(const Sim* s) {
    return tour_results_phase(s->possible, 0, !s->hasItem && s->possible, s->hasItem, s->state, s->ready, s->advanced);
}
// TourUi.updateResults: the button is there only at READY.
static int button_shown(const Sim* s) { return phase(s) == TOUR_RESULTS_READY; }

static int tap(Sim* s) {
    int r = tour_next_race_tap(s->possible, s->hasItem, s->state, s->ready, s->advanced);
    if (r == TOUR_NEXT_ACT) { s->state = 12; s->advanced = 1; s->advances++; }
    return r;
}

int main(void) {
    // A whole stock walk, with a tap attempted on every frame of every step:
    // nothing happens until state 11, where the first tap moves on, once.
    for (int ready = 0; ready <= 1; ready++) {
        Sim s = { 0, 0, 1, 1, 0, 0 };
        int shownBefore11 = 0, actedBefore11 = 0;
        for (int f = 0; f < 20; f++) { if (button_shown(&s)) shownBefore11 = 1; if (tap(&s) == TOUR_NEXT_ACT) actedBefore11 = 1; }
        s.hasItem = 1;
        for (int st = 0; st < 11; st++) {
            s.state = st;
            for (int f = 0; f < 5; f++) {
                if (button_shown(&s)) shownBefore11 = 1;
                if (tap(&s) != TOUR_NEXT_NOT_READY) actedBefore11 = 1;
            }
        }
        CHECK(!shownBefore11, "no NEXT RACE during the finish and the points count");
        CHECK(!actedBefore11 && s.advances == 0, "an early tap does nothing and is not remembered");
        s.state = 11;
        s.ready = ready;
        if (!ready) {
            CHECK(!button_shown(&s) && tap(&s) == TOUR_NEXT_NOT_READY, "state 11 before its gate: no button, tap ignored");
            s.ready = 1;
        }
        CHECK(s.advances == 0, "still nothing queued when the results get there");
        CHECK(button_shown(&s), "NEXT RACE appears at state 11");
        CHECK(tap(&s) == TOUR_NEXT_ACT && s.advances == 1, "one tap moves on");
        CHECK(!button_shown(&s) && phase(&s) == TOUR_RESULTS_ADVANCING, "the button goes once the game moves on");
        for (int i = 0; i < 10; i++) CHECK(tap(&s) == TOUR_NEXT_ALREADY, "more taps are ignored");
        s.state = 13;
        CHECK(tap(&s) == TOUR_NEXT_ALREADY && s.advances == 1, "exactly one advance");
    }
    // No tap: the results wait at state 11 (the stock game waits for A too).
    { Sim s = { 11, 1, 1, 1, 0, 0 }; for (int f = 0; f < 1000; f++) CHECK(button_shown(&s), "waits with the button up"); }
    // Not Grand Prix results (practice, Time Trials, racing, quitting): ignored.
    { Sim s = { 11, 1, 0, 1, 0, 0 }; CHECK(tap(&s) == TOUR_NEXT_NOT_RESULTS && s.advances == 0, "outside GP results: ignored");
      CHECK(phase(&s) == TOUR_RESULTS_NONE, "and no results phase"); }
    // The stock A got there first (past state 11): no second advance.
    { Sim s = { 12, 1, 1, 1, 0, 0 }; CHECK(tap(&s) == TOUR_NEXT_ALREADY, "past state 11: ignored"); }

    // The phases themselves.
    CHECK(tour_results_phase(0, 0, 0, 1, 11, 1, 0) == TOUR_RESULTS_NONE, "not Grand Prix: nothing");
    CHECK(tour_results_phase(1, 0, 0, 0, 0, 0, 0) == TOUR_RESULTS_FINISHING, "finish camera");
    CHECK(tour_results_phase(1, 0, 1, 0, 0, 0, 0) == TOUR_RESULTS_COUNTING, "race card up: counting");
    CHECK(tour_results_phase(1, 0, 1, 1, 10, 1, 0) == TOUR_RESULTS_COUNTING, "scoreboard before state 11: counting");
    CHECK(tour_results_phase(1, 0, 1, 1, 11, 1, 0) == TOUR_RESULTS_READY, "state 11 with the gate open: ready");
    CHECK(tour_results_phase(1, 0, 1, 1, 12, 0, 0) == TOUR_RESULTS_ADVANCING, "past state 11: advancing");
    CHECK(tour_results_phase(1, 1, 0, 0, 0, 0, 0) == TOUR_RESULTS_LOST, "lose menu: lost");

    if (failures) { printf("%d failure(s)\n", failures); return 1; }
    printf("tour_next_race_test: all passed\n");
    return 0;
}
