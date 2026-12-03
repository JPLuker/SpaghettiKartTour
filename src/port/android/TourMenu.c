// Game-thread side of the Android Tour layer: tells the touch UI what screen is
// up, feeds Tour input into controller 1, applies pause-sheet choices, and walks
// the stock menus' cursors to whatever the touch menus asked for.
#ifdef __ANDROID__

#include <libultraship.h>
#include <macros.h>
#include <mk64.h>
#include <defines.h>
#include <common_structs.h>
#include "main.h"
#include "menus.h"
#include "menu_items.h"
#include "code_800029B0.h"
#include "save.h"
#include <save_data.h>
#include "port/Game.h"
#include "audio/external.h"
#include "TourBridge.h"
#include <string.h>

extern int android_tour_cup_count(void);

#define PAUSE_MENU_ITEM 0xC7
// Each walk gives up after this many presses, so a goal the menu can never
// reach (a locked option, a screen change) cannot keep pressing forever.
#define WALK_PRESS_LIMIT 24

static int sWalkPresses = 0;

static int tour_screen(void) {
    if (gGamestate == RACING) {
        if (gDemoMode != DEMO_MODE_INACTIVE) return TOUR_SCREEN_OTHER;
        if (gIsGamePaused) return TOUR_SCREEN_PAUSED;
        if (gRaceState >= RACE_CALCULATE_RANKS) return TOUR_SCREEN_RESULTS;
        return TOUR_SCREEN_RACE;
    }
    if (gGamestate == ENDING || gGamestate == CREDITS_SEQUENCE) return TOUR_SCREEN_OTHER;
    switch (gMenuSelection) {
        case START_MENU:
            return TOUR_SCREEN_TITLE;
        case MAIN_MENU:
            return (gMainMenuSelection >= MAIN_MENU_PLAYER_SELECT) ? TOUR_SCREEN_MODE : TOUR_SCREEN_OTHER;
        case CHARACTER_SELECT_MENU:
            return TOUR_SCREEN_DRIVER;
        case COURSE_SELECT_MENU:
            return TOUR_SCREEN_COURSE;
        default:
            return TOUR_SCREEN_OTHER;
    }
}

static int players_index(void) {
    int players = gPlayerCount;
    if (players < 1) players = 1;
    if (players > 4) players = 4;
    return players - 1;
}

static int sub_limit(int column) {
    int p = players_index();
    return has_unlocked_extra_mode() ? sGameModePlayerColumnExtra[p][column] : sGameModePlayerColumnDefault[p][column];
}

static void fill_snapshot(int* s, int screen) {
    int p = players_index();
    int column = gGameModeMenuColumn[p];
    s[TOUR_SLOT_SCREEN] = screen;
    s[TOUR_SLOT_MODE] = gModeSelection;
    s[TOUR_SLOT_PLAYERS] = p + 1;
    s[TOUR_SLOT_MODE_COLUMN] = column;
    s[TOUR_SLOT_MODE_COUNT] = gPlayerModeSelection[p] + 1;
    s[TOUR_SLOT_MODE_ID0] = gGameModePlayerSelection[p][0];
    s[TOUR_SLOT_MODE_ID1] = gGameModePlayerSelection[p][1];
    s[TOUR_SLOT_MODE_ID2] = gGameModePlayerSelection[p][2];
    s[TOUR_SLOT_SUB_COLUMN] = gGameModeSubMenuColumn[p][column];
    s[TOUR_SLOT_SUB_COUNT] = sub_limit(column) + 1;
    s[TOUR_SLOT_BUSY] = is_screen_being_faded();
    switch (screen) {
        case TOUR_SCREEN_MODE:
            s[TOUR_SLOT_STEP] = gMainMenuSelection;
            break;
        case TOUR_SCREEN_DRIVER:
            s[TOUR_SLOT_STEP] = gPlayerSelectMenuSelection;
            s[TOUR_SLOT_GRID_CURSOR] = gCharacterGridSelections[0];
            s[TOUR_SLOT_GRID_SELECTED] = gCharacterGridIsSelected[0];
            break;
        case TOUR_SCREEN_COURSE:
            s[TOUR_SLOT_STEP] = gSubMenuSelection;
            s[TOUR_SLOT_CUP] = (int) GetCupIndex();
            s[TOUR_SLOT_CUP_COUNT] = android_tour_cup_count();
            s[TOUR_SLOT_COURSE] = (int) GetCupCursorPosition();
            s[TOUR_SLOT_COURSE_COUNT] = (int) GetCupSize();
            break;
        default:
            break;
    }
}

