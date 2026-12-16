// Practice Drive and Time Trials' starting triple mushroom (Joseph's 1105
// playtest: the mushroom showed on the first "Your kart goes on its own at GO"
// panel). In Time Trials the mushroom comes through the item window: HUD init
// sets D_80165888, func_8007B254 (src/update_objects.c) seeds the window with
// ITEM_TRIPLE_MUSHROOM, and func_8007B34C copies the window's item into player
// one's held item. 1105 only held back func_8005995C (tour_practice_items_test.c),
// which isn't this path.
//
// func_8007B254 and the practice gate (tour_practice_holds_items,
// tour_practice_hold_tt_items, TourMenu.c) are copied from the sources at
// build time (extract_c_function.py). The item window's own frame is
// func_8007B34C's: its first lines (gate, then "if D_80165888, init_object"),
// its state 1 (func_8007B254), and its last line (held item = window item);
// CI checks that func_8007B34C has exactly that shape around the gate.
//
// Built with __ANDROID__ and without:
//   - any Time Trials race: the window is seeded with the triple mushroom and
//     player one holds it from the first frame (stock, both builds);
//   - Practice Drive before the lesson (Android): not seeded, nothing held,
//     however many frames;
//   - after the lesson's goal (the lock off): nothing re-seeds the mushroom.
#include <assert.h>
#include <stdio.h>
#include <string.h>

typedef signed char s8;
typedef short s16;
typedef int s32;
typedef unsigned char u8;
typedef unsigned short u16;

#include "../../include/defines.h"

typedef struct {
    s32 unk_04C;
    u8* tlutList;
    const void* textureList;
    u16 animationTimer;
    s16 unk_0A2;
    s16 type;
    s16 state;
    s8 textureListIndex;
    u8 unk_0D6;
    u8 textureWidth;
    u8 textureHeight;
} Object;
typedef struct { s16 slideItemBoxY; } hud_player;
typedef struct { s32 currentItemCopy; } Player;

static Object gObjectList[8];
static hud_player playerHUD[4];
static Player players[4];
static Player* gPlayerOne = players;
static s32 gItemWindowObjectByPlayerId[4] = { 3, 4, 5, 6 };
static s8 D_80165888;
static s32 gGamestate;
static int gTourPractice, gTourPracticeItemsLocked;
static const char common_tlut_item_window_none[] = "tlut";
static const char common_texture_item_window_none[] = "texture";

static void func_80072428(s32 objectIndex) { (void) objectIndex; }
static void func_800722A4(s32 objectIndex, s32 flag) { (void) objectIndex; (void) flag; }
static void func_800726CC(s32 objectIndex, s32 state) { gObjectList[objectIndex].state = state; }
static void func_800C8F80(s32 playerId, unsigned int sound) { (void) playerId; (void) sound; }
static void init_object(s32 objectIndex, s32 state) { gObjectList[objectIndex].state = 1; (void) state; }

#ifdef __ANDROID__
#include "practice_window_tour.inc"
#endif
#include "practice_window_engine.inc"

/** One frame of player one's item window, as func_8007B34C runs it. */
static void window_frame(void) {
    const s32 playerId = PLAYER_ONE;
#ifdef __ANDROID__
    tour_practice_hold_tt_items(playerId);
#endif
    const s32 index = gItemWindowObjectByPlayerId[playerId];
    if (D_80165888 != 0) init_object(index, 0);
    if (gObjectList[index].state == 1) func_8007B254(index, playerId);
    gPlayerOne[playerId].currentItemCopy = gObjectList[index].type;
}

static void race_start(int practice) {
    memset(gObjectList, 0, sizeof(gObjectList));
    memset(players, 0, sizeof(players));
    gGamestate = RACING;
    gTourPractice = practice;
    gTourPracticeItemsLocked = practice; // start_practice (checked in CI)
    D_80165888 = 1;                      // Time Trials HUD init (code_8006E9C0.c)
}

int main(void) {
    // Any Time Trials race: the triple mushroom from the first frame (both builds).
    race_start(0);
    window_frame();
    assert(players[0].currentItemCopy == ITEM_TRIPLE_MUSHROOM);
    assert(D_80165888 == 0);
#ifdef __ANDROID__
    // Practice Drive, every frame before the lesson: nothing seeded, nothing held.
    race_start(1);
    for (int frame = 0; frame < 600; frame++) {
        window_frame();
        assert(players[0].currentItemCopy == ITEM_NONE);
        assert(gObjectList[gItemWindowObjectByPlayerId[0]].type == 0);
    }
    assert(D_80165888 == 0);
    // The lesson's goal turns the lock off (practice_item_goal, tour_practice_items_test.c):
    // nothing brings the mushroom back.
    gTourPracticeItemsLocked = 0;
    for (int frame = 0; frame < 60; frame++) window_frame();
    assert(players[0].currentItemCopy == ITEM_NONE);
    // Outside Practice Drive the gate never applies, even with the lock left set.
    race_start(0);
    gTourPracticeItemsLocked = 1;
    window_frame();
    assert(players[0].currentItemCopy == ITEM_TRIPLE_MUSHROOM);
    puts("practice window: no triple mushroom before the item lesson; Time Trials unchanged");
#else
    puts("practice window (stock): Time Trials triple mushroom unchanged");
#endif
    return 0;
}
