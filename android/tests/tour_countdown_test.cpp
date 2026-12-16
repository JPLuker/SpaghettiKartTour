// Host test: the countdown lights the app is told about, against the game's
// real Lakitu starter (src/engine/objects/Lakitu.cpp) and object timers
// (src/update_objects.c), copied verbatim by extract_c_function.py and run
// frame by frame.
//
// What it pins down:
//  - gTourCountdownLights (TOUR_SLOT_LIGHTS) reads 0 through the course intro
//    and changes on the very frames Lakitu's lights change, each with the
//    game's own countdown sound;
//  - REV, which the app shows while 1 <= lights and the race hasn't started
//    (TourUi.updateRev), is up for the whole of the game's rocket-start
//    window (from D_801656F0 = 1, 8 frames in a Grand Prix,
//    player_controller.c) and before it, so manual timing is the player's;
//  - the stock start rules are untouched: rev allowed (D_8018D168) from
//    state 4, the boost window opening after the second light, and the race
//    starting after the green light;
//  - other players' Lakitus (split screen) never move the lights.
#include <cstdio>
#include <cstdint>
#include <initializer_list>

typedef int16_t s16;
typedef int32_t s32;
typedef uint16_t u16;
typedef uint8_t u8;
typedef uint32_t u32;
#define UNUSED
#define ARRAY_COUNT(a) (sizeof(a) / sizeof((a)[0]))
#define SOUND_ACTION_COUNTDOWN_LIGHT 0x49008003u
#define SOUND_ACTION_GREEN_LIGHT 0x49008004u

struct Object {
    s32 state, timer, isTimerActive, status, textureListIndex, unk_0CC, unk_048;
    u8* tlutList;
    const void* vertex;
    float sizeScaling;
};
static Object gObjectList[4];
struct SplineData {};
static SplineData D_800E67B8;
static const char* sLakituTextures[1];
static u8 common_tlut_lakitu_countdown[512];
static u8 sTlut[512 * 8];
static int fixed_common_vtx_lakitu[1];

static s16 D_801656F0, D_8018D168, D_8018D160;
static s32 D_8018D180 = 60;
static s32 gPlayerCount = 1;
int gTourCountdownLights = -1;
int gTourPractice = 0;
static bool tutorialReleased = false;
static void android_tutorial_start_reset() { tutorialReleased = false; }
static int android_tutorial_start_released() { return tutorialReleased; }
#define TOUR_LIGHT(n) (gTourCountdownLights = (n))

static int sFrame, sLightSounds[4], sLightSoundCount, sGreenSoundFrame = -1, sStartFrame = -1;
static void play_sound2(u32 sound) {
    if (sound == SOUND_ACTION_COUNTDOWN_LIGHT && sLightSoundCount < 4) sLightSounds[sLightSoundCount++] = sFrame;
    if (sound == SOUND_ACTION_GREEN_LIGHT) sGreenSoundFrame = sFrame;
}
static u8* load_lakitu_tlut_x64(u8*, size_t) { return sTlut; }
static void init_texture_object(s32, u8* tlut, const char**, u8, u16) { gObjectList[0].tlutList = tlut; }
static void func_80086F10(s32, s32, SplineData*) {}
static void func_80072428(s32 i) { gObjectList[i].state = 0; }

// The engine's object timer helpers, verbatim.
#include "countdown_timers.inc"

struct OLakitu {
    static void init_obj_lakitu_starter_and_checkered_flag(s32 objectIndex, s32 playerId);
    static void update_object_lakitu_starter(s32 objectIndex, s32 arg1);
    static void func_800729EC(s32 objectIndex);
};
// Stand-in for the start itself (start_race and the HUD switches): records
// the frame and moves on, as the real one does.
void OLakitu::func_800729EC(s32 objectIndex) {
    sStartFrame = sFrame;
    object_next_state(objectIndex);
}

// The Lakitu starter, verbatim.
#include "countdown_lakitu.inc"

static int failures = 0;
#define CHECK(cond, msg) do { if (!(cond)) { std::printf("FAIL: %s\n", msg); failures++; } } while (0)

