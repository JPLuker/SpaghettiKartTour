#pragma once

// Shared between the game thread (TourMenu.c) and the JNI bridge
// (AndroidBridge.cpp). Plain C so both sides can include it.

#include <stdint.h>

#ifdef __cplusplus
extern "C" {
#endif

// What the player is looking at, as the Android layer needs to know it.
enum TourScreen {
    TOUR_SCREEN_OTHER = 0,   // intro logos, options, data, ending: generic touch
    TOUR_SCREEN_RACE = 1,    // racing, including grid and countdown
    TOUR_SCREEN_PAUSED = 2,  // in-race pause menu is open
    TOUR_SCREEN_TITLE = 3,   // "press start"
    TOUR_SCREEN_MODE = 4,    // players, mode, class and OK
    TOUR_SCREEN_DRIVER = 5,  // character grid
    TOUR_SCREEN_COURSE = 6,  // cup and course
    TOUR_SCREEN_RESULTS = 7, // race over: results, podium menus
    TOUR_SCREEN_INTRO = 8,   // startup logos; Android shows its own opening instead
    TOUR_SCREEN_PODIUM = 9,  // native cup ceremony, with a dedicated exit
};

// Snapshot slots. Kotlin reads these by index (TourState.kt mirrors them).
enum TourSlot {
    TOUR_SLOT_SCREEN,
    TOUR_SLOT_STEP,
    TOUR_SLOT_MODE,
    TOUR_SLOT_PLAYERS,
    TOUR_SLOT_MODE_COLUMN,
    TOUR_SLOT_MODE_COUNT,
    TOUR_SLOT_MODE_ID0,
    TOUR_SLOT_MODE_ID1,
    TOUR_SLOT_MODE_ID2,
    TOUR_SLOT_SUB_COLUMN,
    TOUR_SLOT_SUB_COUNT,
    TOUR_SLOT_GRID_CURSOR,
    TOUR_SLOT_GRID_SELECTED,
    TOUR_SLOT_CUP,
    TOUR_SLOT_CUP_COUNT,
    TOUR_SLOT_COURSE,
    TOUR_SLOT_COURSE_COUNT,
    TOUR_SLOT_STARTED,
    TOUR_SLOT_BUSY, // fading or a menu goal still pending
    TOUR_SLOT_EXTRA, // extra (mirror) mode unlocked: menus use the sunset backdrop
    TOUR_SLOT_CUP_RACE,       // Grand Prix race within the cup, 0..3
    TOUR_SLOT_RESULT_OPTIONS, // Time Trials end menu: bit n = option n offered (Retry..Save ghost), 0 = not up
    TOUR_SLOT_RESULT_CURSOR,  // its highlighted option
    TOUR_SLOT_PRACTICE,       // 1 while a Practice Drive race is running
    TOUR_SLOT_HELD_ITEM,      // player one's held item (ITEM_* id), 0 for none
    TOUR_SLOT_DRIFTING,       // player one is drifting (DRIFTING_EFFECT)
    TOUR_SLOT_RACE_STATE,     // gRaceState
    TOUR_SLOT_LAP,            // player one's lap, 1..3; 4 once finished
    TOUR_SLOT_TIME,           // race time in hundredths
    TOUR_SLOT_LAP_TIME,       // the lap just completed, in hundredths, while the game flashes it; -1 otherwise
    TOUR_SLOT_SPEED,          // player one's speed on the speedometer's scale (speed / 18 * 216), rounded
    TOUR_SLOT_RESULTS_PHASE,  // Grand Prix results: TOUR_RESULTS_* (TourNextRace.h)
    TOUR_SLOT_LIGHTS,         // starting lights shown: 0 none yet, 1-2 red, 3 green (Lakitu.cpp)
    TOUR_SLOT_SCENERY,        // 1 while a course-art capture race is running (no UI over it, muted)
    TOUR_SLOT_PLACE,          // player one's finishing place this race, 1..8 (results), 0 otherwise
    // Grand Prix results, by this race's finishing order: TOUR_STANDING_FIELDS
    // values per place (character, flags, points this race, cup total).
    TOUR_SLOT_STANDINGS,
    // Player one's item box (TourUi's item control): what can still be used,
    // counting what has already been put out (orbiting triple shells, a
    // trailing banana bunch), how many of it are left (0: one, or not known),
    // and whether the item roulette is spinning.
    TOUR_SLOT_USABLE_ITEM = TOUR_SLOT_STANDINGS + 8 * 4,
    TOUR_SLOT_ITEM_COUNT,
    TOUR_SLOT_ITEM_ROLLING,
    // 1 from Practice Drive being asked for until its race is running: the app
    // shows its loading cover, never the course picker the game passes through.
    TOUR_SLOT_PRACTICE_LOADING,
    TOUR_SLOT_BACKING_UP,      // the game has actually engaged reverse
    TOUR_SLOT_QUICK_RACE,     // single race using the GP grid, not a cup
    // Player one's lap splits this race: the game clock (hundredths) when each
    // of laps 1..3 was completed, as the game records it (lapCompletionTimes);
    // -1 for a lap not completed yet, and outside a race.
    TOUR_SLOT_SPLIT1,
    TOUR_SLOT_SPLIT2,
    TOUR_SLOT_SPLIT3,
    TOUR_SLOT_RULES,          // the race rules in effect (tour_rules_signature, TourSplits.h)
    TOUR_SLOT_COUNT
};

// Game-thread mode flag, maintained by TourMenu.c.
extern int gTourQuickRace;

#define TOUR_STANDING_FIELDS 4
#define TOUR_STANDING_HUMAN 1  // flags: this racer is the player
#define TOUR_STANDING_SCORED 2 // flags: this race's points count (the player finished 4th or better)

// Goals the Android menus ask for. The game thread walks the stock menu's own
// cursor there with ordinary button presses, so every sound, animation and
// rule of the original menus still applies.
enum TourGoalKind {
    TOUR_GOAL_NONE = 0,
    TOUR_GOAL_PRESS = 1,   // value: N64 button mask
    TOUR_GOAL_PLAYERS = 2, // value: 1..4
    TOUR_GOAL_MODE = 3,    // value: mode column; confirm opens it
    TOUR_GOAL_SUB = 4,     // value: class / sub option; confirm accepts it
    TOUR_GOAL_DRIVER = 5,  // value: grid slot 1..8; confirm picks the driver
    TOUR_GOAL_CUP = 6,     // value: cup index; confirm opens it
    TOUR_GOAL_COURSE = 7,  // value: position in cup; confirm accepts it
    TOUR_GOAL_MAIN_BUTTON = 8, // value: L_TRIG (Option) or R_TRIG (Data) on Game Select
    TOUR_GOAL_RESULT_OPTION = 9, // value: end-menu option 0..5 (Retry, Course, Driver, Quit, Replay, Save ghost);
                                 // Time Trials' end menu, or a lost Grand Prix race's Retry / Quit
    TOUR_GOAL_QUIT = 10,         // leave the race or results for Game Select, as the pause menu's Quit does
    TOUR_GOAL_PRACTICE = 11,     // start a Practice Drive from the title or menus
    TOUR_GOAL_PRACTICE_ITEM = 12, // value: ITEM_* id to hand the player during a Practice Drive
    // Direct game actions from SpaghettiKartTour's own screens: each does what
    // the stock menu's confirm does, in one step, without moving its cursor.
    TOUR_GOAL_START = 13,        // value: mode * 16 + sub (GP: class 0..3; TT: 0 Begin, 1 Records) -> driver select
    TOUR_GOAL_DRIVER_START = 14, // value: grid slot 1..8 -> course select
    TOUR_GOAL_COURSE_START = 15, // value: cup * 16 + course (course ignored in Grand Prix) -> race
    TOUR_GOAL_NEXT_RACE = 16,    // Grand Prix results: on to the next race (or the cup's end), once
    TOUR_GOAL_SCENERY = 17,      // value: cup * 4 + course; a muted, unsaved run to the grid for course art
    TOUR_GOAL_EXIT_PODIUM = 18, // return after the completed cup has been saved
    TOUR_GOAL_PREVIEW_PODIUM = 19, // private tester only, from the title
    TOUR_GOAL_QUICK_RACE = 20,     // pick class, then driver and one course
    TOUR_GOAL_QUICK_RETRY = 21,    // retry the same standalone race
    TOUR_GOAL_QUICK_COURSE = 22,   // standalone race results: back to course select, same driver and class
};

// Local Achievements facts (TourAchievements.c, Achievements.kt): 16 trophies
// (cc-major), 16 best Time Trials times, then the last finished cup's serial,
// cup, class, rank, points and driver.
#define ACHIEVEMENT_FACTS 38

// Course and cup names for the race intro banner (game thread fills them).
const char* android_tour_course_name(void);
const char* android_tour_cup_name(void);

typedef struct TourFrame {
    int racing;  // grid, countdown or race, unpaused, player in control
    int started; // engine has passed GO (start_race)
    int pauseReady;
    int snapshot[TOUR_SLOT_COUNT];
} TourFrame;

// Game thread -> bridge, once per frame. Fills the pad and returns the pause
// option to apply this frame (index into the mode's pause list), or -1.
int android_tour_poll(const TourFrame* frame, uint16_t* buttons, int8_t* x, int8_t* y);
// Game thread: the current menu goal, if any (returns kind).
int android_tour_goal(int* value, int* confirm);
void android_tour_goal_done(void);
// Game thread: queue one press for the menu walker (released next frame).
void android_tour_press(uint16_t button);
// Game thread: true while a queued press is still being delivered.
int android_tour_pressing(void);

#ifdef __cplusplus
}
#endif
