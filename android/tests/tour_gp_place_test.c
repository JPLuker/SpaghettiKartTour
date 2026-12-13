// Finish place, the place shown, and the points paid, through the game's own
// ranking and results code.
//
// Copied verbatim from the sources at build time (extract_c_function.py):
//   set_places, update_player_rankings, func_80009258, update_player_completion
//     (src/code_80005FD0.c: live ranking, re-ranking by time, finish-line
//     timing, path completion);
//   func_8028E298, func_8028EF28, func_8028EEF0, update_race_position_data
//     (src/racing/race_logic.c: the finish freeze and the end-of-race ranking);
//   func_800AC458 (src/menu_items.c: the results screen paying points).
// (func_8028F4E8 and func_8028F970, the other race-logic steps, touch no
// ranking state, so they are left out.)
// The harness supplies only what a ROM would: eight karts moving along a
// 300-900 point lap at random, varying speeds, and the per-frame order of
// process_game_tick (timer, player updates, then race logic). For thousands of
// Grands Prix it checks, for player one:
//   1. the place on screen when they cross the line (gGPCurrentRaceRankByPlayerId,
//      what render_objects.c draws) never changes afterwards - with one
//      exception the stock code has: in a photo finish (another kart over the
//      line within the same frame) the place can move by one, once, on the very
//      next frame, when func_8028E298 re-ranks by finish time. That is 1/60 s
//      and one place; the test pins it to exactly that and counts it;
//   2. it equals the place used when points are paid, and the points added are
//      gGPPointRewards for that place (9/6/3/1, nothing from 5th);
//   3. it equals the true crossing order of the simulated karts, except when
//      another kart crossed within one frame (a photo finish the game resolves
//      from path progress) - those are counted and reported, not hidden.
#include <math.h>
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
#define UNUSED __attribute__((unused))

#include "../../include/defines.h"
#undef TRACK_TIMER_ITER_f
#undef TRACK_TIMER_ITER
#define TRACK_TIMER_ITER_f 0.01666666f // 60 fps, as the port runs
#define TRACK_TIMER_ITER TRACK_TIMER_ITER_f

typedef struct { u16 type; s16 lapCount; s16 currentRank; s16 characterId; s32 triggers; } Player;
typedef struct {
    s32 type, state, subState, column, row;
    u8 priority, visible;
    s16 unk16;
    s32 D_8018DEE0_index, param1, param2;
    f32 paramf;
} MenuItem;
typedef struct { s32 screenStartX, screenStartY; } ScreenCtx;
#define ARRAY_COUNT(a) ((s32) (sizeof(a) / sizeof((a)[0])))
#define SOUND_ACTION_COUNT_SCORE 1
#define SOUND_ACTION_NEXT_COURSE 2

// --- state the copied functions use ----------------------------------------
static Player gPlayers[NUM_PLAYERS];
static s32 gModeSelection = GRAND_PRIX, gPlayerCount = 1, gRaceState, gPlayerCountSelection1 = 1;
static s16 D_8016348C;
static f32 gCourseTimer;
static f32 gPathStartZ = 0.0f;
static f32 gCourseCompletionPercentByPlayerId[NUM_PLAYERS], gCourseCompletionPercentByRank[NUM_PLAYERS];
static f32 gLapCompletionPercentByPlayerId[NUM_PLAYERS], gTimePlayerLastTouchedFinishLine[NUM_PLAYERS];
static s16 gGPCurrentRacePlayerIdByRank[NUM_PLAYERS], D_80164378[NUM_PLAYERS];
static s32 gGPCurrentRaceRankByPlayerId[NUM_PLAYERS], gPreviousGPCurrentRaceRankByPlayerId[NUM_PLAYERS];
static s32 gGPCurrentRaceRankByPlayerIdDup[NUM_PLAYERS];
static s32 gLapCountByPlayerId[NUM_PLAYERS], gNumPathPointsTraversed[NUM_PLAYERS];
static s16 gNearestPathPointByPlayerId[NUM_PLAYERS], gPathIndexByPlayerId[NUM_PLAYERS];
static u16 gPathCountByPathIndex[4] = { 600, 600, 600, 600 };
static s16 sSomeNearestPathPoint;
static s16 gPlayerPositionLUT[NUM_PLAYERS];
static s32 D_80150120, D_802BA032, D_802BA038, D_802BA048, gPlayerWinningIndex;
static s32 gNmiUnknown1[8], gNmiUnknown2[24], gNmiUnknown3[24];
static void func_800CA118(u8 i) { (void) i; }
static void func_800CA49C(u8 i) { (void) i; }
static void func_80005AE8(Player* p) { (void) p; }
static void set_places_end_course_with_time(void) {} // 2-player only; never reached in 1P
// results screen
static ScreenCtx sOne, sTwo;
static ScreenCtx* gScreenOneCtx = &sOne;
static ScreenCtx* gScreenTwoCtx = &sTwo;
static const s8 gGPPointRewards[] = { 9, 6, 3, 1 }; // as src/menu_items.c
static s8 sGPPointsCopy[4];
static s8 gGPPointsByCharacterId[8];
static s8 gCharacterIdByGPOverallRank[8];
static s16 gGetPlayerByCharacterId[8];
static s32 gCourseIndexInCup, D_8018D9D8, D_800DDB24 = 1, D_8015F894;
static void play_sound2(s32 id) { (void) id; }
static void func_800921B4(void) {}
static void func_800B536C(s32 i) { (void) i; }
static void func_800CA330(u32 x) { (void) x; }