int main() {
#ifdef __ANDROID__
    gTourPractice = 1;
    tutorialReleased = true;
    gObjectList[0].state = 1;
    for (sFrame = 0; sFrame < 700; ++sFrame) OLakitu::update_object_lakitu_starter(0, 0);
    CHECK(!tutorialReleased, "a new tutorial resets the previous control choice");
    CHECK(gTourCountdownLights == 1 && gObjectList[0].state == 8 && sStartFrame < 0,
        "tutorial cannot reach green before the user chooses");
    tutorialReleased = true;
    for (; sFrame < 1200 && sStartFrame < 0; ++sFrame) OLakitu::update_object_lakitu_starter(0, 0);
    CHECK(gTourCountdownLights == 3 && sStartFrame > 700, "choosing controls resumes the real countdown");
    gTourPractice = 0;
#endif
    for (int intro : { 20, 60, 140 }) {
        for (auto& o : gObjectList) o = Object{};
        D_801656F0 = D_8018D168 = D_8018D160 = 0;
        D_8018D180 = intro;
        gTourCountdownLights = -1;
        sLightSoundCount = 0;
        sGreenSoundFrame = sStartFrame = -1;
        gObjectList[0].state = 1;
        gObjectList[1].state = 1; // a second player's Lakitu (split screen)

        int light[4] = { -1, -1, -1, -1 };
        int revAllowed = -1, windowOpen = -1;
        int lastLights = -1;
        bool revShownWhole = true, lightsBeforeIntroEnd = false;
        for (sFrame = 0; sFrame < 2000 && sStartFrame < 0; sFrame++) {
            int before = gTourCountdownLights;
            OLakitu::update_object_lakitu_starter(0, 0);
            if (gObjectList[1].state != 0) {
                int keep = gTourCountdownLights;
                OLakitu::update_object_lakitu_starter(1, 1);
                CHECK(gTourCountdownLights == keep, "another player's Lakitu doesn't move the lights");
            }
            if (gTourCountdownLights != before && gTourCountdownLights >= 1 && gTourCountdownLights <= 3) {
                light[gTourCountdownLights] = sFrame;
            }
            if (revAllowed < 0 && D_8018D168 == 1) revAllowed = sFrame;
            if (windowOpen < 0 && D_801656F0 == 1) windowOpen = sFrame;
            // TourUi.updateRev: lights >= 1 and not started.
            bool revShown = gTourCountdownLights >= 1 && sStartFrame < 0;
            if (windowOpen >= 0 && sFrame < windowOpen + 8 && sStartFrame < 0 && !revShown) revShownWhole = false;
            if (gObjectList[0].state <= 3 && gTourCountdownLights > 0) lightsBeforeIntroEnd = true;
            CHECK(gTourCountdownLights >= lastLights || lastLights == -1, "lights only ever count up");
            lastLights = gTourCountdownLights;
        }
        char msg[160];
        std::snprintf(msg, sizeof msg, "intro %d: the race starts", intro);
        CHECK(sStartFrame > 0, msg);
        CHECK(!lightsBeforeIntroEnd, "no light while Lakitu flies in (course intro)");
        CHECK(light[1] > 0 && light[2] > light[1] && light[3] > light[2], "three lights, in order");
        CHECK(sLightSoundCount == 2 && sLightSounds[0] == light[1] && sLightSounds[1] == light[2],
              "lights 1 and 2 change with the game's countdown sounds, on the same frame");
        CHECK(sGreenSoundFrame == light[3], "light 3 is the green light, with its sound");
        // Stock rules, unchanged.
        CHECK(revAllowed > 0 && revAllowed < light[1], "rev allowed (D_8018D168) from state 4, before the first light");
        CHECK(windowOpen > light[2] && windowOpen < light[3], "the rocket-start window opens between light 2 and green");
        CHECK(sStartFrame > light[3], "the race starts after the green light");
        // REV covers the whole stock window, and is up from the first light on.
        CHECK(revShownWhole, "REV is shown for the whole rocket-start window");
        CHECK(windowOpen - light[1] >= 10, "REV is up well before the window: timing stays the player's");
        CHECK(sStartFrame - light[3] < 60, "REV goes within a second of the green light (at GO)");
        std::printf("intro %d: light 1 @%d, light 2 @%d, window @%d, green @%d, start @%d\n", intro, light[1], light[2],
                    windowOpen, light[3], sStartFrame);
    }
    if (failures) { std::printf("%d failure(s)\n", failures); return 1; }
    std::printf("tour_countdown_test: all checks passed\n");
    return 0;
}
