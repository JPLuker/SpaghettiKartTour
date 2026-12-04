// Next Race against the game's own code, not a model of it.
//
// The stock GP results item (func_800AC458, src/menu_items.c) and the Android
// step that drives it (next_race_possible / next_race_step, TourMenu.c) are
// copied verbatim from the sources at build time (extract_c_function.py) and
// run together frame by frame. Only the globals they touch are stubbed here.
// Checked over many random runs:
//   - any number of NEXT RACE taps, at any moment from the finish on, moves to
//     the next course exactly once (one state 11 -> 12, one D_8015F894 = 4,
//     one next-course sound);
//   - stray A presses on the results (the game's own way on) never add a
//     second advance on top of a tap;
//   - no tap left over carries into the next race's results;
//   - points are paid out exactly once, from gGPPointRewards by rank.
#include <stdio.h>
#include <stdlib.h>
#include <string.h>

typedef signed char s8;
typedef short s16;
typedef int s32;
typedef unsigned char u8;
typedef unsigned short u16;
typedef unsigned int u32;
typedef float f32;

#include "../../include/defines.h"

typedef struct {
    s32 type, state, subState, column, row;
    u8 priority, visible;
    s16 unk16;
    s32 D_8018DEE0_index, param1, param2;
    f32 paramf;
} MenuItem;
typedef struct { s32 screenStartX, screenStartY; } ScreenCtx;
typedef struct { u16 type; s16 characterId; } Player;

#define ARRAY_COUNT(a) ((s32) (sizeof(a) / sizeof((a)[0])))
#define MENU_ITEM_TYPE_0AB 0xAB
#define SOUND_ACTION_COUNT_SCORE 1
#define SOUND_ACTION_NEXT_COURSE 2
#define RACING 4

// --- globals the copied functions read and write ----------------------------
static ScreenCtx sOne, sTwo;
static ScreenCtx* gScreenOneCtx = &sOne;
static ScreenCtx* gScreenTwoCtx = &sTwo;
static const s8 gGPPointRewards[] = { 9, 6, 3, 1 }; // as src/menu_items.c
static s8 sGPPointsCopy[4];
static s8 gGPPointsByCharacterId[8];
static s16 gGPCurrentRacePlayerIdByRank[8];
static s16 gCharacterIdByGPOverallRank[8];
static s16 gGetPlayerByCharacterId[8];
static Player gPlayers[8];
static s32 gPlayerCount = 1;
static s32 gCourseIndexInCup;
static s32 D_8018D9D8;   // "A held after a fresh press" (render pass)
static s32 D_800DDB24 = 1;
static s32 D_8015F894;
static s32 gGamestate = RACING, gModeSelection = GRAND_PRIX, gRaceState = RACE_FINISHED;
static s32 gTourPractice, gIsInQuitToMenuTransition;
static int nextSounds, advancesTo4, pressesCleared;
static void play_sound2(s32 id) { if (id == SOUND_ACTION_NEXT_COURSE) nextSounds++; }
static void func_800921B4(void) { pressesCleared++; D_8018D9D8 = 0; }
static void func_800B536C(s32 i) { (void) i; }
static void func_800CA330(u32 x) { (void) x; }
static MenuItem sItem;
static int sItemLive;
static MenuItem* find_menu_items(s32 type) { return (type == MENU_ITEM_TYPE_0AB && sItemLive) ? &sItem : NULL; }

#include "../../src/port/android/TourNextRace.h"
static void android_tour_diag(const char* fmt, ...) { (void) fmt; } // the opt-in race log (TourDiag.c)
static int sNextRacePending;
static int sNextRaceAdvanced; // TourMenu.c: Next Race acted on for these results (reported as ADVANCING)
#include "next_race_engine.inc" // func_800AC458, next_race_possible, next_race_step

// TourMenu.c apply_goal, case TOUR_GOAL_NEXT_RACE (CI checks the source line still reads so).
static void tap(void) { if (next_race_possible()) sNextRacePending = 1; }

static int failures;
#define CHECK(c, ...) do { if (!(c)) { printf("FAIL: " __VA_ARGS__); printf("\n"); failures++; } } while (0)

