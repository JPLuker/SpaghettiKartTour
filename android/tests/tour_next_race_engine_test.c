// Next Race against the game's own code, not a model of it.
//
// The stock GP results item (func_800AC324 and func_800AC458, src/menu_items.c) and the Android
// code that drives it (next_race_possible / next_race_tap / next_race_step,
// TourMenu.c) are copied verbatim from the sources at build time
// (extract_c_function.py) and run together frame by frame. Only the globals
// they touch are stubbed here. Checked over many random runs:
//   - with no input the results walk through the finish and the points count
//     on their own and stop at state 11 (READY), where they wait;
//   - taps at random moments before READY never move anything and are never
//     remembered: when the results reach READY nothing has been queued;
//   - the app's tap at READY (the only time it shows the button) moves on in
//     that frame, exactly once: one state 11 -> 12, one D_8015F894 = 4, one
//     next-course sound, however many more taps follow;
//   - stray A presses never add a second advance on top of a tap;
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

#define UNUSED __attribute__((unused))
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
static s8 gCharacterIdByGPOverallRank[8];
static s16 gGetPlayerByCharacterId[8];
static Player gPlayers[8];
static s32 gPlayerCount = 1;
static s32 gCourseIndexInCup;
static s32 D_8018D9D8;   // "A held after a fresh press" (render pass)
static s32 D_800DDB24 = 1;
static s32 D_8015F894;
static s32 gGamestate = RACING, gModeSelection = GRAND_PRIX, gRaceState = RACE_FINISHED;
static s32 gTourPractice, gTourQuickRace, gIsInQuitToMenuTransition;
static int nextSounds, advancesTo4, pressesCleared, podiumSaves, podiumPlace;
static void play_sound2(s32 id) { if (id == SOUND_ACTION_NEXT_COURSE) nextSounds++; }
static void func_800921B4(void) { pressesCleared++; D_8018D9D8 = 0; }
static void func_800B536C(s32 i) { podiumSaves++; podiumPlace = i; }
static void func_800CA330(u32 x) { (void) x; }
static MenuItem sItem;
static int sItemLive;
static void add_menu_item(s32 type, s32 column, s32 row, s32 priority) {
    (void) priority;
    if (type != MENU_ITEM_TYPE_0AB) abort();
    sItem = (MenuItem){ .type = type, .column = column, .row = row };
    sItemLive = 1;
}
static MenuItem* find_menu_items(s32 type) { return (type == MENU_ITEM_TYPE_0AB && sItemLive) ? &sItem : NULL; }

#include "../../src/port/android/TourNextRace.h"
#define MENU_ITEM_TYPE_0AA 0xAA
static void android_tour_diag(const char* fmt, ...) { (void) fmt; } // the opt-in race log (TourDiag.c)
static int sNextRaceAdvanced; // TourMenu.c: Next Race acted on for these results
static s32 gIsGamePaused, gActiveScreenMode;
static MenuItem* lost_menu(void) { return NULL; }
static int results_phase(void) {
    int gp = gGamestate == RACING && gModeSelection == GRAND_PRIX && !gTourPractice && gRaceState >= RACE_CALCULATE_RANKS;
    return tour_results_phase(gp, 0, 0, gp && sItemLive, sItem.state, D_800DDB24 != 0, sNextRaceAdvanced);
}
#define __ANDROID__ 1
#include "next_race_engine.inc" // func_800AC458, next_race_possible, next_race_tap, next_race_step

static int failures;
#define CHECK(c, ...) do { if (!(c)) { printf("FAIL: " __VA_ARGS__); printf("\n"); failures++; } } while (0)

// One race's results, from the finish camera to the next course.
// taps: random taps (any time, as a finger might); strayA: chance per frame of
// a one-frame A from the game's own input; appTaps: the app taps NEXT RACE
// when (and only when) it shows the button, on READY.
static int run_results(unsigned* seed, int taps, int strayA, int appTaps) {
    int start4 = advancesTo4, startSounds = nextSounds;
    s32 pointsBefore = gGPPointsByCharacterId[0];
    memset(&sItem, 0, sizeof sItem);
    sOne = (ScreenCtx){160, 120};
    gActiveScreenMode = SCREEN_MODE_1P;
    sItem.type = MENU_ITEM_TYPE_0AB;
    sItemLive = 0;
    sNextRaceAdvanced = 0;
    gRaceState = RACE_CALCULATE_RANKS;
    int tapAt[16];
    for (int i = 0; i < taps; i++) tapAt[i] = rand_r(seed) % 900;
    int advancedAt = -1, readyAt = -1, advancedBeforeReady = 0, tapWhileReady = 0;
    for (int f = 0; f < 1500 && (advancedAt < 0 || f < advancedAt + 90); f++) {
        if (f == 1) gRaceState = RACE_FINISHED;
        if (f == 120) sItemLive = 1; // the results item appears after the finish camera
        int ready = results_phase() == TOUR_RESULTS_READY;
        if (ready && readyAt < 0) readyAt = f;
        for (int i = 0; i < taps; i++) if (tapAt[i] == f) { if (ready) tapWhileReady = 1; next_race_tap(); }
        if (appTaps && ready) for (int i = 0; i < appTaps; i++) next_race_tap();
        if (readyAt < 0 && sNextRaceAdvanced) advancedBeforeReady = 1;
        D_8018D9D8 = (strayA && (rand_r(seed) % 100) < strayA) ? 1 : 0;
        if (sItemLive) func_800AC458(&sItem);
        CHECK(sOne.screenStartX == 160 && sOne.screenStartY == 120, "results displaced the finish camera at frame %d", f);
        next_race_step();
        if (D_8015F894 == 4) { advancesTo4++; D_8015F894 = 0; if (advancedAt < 0) advancedAt = f; }
    }
    // The next course loads: the results item is gone, the race restarts.
    sItemLive = 0;
    gRaceState = RACE_IN_PROGRESS;
    for (int f = 0; f < 30; f++) next_race_step();
    CHECK(advancesTo4 - start4 == (advancedAt >= 0), "one advance at most (got %d)", advancesTo4 - start4);
    CHECK(nextSounds - startSounds == (advancedAt >= 0), "one next-course sound per advance");
    CHECK(!advancedBeforeReady, "no tap moves on before the results are ready (taps=%d)", taps);
    CHECK(sNextRaceAdvanced == 0, "nothing carries into the next race");
    if (!strayA) CHECK(readyAt >= 0, "the results reach READY on their own");
    if (appTaps) CHECK(advancedAt >= 0, "the app's tap at READY moves on (taps=%d stray=%d)", taps, strayA);
    if (!appTaps && !strayA && !tapWhileReady) CHECK(advancedAt < 0, "taps before READY never move on (taps=%d)", taps);
    if (!strayA && tapWhileReady) CHECK(advancedAt >= 0, "a tap while READY moves on (taps=%d)", taps);
    if (advancedAt >= 0) CHECK(gGPPointsByCharacterId[0] - pointsBefore == 9, "points paid once: +9 for 1st");
    return advancedAt >= 0;
}