#include "gp_place_engine.inc"

// The HUD's copy of the rank (code_80057C60.c func_8005C980, copied verbatim
// as hud_place_engine.inc): it follows the rank only on every 16th frame
// (func_8005C728: D_80165590 = timer & 0xF). Android's top-centre place and
// the stock place readout show it until the last lap is done.
static Player* gPlayerOne = gPlayers;
static s32 D_80165590;
static s16 D_8018CF98[8], D_8018CF50[8], gGPCurrentRaceCharacterIdByRank[8], D_80165794;
static Player* D_8018CF28[8];
static s32 D_8018D314, D_8018D3F4 = 1, D_8018D3E4, D_8018D3E8, D_8018D3EC, D_8018D3F8;
static const s32 D_800E55D0[6][3] = { { 0 } };
#include "hud_place_engine.inc"
#include "../../src/port/android/TourPlaceCheck.h"

static int failures;
#define CHECK(c, ...) do { if (!(c)) { printf("FAIL: " __VA_ARGS__); printf("\n"); failures++; } } while (0)

static f32 dist[NUM_PLAYERS], speed[NUM_PLAYERS];
static double crossedAt[NUM_PLAYERS];  // exact finish time of the simulated kart
static unsigned seed;
static f32 frand(void) { return (f32) rand_r(&seed) / (f32) RAND_MAX; }

static void reset_race(int startingGrid[NUM_PLAYERS]) {
    gCourseTimer = 0; D_8016348C = 0; gRaceState = RACE_IN_PROGRESS;
    D_80150120 = D_802BA032 = D_802BA038 = D_802BA048 = 0;
    for (int i = 0; i < NUM_PLAYERS; i++) {
        gPlayers[i].type = PLAYER_EXISTS | (i == 0 ? PLAYER_HUMAN : PLAYER_CPU);
        gPlayers[i].lapCount = 0;
        gPlayers[i].characterId = (s16) i;
        gLapCountByPlayerId[i] = -1;
        gCourseCompletionPercentByPlayerId[i] = 0; gTimePlayerLastTouchedFinishLine[i] = 0;
        // As the game's race setup: GP ranks start from the grid order.
        int rank = startingGrid[i];
        gGPCurrentRaceRankByPlayerId[i] = rank; gPreviousGPCurrentRaceRankByPlayerId[i] = rank;
        gGPCurrentRacePlayerIdByRank[rank] = (s16) i; D_80164378[rank] = (s16) i;
        gGPCurrentRaceRankByPlayerIdDup[i] = rank;
        dist[i] = -2.0f - rank * 1.5f; // grid behind the line, in path points
        speed[i] = 0; crossedAt[i] = 1e9;
    }
}

// One kart's update: move, then what update_player_path_completion does on a
// new path point / the line, then set_places (as code_80005FD0.c).
static int setPlacesForAll;
static void update_kart(int id, f32 base, f32 spread) {
    f32 prev = dist[id];
    speed[id] += (frand() - 0.5f) * spread;
    if (speed[id] < base * 0.5f) speed[id] = base * 0.5f;
    if (speed[id] > base * 1.5f) speed[id] = base * 1.5f;
    dist[id] += speed[id];
    f32 lapLen = gPathCountByPathIndex[0];
    int prevLap = (int) floorf(prev / lapLen), lap = (int) floorf(dist[id] / lapLen);
    f32 into = dist[id] - lap * lapLen;
    gNearestPathPointByPlayerId[id] = (s16) into;
    sSomeNearestPathPoint = (s16) into;
    gPathIndexByPlayerId[id] = 0;
    if (lap > prevLap) {
        // Crossing the line, as code_80005FD0.c: lap count, completion, finish-line time.
        f32 lineAt = lap * lapLen;
        f32 previousZ = gPathStartZ + (lineAt - prev), playerZ = gPathStartZ - (dist[id] - lineAt);
        gLapCountByPlayerId[id]++;
        update_player_completion(id);
        if ((D_8016348C == 0) && !(gPlayers[id].type & PLAYER_CINEMATIC_MODE)) {
            gTimePlayerLastTouchedFinishLine[id] = func_80009258(id, previousZ, playerZ);
        }
        if (gLapCountByPlayerId[id] == 3 && crossedAt[id] > 1e8) {
            crossedAt[id] = gCourseTimer - TRACK_TIMER_ITER_f * (double) (dist[id] - lineAt) / speed[id];
        }
    } else {
        update_player_completion(id);
    }
    // code_80005FD0.c: set_places() for player one, and for karts flagged by
    // D_80163240 (set when they cross the line). Both extremes are run.
    if (setPlacesForAll || id == 0 || lap > prevLap) set_places();
}

