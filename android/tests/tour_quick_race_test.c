// Quick Race results: Race Again and Change Track against the shipped code.
//
// quick_race_results_open (TourMenu.c) and the stock end-of-race exits
// func_802903B0 (Retry) and func_80290388 (Course Change, race_logic.c) are
// copied verbatim at build time (extract_c_function.py). Checked:
//   - neither choice acts before the race is over (RACE_FINISHED), outside a
//     Quick Race, outside a race, or once a way out has begun;
//   - Race Again goes back to RACING, Change Track to course select;
//   - the first choice closes the second, and a repeat of the first, so a
//     double tap or a tap on both buttons leaves exactly one exit;
//   - neither touches the driver, the class or the mode the next race keeps.
#include <stdio.h>

typedef int s32;
typedef unsigned short u16;
typedef unsigned char u8;
#include "../../include/defines.h"

#define RACING 4
#define HMAS_MUSIC 0
static int stops;
static int HMAS_IsPlaying(int s) { (void) s; return 1; }
static void HMAS_Stop(int s) { (void) s; stops++; }

static s32 gTourQuickRace, gGamestate, gRaceState, gIsInQuitToMenuTransition, gQuitToMenuTransitionCounter;
static s32 gGotoMode = -1;
static int gTourComplete;
static s32 gModeSelection = GRAND_PRIX, gCCSelection = 2, gCharacterSelection = 5;
#define false 0

#include "quick_race_engine.inc"

static int failures;
#define CHECK(c, ...) do { if (!(c)) { printf("FAIL: " __VA_ARGS__); printf("\n"); failures++; } } while (0)

static void reset(void) {
    gTourQuickRace = 1; gGamestate = RACING; gRaceState = RACE_FINISHED;
    gIsInQuitToMenuTransition = 0; gQuitToMenuTransitionCounter = 0; gGotoMode = -1; stops = 0;
}

// What TourMenu.c's TOUR_GOAL_QUICK_RETRY / TOUR_GOAL_QUICK_COURSE cases do
// (the workflow pins those two lines to these calls).
static void again(void) { if (quick_race_results_open()) func_802903B0(); }
static void change(void) { if (quick_race_results_open()) func_80290388(); }

int main(void) {
    for (int state = RACE_SETUP; state <= RACE_FINISHED; state++) {
        reset(); gRaceState = state;
        again(); change();
        if (state == RACE_FINISHED) CHECK(gGotoMode == RACING, "results: Race Again acts");
        else CHECK(gGotoMode == -1, "race state %d: nothing acts", state);
    }
    reset(); gTourQuickRace = 0; again(); change();
    CHECK(gGotoMode == -1, "Grand Prix cup: neither Quick Race exit acts");
    reset(); gGamestate = 0; again(); change();
    CHECK(gGotoMode == -1, "not racing: nothing acts");

    reset(); change();
    CHECK(gGotoMode == COURSE_SELECT_MENU_FROM_QUIT && gIsInQuitToMenuTransition == 1,
          "Change Track: the stock Course Change transition");
    again(); change();
    CHECK(gGotoMode == COURSE_SELECT_MENU_FROM_QUIT && stops == 0, "Change Track then any tap: still one exit");

    reset(); again(); again(); change();
    CHECK(gGotoMode == RACING && stops == 1, "Race Again then any tap: still one exit");
    CHECK(gModeSelection == GRAND_PRIX && gCCSelection == 2 && gCharacterSelection == 5 && gTourQuickRace == 1,
          "mode, class, driver and Quick Race kept for the next race");

    if (failures) return 1;
    printf("tour_quick_race_test: Race Again and Change Track act once, only on finished Quick Race results\n");
    return 0;
}