// One step toward the goal: queue a press, or report it reached/impossible.
// Returns 1 when the goal is finished.
static int walk_step(int kind, int value, int confirm) {
    int p = players_index();
    switch (kind) {
        case TOUR_GOAL_PRESS:
            android_tour_press((uint16_t) value);
            return 1;

        case TOUR_GOAL_PLAYERS:
            if (gMenuSelection != MAIN_MENU) return 1;
            if (gMainMenuSelection == MAIN_MENU_PLAYER_SELECT) {
                if (gPlayerCount < value) android_tour_press(R_JPAD);
                else if (gPlayerCount > value) android_tour_press(L_JPAD);
                else return 1;
                return 0;
            }
            if (gMainMenuSelection > MAIN_MENU_PLAYER_SELECT) {
                android_tour_press(B_BUTTON);
                return 0;
            }
            return 1;

        case TOUR_GOAL_MODE: {
            if (gMenuSelection != MAIN_MENU) return 1;
            int column = gGameModeMenuColumn[p];
            if (value < 0 || value > gPlayerModeSelection[p]) return 1;
            switch (gMainMenuSelection) {
                case MAIN_MENU_PLAYER_SELECT:
                    android_tour_press(A_BUTTON);
                    return 0;
                case MAIN_MENU_MODE_SELECT:
                    if (column < value) android_tour_press(D_JPAD);
                    else if (column > value) android_tour_press(U_JPAD);
                    else if (confirm) {
                        android_tour_press(A_BUTTON);
                        return 1;
                    } else return 1;
                    return 0;
                case MAIN_MENU_MODE_SUB_SELECT:
                case MAIN_MENU_MODE_SUB_SELECT_GO_BACK:
                case MAIN_MENU_OK_SELECT:
                case MAIN_MENU_OK_SELECT_GO_BACK:
                    if (column == value && gMainMenuSelection != MAIN_MENU_OK_SELECT &&
                        gMainMenuSelection != MAIN_MENU_OK_SELECT_GO_BACK) {
                        return 1;
                    }
                    android_tour_press(B_BUTTON);
                    return 0;
                default:
                    return 1;
            }
        }

        case TOUR_GOAL_SUB: {
            if (gMenuSelection != MAIN_MENU) return 1;
            int column = gGameModeMenuColumn[p];
            int sub = gGameModeSubMenuColumn[p][column];
            if (value < 0 || value > sub_limit(column)) return 1;
            switch (gMainMenuSelection) {
                case MAIN_MENU_MODE_SUB_SELECT:
                case MAIN_MENU_MODE_SUB_SELECT_GO_BACK:
                    if (sub < value) android_tour_press(D_JPAD);
                    else if (sub > value) android_tour_press(U_JPAD);
                    else {
                        if (confirm) android_tour_press(A_BUTTON);
                        return 1;
                    }
                    return 0;
                case MAIN_MENU_OK_SELECT:
                case MAIN_MENU_OK_SELECT_GO_BACK:
                    // Battle has no class step; its OK goes straight back to modes.
                    if (gModeSelection == BATTLE) return 1;
                    android_tour_press(B_BUTTON);
                    return 0;
                default:
                    return 1;
            }
        }

        case TOUR_GOAL_DRIVER: {
            if (gMenuSelection != CHARACTER_SELECT_MENU || value < 1 || value > 8) return 1;
            int cursor = gCharacterGridSelections[0];
            if (cursor == 0) return 1;
            if (gPlayerSelectMenuSelection != PLAYER_SELECT_MENU_MAIN) {
                // OK step: keep it for the same driver, step back for another.
                if (cursor == value) return 1;
                android_tour_press(B_BUTTON);
                return 0;
            }
            if (gCharacterGridIsSelected[0]) {
                if (cursor == value) return 1;
                android_tour_press(B_BUTTON);
                return 0;
            }
            int row = (cursor - 1) / 4, col = (cursor - 1) % 4;
            int targetRow = (value - 1) / 4, targetCol = (value - 1) % 4;
            if (row != targetRow) android_tour_press(targetRow > row ? D_JPAD : U_JPAD);
            else if (col != targetCol) android_tour_press(targetCol > col ? R_JPAD : L_JPAD);
            else {
                if (confirm) android_tour_press(A_BUTTON);
                return 1;
            }
            return 0;
        }

        case TOUR_GOAL_CUP: {
            if (gMenuSelection != COURSE_SELECT_MENU) return 1;
            int cup = (int) GetCupIndex();
            switch (gSubMenuSelection) {
                case SUB_MENU_MAP_SELECT_CUP:
                    if (value < 0 || value >= android_tour_cup_count()) return 1;
                    if (cup < value) android_tour_press(R_JPAD);
                    else if (cup > value) android_tour_press(L_JPAD);
                    else {
                        if (confirm) android_tour_press(A_BUTTON);
                        return 1;
                    }
                    return 0;
                case SUB_MENU_MAP_SELECT_COURSE:
                    if (cup == value) return 1;
                    android_tour_press(B_BUTTON);
                    return 0;
                case SUB_MENU_MAP_SELECT_OK:
                    if (cup == value && gModeSelection == GRAND_PRIX) return 1;
                    android_tour_press(B_BUTTON);
                    return 0;
                default:
                    return 1;
            }
        }

        case TOUR_GOAL_COURSE: {
            if (gMenuSelection != COURSE_SELECT_MENU || gModeSelection == GRAND_PRIX) return 1;
            int position = (int) GetCupCursorPosition();
            switch (gSubMenuSelection) {
                case SUB_MENU_MAP_SELECT_CUP:
                    android_tour_press(A_BUTTON);
                    return 0;
                case SUB_MENU_MAP_SELECT_COURSE:
                case SUB_MENU_MAP_SELECT_BATTLE_COURSE:
                    if (value < 0 || value >= (int) GetCupSize()) return 1;
                    if (position < value) android_tour_press(D_JPAD);
                    else if (position > value) android_tour_press(U_JPAD);
                    else {
                        if (confirm) android_tour_press(A_BUTTON);
                        return 1;
                    }
                    return 0;
                case SUB_MENU_MAP_SELECT_OK:
                    if (position == value) return 1;
                    android_tour_press(B_BUTTON);
                    return 0;
                default:
                    return 1;
            }
        }

        default:
            return 1;
    }
}

