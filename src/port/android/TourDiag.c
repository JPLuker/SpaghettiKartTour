// Opt-in race diagnostics (Settings > Race diagnostics). A plain-text log of
// the current Grand Prix or race, kept in memory on the game thread; the app
// saves it on the phone and shares it only when the player taps Share. It
// holds what a bug report needs and nothing else: no ROM, save or personal
// data.
//   - each race: course, class, mirror, mode, cup race, driver;
//   - each lap: time, share of frames with the accelerator on, average speed;
//   - the finish: place, the full finish order with times, points before;
//   - the results: points after;
//   - Next Race: tap received, taken or dropped (and why), the results'
//     state while waiting, the advance, and the next course loading.
#ifdef __ANDROID__

#include <libultraship.h>
#include <macros.h>
#include <mk64.h>
#include <defines.h>
#include <common_structs.h>
#include <pthread.h>
#include <stdarg.h>
#include <stdio.h>
#include <string.h>
#include "main.h"
#include "menus.h"
#include "menu_items.h"
#include "code_800029B0.h"
#include "code_80005FD0.h"
#include "racing/race_logic.h"
#include "TourDiag.h"
#include "TourNextRace.h"
#include "TourPlaceCheck.h"
#include "code_80057C60.h"

extern const char* android_tour_course_name(void); // TourMenu.c
extern const char* android_tour_cup_name(void);

int gTourDiagEnabled = 0;

#define DIAG_SIZE 24576
static char sLog[DIAG_SIZE];
static size_t sLen;
static pthread_mutex_t sLock = PTHREAD_MUTEX_INITIALIZER;
static unsigned sFrame;

void android_tour_diag(const char* fmt, ...) {
    if (!gTourDiagEnabled) return;
    char line[512];
    va_list args;
    va_start(args, fmt);
    int n = snprintf(line, sizeof line, "[%6u] ", sFrame);
    vsnprintf(line + n, sizeof line - n - 1, fmt, args);
    va_end(args);
    strcat(line, "\n");
    size_t len = strlen(line);
    pthread_mutex_lock(&sLock);
    if (sLen + len >= DIAG_SIZE) {
        // Full: keep the newest half (the race at hand matters most).
        size_t keep = sLen / 2;
        memmove(sLog, sLog + sLen - keep, keep);
        sLen = keep;
    }
    memcpy(sLog + sLen, line, len);
    sLen += len;
    sLog[sLen] = '\0';
    pthread_mutex_unlock(&sLock);
}

static void diag_clear(void) {
    pthread_mutex_lock(&sLock);
    sLen = 0;
    sLog[0] = '\0';
    pthread_mutex_unlock(&sLock);
}

size_t android_tour_diag_copy(char* out, size_t size) {
    pthread_mutex_lock(&sLock);
    size_t n = sLen < size - 1 ? sLen : size - 1;
    memcpy(out, sLog, n);
    out[n] = '\0';
    pthread_mutex_unlock(&sLock);
    return n;
}

static const char* mode_name(void) {
    switch (gModeSelection) {
        case GRAND_PRIX: return "Grand Prix";
        case TIME_TRIALS: return "Time Trials";
        case VERSUS: return "Versus";
        default: return "Battle";
    }
}

static const char* class_name(void) {
    static const char* names[] = { "50cc", "100cc", "150cc", "Extra" };
    return (gCCSelection >= 0 && gCCSelection < 4) ? names[gCCSelection] : "?";
}

static int sWasRacing, sLastRaceState = -1, sFinished, sResultsLogged, sLastLap = -1;
static int sPointsBefore;
static unsigned sLapFrames, sLapThrottle;
static float sLapSpeed, sLapStart;

extern int android_tour_results_phase(void); // TourMenu.c
extern int gTourPractice, gTourScenery;      // TourMenu.c

// One finish's places and points side by side (TourPlaceCheck.h).
static TourPlaceCheck sPlace;
static int sPlaceActive = 0;

static void place_report(void) {
    char line[256];
    tour_place_check_format(&sPlace, line, sizeof line);
    android_tour_diag("%s", line);
}

static int player_points(void) {
    int c = gPlayerOne->characterId;
    return (c >= 0 && c < 8) ? gGPPointsByCharacterId[c] : -1;
}

