// Next Race on the Grand Prix results, as decisions with no game state of
// their own, so they can be host-tested (android/tests/tour_next_race_test.c,
// tour_next_race_engine_test.c).
//
// The stock results item (MENU_ITEM_TYPE_0AB, func_800AC458) walks through the
// finish and the points count on its own timers and only waits for the player
// at state 11 (a fresh A, gated by D_800DDB24). The app shows NEXT RACE only
// there (TOUR_RESULTS_READY below), and a tap acts at once: it does what the
// stock A does at state 11, exactly once. A tap at any other moment is
// ignored, never remembered for later.
#pragma once

#define TOUR_NEXT_RESULTS_READY_STATE 11

enum {
    TOUR_NEXT_ACT = 1,         // do what the stock A does at state 11, now
    TOUR_NEXT_NOT_RESULTS = 2, // not on Grand Prix results (practice, Time Trials, racing, quitting)
    TOUR_NEXT_NOT_READY = 3,   // the results are still finishing or counting: ignored
    TOUR_NEXT_ALREADY = 4,     // the game is already on its way: ignored
};

// possible:  a Grand Prix race's results are up (not practice, not quitting)
// hasItem:   the results item exists, in state `state`
// ready:     D_800DDB24, the stock gate for state 11
// advanced:  Next Race already acted on these results
static inline int tour_next_race_tap(int possible, int hasItem, int state, int ready, int advanced) {
    if (!possible) return TOUR_NEXT_NOT_RESULTS;
    if (advanced || (hasItem && state > TOUR_NEXT_RESULTS_READY_STATE)) return TOUR_NEXT_ALREADY;
    if (hasItem && state == TOUR_NEXT_RESULTS_READY_STATE && ready) return TOUR_NEXT_ACT;
    return TOUR_NEXT_NOT_READY;
}

// ---- What the Grand Prix results screen shows (TOUR_SLOT_RESULTS_PHASE) ----
//
// The app's results screen follows the stock items rather than guessing: no
// NEXT RACE while the game finishes or counts, and the button only at READY.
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
