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
#include <sounds.h>
#include "TourBridge.h"
#include "TourNextRace.h"
#include "TourPlaceCheck.h"
#include "TourSplits.h"
#include "TourDiag.h"
#include "replays.h"
#include "racing/race_logic.h"
#include "ending/code_80281C40.h"
#include "code_80057C60.h"
#include "code_80005FD0.h"
#include "update_objects.h"
#include "engine/TrackBrowser.h"
#include "engine/tracks/Track.h"
#include <actor_types.h>
#include <string.h>

extern int android_tour_cup_count(void);
extern void android_tour_select_cup(int index); // TourNames.cpp
extern float OTRGetAspectRatio(void);          // Engine.cpp
extern void android_tour_result_trace(void); // TourAchievements.c

#define PAUSE_MENU_ITEM 0xC7

// Read by the libultraship portrait-2D patch and Engine.cpp's edge helpers.
// Safe edges are fractions of the window, set from Android's insets.
int gTourHudMode = 0;
float gTourHudSafeTop = 0.0f;
float gTourHudSafeBottom = 0.0f;
float gTourHudSafeLeft = 0.0f;
float gTourHudSafeRight = 0.0f;
// Timer row of the race HUD in N64 units, set so LAP and TIME line up with
// the Android pause control (HudRow.kt). Negative leaves the stock layout.
float gTourHudRowY = -1.0f;

// Scene capture (SceneStore.kt): for a few frames the game draws no HUD and no
// road guide, so the app can copy a clean view of the course from the screen.
int gTourHideHudFrames = 0;
static s8 sSavedHudDisable = -1;
static int sSavedGuide = -1;
extern int gTourDrivingGuide; // TourGuide.c

// Course art (SceneryPass.kt): a muted Time Trials run to the starting grid
// that saves nothing and is quit as soon as the app has its picture.
int gTourScenery = 0;
extern int gTourPractice;
// Set by the app for the whole of setup's course-art step (MainActivity): the
// title and menus between the runs make no sound either, which matters when
// it carries on in the background or with the phone locked.
int gTourArtMute = 0;
static int sArtMuted = 0;

// Starting lights shown so far this race (Lakitu.cpp): 1 and 2 red, 3 green.
int gTourCountdownLights = 0;

// The item box the app places at the right safe edge (TourUi.kt), as fractions
// of the window: left, top, right, bottom. Negative: the stock position.
float gTourItemBox[4] = { -1.0f, -1.0f, -1.0f, -1.0f };
// The minimap's top-left as window fractions (TourUi.kt); negative: stock place.
float gTourMinimap[2] = { -1.0f, -1.0f };

// While the app copies the course for the menus, or during a course-art run,
// the race's own on-screen text (the intro's names, ghost notices) stays off.
int tour_menu_item_hidden(int type) {
    // Keep the stock scoreboard ticking, but never draw it behind the native results.
    if (gGamestate == RACING && gModeSelection == GRAND_PRIX && !gTourPractice &&
        (type == MENU_ITEM_TYPE_0AA || type == MENU_ITEM_TYPE_0AB || type == MENU_ITEM_TYPE_0AC)) return 1;
    return (gTourHideHudFrames > 0 || gTourScenery) && gGamestate == RACING;
}

// Portrait: the intro's letterbox bars reach past the HUD row at the top and
// the controls at the bottom, so the cup and course names sit on black beside
// the touch HUD instead of under it. Landscape keeps the stock bars. height is
// the stock bar's height (40 down to 0 as the bars open).
s32 tour_intro_bar(s32 height, int bottom) {
    const float aspect = OTRGetAspectRatio();
    if (gTourHudMode == 0 || !(aspect > 0.1f) || aspect >= 4.0f / 3.0f || height <= 0) return height;
    const float band = aspect * 0.75f; // the 4:3 canvas fitted to the width, as a share of the height
    const float safe = bottom ? gTourHudSafeBottom : gTourHudSafeTop;
    return (s32) (240.0f * safe * ((float) height / 40.0f) + (float) height * band + 0.5f);
}

static void apply_scene_capture(void) {
    if (gTourScenery && gGamestate == RACING) {
        // A course-art run shows the course only, and makes no sound.
        if (sSavedHudDisable < 0) {
            sSavedHudDisable = gHUDDisable;
            sSavedGuide = gTourDrivingGuide;
        }
        gHUDDisable = 1;
        gTourDrivingGuide = 0;
        audio_set_player_volume(SEQ_PLAYER_LEVEL, 0.0f);
        audio_set_player_volume(SEQ_PLAYER_ENV, 0.0f);
        audio_set_player_volume(SEQ_PLAYER_SFX, 0.0f);
        return;
    }
    if (gTourHideHudFrames > 0 && gGamestate == RACING) {
        if (sSavedHudDisable < 0) {
            sSavedHudDisable = gHUDDisable;
            sSavedGuide = gTourDrivingGuide;
        }
        gHUDDisable = 1;
        gTourDrivingGuide = 0;
        gTourHideHudFrames--;
    } else {
        gTourHideHudFrames = 0;
        if (sSavedHudDisable >= 0) {
            gHUDDisable = sSavedHudDisable;
            gTourDrivingGuide = sSavedGuide;
            sSavedHudDisable = -1;
        }
    }
}

// Game-side half of a tagged 2D group: Engine.cpp's edge helpers read the
// scope while the group's display list is built, and the G_NOOP tag tells the
// interpreter when it is drawn.
int gTourHudScope = -1;

void tour_hud_begin(int anchor) {
    gTourHudScope = anchor;
    gDPNoOpTag(gDisplayListHead++, 0x544F5500u | (u32) anchor);
}

void tour_hud_end(void) {
    gTourHudScope = -1;
    gDPNoOpTag(gDisplayListHead++, 0x544F55FFu);
}

static int menu_screen(void);

