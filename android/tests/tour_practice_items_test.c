// Practice Drive items (Joseph's 1104 playtest: an item box showed before the
// item lesson). Runs the game's own Time Trials mushroom grant
// (func_8005995C, src/code_80057C60.c) and the practice item goal
// (tour_practice_holds_items, practice_item_goal, TourMenu.c), copied out of
// the sources at build time (extract_c_function.py), frame by frame.
//
// Built with __ANDROID__ (the Android rule) and without (stock):
//   - Practice Drive (Android): no item at the start or as a refill before the
//     lesson; the lesson's goal gives exactly the green shell; once it is
//     thrown no mushroom ever appears; the lock is gone after the lesson.
//   - The lesson's goal does nothing before GO or while paused.
//   - Any other Time Trials race: the stock three mushrooms (one, then two
//     refills), in both builds.
#include <assert.h>
#include <stdio.h>

typedef signed char s8;
typedef short s16;
typedef int s32;
typedef unsigned short u16;

#include "../../include/defines.h"

typedef struct { u16 type; s32 currentItemCopy; } Player;
typedef struct { s8 unk_75; } hud_player;

static Player players[8];
Player* gPlayerOne = players;
hud_player playerHUD[8];
s8 D_80165890;
s32 gGamestate, gRaceState, gIsGamePaused;
int gTourPractice, gTourPracticeItemsLocked;
static int granted = -1, consumed;

static void consume_item(s32 playerId) { consumed++; players[playerId].currentItemCopy = ITEM_NONE; }
static void func_8007ABFC(s32 playerId, s32 item) { granted = item; players[playerId].currentItemCopy = item; }

#ifdef __ANDROID__
int tour_practice_holds_items(void);
#include "practice_items_tour.inc"
#endif
#include "practice_items_engine.inc"

/** A new race of [frames] frames, the mushroom grant run every frame as the race loop does. */
static void race_start(int practice) {
    for (int i = 0; i < 8; i++) { players[i].type = PLAYER_INVISIBLE_OR_BOMB; players[i].currentItemCopy = ITEM_NONE; playerHUD[i].unk_75 = 0; }
    gTourPractice = practice;
#ifdef __ANDROID__
    gTourPracticeItemsLocked = practice; // start_practice (checked in CI: it sets both)
#endif
    gGamestate = RACING;
    gRaceState = 2; // staging
    gIsGamePaused = 0;
    granted = -1;
    consumed = 0;
    D_80165890 = 1; // the race's start (code_8006E9C0.c)
}

static void frames(int n) { for (int i = 0; i < n; i++) func_8005995C(); }

/** Uses player one's item, as a throw or a boost does. */
static void use_item(void) { players[0].currentItemCopy = ITEM_NONE; }

static int mushrooms_over_race(void) {
    int got = 0;
    for (int i = 0; i < 6; i++) {
        frames(3);
        if (players[0].currentItemCopy == ITEM_MUSHROOM) { got++; use_item(); }
    }
    return got;
}

int main(void) {
    // Any other Time Trials race: the stock three mushrooms, both builds.
    race_start(0);
    assert(mushrooms_over_race() == 3);

#ifdef __ANDROID__
    // Practice Drive, before the lesson: nothing at the start, nothing later.
    race_start(1);
    assert(tour_practice_holds_items());
    frames(30);
    assert(players[0].currentItemCopy == ITEM_NONE);
    assert(playerHUD[0].unk_75 == 0);
    gRaceState = RACE_IN_PROGRESS;
    frames(300); // steering and drifting lessons
    assert(players[0].currentItemCopy == ITEM_NONE);

    // The lesson's goal does nothing before GO or while paused.
    gRaceState = 2;
    practice_item_goal(ITEM_GREEN_SHELL);
    assert(granted == -1 && tour_practice_holds_items());
    gRaceState = RACE_IN_PROGRESS;
    gIsGamePaused = 1;
    practice_item_goal(ITEM_GREEN_SHELL);
    assert(granted == -1 && tour_practice_holds_items());
    gIsGamePaused = 0;

    // The item lesson: exactly the green shell, nothing else, and the lock is gone.
    practice_item_goal(ITEM_GREEN_SHELL);
    assert(granted == ITEM_GREEN_SHELL && players[0].currentItemCopy == ITEM_GREEN_SHELL);
    assert(consumed == 0); // nothing held to make way for
    assert(!tour_practice_holds_items());
    frames(10);
    assert(players[0].currentItemCopy == ITEM_GREEN_SHELL);
    use_item(); // thrown forward
    frames(60);
    assert(players[0].currentItemCopy == ITEM_NONE); // no mushroom refills afterwards
    practice_item_goal(ITEM_GREEN_SHELL);        // the throw-behind lesson's shell
    assert(players[0].currentItemCopy == ITEM_GREEN_SHELL);

    // Outside Practice Drive the lock never applies, even if left set.
    race_start(0);
    gTourPracticeItemsLocked = 1;
    assert(!tour_practice_holds_items());
    assert(mushrooms_over_race() == 3);
    puts("practice items: none before the lesson, the lesson's shell works, other races unchanged");
#else
    puts("practice items (stock): Time Trials mushrooms unchanged");
#endif
    return 0;
}