// One race's results, from the finish camera to the next course.
// tapFrames: frames on which NEXT RACE is tapped (any number, any time);
// strayA: chance per frame of a one-frame A from the game's own input.
static int run_results(unsigned* seed, int taps, int strayA, int stepFirst, int expectTap) {
    int start4 = advancesTo4, startSounds = nextSounds;
    s32 pointsBefore = gGPPointsByCharacterId[0];
    memset(&sItem, 0, sizeof sItem);
    sItem.type = MENU_ITEM_TYPE_0AB;
    sItemLive = 0;
    gRaceState = RACE_CALCULATE_RANKS;
    int tapAt[16];
    for (int i = 0; i < taps; i++) tapAt[i] = rand_r(seed) % 900;
    int advancedAt = -1, firstTap = -1;
    // The app repeats the request every ~30 frames (500 ms) after the first tap
    // until the results go away, including after the game has moved on.
    for (int f = 0; f < 1200 && (advancedAt < 0 || f < advancedAt + 90); f++) {
        if (f == 1) gRaceState = RACE_FINISHED;
        if (f == 120) sItemLive = 1; // the results item appears after the finish camera
        for (int i = 0; i < taps; i++) if (tapAt[i] == f) { tap(); if (firstTap < 0) firstTap = f; }
        if (firstTap >= 0 && (f - firstTap) % 30 == 0) tap();
        D_8018D9D8 = (strayA && (rand_r(seed) % 100) < strayA) ? 1 : 0;
        if (stepFirst) next_race_step();
        if (sItemLive) func_800AC458(&sItem);
        if (!stepFirst) next_race_step();
        if (D_8015F894 == 4) { advancesTo4++; D_8015F894 = 0; if (advancedAt < 0) advancedAt = f; }
    }
    // The next course loads: the results item is gone, the race restarts.
    sItemLive = 0;
    gRaceState = RACE_IN_PROGRESS;
    for (int f = 0; f < 30; f++) next_race_step();
    CHECK(advancesTo4 - start4 == (advancedAt >= 0), "one advance at most (got %d)", advancesTo4 - start4);
    CHECK(nextSounds - startSounds == (advancedAt >= 0), "one next-course sound per advance");
    CHECK(sNextRacePending == 0, "no NEXT RACE tap carries into the next race");
    if (expectTap) CHECK(advancedAt >= 0, "a NEXT RACE tap always advances (taps=%d stray=%d)", taps, strayA);
    if (advancedAt >= 0) CHECK(gGPPointsByCharacterId[0] - pointsBefore == 9, "points paid once: +9 for 1st");
    return advancedAt >= 0;
}

int main(void) {
    unsigned seed = 12345;
    gGPCurrentRacePlayerIdByRank[0] = 0; // player one won; ranks 1-3 are CPUs
    for (int i = 0; i < 8; i++) { gPlayers[i].characterId = (s16) i; gGetPlayerByCharacterId[i] = (s16) i; }
    for (int i = 1; i < 8; i++) gGPCurrentRacePlayerIdByRank[i] = (s16) i;
    int runs = 0;
    for (int stepFirst = 0; stepFirst < 2; stepFirst++)
        for (int taps = 1; taps <= 12; taps++)
            for (int strayA = 0; strayA <= 20; strayA += 5)
                for (int rep = 0; rep < 40; rep++, runs++) {
                    gCourseIndexInCup = rep % 3;
                    memset(gGPPointsByCharacterId, 0, sizeof gGPPointsByCharacterId);
                    run_results(&seed, taps, strayA, stepFirst, 1);
                }
    // With no tap and no A, the stock results wait: Next Race is the way on.
    memset(gGPPointsByCharacterId, 0, sizeof gGPPointsByCharacterId);
    CHECK(run_results(&seed, 0, 0, 0, 0) == 0, "no input: results wait at the last step");
    // A tap in Practice, Time Trials or after quitting is dropped, not stored.
    gTourPractice = 1; tap(); CHECK(sNextRacePending == 0, "practice: tap ignored"); gTourPractice = 0;
    gModeSelection = 1; tap(); CHECK(sNextRacePending == 0, "time trials: tap ignored"); gModeSelection = GRAND_PRIX;
    gRaceState = RACE_IN_PROGRESS; tap(); CHECK(sNextRacePending == 0, "mid-race: tap ignored");
    if (failures) { printf("%d failure(s) in %d runs\n", failures, runs); return 1; }
    printf("tour_next_race_engine_test: %d runs, every tap advanced exactly once\n", runs);
    return 0;
}