static void walk_menus(void) {
    int value = 0, confirm = 0;
    int kind = android_tour_goal(&value, &confirm);
    if (kind == TOUR_GOAL_NONE) {
        sWalkPresses = 0;
        return;
    }
    // Let each press land and the menu react before deciding the next one.
    if (android_tour_pressing() || is_screen_being_faded()) return;
    if (sWalkPresses++ >= WALK_PRESS_LIMIT || walk_step(kind, value, confirm)) {
        android_tour_goal_done();
        sWalkPresses = 0;
    }
}

// Settings screen hooks (game thread). Sound mode lives in the save file, the
// same way the stock Options screen stores it.
void android_tour_set_sound_mode(int mode) {
    if (mode < SOUND_STEREO || mode > SOUND_MONO || mode == gSoundMode) return;
    gSoundMode = (u8) mode;
    set_sound_mode();
    gSaveData.main.saveInfo.soundMode = gSoundMode;
    write_save_data_grand_prix_points_and_sound_mode();
}

int android_tour_get_sound_mode(void) {
    return gSoundMode;
}

void android_tour_apply_volumes(void) {
    audio_set_player_volume(SEQ_PLAYER_LEVEL, CVarGetFloat("gMainMusicVolume", 1.0f));
    audio_set_player_volume(SEQ_PLAYER_ENV, CVarGetFloat("gEnvironmentVolume", 1.0f));
    audio_set_player_volume(SEQ_PLAYER_SFX, CVarGetFloat("gSFXMusicVolume", 1.0f));
}

void android_tour_frame(void) {
    TourFrame frame = { 0 };
    int screen = tour_screen();
    s32 first = D_800F0B50[gModeSelection];
    s32 last = D_800F0B54[gModeSelection];
    MenuItem* pause = (screen == TOUR_SCREEN_PAUSED) ? find_menu_items(PAUSE_MENU_ITEM) : NULL;

    frame.racing = screen == TOUR_SCREEN_RACE &&
                   (gRaceState == RACE_SETUP || gRaceState == RACE_STAGING || gRaceState == RACE_IN_PROGRESS);
    // start_race() at GO moves to RACE_IN_PROGRESS and lifts the start sequence.
    frame.started = frame.racing && gRaceState == RACE_IN_PROGRESS && !(gPlayerOne->type & PLAYER_START_SEQUENCE);
    frame.pauseReady = pause != NULL && pause->state >= first && pause->state <= last && !is_screen_being_faded();
    fill_snapshot(frame.snapshot, screen);
    frame.snapshot[TOUR_SLOT_STARTED] = frame.started;

    // Touch-only on Android, solo and multiplayer alike: drop everything the
    // physical controllers, keyboard and mouse reported this frame. Pad 1 is
    // then filled from touch; the other pads stay empty.
    memset(gControllerPads, 0, sizeof(OSContPad) * 4); // OSContPad gControllerPads[4] in main.c

    int choice = android_tour_poll(&frame, &gControllerPads[0].button, &gControllerPads[0].stick_x,
                                   &gControllerPads[0].stick_y);
    if (choice >= 0 && pause != NULL && first + choice <= last) {
        pause->state = first + choice;
    }
    walk_menus();
}

#endif // __ANDROID__