void android_tour_diag_frame(int practice, uint16_t buttons) {
    sFrame++;
    if (!gTourDiagEnabled) return;
    int racing = gGamestate == RACING && gDemoMode == DEMO_MODE_INACTIVE;
    if (!racing) {
        // Left before the results were in (quit, retry): what there was.
        if (sPlaceActive && sPlace.phase == 1 &&
            tour_place_check_step(&sPlace, sPlace.hudAtLine, 1, sPlace.finishPlace, player_points(), 1)) {
            place_report();
        }
        sPlaceActive = 0;
        if (sWasRacing && gGotoMode == ENDING) android_tour_diag("cup over: to the cup ending");
        sWasRacing = 0;
        sLastRaceState = -1;
        return;
    }
    // A race starting (the course loaded, before the countdown).
    if (!sWasRacing || (sLastRaceState >= RACE_CALCULATE_RANKS && gRaceState < RACE_CALCULATE_RANKS)) {
        if (gModeSelection != GRAND_PRIX || gCourseIndexInCup == 0) diag_clear();
        android_tour_diag("race start: %s, %s %s%s, %s race %d of 4, driver %d%s", android_tour_course_name(),
                          mode_name(), class_name(), gIsMirrorMode ? " mirror" : "", android_tour_cup_name(),
                          gCourseIndexInCup + 1, gPlayerOne->characterId, practice ? " (practice)" : "");
        sFinished = sResultsLogged = 0;
        tour_place_check_reset(&sPlace);
        sPlaceActive = gModeSelection == GRAND_PRIX && !practice && !gTourScenery;
        sLastLap = -1;
        sLapFrames = sLapThrottle = 0;
        sLapSpeed = 0.0f;
        sLapStart = 0.0f;
    }
    sWasRacing = 1;
    if (gRaceState != sLastRaceState) {
        if (gRaceState == RACE_IN_PROGRESS) android_tour_diag("GO");
        sLastRaceState = gRaceState;
    }
    if (gRaceState == RACE_IN_PROGRESS && !(gPlayerOne->type & PLAYER_CINEMATIC_MODE)) {
        sLapFrames++;
        if (buttons & A_BUTTON) sLapThrottle++;
        sLapSpeed += gPlayerOne->speed;
    }
    int lap = gPlayerOne->lapCount;
    if (lap != sLastLap) {
        if (sLastLap >= 0 && lap > sLastLap && sLapFrames > 0) {
            android_tour_diag("lap %d: %.2fs, accelerator %d%% of frames, average speed %.2f", lap,
                              gCourseTimer - sLapStart, (int) (100u * sLapThrottle / sLapFrames),
                              sLapSpeed / (float) sLapFrames);
        }
        sLapStart = gCourseTimer;
        sLapFrames = sLapThrottle = 0;
        sLapSpeed = 0.0f;
        sLastLap = lap;
    }
    if (!sFinished && (gPlayerOne->type & PLAYER_CINEMATIC_MODE) && gRaceState >= RACE_CALCULATE_RANKS) {
        sFinished = 1;
        sPointsBefore = player_points();
        android_tour_diag("finish: place %d, time %.2fs, points before %d", gGPCurrentRaceRankByPlayerId[0] + 1,
                          gTimePlayerLastTouchedFinishLine[0], sPointsBefore);
        for (int r = 0; r < NUM_PLAYERS; r++) {
            int id = gGPCurrentRacePlayerIdByRank[r];
            if (id < 0 || id >= NUM_PLAYERS) continue;
            android_tour_diag("  %d. %s driver %d, %s %.2fs", r + 1, id == 0 ? "YOU" : "cpu", gPlayers[id].characterId,
                              (gPlayers[id].type & PLAYER_CINEMATIC_MODE) ? "finished" : "estimated",
                              gTimePlayerLastTouchedFinishLine[id]);
        }
    }
    if (sPlaceActive && gModeSelection == GRAND_PRIX) {
        const int phase = android_tour_results_phase();
        const int hud = tour_hud_place(playerHUD[PLAYER_ONE].lapCount, D_8018CF98[PLAYER_ONE],
                                       gGPCurrentRaceRankByPlayerId[PLAYER_ONE]) + 1;
        // The line itself: the finish freezes player one (PLAYER_CINEMATIC_MODE) on that frame.
        const int finished = (gPlayerOne->type & PLAYER_CINEMATIC_MODE) != 0;
        const int resultsIn = phase == TOUR_RESULTS_READY || phase == TOUR_RESULTS_ADVANCING || phase == TOUR_RESULTS_LOST;
        if (tour_place_check_step(&sPlace, hud, finished, gGPCurrentRaceRankByPlayerId[PLAYER_ONE] + 1, player_points(),
                                  resultsIn)) {
            place_report();
        }
    }
    if (sFinished && !sResultsLogged && gModeSelection == GRAND_PRIX) {
        MenuItem* results = find_menu_items(MENU_ITEM_TYPE_0AB);
        if (results != NULL && results->state >= 7) {
            sResultsLogged = 1;
            android_tour_diag("results: place %d, points %d -> %d", gGPCurrentRaceRankByPlayerId[0] + 1, sPointsBefore,
                              player_points());
        }
    }
}

#endif
