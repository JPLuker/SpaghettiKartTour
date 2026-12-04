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

// ---- What the Grand Prix results screen shows (TOUR_SLOT_RESULTS_PHASE) ----
//
// The app's results screen follows the stock items rather than guessing: it
// only says LOADING once the game has actually started moving on.
enum {
    TOUR_RESULTS_NONE = 0,      // not on Grand Prix results (racing, Time Trials, practice)
    TOUR_RESULTS_FINISHING = 1, // race over, the game's finish camera is still running
    TOUR_RESULTS_COUNTING = 2,  // the stock scoreboard is up and still counting
    TOUR_RESULTS_READY = 3,     // the scoreboard waits for A (state 11): Next Race acts now
    TOUR_RESULTS_ADVANCING = 4, // the game is on its way to the next race or the cup's end
    TOUR_RESULTS_LOST = 5,      // finished 5th or worse: the stock Retry / Quit menu
};

// grandPrix:  a Grand Prix race (not practice) is on the results side of the race
// lostMenu:   the stock lose menu (MENU_ITEM_TYPE_0AC) exists
// raceCard:   the race's own results card (MENU_ITEM_TYPE_0AA) exists
// board:      the scoreboard (MENU_ITEM_TYPE_0AB) exists, in state boardState
// ready:      D_800DDB24, the stock gate for state 11
// advanced:   Next Race was acted on for this results screen
static inline int tour_results_phase(int grandPrix, int lostMenu, int raceCard, int board, int boardState, int ready,
                                     int advanced) {
    if (!grandPrix) return TOUR_RESULTS_NONE;
    if (lostMenu) return TOUR_RESULTS_LOST;
    if (advanced || (board && boardState > TOUR_NEXT_RESULTS_READY_STATE)) return TOUR_RESULTS_ADVANCING;
    if (board && boardState == TOUR_NEXT_RESULTS_READY_STATE && ready) return TOUR_RESULTS_READY;
    if (board || raceCard) return TOUR_RESULTS_COUNTING;
    return TOUR_RESULTS_FINISHING;
}
