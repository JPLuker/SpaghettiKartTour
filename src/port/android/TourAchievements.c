// Facts for SpaghettiKartTour's Local Achievements (Achievements.kt), read
// from what the game has already committed: the cup trophies and Time Trials
// records in the save, and each finished Grand Prix as the game saves its
// trophy. Nothing here is counted from button presses or UI state, and a
// practice drive, a quit or an unfinished cup never reaches these paths.
#ifdef __ANDROID__

#include <libultraship.h>
#include <macros.h>
#include <mk64.h>
#include <defines.h>
#include "main.h"
#include "menus.h"
#include "menu_items.h"
#include "save.h"
#include "port/Game.h"
#include "TourBridge.h"
#include "TourDiag.h"
#include "code_80005FD0.h"
#include <android/log.h>

extern int gTourPractice; // TourMenu.c

// The last Grand Prix the game finished and saved, and a serial so the app
// can tell a new one from one it has already seen.
static int sCupSerial = 0;
static int sCupIndex = -1, sCupClass = -1, sCupRank = -1, sCupPoints = -1, sCupDriver = -1;

void android_tour_cup_finished(s32 rank) {
    if (gTourPractice || gModeSelection != GRAND_PRIX) return;
    sCupIndex = (int) GetCupIndex();
    sCupClass = gCCSelection;
    sCupRank = rank;
    sCupDriver = gCharacterSelections[0];
    sCupPoints = (sCupDriver >= 0 && sCupDriver < 8) ? gGPPointsByCharacterId[sCupDriver] : -1;
    sCupSerial++;
}

void android_tour_achievement_facts(int* out) {
    int i = 0;
    // Trophies, cc-major: 0 none, 1 bronze, 2 silver, 3 gold.
    for (int cc = 0; cc < 4; cc++) {
        for (int cup = 0; cup < 4; cup++) {
            out[i++] = func_800B54C0(cup, cc);
        }
    }
    // Best three-lap Time Trials record per course (hundredths), or -1 for none.
    for (int track = 0; track < 16; track++) {
        u32 t = func_800B4EB4(0, track) & 0xFFFFF;
        out[i++] = (t < 0x927C0) ? (int) t : -1;
    }
    out[i++] = sCupSerial;
    out[i++] = sCupIndex;
    out[i++] = sCupClass;
    out[i++] = sCupRank;
    out[i++] = sCupPoints;
    out[i++] = sCupDriver;
}

// ---- Grand Prix finish trace (logcat tag TourResult) ---------------------
//
// A Pixel report showed "2nd" after what looked like a first-place finish.
// The engine's place readout and its points tally both read
// gGPCurrentRaceRankByPlayerId, which freezes for a racer once they finish
// (PLAYER_CINEMATIC_MODE). This logs that committed rank the moment player
// one finishes, and the points actually added on the results screen, so a
// device run can show whether the display, the finish order or the scoring
// differ. It reads only; it changes nothing in the race. Opt-in, like the
// race log (Settings › Data › Bug reports), which also carries the one-line
// place check for each finish (TourPlaceCheck.h).

static int sTraceRace = -1;      // gCourseIndexInCup of the race being traced
static int sTraceFinished = 0;   // player one's finish has been logged
static int sTracePointsBefore = -1;
static int sTracePointsLogged = 0;

static int player_points(void) {
    int c = gCharacterSelections[0];
    return (c >= 0 && c < 8) ? gGPPointsByCharacterId[c] : -1;
}

void android_tour_result_trace(void) {
    if (!gTourDiagEnabled || gGamestate != RACING || gModeSelection != GRAND_PRIX || gTourPractice) {
        sTraceRace = -1;
        return;
    }
    if (gRaceState < RACE_CALCULATE_RANKS && !(gPlayerOne->type & PLAYER_CINEMATIC_MODE)) {
        if (sTraceRace != gCourseIndexInCup || sTraceFinished) {
            sTraceRace = gCourseIndexInCup;
            sTraceFinished = 0;
            sTracePointsLogged = 0;
        }
        sTracePointsBefore = player_points();
        return;
    }
    if (!sTraceFinished && (gPlayerOne->type & PLAYER_CINEMATIC_MODE)) {
        sTraceFinished = 1;
        __android_log_print(ANDROID_LOG_INFO, "TourResult",
                            "race %d finish: place %d (rank %d, dup %d, currentRank %d), lap %d, progress %.4f, "
                            "timer %.2f, points before %d",
                            gCourseIndexInCup + 1, (int) gGPCurrentRaceRankByPlayerId[0] + 1,
                            (int) gGPCurrentRaceRankByPlayerId[0], (int) gGPCurrentRaceRankByPlayerIdDup[0],
                            (int) gPlayerOne->currentRank, (int) gPlayerOne->lapCount,
                            gCourseCompletionPercentByPlayerId[0], gCourseTimer, sTracePointsBefore);
        // Who the engine has ahead of and just behind player one, and why.
        for (int r = 0; r < 4; r++) {
            int id = gGPCurrentRacePlayerIdByRank[r];
            if (id < 0 || id >= NUM_PLAYERS) continue;
            __android_log_print(ANDROID_LOG_INFO, "TourResult",
                                "  rank %d: player %d%s char %d, lap %d, progress %.4f, finished %d",
                                r + 1, id, id == 0 ? " (you)" : "", (int) gPlayers[id].characterId,
                                (int) gPlayers[id].lapCount, gCourseCompletionPercentByPlayerId[id],
                                (gPlayers[id].type & PLAYER_CINEMATIC_MODE) ? 1 : 0);
        }
    }
    // The results screen counts points up one at a time; log once they stop changing
    // and the race has been finalised.
    static int lastPoints = -1, stableFrames = 0;
    int now = player_points();
    if (now != lastPoints) { lastPoints = now; stableFrames = 0; } else stableFrames++;
    if (sTraceFinished && !sTracePointsLogged && gRaceState >= RACE_FINISHED && now != sTracePointsBefore &&
        stableFrames > 90) {
        sTracePointsLogged = 1;
        __android_log_print(ANDROID_LOG_INFO, "TourResult", "race %d points: %d -> %d (+%d), final rank %d",
                            gCourseIndexInCup + 1, sTracePointsBefore, now, now - sTracePointsBefore,
                            (int) gGPCurrentRaceRankByPlayerId[0] + 1);
    }
}

#endif // __ANDROID__
