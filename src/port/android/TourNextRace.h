// Next Race on the Grand Prix results, as a decision with no game state of
// its own, so it can be host-tested (android/tests/tour_next_race_test.c).
//
// The stock results item (MENU_ITEM_TYPE_0AB, func_800AC458) only moves on at
// state 11, on an A that is held after a fresh press, and drops every press
// before that. NEXT RACE is remembered once and acted on when the results get
// there; TourMenu.c feeds the game's values in and applies the outcome.
#pragma once

enum {
    TOUR_NEXT_IDLE = 0,    // nothing asked for
    TOUR_NEXT_WAIT = 1,    // asked; the results aren't at their last step yet
    TOUR_NEXT_ADVANCE = 2, // do what the stock A does at state 11, once
    TOUR_NEXT_DROP = 3,    // forget the request (left the results, or already moved on)
};

#define TOUR_NEXT_RESULTS_READY_STATE 11

// pending:   a NEXT RACE tap is remembered
// possible:  a Grand Prix race's results are up (not practice, not quitting)
// hasItem:   the results item exists
// state:     its state
// ready:     D_800DDB24, the stock gate for state 11
static inline int tour_next_race_decide(int pending, int possible, int hasItem, int state, int ready) {
    if (!pending) return TOUR_NEXT_IDLE;
    if (!possible) return TOUR_NEXT_DROP;
    if (!hasItem || state < TOUR_NEXT_RESULTS_READY_STATE) return TOUR_NEXT_WAIT;
    if (state == TOUR_NEXT_RESULTS_READY_STATE) return ready ? TOUR_NEXT_ADVANCE : TOUR_NEXT_WAIT;
    return TOUR_NEXT_DROP; // past state 11: the game is already on its way
}
