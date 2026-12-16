"""Compile the real points update, podium spawn, and bridge against engine stubs."""
import os
from pathlib import Path
import re
import subprocess
import tempfile

root = Path(__file__).resolve().parents[2]
source = (root / "src/port/android/TourMenu.c").read_text()


def extract(name, code=source):
    start = re.search(r"(?m)^(?:static )?void " + name + r"\([^)]*\) \{", code).start()
    i, depth = code.index("{", start), 1
    while depth:
        i += 1
        depth += (code[i] == "{") - (code[i] == "}")
    return code[start:i + 1]


menu_code = (root / "src/menu_items.c").read_text()
spawn_code = (root / "src/spawn_players.c").read_text()


harness = r"""
#include <assert.h>
#include <string.h>
#define NUM_PLAYERS 8
#define START_MENU_FROM_QUIT 0
#define MAIN_MENU_FROM_QUIT 1
#define COURSE_SELECT_MENU_FROM_QUIT 3
#define START_MENU 1
#define MAIN_MENU 2
#define RACING 4
#define ENDING 5
typedef signed char s8;
static int gGamestate, gGamestateNext, gMenuSelection;
static int gGotoMenu, gPlayerCount, gPlayerCountSelection1;
static s8 gCharacterIdByGPOverallRank[NUM_PLAYERS], gCharacterSelections[4];
static s8 sPreviousPodiumOrder[NUM_PLAYERS];
static int sPodiumPreview, sPreviewOldPlayerCount, sPreviewOldPlayerCountSelection;
#define ARRAY_COUNT(a) ((int) (sizeof(a) / sizeof((a)[0])))
#define UNUSED __attribute__((unused))
#define SCREEN_MODE_1P 0
#define SOUND_ACTION_COUNT_SCORE 0
#define SOUND_ACTION_NEXT_COURSE 1
#define PLAYER_EXISTS 0x8000
#define PLAYER_CPU 0x1000
#define PLAYER_START_SEQUENCE 0x2000
typedef int s32;
typedef struct { int characterId; } Player;
typedef struct { int screenStartX, screenStartY; } Screen;
typedef struct { int state, column, row, param1, param2; } MenuItem;
static Player gPlayers[NUM_PLAYERS];
static Screen aScreen, bScreen, *gScreenOneCtx = &aScreen, *gScreenTwoCtx = &bScreen;
static Player *gPlayerOne = &gPlayers[0], *gPlayerTwo = &gPlayers[1], *gPlayerThree = &gPlayers[2];
static Player *gPlayerFour = &gPlayers[3], *gPlayerFive = &gPlayers[4], *gPlayerSix = &gPlayers[5];
static Player *gPlayerSeven = &gPlayers[6], *gPlayerEight = &gPlayers[7];
static struct { int unk1D, unk1E; } D_802874D8;
static const s8 gGPPointRewards[] = {9, 6, 3, 1};
static s8 gGPPointsByCharacterId[NUM_PLAYERS], sGPPointsCopy[ARRAY_COUNT(gGPPointRewards)];
static int gGetPlayerByCharacterId[NUM_PLAYERS], gGPCurrentRacePlayerIdByRank[NUM_PLAYERS];
static int gCourseIndexInCup, gActiveScreenMode, D_8018D9D8 = 1, D_800DDB24 = 1, D_8015F894, D_80164A28;
static int savedCupRank = -1, saveCount;
static void play_sound2(UNUSED int sound) {}
static void func_800CA330(UNUSED unsigned arg) {}
static void func_800921B4(void) {}
static void func_80039AE4(void) {}
static void func_800B536C(int rank) { savedCupRank = rank; ++saveCount; }
static void spawn_player(Player* player, UNUSED int id, UNUSED float x, UNUSED float z, UNUSED float y,
                         UNUSED float angle, int character, UNUSED unsigned type) {
    player->characterId = character;
}
""" + "\n".join([
    extract("preview_podium"),
    extract("exit_podium"),
    extract("func_800A3A10", menu_code),
    extract("func_800AC458", menu_code),
    extract("func_8003BE30", spawn_code),
]) + r"""
static void finished_cup_without_stock_renderer(int course) {
    MenuItem panel = {0};
    const int driverByPlayer[] = {5, 3, 7, 1, 0, 2, 4, 6};
    const int raceOrder[] = {1, 0, 2, 3, 4, 5, 6, 7};
    // Before the last race: racer 7 leads with 18, racer 3 has 11,
    // the human (racer 5) has 14. After scoring, racers 5 and 3 tie
    // on 20; retain stock priority for the human.
    const s8 points[] = {0, 2, 0, 11, 0, 14, 0, 18};
    const s8 expectedPodium[] = {7, 5, 3};
    memcpy(gGPPointsByCharacterId, points, sizeof points);
    memset(gCharacterIdByGPOverallRank, 0, sizeof gCharacterIdByGPOverallRank);
    gPlayerCount = 1;
    gCourseIndexInCup = course;
    for (int i = 0; i < NUM_PLAYERS; ++i) {
        gPlayers[i].characterId = driverByPlayer[i];
        gGPCurrentRacePlayerIdByRank[i] = raceOrder[i];
        gGetPlayerByCharacterId[driverByPlayer[i]] = i;
    }
    for (int frame = 0; frame < 500 && panel.state != 9; ++frame)
        func_800AC458(&panel);
    assert(panel.state == 9 && savedCupRank == -1);
    assert(!memcmp(gCharacterIdByGPOverallRank, expectedPodium, sizeof expectedPodium));
    for (int frame = 0; frame < 500 && panel.state != 13; ++frame)
        func_800AC458(&panel);
    assert(panel.state == 13);
    if (course == 3) {
        assert(savedCupRank == 1 && saveCount == 1);
        D_802874D8.unk1D = savedCupRank;
        D_802874D8.unk1E = gCharacterSelections[0] = 5;
        func_8003BE30();
        for (int i = 0; i < 3; ++i)
            assert(gPlayers[i].characterId == expectedPodium[i]);
    } else {
        assert(savedCupRank == -1 && saveCount == 0);
    }
}

int main(void) {
    const s8 order[] = {7, 6, 5, 4, 3, 2, 1, 0};
    memcpy(gCharacterIdByGPOverallRank, order, sizeof order);
    gGamestate = gGamestateNext = RACING;
    gMenuSelection = START_MENU;
    gGotoMenu = 0xffff;
    gPlayerCount = gPlayerCountSelection1 = 2;
    preview_podium();
    exit_podium();
    assert(gGamestateNext == RACING && gGotoMenu == 0xffff);
    assert(!sPodiumPreview && !memcmp(order, gCharacterIdByGPOverallRank, sizeof order));

    gGamestate = gGamestateNext = START_MENU_FROM_QUIT;
    gCharacterSelections[0] = 5;
    preview_podium();
    assert(gGamestateNext == ENDING && sPodiumPreview);
    assert(gPlayerCount == 1 && gPlayerCountSelection1 == 1);
    assert(sPreviewOldPlayerCount == 2 && sPreviewOldPlayerCountSelection == 2);
    assert(gCharacterIdByGPOverallRank[0] == 5);
    assert(!memcmp(order, sPreviousPodiumOrder, sizeof order));
    for (int i = 0; i < NUM_PLAYERS; ++i)
        for (int j = i + 1; j < NUM_PLAYERS; ++j)
            assert(gCharacterIdByGPOverallRank[i] != gCharacterIdByGPOverallRank[j]);

    gGamestate = ENDING;
    exit_podium();
    assert(gGotoMenu == MAIN_MENU_FROM_QUIT && gMenuSelection == MAIN_MENU);
    gGotoMenu = 9; /* Native credits transition already chosen. */
    exit_podium();
    assert(gGotoMenu == 9);

    finished_cup_without_stock_renderer(2);
    finished_cup_without_stock_renderer(3);
}
"""
with tempfile.TemporaryDirectory() as tmp:
    path = Path(tmp)
    test_source = path / "test.c"
    test_source.write_text(harness)
    subprocess.run([os.environ.get("CC", "cc"), "-std=c11", "-D__ANDROID__", "-Wall", "-Wextra", "-Werror",
                    str(test_source), "-o", str(path / "test")], check=True)
    subprocess.run([str(path / "test")], check=True)
print("Podium preview, native exit, and renderer-free cup save and spawn assertions passed")
