// Time Trials pause against the game's own recording and ghost code.
//
// replays_loop, save_player_replay and process_player_ghost_replay are copied
// verbatim from src/replays.c at build time (extract_c_function.py), and run
// once per frame the way race_logic_loop runs them: replays_loop every frame,
// the race tick only while not paused. Built twice: with __ANDROID__ (the
// Android rule) and without (stock), so the test also shows what changed.
//
// Android, checked over many random runs with pauses at random moments:
//   - a pause never marks the run unsaveable (no red "can't save" warning);
//   - nothing is recorded while paused: the recording holds exactly the
//     inputs of the frames the race actually ran;
//   - played back as a ghost from the start, the recording gives the same
//     stick and buttons, frame by frame, as the live run (resume included).
// Stock (no __ANDROID__): the first pause stops the recording and marks the
// run unsaveable, as on the N64.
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

#define UNUSED __attribute__((unused))
#define A_BUTTON 0x8000
#define B_BUTTON 0x4000
#define Z_TRIG 0x2000
#define START_BUTTON 0x1000
#define L_TRIG 0x0020
#define R_TRIG 0x0010
#define U_JPAD 0x0800
#define D_JPAD 0x0400
#define L_JPAD 0x0200
#define R_JPAD 0x0100
#define U_CBUTTONS 0x0008
#define D_CBUTTONS 0x0004
#define L_CBUTTONS 0x0002
#define R_CBUTTONS 0x0001
// As in src/replays.c (the workflow checks the line is unchanged there).
#define REPLAY_MASK (ALL_BUTTONS ^ (A_BUTTON | B_BUTTON | Z_TRIG | R_TRIG | L_TRIG))

struct Controller {
    s16 rawStickX, rawStickY;
    u16 button, buttonPressed, buttonDepressed;
};
typedef struct { u16 type; s32 lakituProps; } Player;

static struct Controller sPads[8];
static struct Controller* gControllerOne = &sPads[0];
static struct Controller* gControllerSix = &sPads[5];
static Player sPlayers[3];
static Player* gPlayerOne = &sPlayers[0];
static Player* gPlayerTwo = &sPlayers[1];

static s32 D_8015F890;
static s32 gIsGamePaused;
static s32 gPauseTriggered;
static s32 gPostTimeTrialReplayCannotSave;

static u16 sPlayerGhostButtonsPrev;
static u32 sPlayerGhostFramesRemaining;
static s16 sPlayerGhostReplayIdx;
static u32* sPlayerGhostReplay;
static s16 sPlayerInputIdx;
static u32* sPlayerInputs;

static u32 sRecording[0x1001];
static int sTicks; // race frames recorded through func_80005B18

static void func_80005AE8(Player* p) { (void) p; }
static void func_80005E6C(void) {}
void save_player_replay(void);
// The part of func_80005B18 that matters here: one recorded frame per call.
static void func_80005B18(void) {
    sTicks++;
    save_player_replay();
}

#include "tt_pause_engine.inc"

static void reset(void) {
    memset(sPads, 0, sizeof sPads);
    memset(sPlayers, 0, sizeof sPlayers);
    memset(sRecording, 0, sizeof sRecording);
    gIsGamePaused = gPauseTriggered = gPostTimeTrialReplayCannotSave = 0;
    sPlayerInputs = sRecording;
    sPlayerInputs[0] = (u32) -1;
    sPlayerInputIdx = 0;
    sTicks = 0;
}

typedef struct { s16 x, y; u16 b; } Frame;

static u16 random_buttons(void) {
    u16 b = 0;
    if (rand() % 4) b |= A_BUTTON;
    if (rand() % 9 == 0) b |= B_BUTTON;
    if (rand() % 7 == 0) b |= R_TRIG;
    if (rand() % 23 == 0) b |= Z_TRIG;
    return b;
}

int main(void) {
    int failures = 0;
    srand(7);
    for (int run = 0; run < 3000; run++) {
        reset();
        Frame live[1500];
        int liveCount = 0;
        int frames = 300 + rand() % 900;
        int pauses = 0;
        Frame held = { 0, 0, 0 };
        for (int f = 0; f < frames && liveCount < 1500; f++) {
            // Inputs change now and then, as a thumb does.
            if (rand() % 6 == 0) {
                held.x = (s16) (rand() % 161 - 80);
                held.y = (s16) (rand() % 21 - 10);
                held.b = random_buttons();
            }
            // Pause now and then, for a while (the player is on the pause sheet).
            if (!gIsGamePaused && rand() % 97 == 0) {
                gIsGamePaused = 1;
                pauses++;
#ifndef __ANDROID__
                gPauseTriggered = 1; // the stock pause branch of func_8028F970
#endif
            }
            else if (gIsGamePaused && rand() % 30 == 0) gIsGamePaused = 0;
            gControllerOne->rawStickX = held.x;
            gControllerOne->rawStickY = held.y;
            gControllerOne->button = held.b | (gIsGamePaused ? START_BUTTON : 0);
            int before = sTicks;
            replays_loop();
            if (sTicks != before) live[liveCount++] = held; // the race ran this frame
            if (gIsGamePaused && sTicks != before) {
                printf("run %d: recorded a frame while paused\n", run);
                failures++;
            }
        }
#ifdef __ANDROID__
        if (gPostTimeTrialReplayCannotSave) {
            printf("run %d: %d pause(s) made the run unsaveable\n", run, pauses);
            failures++;
        }
        if (liveCount == 0) continue;
        // Play the recording back as the player ghost, from its first frame.
        sPlayerGhostReplay = sRecording;
        sPlayerGhostReplayIdx = 0;
        sPlayerGhostFramesRemaining = sRecording[0] & REPLAY_FRAME_COUNTER;
        sPlayerGhostButtonsPrev = 0;
        for (int f = 0; f < liveCount; f++) {
            process_player_ghost_replay();
            u16 want = live[f].b & (A_BUTTON | B_BUTTON | Z_TRIG | R_TRIG);
            if (gControllerSix->rawStickX != live[f].x || gControllerSix->rawStickY != live[f].y ||
                gControllerSix->button != want) {
                printf("run %d, frame %d of %d: ghost (%d,%d,%04x) live (%d,%d,%04x), %d pause(s)\n", run, f,
                       liveCount, gControllerSix->rawStickX, gControllerSix->rawStickY, gControllerSix->button,
                       live[f].x, live[f].y, want, pauses);
                failures++;
                break;
            }
        }
#else
        if (pauses > 0 && !gPostTimeTrialReplayCannotSave) {
            printf("stock run %d: a pause should make the run unsaveable\n", run);
            failures++;
        }
#endif
        if (failures > 5) break;
    }
#ifdef __ANDROID__
    const char* name = "tour_tt_pause_test (Android)";
#else
    const char* name = "tour_tt_pause_test (stock)";
#endif
    if (failures) {
        printf("%s: %d failure(s)\n", name, failures);
        return 1;
    }
    printf("%s: all passed\n", name);
    return 0;
}