// Leaving a race for the menus (Quit from pause or results, a lost race's
// Quit, Change driver / course): the screen is reported as the menu being
// returned to from the moment the quit starts, and held until the game is
// really on it, so the app's own opaque menu covers the fade and the menu's
// first frames. The race, its HUD, the stock intro's bars and the course and
// cup names are never left showing under a menu.
static int sLeavingTo = -1;
static int sLeavingFrames = 0;

static int leaving_to(void) {
    if (gGamestate != RACING || !gIsInQuitToMenuTransition) return -1;
    switch (gGotoMode) {
        case MAIN_MENU_FROM_QUIT: return TOUR_SCREEN_MODE;
        case PLAYER_SELECT_MENU_FROM_QUIT: return TOUR_SCREEN_DRIVER;
        case COURSE_SELECT_MENU_FROM_QUIT: return TOUR_SCREEN_COURSE;
        default: return -1; // the next course, a retry or the cup's end: not a menu
    }
}

static int tour_screen(void) {
    int leaving = leaving_to();
    if (leaving >= 0) {
        if (sLeavingTo != leaving) android_tour_diag("leaving the race for menu screen %d", leaving);
        sLeavingTo = leaving;
        sLeavingFrames = 0;
        return leaving;
    }
    if (sLeavingTo >= 0) {
        int now = gGamestate == RACING ? -1 : menu_screen();
        // Held until the game is on that menu; never for more than ~4 s.
        if (now == sLeavingTo || ++sLeavingFrames > 240 || (gGamestate == RACING && !gIsInQuitToMenuTransition)) {
            sLeavingTo = -1;
        } else {
            return sLeavingTo;
        }
    }
    if (gGamestate == RACING) {
        if (gDemoMode != DEMO_MODE_INACTIVE) return TOUR_SCREEN_OTHER;
        if (gIsGamePaused) return TOUR_SCREEN_PAUSED;
        if (gRaceState >= RACE_CALCULATE_RANKS) return TOUR_SCREEN_RESULTS;
        return TOUR_SCREEN_RACE;
    }
    return menu_screen();
}