// The race logic's per-frame GP 1P steps (race_logic.c func_8028FCBC).
static void race_logic(void) {
    switch (gRaceState) {
        case RACE_IN_PROGRESS:
            update_race_position_data();
            func_8028EF28();
            break;
        case RACE_CALCULATE_RANKS:
            update_race_position_data();
            func_8028EF28();
            D_802BA038 = 690;
            gRaceState = RACE_FINISHED;
            func_8028E298();
            break;
        default:
            break;
    }
}

int main(void) {
    int races = 0, photoFinishes = 0, outsidePhoto = 0, placeChangedAfterLine = 0, photoSettledOtherWay = 0;
    int hudMovedAtLine = 0, hudBetterBeforeLine = 0;
    int placeCount[8] = { 0 };
    for (seed = 1; races < 20000; races++) {
        int grid[NUM_PLAYERS];
        for (int i = 0; i < NUM_PLAYERS; i++) grid[i] = i;
        for (int i = NUM_PLAYERS - 1; i > 0; i--) { int j = rand_r(&seed) % (i + 1); int t = grid[i]; grid[i] = grid[j]; grid[j] = t; }
        u16 lapLen = (u16) (300 + rand_r(&seed) % 601);
        for (int k = 0; k < 4; k++) gPathCountByPathIndex[k] = lapLen;
        setPlacesForAll = races & 1;
        reset_race(grid);
        f32 base[NUM_PLAYERS];
        for (int i = 0; i < NUM_PLAYERS; i++) base[i] = 3.0f + frand() * 0.6f; // close field
        f32 spread = 0.05f + frand() * 0.3f;
        int hudPlace = -1, finishFrame = -1, lineShown = -1, changedAt = -1;
        MenuItem item; memset(&item, 0, sizeof item);
        int resultsLive = 0, pointsBefore = 0, rankWhenPaid = -1;
        memset(gGPPointsByCharacterId, 0, sizeof gGPPointsByCharacterId);
        TourPlaceCheck check;
        tour_place_check_reset(&check);
        int reported = 0;
        unsigned hudTimer = (unsigned) rand_r(&seed);
        for (int i = 0; i < NUM_PLAYERS; i++) D_8018CF98[i] = gGPCurrentRaceRankByPlayerId[i];
        for (int frame = 0; frame < 4000; frame++) {
            gCourseTimer += TRACK_TIMER_ITER;                           // process_game_tick
            for (int id = 0; id < NUM_PLAYERS; id++) update_kart(id, base[id], spread); // players
            race_logic();                                              // func_8028FCBC
            D_80165590 = (s32) (++hudTimer & 0xF);                     // func_8005C728
            func_8005C980();
            {
                // The opt-in race log's place check, fed as TourDiag.c feeds it.
                const int finished = (gPlayers[0].type & PLAYER_CINEMATIC_MODE) != 0;
                const int hud = tour_hud_place(gLapCountByPlayerId[0] >= 3 ? 3 : 2, D_8018CF98[0],
                                               gGPCurrentRaceRankByPlayerId[0]) + 1;
                if (tour_place_check_step(&check, hud, finished, gGPCurrentRaceRankByPlayerId[0] + 1,
                                          gGPPointsByCharacterId[0], resultsLive && item.state >= 11)) {
                    reported++;
                }
            }
            if (finishFrame < 0 && (gPlayers[0].type & PLAYER_CINEMATIC_MODE)) {
                finishFrame = frame;
                hudPlace = lineShown = gGPCurrentRaceRankByPlayerId[0];
            }
            if (finishFrame >= 0) {
                if (gGPCurrentRaceRankByPlayerId[0] != hudPlace && changedAt < 0) {
                    changedAt = frame - finishFrame;
                    placeChangedAfterLine++;
                }
                if (!resultsLive && frame > finishFrame + 120) { resultsLive = 1; pointsBefore = gGPPointsByCharacterId[0]; }
                if (resultsLive) {
                    if (item.state == 3 && rankWhenPaid < 0) rankWhenPaid = gGPCurrentRaceRankByPlayerId[0];
                    func_800AC458(&item);
                    if (item.state >= 11) break;
                }
            }
        }
        if (finishFrame < 0 || item.state < 11) { CHECK(0, "race %d did not reach the results", races); continue; }
        // One more frame: the place check reports once the results are in.
        if (!reported && tour_place_check_step(&check, gGPCurrentRaceRankByPlayerId[0] + 1, 1,
                                               gGPCurrentRaceRankByPlayerId[0] + 1, gGPPointsByCharacterId[0], 1)) {
            reported++;
        }
        int place = gGPCurrentRaceRankByPlayerId[0];
        placeCount[place]++;
        double nearest = 1e9;
        for (int i = 1; i < NUM_PLAYERS; i++) if (fabs(crossedAt[i] - crossedAt[0]) < nearest) nearest = fabs(crossedAt[i] - crossedAt[0]);
        if (changedAt >= 0) {
            CHECK(changedAt == 1, "race %d: place changed %d frames after the line", races, changedAt);
            CHECK(nearest < TRACK_TIMER_ITER_f, "race %d: place changed without a photo finish (%.2f frames)", races,
                  nearest / TRACK_TIMER_ITER_f);
            CHECK(abs(place - lineShown) == 1, "race %d: place moved %d -> %d", races, lineShown + 1, place + 1);
        }
        CHECK(rankWhenPaid == place, "race %d: points paid for place %d, screen shows %d", races, rankWhenPaid + 1, place + 1);
        int gained = gGPPointsByCharacterId[0] - pointsBefore;
        int want = place < 4 ? gGPPointRewards[place] : 0;
        CHECK(gained == want, "race %d: place %d got %d points, expected %d", races, place + 1, gained, want);
        // The place check: one report, and it agrees with what the code did.
        CHECK(reported == 1, "race %d: place check reported %d times", races, reported);
        CHECK(check.resultPlace == place + 1 && check.finishPlace == lineShown + 1,
              "race %d: place check has finish %d / results %d, game %d / %d", races, check.finishPlace,
              check.resultPlace, lineShown + 1, place + 1);
        CHECK(tour_place_check_gained(&check) == gained, "race %d: place check gained %d, paid %d", races,
              tour_place_check_gained(&check), gained);
        CHECK(tour_place_check_agrees(&check) == (lineShown == place), "race %d: place check says %s", races,
              tour_place_check_agrees(&check) ? "agree" : "mismatch");
        if (tour_place_check_hud_moved(&check)) {
            hudMovedAtLine++;
            if (check.hudBefore < check.resultPlace) hudBetterBeforeLine++;
            if (hudMovedAtLine <= 3) {
                char line[256];
                tour_place_check_format(&check, line, sizeof line);
                printf("race %d: %s\n", races, line);
            }
        }
        // True order from the simulated karts' exact crossing times.
        int truth = 0, close = 0;
        for (int i = 1; i < NUM_PLAYERS; i++) {
            if (crossedAt[i] < crossedAt[0]) truth++;
            if (fabs(crossedAt[i] - crossedAt[0]) < TRACK_TIMER_ITER_f) close = 1;
        }
        if (close) photoFinishes++;
        if (truth != place) {
            if (close) { photoSettledOtherWay++; continue; }
            outsidePhoto++;
            if (outsidePhoto <= 5) printf("race %d: game place %d, true crossing order %d\n", races, place + 1, truth + 1);
        }
    }
    printf("places over %d races:", races);
    for (int i = 0; i < 8; i++) printf(" %d", placeCount[i]);
    printf("\nphoto finishes (another kart within one frame): %d, of which settled against the exact crossing order: %d\n"
           "place on screen corrected one frame after the line (photo finishes only): %d\n"
           "place differed from crossing order outside a photo finish: %d\n",
           photoFinishes, photoSettledOtherWay, placeChangedAfterLine, outsidePhoto);
    printf("HUD place on the last frame before the line differed from the result: %d races (%d of them showed a better "
           "place), from the HUD's 16-frame rank refresh; points always matched the result\n",
           hudMovedAtLine, hudBetterBeforeLine);
    CHECK(outsidePhoto == 0, "game place differed from the true crossing order in %d races", outsidePhoto);
    if (failures) { printf("%d failure(s)\n", failures); return 1; }
    printf("tour_gp_place_test: place paid == points tier == final place == crossing order; the place at the line\n"
           "holds, except a one-frame, one-place correction in photo finishes\n");
    return 0;
}
