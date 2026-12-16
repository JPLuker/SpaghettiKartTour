/* Exercise the shipped Grand Prix save entry point, with I/O replaced by counters. */
#include <assert.h>
#include <stdint.h>
#include <string.h>
#include "../../include/defines.h"

typedef uint8_t u8;
typedef uint32_t u32;
typedef int32_t s32;
static struct {
    struct { struct { u8 grandPrixPoints[4]; } saveInfo; } main;
} gSaveData;
static s32 gCCSelection;
static u32 cupIndex;
static int saves, backups;
static u32 GetCupIndex(void) { return cupIndex; }
static void write_save_data_grand_prix_points_and_sound_mode(void) { ++saves; }
static void update_save_data_backup(void) { ++backups; }

#ifdef __ANDROID__
int gTourPractice, gTourScenery;
static int gModeSelection = GRAND_PRIX;
static int events, lastRank;
static u8 eventTrophies[4];
static void android_tour_cup_finished(s32 rank) {
    ++events;
    lastRank = rank;
    memcpy(eventTrophies, gSaveData.main.saveInfo.grandPrixPoints, sizeof eventTrophies);
}
#endif

#include "cup_trophy_engine.inc"

static u8 trophy(s32 cc, u32 cup) {
    return func_800B54EC(cup, gSaveData.main.saveInfo.grandPrixPoints[cc]);
}

static void reset(s32 cc, u32 cup) {
    gCCSelection = cc;
    cupIndex = cup;
    saves = backups = 0;
    memset(&gSaveData, 0, sizeof gSaveData);
#ifdef __ANDROID__
    events = 0;
    lastRank = -1;
    gTourPractice = gTourScenery = 0;
    gModeSelection = GRAND_PRIX;
#endif
}

int main(void) {
    for (s32 cc = CC_50; cc <= CC_EXTRA; ++cc) {
        for (u32 cup = 0; cup < 4; ++cup) {
            for (s32 rank = -1; rank <= 4; ++rank) {
                reset(cc, cup);
                const u32 otherCup = (cup + 1) % 4;
                // A silver on a different cup and a Mirror trophy must survive.
                gSaveData.main.saveInfo.grandPrixPoints[CC_50] = func_800B5508(otherCup, 0, 2);
                gSaveData.main.saveInfo.grandPrixPoints[CC_EXTRA] = func_800B5508(otherCup, 0, 1);
                func_800B536C(rank);
                for (s32 earnedClass = CC_50; earnedClass <= CC_EXTRA; ++earnedClass) {
                    int eligible = earnedClass == cc;
#ifdef __ANDROID__
                    if (rank == 0 && cc <= CC_150 && earnedClass < cc) eligible = 1;
#endif
                    assert(trophy(earnedClass, cup) == ((rank >= 0 && rank < 3 && eligible) ? 3 - rank : 0));
                }
                assert(trophy(CC_50, otherCup) == 2 && trophy(CC_EXTRA, otherCup) == 1);
                assert(saves == (rank >= 0 && rank < 3) && saves == backups);
#ifdef __ANDROID__
                assert(events == 1 && lastRank == rank);
                assert(memcmp(eventTrophies, gSaveData.main.saveInfo.grandPrixPoints, sizeof eventTrophies) == 0);
#endif
                func_800B536C(rank); // A trophy already present does not cause another write.
                assert(saves == (rank >= 0 && rank < 3) && saves == backups);
            }
        }
    }

#ifdef __ANDROID__
    // A genuine new win can fill lower slots even when the high gold already existed.
    reset(CC_150, 1);
    gSaveData.main.saveInfo.grandPrixPoints[CC_150] = func_800B5508(1, 0, 3);
    gSaveData.main.saveInfo.grandPrixPoints[CC_100] = func_800B5508(1, 0, 1);
    func_800B536C(0);
    assert(trophy(CC_50, 1) == 3 && trophy(CC_100, 1) == 3 && trophy(CC_150, 1) == 3);
    assert(saves == 1 && backups == 1 && events == 1);
    func_800B536C(1);
    assert(trophy(CC_150, 1) == 3 && saves == 1);

    reset(CC_150, 0);
    gTourPractice = 1;
    func_800B536C(0);
    gTourPractice = 0;
    gTourScenery = 1;
    func_800B536C(0);
    gTourScenery = 0;
    gModeSelection = TIME_TRIALS;
    func_800B536C(0);
    assert(saves == 0 && backups == 0 && events == 0);
#endif

    reset(CC_150, 4);
    func_800B536C(0);
    assert(saves == 0 && backups == 0);
    reset(CC_BATTLE, 0);
    func_800B536C(0);
    assert(saves == 0 && backups == 0);
    return 0;
}