static int menu_screen(void) {
    if (gGamestate == ENDING) return TOUR_SCREEN_PODIUM;
    if (gGamestate == CREDITS_SEQUENCE) return TOUR_SCREEN_OTHER;
    switch (gMenuSelection) {
        case HARBOUR_MASTERS_MENU:
        case LOGO_INTRO_MENU:
            return TOUR_SCREEN_INTRO;
        case START_MENU:
            return TOUR_SCREEN_TITLE;
        case MAIN_MENU:
            // Only the Option and Data screens are stock screens; every other
            // step (including the first frames after a fade) stays on the touch
            // Game Select so the original one never flashes up underneath.
            return (gMainMenuSelection == MAIN_MENU_OPTION || gMainMenuSelection == MAIN_MENU_DATA)
                       ? TOUR_SCREEN_OTHER
                       : TOUR_SCREEN_MODE;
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

const char* android_tour_course_name(void) {
    Properties* props = CM_GetProps();
    return (props != NULL) ? props->Name : "";
}

const char* android_tour_cup_name(void) {
    const char* name = GetCupName();
    return name != NULL ? name : "";
}

// Practice Drive: a Time Trials run on Luigi Raceway (wide and forgiving)
// with Mario, started straight from the menus. It never reaches the finish:
// the drive ends after two of the three laps, so no time, record or ghost is
// saved.
int gTourPractice = 0;
int gTourQuickRace = 0;
static int sQuickRaceEntered = 0;
// Practice Drive teaches items in its own lesson (PracticeCoach's throw steps):
// until then it holds back Time Trials' starting mushrooms, so no item box or
// item window shows before the lesson. Practice Drive only; never other races.
int gTourPracticeItemsLocked = 0;

// Read by the Time Trials mushroom grant (code_80057C60.c, func_8005995C).
int tour_practice_holds_items(void) {
    return gTourPractice && gTourPracticeItemsLocked && gGamestate == RACING;
}

// Time Trials' starting triple mushroom comes through the item window, not the
// mushroom grant above: HUD init sets D_80165888, func_8007B254 seeds the
// window with ITEM_TRIPLE_MUSHROOM, and func_8007B34C copies the window into
// player one's held item. Practice Drive before its item lesson: the window
// isn't seeded, so nothing is held and nothing shows (1105 playtest: the
// mushroom showed on the very first lesson panel). Called from func_8007B34C.
void tour_practice_hold_tt_items(s32 playerId) {
    if (playerId == PLAYER_ONE && tour_practice_holds_items()) D_80165888 = 0;
}

// The item lesson (TOUR_GOAL_PRACTICE_ITEM): the first item of the drive.
// It unlocks items for the rest of the drive and gives [value] to player one.
static void practice_item_goal(int value) {
    if (gTourPractice && gGamestate == RACING && gRaceState == RACE_IN_PROGRESS && !gIsGamePaused &&
        gPlayerOne->currentItemCopy != value) {
        if (gPlayerOne->currentItemCopy != ITEM_NONE) consume_item(PLAYER_ONE);
        gTourPracticeItemsLocked = 0;
        func_8007ABFC(PLAYER_ONE, value);
    }
}

static int mode_column(int mode) {
    for (int c = 0; c <= gPlayerModeSelection[0]; c++) {
        if (gGameModePlayerSelection[0][c] == mode) return c;
    }
    return -1;
}

// One player, the mode and its class (or Time Trials' Begin), set up exactly
// as the stock Game Select's OK does (setup_game_mode_selected).
static int start_mode(int mode, int sub, int sounds) {
    gPlayerCount = 1;
    gPlayerCountSelection1 = 1;
    gScreenModeSelection = SCREEN_MODE_1P;
    int column = mode_column(mode);
    if (column < 0) return 0;
    if (mode == GRAND_PRIX && (sub < 0 || sub > sub_limit(column))) return 0;
    gGameModeMenuColumn[0] = column;
    gGameModeSubMenuColumn[0][column] = (mode == TIME_TRIALS) ? 0 : sub;
    gModeSelection = mode;
    gMainMenuSelection = MAIN_MENU_OK_SELECT;
    setup_game_mode_selected();
    if (sounds) play_sound2(SOUND_MENU_OK_CLICKED);
    return 1;
}

static void start_practice(void) {
    if (gMenuSelection != START_MENU && gMenuSelection != MAIN_MENU) return;
    if (!start_mode(TIME_TRIALS, 0, 0)) return;
    gCharacterSelections[0] = MARIO;
    SelectLuigiRaceway();
    CM_SetCup(GetMushroomCup());
    SetCupCursorPosition(TRACK_ONE);
    TrackBrowser_SetTrackFromCup();
    D_800DC540 = GetCupIndex();
    gCourseIndexInCup = GetCupCursorPosition();
    // The menus' own way into a race: past the course screen, then a fade.
    gMenuSelection = COURSE_SELECT_MENU;
    func_8009E1C0();
    gTourPractice = 1;
    gTourPracticeItemsLocked = 1;
}

// Course art: the same way into a race as Practice Drive, on any cup course.
// Time Trials saves nothing until a run is finished, and the app quits it on
// the grid, so no time, record or ghost is written.
static void start_scenery(int cup, int course) {
    // Only from Game Select: from the title the game falls into character
    // select (seen on the Pixel), so SceneryPass presses A there first.
    if (gMenuSelection != MAIN_MENU) return;
    if (cup < 0 || cup >= android_tour_cup_count() || course < 0 || course > 3) return;
    if (!start_mode(TIME_TRIALS, 0, 0)) return;
    gCharacterSelections[0] = MARIO;
    android_tour_select_cup(cup);
    if (course >= (int) GetCupSize()) return;
    SetCupCursorPosition(course);
    gCourseIndexInCup = course;
    D_800DC540 = GetCupIndex();
    TrackBrowser_SetTrackFromCup();
    if (gCupSelection >= 0 && gCupSelection < NUM_CUPS) {
        gCurrentCourseId = gCupCourseOrder[gCupSelection][course];
    }
    gMenuSelection = COURSE_SELECT_MENU;
    func_8009E1C0();
    gTourScenery = 1;
    android_tour_diag("Course art: cup %d course %d", cup, course);
}

// Time Trials' end menu (Retry, Course change, Driver change, Quit, Replay,
// Save ghost) is menu item 0BA in states 5..10, highlighted state = option.
#define RESULT_FIRST_STATE 5
#define RESULT_OPTION_COUNT 6

// A Grand Prix race finished 5th or worse ends on the stock lose menu
// (MENU_ITEM_TYPE_0AC): state 11 Retry, 12 Quit, taken once it reaches 11.
#define LOST_RETRY_STATE 11
#define LOST_QUIT_STATE 12
#define RESULT_RETRY 0
#define RESULT_QUIT 3

static MenuItem* lost_menu(void) {
    if (gGamestate != RACING || gModeSelection != GRAND_PRIX || gTourPractice) return NULL;
    return find_menu_items(MENU_ITEM_TYPE_0AC);
}

static int result_options(MenuItem** found) {
    MenuItem* lost = lost_menu();
    if (lost != NULL) {
        if (found) *found = lost;
        if (lost->state != LOST_RETRY_STATE && lost->state != LOST_QUIT_STATE) return 0;
        return (1 << RESULT_RETRY) | (1 << RESULT_QUIT);
    }
    MenuItem* item = (gModeSelection == TIME_TRIALS) ? find_menu_items(MENU_ITEM_TYPE_0BA) : NULL;
    if (found) *found = item;
    if (item == NULL || item->state < RESULT_FIRST_STATE || item->state >= RESULT_FIRST_STATE + RESULT_OPTION_COUNT) {
        return 0;
    }
    int mask = 0;
    for (int n = 0; n < RESULT_OPTION_COUNT; n++) {
        if (n == 4 && gPostTimeTrialReplayCannotSave == 1) continue;
        if (n == 5 && bPlayerGhostDisabled != 0) continue;
        mask |= 1 << n;
    }
    return mask;
}

// Next Race was acted on for the results now up (cleared once they're gone).
static int sNextRaceAdvanced = 0;

static int results_phase(void) {
    if (gTourQuickRace) {
        if (gGamestate != RACING || gRaceState < RACE_CALCULATE_RANKS) return TOUR_RESULTS_NONE;
        if (gIsInQuitToMenuTransition) return TOUR_RESULTS_ADVANCING;
        return gRaceState == RACE_CALCULATE_RANKS ? TOUR_RESULTS_FINISHING : TOUR_RESULTS_READY;
    }
    int grandPrix = gGamestate == RACING && gModeSelection == GRAND_PRIX && !gTourPractice && !gTourScenery &&
                    gRaceState >= RACE_CALCULATE_RANKS;
    MenuItem* board = grandPrix ? find_menu_items(MENU_ITEM_TYPE_0AB) : NULL;
    return tour_results_phase(grandPrix, grandPrix && lost_menu() != NULL,
                              grandPrix && find_menu_items(MENU_ITEM_TYPE_0AA) != NULL, board != NULL,
                              board ? board->state : 0, D_800DDB24 != 0, sNextRaceAdvanced);
}

// For the opt-in race log's place check (TourDiag.c).
int android_tour_results_phase(void) {
    return results_phase();
}

// ---- The item box (TourUi's item control) --------------------------------
//
// What player one can still use. A held item is currentItemCopy, but using
// triple shells or a banana bunch clears it (consume_item) while the shells
// keep orbiting and the bananas keep trailing, each still fired or dropped by
// Z (the parent actor's update reads it). So the box follows those parents
// too, until the last shell or banana is gone. *count: how many are left
// where the game says so exactly (0 otherwise).
int tour_usable_item(int* count) {
    *count = 0;
    if (gGamestate != RACING || tour_practice_holds_items()) return ITEM_NONE;
    const s32 held = gPlayerOne->currentItemCopy;
    if (held != ITEM_NONE) {
        switch (held) {
            case ITEM_DOUBLE_MUSHROOM: *count = 2; break;
            case ITEM_TRIPLE_MUSHROOM:
            case ITEM_TRIPLE_GREEN_SHELL:
            case ITEM_TRIPLE_RED_SHELL: *count = 3; break;
            default: break;
        }
        return held;
    }
    const size_t actors = CM_GetActorSize();
    for (size_t i = 0; i < actors; i++) {
        struct Actor* actor = CM_GetActor(i);
        if (actor == NULL || !(actor->flags & 0x8000)) continue;
        if (actor->type == ACTOR_TRIPLE_GREEN_SHELL || actor->type == ACTOR_TRIPLE_RED_SHELL) {
            TripleShellParent* parent = (TripleShellParent*) actor;
            // Still appearing (state < ORBIT_PLAYER) counts as usable, so the
            // box doesn't blink out between the use and the first shell.
            if (parent->playerId != PLAYER_ONE || (parent->shellsAvailable <= 0 && parent->state >= ORBIT_PLAYER)) {
                continue;
            }
            *count = parent->shellsAvailable > 0 ? parent->shellsAvailable : 0;
            return actor->type == ACTOR_TRIPLE_GREEN_SHELL ? ITEM_TRIPLE_GREEN_SHELL : ITEM_TRIPLE_RED_SHELL;
        }
        if (actor->type == ACTOR_BANANA_BUNCH) {
            struct BananaBunchParent* bunch = (struct BananaBunchParent*) actor;
            if (bunch->playerId != PLAYER_ONE || bunch->bananasAvailable <= 0) continue;
            *count = bunch->bananasAvailable;
            return ITEM_BANANA_BUNCH;
        }
    }
    return ITEM_NONE;
}

// The item roulette is spinning (the item window's states before an item is
// held; draw_item_window, update_objects.c func_8007B34C).
int tour_item_rolling(void) {
    if (gGamestate != RACING || tour_practice_holds_items()) return 0;
    const Object* window = &gObjectList[gItemWindowObjectByPlayerId[PLAYER_ONE]];
    return gPlayerOne->currentItemCopy == ITEM_NONE && window->state >= 2 && window->state <= 7;
}

// The engine's own results for the app's results screen, by finishing order:
// who finished where, the points this race gives (only when the player
// qualified; a lost race gives none), and the cup total as the game holds it,
// which the stock scoreboard counts up as it goes.
static void fill_standings(int* s, int screen) {
    int* out = &s[TOUR_SLOT_STANDINGS];
    memset(out, 0, sizeof(int) * 8 * TOUR_STANDING_FIELDS);
    s[TOUR_SLOT_PLACE] = 0;
    // In a Grand Prix race: the place the stock HUD would show (func_8004E800,
    // which Android leaves to the app's compact top-centre place), and only
    // while the stock one would be up.
    if (screen == TOUR_SCREEN_RACE && gGamestate == RACING && gModeSelection == GRAND_PRIX && !gTourPractice &&
        !gTourScenery && D_8018D2A4 != 0 && playerHUD[PLAYER_ONE].unk_81 != 0) {
        int rank = tour_hud_place(playerHUD[PLAYER_ONE].lapCount, D_8018CF98[PLAYER_ONE],
                                  gGPCurrentRaceRankByPlayerId[PLAYER_ONE]);
        if (rank >= 0 && rank < 8) s[TOUR_SLOT_PLACE] = rank + 1;
        return;
    }
    if (screen != TOUR_SCREEN_RESULTS || gGamestate != RACING || gModeSelection != GRAND_PRIX || gTourPractice) return;
    const int scored = !gTourQuickRace && gGPCurrentRaceRankByPlayerId[0] < 4;
    s[TOUR_SLOT_PLACE] = gGPCurrentRaceRankByPlayerId[0] + 1;
    for (int rank = 0; rank < 8; rank++) {
        int player = gGPCurrentRacePlayerIdByRank[rank];
        if (player < 0 || player >= NUM_PLAYERS) continue;
        int character = gPlayers[player].characterId;
        int* row = &out[rank * TOUR_STANDING_FIELDS];
        row[0] = character;
        row[1] = (player < gPlayerCount ? TOUR_STANDING_HUMAN : 0) | (scored ? TOUR_STANDING_SCORED : 0);
        row[2] = (scored && rank < 4) ? gGPPointRewards[rank] : 0;
        row[3] = (!gTourQuickRace && character >= 0 && character < 8) ? gGPPointsByCharacterId[character] : 0;
    }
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
    s[TOUR_SLOT_EXTRA] = has_unlocked_extra_mode() ? 1 : 0;
    s[TOUR_SLOT_CUP_RACE] = gCourseIndexInCup;
    s[TOUR_SLOT_PRACTICE] = (gTourPractice && gGamestate == RACING) ? 1 : 0;
    s[TOUR_SLOT_PRACTICE_LOADING] = (gTourPractice && gGamestate != RACING) ? 1 : 0;
    s[TOUR_SLOT_HELD_ITEM] = (gGamestate == RACING) ? gPlayerOne->currentItemCopy : 0;
    {
        int count = 0;
        s[TOUR_SLOT_USABLE_ITEM] = tour_usable_item(&count);
        s[TOUR_SLOT_ITEM_COUNT] = count;
        s[TOUR_SLOT_ITEM_ROLLING] = tour_item_rolling();
    }
    s[TOUR_SLOT_DRIFTING] = (gGamestate == RACING && (gPlayerOne->effects & DRIFTING_EFFECT)) ? 1 : 0;
    s[TOUR_SLOT_RACE_STATE] = (gGamestate == RACING) ? gRaceState : 0;
    if (gGamestate == RACING) {
        hud_player* hud = &playerHUD[PLAYER_ONE];
        s[TOUR_SLOT_LAP] = (hud->lapCount >= 3) ? 4 : hud->alsoLapCount + 1;
        s[TOUR_SLOT_TIME] = (int) hud->someTimer;
        s[TOUR_SLOT_LAP_TIME] = (hud->blinkTimer != 0) ? (int) hud->someTimer1 : -1;
        s[TOUR_SLOT_SPEED] = (int) ((gPlayerOne->speed / 18.0f) * 216.0f + 0.5f);
        s[TOUR_SLOT_BACKING_UP] = (gPlayerOne->kartProps & BACK_UP) != 0;
        tour_lap_splits(hud->alsoLapCount, hud->lapCompletionTimes, &s[TOUR_SLOT_SPLIT1]);
    } else {
        tour_lap_splits(0, NULL, &s[TOUR_SLOT_SPLIT1]);
        s[TOUR_SLOT_SPEED] = 0;
        s[TOUR_SLOT_LAP] = 0;
        s[TOUR_SLOT_TIME] = 0;
        s[TOUR_SLOT_LAP_TIME] = -1;
    }
    {
        MenuItem* results = NULL;
        s[TOUR_SLOT_RESULT_OPTIONS] = (screen == TOUR_SCREEN_RESULTS) ? result_options(&results) : 0;
        if (!s[TOUR_SLOT_RESULT_OPTIONS]) s[TOUR_SLOT_RESULT_CURSOR] = 0;
        else if (results->type == MENU_ITEM_TYPE_0AC)
            s[TOUR_SLOT_RESULT_CURSOR] = (results->state == LOST_RETRY_STATE) ? RESULT_RETRY : RESULT_QUIT;
        else s[TOUR_SLOT_RESULT_CURSOR] = results->state - RESULT_FIRST_STATE;
    }
    s[TOUR_SLOT_RESULTS_PHASE] = (screen == TOUR_SCREEN_RESULTS) ? results_phase() : TOUR_RESULTS_NONE;
    s[TOUR_SLOT_LIGHTS] = (gGamestate == RACING) ? gTourCountdownLights : 0;
    s[TOUR_SLOT_SCENERY] = gTourScenery;
    s[TOUR_SLOT_QUICK_RACE] = gTourQuickRace;
    s[TOUR_SLOT_RULES] = tour_rules_signature(CVarGetInteger("gTourCpuRules", 0), CVarGetInteger("gEnableCustomCC", 0),
                                              CVarGetFloat("gCustomCC", 150.0f), CVarGetInteger("gNoWallColision", 0),
                                              CVarGetFloat("gMinHeight", 0.0f), CVarGetInteger("gEnableMoonJump", 0));
    fill_standings(s, screen);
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

static void mode_sound(int mode) {
    switch (mode) {
        case GRAND_PRIX: play_sound2(SOUND_MENU_GP); break;
        case TIME_TRIALS: play_sound2(SOUND_MENU_TIME_TRIALS); break;
        case VERSUS: play_sound2(SOUND_MENU_VERSUS); break;
        default: play_sound2(SOUND_MENU_BATTLE); break;
    }
}

// Applies a touch-menu choice by setting the stock menu's own state directly,
// exactly as if its cursor were already there. Only the confirmation is a
// press (A), so the original confirm steps, sounds and transitions still run.
// Nothing is walked through intermediate entries.
static int next_race_possible(void); // Next Race, below

// Quick Race results, once the race is over and before any way out has begun:
// Race Again and Change Track act at most once (the first starts the quit
// transition, which closes this for the second).
static int quick_race_results_open(void) {
    return gTourQuickRace && gGamestate == RACING && gRaceState == RACE_FINISHED && !gIsInQuitToMenuTransition;
}
static void next_race_tap(void);

#ifdef TOUR_ENABLE_TESTER_TOOLS
static int sPodiumPreview;
static s8 sPreviousPodiumOrder[NUM_PLAYERS];
static int sPreviewOldPlayerCount, sPreviewOldPlayerCountSelection;

static void preview_podium(void) {
    // Never replace an active race, results or an existing game transition.
    if (gGamestate < START_MENU_FROM_QUIT || gGamestate > COURSE_SELECT_MENU_FROM_QUIT ||
        gGamestateNext != gGamestate || gMenuSelection != START_MENU) return;
    int selected = gCharacterSelections[0];
    if (selected < 0 || selected >= NUM_PLAYERS) return;
    sPreviewOldPlayerCount = gPlayerCount;
    sPreviewOldPlayerCountSelection = gPlayerCountSelection1;
    gPlayerCount = gPlayerCountSelection1 = 1;
    memcpy(sPreviousPodiumOrder, gCharacterIdByGPOverallRank, sizeof sPreviousPodiumOrder);
    gCharacterIdByGPOverallRank[0] = selected;
    for (int cid = 0, slot = 1; cid < NUM_PLAYERS; ++cid) {
        if (cid != selected) gCharacterIdByGPOverallRank[slot++] = cid;
    }
    // Enter the actual scene directly, bypassing GP points, trophies and awards.
    sPodiumPreview = 1;
    gGamestateNext = ENDING;
}
#endif

static void exit_podium(void) {
    if (gGamestate != ENDING || gGotoMenu != 0xFFFF) return;
    // The race completed before ENDING. Use the ceremony's own exit transition.
    gMenuSelection = MAIN_MENU;
    gGotoMenu = MAIN_MENU_FROM_QUIT;
}

static void apply_goal(int kind, int value, int confirm) {
    int p = players_index();
    switch (kind) {
        case TOUR_GOAL_PRESS:
            android_tour_press((uint16_t) value);
            return;

        case TOUR_GOAL_EXIT_PODIUM:
            exit_podium();
            return;

#ifdef TOUR_ENABLE_TESTER_TOOLS
        case TOUR_GOAL_PREVIEW_PODIUM:
            preview_podium();
            return;
#endif

        case TOUR_GOAL_PLAYERS:
            // Touch-only Android plays single-player.
            if (gMenuSelection == MAIN_MENU && gPlayerCount != 1) {
                gPlayerCount = 1;
                gPlayerCountSelection1 = 1;
                gScreenModeSelection = SCREEN_MODE_1P;
                gMainMenuSelection = MAIN_MENU_MODE_SELECT;
                reset_cycle_flash_menu();
            }
            return;

        case TOUR_GOAL_MODE: {
            if (gMenuSelection != MAIN_MENU || gMainMenuSelection < MAIN_MENU_PLAYER_SELECT) return;
            if (value < 0 || value > gPlayerModeSelection[p]) return;
            int mode = gGameModePlayerSelection[p][value];
            gGameModeMenuColumn[p] = value;
            gModeSelection = mode;
            gMainMenuSelection = (mode == BATTLE) ? MAIN_MENU_OK_SELECT : MAIN_MENU_MODE_SUB_SELECT;
            gMenuTimingCounter = 0;
            reset_cycle_flash_menu();
            mode_sound(mode);
            return;
        }

        case TOUR_GOAL_SUB: {
            if (gMenuSelection != MAIN_MENU || gMainMenuSelection < MAIN_MENU_MODE_SUB_SELECT) return;
            int column = gGameModeMenuColumn[p];
            int mode = gGameModePlayerSelection[p][column];
            if (mode == BATTLE || value < 0 || value > sub_limit(column)) return;
            gGameModeSubMenuColumn[p][column] = value;
            reset_cycle_flash_menu();
            if (mode == TIME_TRIALS && value == 1) {
                // Records: the stock A handler opens the data screen from here.
                gMainMenuSelection = MAIN_MENU_MODE_SUB_SELECT;
                android_tour_press(A_BUTTON);
                return;
            }
            gMainMenuSelection = MAIN_MENU_OK_SELECT;
            gMenuTimingCounter = 0;
            play_sound2(SOUND_MENU_SELECT);
            return;
        }

        case TOUR_GOAL_DRIVER: {
            if (gMenuSelection != CHARACTER_SELECT_MENU || value < 1 || value > 8) return;
            if (gPlayerSelectMenuSelection != PLAYER_SELECT_MENU_MAIN) {
                gPlayerSelectMenuSelection = PLAYER_SELECT_MENU_MAIN;
                gCharacterGridIsSelected[0] = false;
            }
            if (gCharacterGridSelections[0] != value) {
                gCharacterGridIsSelected[0] = false;
                if (!is_character_spot_free(value)) return;
                gCharacterGridSelections[0] = value;
                gCharacterSelections[0] = sCharacterGridOrder[value - 1];
                play_sound2(SOUND_MENU_CURSOR_MOVE);
            }
            if (confirm && !gCharacterGridIsSelected[0]) android_tour_press(A_BUTTON);
            return;
        }

        case TOUR_GOAL_CUP: {
            if (gMenuSelection != COURSE_SELECT_MENU) return;
            if (value < 0 || value >= android_tour_cup_count()) return;
            gSubMenuSelection = SUB_MENU_MAP_SELECT_CUP;
            if ((int) GetCupIndex() != value) {
                android_tour_select_cup(value);
                play_sound2(SOUND_MENU_CURSOR_MOVE);
            }
            reset_cycle_flash_menu();
            if (confirm) android_tour_press(A_BUTTON);
            return;
        }

        case TOUR_GOAL_COURSE: {
            if (gMenuSelection != COURSE_SELECT_MENU || (gModeSelection == GRAND_PRIX && !gTourQuickRace)) return;
            if (value < 0 || value >= (int) GetCupSize()) return;
            if (gSubMenuSelection != SUB_MENU_MAP_SELECT_BATTLE_COURSE) gSubMenuSelection = SUB_MENU_MAP_SELECT_COURSE;
            if ((int) GetCupCursorPosition() != value) {
                SetCupCursorPosition(value);
                gCourseIndexInCup = value;
                play_sound2(SOUND_MENU_CURSOR_MOVE);
            }
            reset_cycle_flash_menu();
            if (confirm) android_tour_press(A_BUTTON);
            return;
        }

        case TOUR_GOAL_RESULT_OPTION: {
            MenuItem* item = NULL;
            int mask = result_options(&item);
            if (!mask || value < 0 || value >= RESULT_OPTION_COUNT || !(mask & (1 << value))) return;
            if (item->type == MENU_ITEM_TYPE_0AC) {
                // The lose menu's own choice and confirm: Retry replays the
                // race (D_8016556E), Quit goes back to the menus, both through
                // the game's fade (func_8009CE64).
                item->state = (value == RESULT_RETRY) ? LOST_RETRY_STATE : LOST_QUIT_STATE;
                android_tour_diag("Lost race: %s", value == RESULT_RETRY ? "Retry" : "Quit");
            } else {
                item->state = RESULT_FIRST_STATE + value;
            }
            android_tour_press(A_BUTTON);
            return;
        }

        case TOUR_GOAL_NEXT_RACE:
            next_race_tap();
            return;

        case TOUR_GOAL_QUIT:
            // Same as the pause menu's Quit: back to Game Select. Saved
            // records, ghosts and cup trophies are already written by then.
            if (gGamestate != RACING || gIsInQuitToMenuTransition) return;
            gIsGamePaused = 0;
            func_80290338();
            return;

        case TOUR_GOAL_PRACTICE:
            if (gGamestate != RACING) start_practice();
            return;

        case TOUR_GOAL_SCENERY:
            if (gGamestate != RACING) start_scenery(value / 4, value % 4);
            return;

        case TOUR_GOAL_PRACTICE_ITEM:
            practice_item_goal(value);
            return;

        case TOUR_GOAL_QUICK_RACE:
            if (gMenuSelection == MAIN_MENU && !is_screen_being_faded() && start_mode(GRAND_PRIX, value, 1)) {
                gTourQuickRace = 1;
                sQuickRaceEntered = 0;
                func_8009E1C0();
            }
            return;

        case TOUR_GOAL_QUICK_RETRY:
            if (quick_race_results_open()) func_802903B0();
            return;

        case TOUR_GOAL_QUICK_COURSE:
            // The stock Course Change (the Versus end menu's): course select
            // again with the same driver and class; Quick Race stays on, so
            // the course picker still offers every course of the cup.
            if (quick_race_results_open()) func_80290388();
            return;

        case TOUR_GOAL_START: {
            if (gMenuSelection != MAIN_MENU) return;
            gTourQuickRace = 0;
            int mode = value >> 4, sub = value & 15;
            if (mode == TIME_TRIALS && sub == 1) {
                // Records: the stock Data screen, as Time Trials' Data entry opens it.
                int column = mode_column(TIME_TRIALS);
                if (column < 0) return;
                gPlayerCount = 1;
                gPlayerCountSelection1 = 1;
                gGameModeMenuColumn[0] = column;
                gGameModeSubMenuColumn[0][column] = 1;
                gModeSelection = TIME_TRIALS;
                gMainMenuSelection = MAIN_MENU_MODE_SUB_SELECT;
                func_8009E258();
                play_sound2(SOUND_MENU_DATA);
                return;
            }
            if (start_mode(mode, sub, 1)) func_8009E1C0();
            return;
        }

        case TOUR_GOAL_DRIVER_START: {
            // The stock grid's pick and OK in one: voice, then on to the course screen.
            if (gMenuSelection != CHARACTER_SELECT_MENU || value < 1 || value > 8) return;
            if (!is_character_spot_free(value) && gCharacterGridSelections[0] != value) return;
            gCharacterGridSelections[0] = value;
            gCharacterSelections[0] = sCharacterGridOrder[value - 1];
            gCharacterGridIsSelected[0] = true;
            func_800C90F4(0, 0x2900800e + (gCharacterSelections[0] << 4));
            gPlayerSelectMenuSelection = PLAYER_SELECT_MENU_OK;
            func_8009E1C0();
            play_sound2(0x49008016);
            return;
        }

        case TOUR_GOAL_COURSE_START: {
            // The stock course screen's OK: the cup (and course outside Grand
            // Prix) set, then the fade into the race.
            if (gMenuSelection != COURSE_SELECT_MENU) return;
            int cup = value >> 4, course = (gModeSelection == GRAND_PRIX && !gTourQuickRace) ? TRACK_ONE : (value & 15);
            if (cup < 0 || cup >= android_tour_cup_count()) return;
            if ((int) GetCupIndex() != cup) android_tour_select_cup(cup);
            if (course < 0 || course >= (int) GetCupSize()) return;
            SetCupCursorPosition(course);
            gCourseIndexInCup = course;
            D_800DC540 = GetCupIndex();
            TrackBrowser_SetTrackFromCup();
            if (gCupSelection >= 0 && gCupSelection < NUM_CUPS) {
                gCurrentCourseId = gCupCourseOrder[gCupSelection][course];
            }
            gSubMenuSelection = SUB_MENU_MAP_SELECT_OK;
            func_8009E1C0();
            func_800CA330(0x19);
            play_sound2(SOUND_MENU_OK_CLICKED);
            return;
        }

        case TOUR_GOAL_MAIN_BUTTON:
            // The stock menu takes L/R only on its first step.
            if (gMenuSelection != MAIN_MENU || (value != L_TRIG && value != R_TRIG)) return;
            gMainMenuSelection = MAIN_MENU_PLAYER_SELECT;
            android_tour_press((uint16_t) value);
            return;

        default:
            return;
    }
}

// ---- Next Race -----------------------------------------------------------
//
// The Grand Prix results (MENU_ITEM_TYPE_0AB, func_800AC458) run the finish
// and the points count on their own timers and stop at state 11, where the
// stock game waits for A (D_8018D9D8, worked out in the render pass, and
// cleared on the way into state 11 by func_800921B4). The app shows NEXT RACE
// only once the results are there (TOUR_RESULTS_READY), and a tap does what
// the stock A does at state 11 at once: state 12, the next-course sound, and
// the stock slide-out to set_next_course (D_8015F894 = 4). Exactly once: a tap
// at any other moment is ignored, never remembered for later.

static int next_race_possible(void) {
    return gGamestate == RACING && gModeSelection == GRAND_PRIX && !gTourPractice && !gTourQuickRace &&
           gRaceState >= RACE_CALCULATE_RANKS && !gIsInQuitToMenuTransition;
}

static void next_race_tap(void) {
    MenuItem* item = next_race_possible() ? find_menu_items(MENU_ITEM_TYPE_0AB) : NULL;
    int state = item ? item->state : -1;
    switch (tour_next_race_tap(next_race_possible(), item != NULL, state, D_800DDB24 != 0, sNextRaceAdvanced)) {
        case TOUR_NEXT_ACT:
            item->state = 12;
            item->param2 = item->row;
            play_sound2(SOUND_ACTION_NEXT_COURSE);
            sNextRaceAdvanced = 1;
            android_tour_diag("Next Race: tap at results state 11 -> 12; the next course loads next");
            break;
        case TOUR_NEXT_NOT_READY:
            android_tour_diag("Next Race: tap ignored, results not ready (results state %d)", state);
            break;
        case TOUR_NEXT_ALREADY:
            android_tour_diag("Next Race: tap ignored, already moving on (results state %d)", state);
            break;
        default:
            android_tour_diag("Next Race: tap ignored (gamestate %d, mode %d, practice %d, race state %d, quitting %d)",
                              gGamestate, gModeSelection, gTourPractice, gRaceState, gIsInQuitToMenuTransition);
            break;
    }
}

// Every frame: forget the last results' Next Race once they're gone, and (in
// the opt-in race log only) trace the results' own steps, so a results screen
// that stops short of READY on a device shows exactly where it stopped.
static void next_race_step(void) {
    if (gGamestate != RACING || gRaceState < RACE_CALCULATE_RANKS) sNextRaceAdvanced = 0;
    static int last[8] = { -99, -99, -99, -99, -99, -99, -99, -99 };
    if (gGamestate != RACING || gModeSelection != GRAND_PRIX || gRaceState < RACE_CALCULATE_RANKS) {
        last[0] = -99;
        return;
    }
    MenuItem* card = find_menu_items(MENU_ITEM_TYPE_0AA);
    MenuItem* board = find_menu_items(MENU_ITEM_TYPE_0AB);
    int now[8] = { gRaceState, D_8015F894, card ? card->state : -1, board ? board->state : -1,
                   results_phase(), gIsGamePaused, gActiveScreenMode, lost_menu() != NULL };
    if (memcmp(now, last, sizeof now) != 0) {
        memcpy(last, now, sizeof now);
        android_tour_diag("results: race state %d, step %d, card %d, board %d, phase %d, paused %d, screens %d, lost %d",
                          now[0], now[1], now[2], now[3], now[4], now[5], now[6], now[7]);
    }
}

static void walk_menus(void) {
    int value = 0, confirm = 0;
    int kind = android_tour_goal(&value, &confirm);
    if (kind == TOUR_GOAL_NONE) return;
    // Next Race acts (or is ignored) in the frame it arrives: never held
    // behind a menu press or a screen fade, so nothing is ever left queued.
    if (kind == TOUR_GOAL_NEXT_RACE || kind == TOUR_GOAL_EXIT_PODIUM) {
        apply_goal(kind, value, confirm);
        android_tour_goal_done();
        return;
    }
    // Let a previous confirm land, and never act mid-fade (nor while the
    // app already shows the menu a quit is on its way to).
    if (android_tour_pressing() || is_screen_being_faded() || sLeavingTo >= 0) return;
    apply_goal(kind, value, confirm);
    android_tour_goal_done();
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
#ifdef TOUR_ENABLE_TESTER_TOOLS
    if (sPodiumPreview) {
        if (gGamestate == ENDING && gGotoMenu != 0xFFFF) {
            // A preview must never launch the Special Cup credits path.
            gMenuSelection = MAIN_MENU;
            gGotoMenu = MAIN_MENU_FROM_QUIT;
        } else if (gGamestate != ENDING) {
            memcpy(gCharacterIdByGPOverallRank, sPreviousPodiumOrder, sizeof sPreviousPodiumOrder);
            gPlayerCount = sPreviewOldPlayerCount;
            gPlayerCountSelection1 = sPreviewOldPlayerCountSelection;
            sPodiumPreview = 0;
        }
    }
#endif
    TourFrame frame = { 0 };
    int screen = tour_screen();
    if (gTourQuickRace) {
        // The opening fade still reports Game Select for a few frames. Clear
        // only after actually entering driver/course selection or the race.
        if (screen == TOUR_SCREEN_DRIVER || screen == TOUR_SCREEN_COURSE || gGamestate == RACING) {
            sQuickRaceEntered = 1;
        }
        if (sQuickRaceEntered && gGamestate != RACING &&
            (screen == TOUR_SCREEN_MODE || screen == TOUR_SCREEN_TITLE)) gTourQuickRace = 0;
    }
    s32 first = D_800F0B50[gModeSelection];
    s32 last = D_800F0B54[gModeSelection];
    MenuItem* pause = (screen == TOUR_SCREEN_PAUSED) ? find_menu_items(PAUSE_MENU_ITEM) : NULL;

    frame.racing = screen == TOUR_SCREEN_RACE &&
                   (gRaceState == RACE_SETUP || gRaceState == RACE_STAGING || gRaceState == RACE_IN_PROGRESS);
    // start_race() at GO moves to RACE_IN_PROGRESS and lifts the start sequence.
    frame.started = frame.racing && gRaceState == RACE_IN_PROGRESS && !(gPlayerOne->type & PLAYER_START_SEQUENCE);
    frame.pauseReady = pause != NULL && pause->state >= first && pause->state <= last && !is_screen_being_faded();
    apply_scene_capture();
    android_tour_result_trace();
    // A Practice Drive ends when its race does, and never runs a full lap:
    // after two laps it goes back to Game Select, before the finish saves anything.
    // A course-art run ends when the app quits it (or anything else leaves
    // the race): the menus' sound comes back as the player set it.
    if (gTourScenery && gGamestate != RACING && gMenuSelection != COURSE_SELECT_MENU) {
        gTourScenery = 0;
        android_tour_apply_volumes();
    }
    if (gTourArtMute) {
        audio_set_player_volume(SEQ_PLAYER_LEVEL, 0.0f);
        audio_set_player_volume(SEQ_PLAYER_ENV, 0.0f);
        audio_set_player_volume(SEQ_PLAYER_SFX, 0.0f);
        sArtMuted = 1;
    } else if (sArtMuted) {
        sArtMuted = 0;
        android_tour_apply_volumes();
    }
    if (gGamestate != RACING) gTourCountdownLights = 0;
    if (gTourPractice) {
        if (gGamestate != RACING && gMenuSelection != COURSE_SELECT_MENU) {
            gTourPractice = 0;
            gTourPracticeItemsLocked = 0;
        } else if (gGamestate == RACING && playerHUD[PLAYER_ONE].lapCount >= 2 && !gIsInQuitToMenuTransition) {
            gIsGamePaused = 0;
            func_80290338();
        }
    }
    fill_snapshot(frame.snapshot, screen);
    // Enables the portrait layout of tagged 2D groups (TourHudScope.h).
    gTourHudMode = 1;
    // One top row: pause, LAP and TIME (HudRow.kt). The timer's digits hang
    // 16 units down from its y and LAP is centred on its y, so LAP sits 8
    // below the timer's y: the stock relationship, moved level with pause.
    if (frame.racing && gScreenModeSelection == SCREEN_MODE_1P && gTourHudRowY >= 0.0f) {
        s16 row = (s16) (gTourHudRowY + 0.5f);
        playerHUD[PLAYER_ONE].timerY = row;
        playerHUD[PLAYER_ONE].lapY = row + 8;
    }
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
    next_race_step();
    android_tour_diag_frame(gTourPractice, gControllerPads[0].button);
}

#endif // __ANDROID__
