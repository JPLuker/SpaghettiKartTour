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

#endif // __ANDROID__