// The user's actual "This Race" hold starts with the card. Walk the real
// card and board, including the last-race save, without any simulated A press.
static void check_quick_standings(void) {
    MenuItem card = { .type = MENU_ITEM_TYPE_0AA };
    sItemLive = 0;
    gActiveScreenMode = SCREEN_MODE_1P;
    gRaceState = RACE_FINISHED;
    gCourseIndexInCup = 3;
    D_8018D9D8 = 0;
    sNextRaceAdvanced = 0;
    int startSaves = podiumSaves, startSounds = nextSounds;
    memset(gGPPointsByCharacterId, 0, sizeof gGPPointsByCharacterId);
    gGPPointsByCharacterId[1] = 15; // The leader from previous races still wins the cup.
    int readyAt = -1;
    for (int f = 0; f < 120; f++) {
        if (card.type) func_800AC324(&card);
        if (sItemLive) func_800AC458(&sItem);
        if (readyAt < 0 && results_phase() == TOUR_RESULTS_READY) readyAt = f;
    }
    CHECK(readyAt >= 0 && readyAt <= 85, "standings ready within 85 updates of This Race (got %d)", readyAt);
    printf("standings ready after %d updates from This Race\n", readyAt);
    CHECK(sItem.state == 11 && nextSounds == startSounds, "faster scoreboard still waits for a fresh tap");
    for (int i = 0; i < 8; i++) {
        int prior = i == 1 ? 15 : 0;
        int reward = i < 4 ? gGPPointRewards[i] : 0;
        CHECK(gGPPointsByCharacterId[i] == prior + reward, "exact cumulative total saved for racer %d", i);
    }
    CHECK(gCharacterIdByGPOverallRank[0] == 1, "overall leader is ranked by cup totals, not race finish");
    CHECK(podiumSaves == startSaves + 1 && podiumPlace == 1, "last race saves second place exactly once");
}

int main(void) {
    unsigned seed = 12345;
    gGPCurrentRacePlayerIdByRank[0] = 0; // player one won; ranks 1-3 are CPUs
    for (int i = 0; i < 8; i++) { gPlayers[i].characterId = (s16) i; gGetPlayerByCharacterId[i] = (s16) i; }
    for (int i = 1; i < 8; i++) gGPCurrentRacePlayerIdByRank[i] = (s16) i;
    check_quick_standings();
    int runs = 0;
    for (int appTaps = 0; appTaps <= 3; appTaps++)
        for (int taps = 0; taps <= 12; taps++)
            for (int strayA = 0; strayA <= 20; strayA += 5)
                for (int rep = 0; rep < 20; rep++, runs++) {
                    gCourseIndexInCup = rep % 3;
                    memset(gGPPointsByCharacterId, 0, sizeof gGPPointsByCharacterId);
                    run_results(&seed, taps, strayA, appTaps);
                }
    // A tap in Practice, Time Trials or mid-race does nothing.
    sItemLive = 1; sItem.state = 11; sNextRaceAdvanced = 0;
    gRaceState = RACE_FINISHED;
    gTourPractice = 1; next_race_tap(); CHECK(sItem.state == 11, "practice: tap ignored"); gTourPractice = 0;
    gTourQuickRace = 1; next_race_tap(); CHECK(sItem.state == 11, "quick race: never advance a cup"); gTourQuickRace = 0;
    gModeSelection = 1; next_race_tap(); CHECK(sItem.state == 11, "time trials: tap ignored"); gModeSelection = GRAND_PRIX;
    gRaceState = RACE_IN_PROGRESS; next_race_tap(); CHECK(sItem.state == 11, "mid-race: tap ignored");
    if (failures) { printf("%d failure(s) in %d runs\n", failures, runs); return 1; }
    printf("tour_next_race_engine_test: %d runs; nothing before READY, one tap at READY moves on exactly once\n", runs);
    return 0;
}
