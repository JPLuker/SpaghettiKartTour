// Android touch input and on-device Torch asset extraction.
#ifdef __ANDROID__

#include "TourDiag.h"
#include <jni.h>
#include <android/log.h>

#include <algorithm>
#include <atomic>
#include <cstdint>
#include <exception>
#include <filesystem>
#include <fstream>
#include <iterator>
#include <mutex>
#include "TourBridge.h"
#include "TourNames.h"
#include "TourPad.h"
#include <string>
#include <vector>

#include "Companion.h"
#include "ship/Context.h"
#include "ship/window/Window.h"
#include "ship/window/gui/Gui.h"
#include "ship/config/ConsoleVariable.h"
#include <libultraship/bridge/consolevariablebridge.h>

namespace {
// The renderer owns the starter; the Java UI only releases it after a choice.
std::atomic<bool> tutorialStartReleased{false};

constexpr const char* kLogTag = "SpaghettiKart";

std::string ToStdString(JNIEnv* env, jstring value) {
    if (value == nullptr) {
        return {};
    }
    const char* chars = env->GetStringUTFChars(value, nullptr);
    std::string result = chars != nullptr ? chars : "";
    if (chars != nullptr) {
        env->ReleaseStringUTFChars(value, chars);
    }
    return result;
}

std::mutex tourMutex;
TourPad tourPad;
bool inputTrace = false;
int lastTraceKey = -1;
bool portMenuVisible = false;
int tourSnapshot[TOUR_SLOT_COUNT] = {};
struct {
    int kind = TOUR_GOAL_NONE;
    int value = 0;
    int confirm = 0;
} tourGoal;
struct SettingWrite {
    std::string name;
    int kind; // 0 integer CVar, 1 float CVar, 2 sound mode (save data)
    float value;
};
std::vector<SettingWrite> pendingSettings;
std::vector<std::string> cupNames;
std::vector<std::string> trackNames;
int namedCup = -1;

jobjectArray ToJavaStrings(JNIEnv* env, const std::vector<std::string>& values) {
    jobjectArray array = env->NewObjectArray(static_cast<jsize>(values.size()), env->FindClass("java/lang/String"), nullptr);
    for (size_t i = 0; i < values.size(); ++i) {
        jstring value = env->NewStringUTF(values[i].c_str());
        env->SetObjectArrayElement(array, static_cast<jsize>(i), value);
        env->DeleteLocalRef(value);
    }
    return array;
}

} // namespace

extern "C" {

extern int gTourDrivingGuide; // TourGuide.c
extern float gTourHudSafeTop, gTourHudSafeBottom, gTourHudSafeLeft, gTourHudSafeRight, gTourHudRowY; // TourMenu.c
void android_tour_set_sound_mode(int mode); // TourMenu.c
int android_tour_get_sound_mode(void);
void android_tour_apply_volumes(void);

// Game thread: the native Settings screen's changes, applied between frames
// with the same side effects the old port menu's widgets had.
static void ApplySettings(std::vector<SettingWrite>& writes) {
    if (writes.empty()) return;
    bool volumes = false;
    auto window = Ship::Context::GetRawInstance()->GetWindow();
    for (const auto& write : writes) {
        if (write.kind == 2) {
            android_tour_set_sound_mode(static_cast<int>(write.value));
            continue;
        }
        if (write.kind == 1) {
            CVarSetFloat(write.name.c_str(), write.value);
        } else {
            CVarSetInteger(write.name.c_str(), static_cast<int32_t>(write.value));
        }
        if (write.name == CVAR_INTERNAL_RESOLUTION) {
            window->SetResolutionMultiplier(CVarGetFloat(CVAR_INTERNAL_RESOLUTION, 1));
        } else if (write.name == CVAR_MSAA_VALUE) {
            window->SetMsaaLevel(CVarGetInteger(CVAR_MSAA_VALUE, 1));
        } else if (write.name == "gMainMusicVolume" || write.name == "gSFXMusicVolume" ||
                   write.name == "gEnvironmentVolume") {
            volumes = true;
        }
    }
    if (volumes) android_tour_apply_volumes();
    window->GetGui()->SaveConsoleVariablesNextFrame();
    writes.clear();
}

int android_tour_poll(const TourFrame* frame, uint16_t* buttons, int8_t* x, int8_t* y) {
    // Names come from the engine's World, so read them here on the game thread.
    std::vector<std::string> cups, tracks;
    const bool course = frame->snapshot[TOUR_SLOT_SCREEN] == TOUR_SCREEN_COURSE;
    if (course) {
        cups = TourCupNames();
        tracks = TourTrackNames();
    }
    std::vector<SettingWrite> settings;
    {
        std::lock_guard lock(tourMutex);
        settings.swap(pendingSettings);
    }
    ApplySettings(settings);
    std::lock_guard lock(tourMutex);
    // The native Settings screen replaces the old port menu on Android, so it
    // never stays open, however it was summoned (keyboard, controller combo).
    auto menu = Ship::Context::GetRawInstance()->GetWindow()->GetGui()->GetMenu();
    if (menu && menu->IsVisible()) menu->Hide();
    portMenuVisible = false;
    std::copy(frame->snapshot, frame->snapshot + TOUR_SLOT_COUNT, tourSnapshot);
    if (tourGoal.kind != TOUR_GOAL_NONE) tourSnapshot[TOUR_SLOT_BUSY] = 1;
    if (course) {
        cupNames = std::move(cups);
        trackNames = std::move(tracks);
        namedCup = frame->snapshot[TOUR_SLOT_CUP];
    }
    int chosen = tourPad.poll(frame->racing && !portMenuVisible, frame->started, frame->pauseReady && !portMenuVisible,
                              *buttons, *x, *y, frame->snapshot[TOUR_SLOT_SPEED]);
    if (inputTrace && frame->racing) {
        // Settings > Advanced > Developer > Log race input: one logcat line per
        // change in what the game receives, plus whether the game reports a drift
        // (to tell stale input from the game's own drift exit).
        const TourPad::Trace& t = tourPad.last;
        int gameDrift = frame->snapshot[TOUR_SLOT_DRIFTING];
        int key = (t.buttons << 16) ^ ((uint8_t) t.x << 8) ^ (uint8_t) t.y ^ (t.buttonDrift << 24) ^ (t.latched << 25) ^
                  (t.armed << 26) ^ (t.reverse << 27) ^ (gameDrift << 28);
        if (key != lastTraceKey) {
            lastTraceKey = key;
            __android_log_print(ANDROID_LOG_INFO, "TourInput",
                                "A=%d B=%d R=%d Z=%d x=%d y=%d | dragButton=%d swipeLatch=%d armed=%d reverse=%d "
                                "started=%d | gameDrifting=%d",
                                !!(t.buttons & A_BUTTON), !!(t.buttons & B_BUTTON), !!(t.buttons & R_TRIG),
                                !!(t.buttons & Z_TRIG), t.x, t.y, t.buttonDrift, t.latched, t.armed, t.reverse,
                                t.started, gameDrift);
        }
    }
    return chosen;
}

extern int gTourHideHudFrames; // TourMenu.c
void android_tour_achievement_facts(int* out); // TourAchievements.c

// Local Achievements: committed trophies, Time Trials records and the last finished cup.
JNIEXPORT jintArray JNICALL Java_com_izzy_kart_MainActivity_achievementFacts(JNIEnv* env, jobject) {
    int facts[ACHIEVEMENT_FACTS] = {};
    android_tour_achievement_facts(facts);
    jintArray result = env->NewIntArray(ACHIEVEMENT_FACTS);
    env->SetIntArrayRegion(result, 0, ACHIEVEMENT_FACTS, facts);
    return result;
}

extern int gTourArtMute; // TourMenu.c

// Setup's course-art step: no sound from the game while it runs.
JNIEXPORT void JNICALL Java_com_izzy_kart_MainActivity_setArtMute(JNIEnv*, jobject, jboolean muted) {
    gTourArtMute = muted ? 1 : 0;
}

// Scene capture: hide the HUD and road guide for [frames] game frames.
JNIEXPORT void JNICALL Java_com_izzy_kart_MainActivity_hideHudFor(JNIEnv*, jobject, jint frames) {
    gTourHideHudFrames = frames;
}

JNIEXPORT void JNICALL Java_com_izzy_kart_MainActivity_setInputTrace(JNIEnv*, jobject, jboolean enabled) {
    std::lock_guard lock(tourMutex);
    inputTrace = enabled;
    lastTraceKey = -1;
}

int android_tour_goal(int* value, int* confirm) {
    std::lock_guard lock(tourMutex);
    if (portMenuVisible) return TOUR_GOAL_NONE;
    *value = tourGoal.value;
    *confirm = tourGoal.confirm;
    return tourGoal.kind;
}

void android_tour_goal_done(void) {
    std::lock_guard lock(tourMutex);
    tourGoal.kind = TOUR_GOAL_NONE;
}

void android_tour_press(uint16_t button) {
    std::lock_guard lock(tourMutex);
    tourPad.menuAction(button);
}

int android_tour_pressing(void) {
    std::lock_guard lock(tourMutex);
    return tourPad.pressing();
}

JNIEXPORT jboolean JNICALL Java_com_izzy_kart_MainActivity_isTourRace(JNIEnv*, jobject) {
    std::lock_guard lock(tourMutex);
    return tourPad.racing;
}

JNIEXPORT void JNICALL Java_com_izzy_kart_MainActivity_updateTour(JNIEnv*, jobject, jboolean enabled,
                                                                  jint steer, jboolean drift, jint item,
                                                                  jboolean pedal, jboolean rev, jboolean wantsReverse) {
    std::lock_guard lock(tourMutex);
    tourPad.update(enabled, steer, drift, item, pedal, rev, wantsReverse);
}

JNIEXPORT void JNICALL Java_com_izzy_kart_MainActivity_backgroundPause(JNIEnv*, jobject) {
    std::lock_guard lock(tourMutex);
    tourPad.backgroundPause();
}

JNIEXPORT void JNICALL Java_com_izzy_kart_MainActivity_latchDrift(JNIEnv*, jobject) {
    std::lock_guard lock(tourMutex);
    tourPad.latchDrift();
}

JNIEXPORT void JNICALL Java_com_izzy_kart_MainActivity_menuAction(JNIEnv*, jobject, jint button) {
    std::lock_guard lock(tourMutex);
    tourPad.menuAction(button);
    if (!button) tourGoal.kind = TOUR_GOAL_NONE;
}

JNIEXPORT jboolean JNICALL Java_com_izzy_kart_MainActivity_isMenuOpen(JNIEnv*, jobject) {
    std::lock_guard lock(tourMutex);
    return portMenuVisible;
}

void android_tutorial_start_reset() { tutorialStartReleased.store(false); }
int android_tutorial_start_released() { return tutorialStartReleased.load() ? 1 : 0; }
JNIEXPORT void JNICALL Java_com_izzy_kart_MainActivity_releaseTutorialStart(JNIEnv*, jobject) {
    tutorialStartReleased.store(true);
}

JNIEXPORT jintArray JNICALL Java_com_izzy_kart_MainActivity_tourState(JNIEnv* env, jobject) {
    jintArray result = env->NewIntArray(TOUR_SLOT_COUNT);
    std::lock_guard lock(tourMutex);
    env->SetIntArrayRegion(result, 0, TOUR_SLOT_COUNT, tourSnapshot);
    return result;
}

JNIEXPORT void JNICALL Java_com_izzy_kart_MainActivity_tourGoal(JNIEnv*, jobject, jint kind, jint value,
                                                                jboolean confirm) {
    std::lock_guard lock(tourMutex);
    tourGoal.kind = kind;
    tourGoal.value = value;
    tourGoal.confirm = confirm;
}

JNIEXPORT void JNICALL Java_com_izzy_kart_MainActivity_nativeChoosePause(JNIEnv*, jobject, jint option) {
    std::lock_guard lock(tourMutex);
    tourPad.choosePause(option);
}

JNIEXPORT void JNICALL Java_com_izzy_kart_MainActivity_setHudSafeArea(JNIEnv*, jobject, jfloat top, jfloat bottom,
                                                                      jfloat left, jfloat right, jfloat rowY) {
    gTourHudRowY = rowY;
    gTourHudSafeTop = top;
    gTourHudSafeBottom = bottom;
    gTourHudSafeLeft = left;
    gTourHudSafeRight = right;
}

extern float gTourItemBox[4]; // TourMenu.c

// The item box's place on screen (TourUi.kt), as fractions of the window;
// a negative left puts it back where the game draws it.
JNIEXPORT void JNICALL Java_com_izzy_kart_MainActivity_setItemBox(JNIEnv*, jobject, jfloat left, jfloat top,
                                                                  jfloat right, jfloat bottom) {
    gTourItemBox[1] = top;
    gTourItemBox[2] = right;
    gTourItemBox[3] = bottom;
    gTourItemBox[0] = left; // last: the game reads it to decide
}

extern float gTourMinimap[2]; // TourMenu.c

// Where the minimap's top-left goes (TourUi.kt), as fractions of the window;
// a negative left puts it back where the game draws it.
JNIEXPORT void JNICALL Java_com_izzy_kart_MainActivity_setMinimapSpot(JNIEnv*, jobject, jfloat left, jfloat top) {
    gTourMinimap[1] = top;
    gTourMinimap[0] = left; // last: the game reads it to decide
}

JNIEXPORT void JNICALL Java_com_izzy_kart_MainActivity_setRaceDiagnostics(JNIEnv*, jobject, jboolean enabled) {
    gTourDiagEnabled = enabled ? 1 : 0;
}

JNIEXPORT jstring JNICALL Java_com_izzy_kart_MainActivity_raceLog(JNIEnv* env, jobject) {
    static char copy[24576];
    android_tour_diag_copy(copy, sizeof copy);
    return env->NewStringUTF(copy);
}

JNIEXPORT void JNICALL Java_com_izzy_kart_MainActivity_raceNote(JNIEnv* env, jobject, jstring note) {
    if (!gTourDiagEnabled || note == nullptr) return;
    const char* text = env->GetStringUTFChars(note, nullptr);
    if (text == nullptr) return;
    android_tour_diag("app: %s", text);
    env->ReleaseStringUTFChars(note, text);
}

JNIEXPORT void JNICALL Java_com_izzy_kart_MainActivity_setDrivingGuide(JNIEnv*, jobject, jboolean enabled) {
    gTourDrivingGuide = enabled ? 1 : 0;
}

// Native Settings screen. Reads are direct; writes are queued for the game thread.
// Before the game has started (the launcher), there is no CVar store yet.
JNIEXPORT jboolean JNICALL Java_com_izzy_kart_NativeSettings_available(JNIEnv*, jclass) {
    auto context = Ship::Context::GetRawInstance();
    return context != nullptr && context->GetConsoleVariables() != nullptr;
}

JNIEXPORT jfloat JNICALL Java_com_izzy_kart_NativeSettings_get(JNIEnv* env, jclass, jstring jName, jint kind,
                                                              jfloat fallback) {
    if (!Java_com_izzy_kart_NativeSettings_available(env, nullptr)) return fallback;
    if (kind == 2) return static_cast<jfloat>(android_tour_get_sound_mode());
    const std::string name = ToStdString(env, jName);
    return kind == 1 ? CVarGetFloat(name.c_str(), fallback)
                     : static_cast<jfloat>(CVarGetInteger(name.c_str(), static_cast<int32_t>(fallback)));
}

JNIEXPORT void JNICALL Java_com_izzy_kart_NativeSettings_set(JNIEnv* env, jclass, jstring jName, jint kind,
                                                             jfloat value) {
    if (!Java_com_izzy_kart_NativeSettings_available(env, nullptr)) return;
    SettingWrite write{ ToStdString(env, jName), kind, value };
    std::lock_guard lock(tourMutex);
    pendingSettings.push_back(std::move(write));
}

JNIEXPORT jobjectArray JNICALL Java_com_izzy_kart_MainActivity_tourNames(JNIEnv* env, jobject, jint kind) {
    std::vector<std::string> names;
    {
        std::lock_guard lock(tourMutex);
        if (kind == 2) {
            // This race's course and cup, for the intro banner.
            names = { android_tour_course_name(), android_tour_cup_name() };
        } else {
            names = kind == 0 ? cupNames : trackNames;
        }
    }
    return ToJavaStrings(env, names);
}

/**
 * Runs Torch over the ROM at romPath and writes mk64.o2r into destDir.
 *
 * sourceDir is the directory holding config.yml and yamls/ (unpacked from the
 * APK by the launcher). Returns null on success, or a message describing what
 * went wrong.
 */
JNIEXPORT jstring JNICALL Java_com_izzy_kart_GameAssets_nativeGenerateGameArchive(JNIEnv* env, jobject,
                                                                                 jstring jRomPath, jstring jSourceDir,
                                                                                 jstring jDestDir) {
    const std::string romPath = ToStdString(env, jRomPath);
    const std::string sourceDir = ToStdString(env, jSourceDir);
    const std::string destDir = ToStdString(env, jDestDir);

    const auto fail = [env](const std::string& message) {
        __android_log_print(ANDROID_LOG_ERROR, kLogTag, "Asset generation failed: %s", message.c_str());
        return env->NewStringUTF(message.c_str());
    };

    std::ifstream rom(romPath, std::ios::binary);
    if (!rom.is_open()) {
        return fail("Could not open the ROM at " + romPath);
    }

    std::vector<uint8_t> romData((std::istreambuf_iterator<char>(rom)), std::istreambuf_iterator<char>());
    rom.close();

    if (romData.empty()) {
        return fail("The ROM at " + romPath + " is empty.");
    }

    __android_log_print(ANDROID_LOG_INFO, kLogTag, "Extracting %zu bytes of ROM data into %s", romData.size(),
                        destDir.c_str());

    // Companion registers itself as a singleton and is read back through that
    // pointer all over Torch, so it has to be assigned before Init runs.
    delete Companion::Instance;
    Companion::Instance = new Companion(std::move(romData), ArchiveType::O2R, false, sourceDir, destDir);
    Companion::Instance->SetAdditionalFiles({ "meta/mods.toml" });

    std::string extractError;
    try {
        Companion::Instance->Init(ExportType::Binary);
    } catch (const std::exception& error) {
        extractError = std::string("Torch could not extract the ROM: ") + error.what();
    } catch (...) {
        extractError = "Torch could not extract the ROM.";
    }

    // The game runs in this same process, and Companion is still holding the
    // ROM plus every decoded asset. Hand that memory back before it has to
    // compete with the game for it — including when the extraction threw, since
    // the launcher stays alive to let the user try again.
    delete Companion::Instance;
    Companion::Instance = nullptr;

    if (!extractError.empty()) {
        return fail(extractError);
    }

    // Process() logs and returns rather than throwing for a few failure modes
    // (missing config, unrecognised ROM), so confirm the archive really landed.
    std::error_code error;
    const std::filesystem::path archive = std::filesystem::path(destDir) / "mk64.o2r";
    if (!std::filesystem::exists(archive, error) || std::filesystem::file_size(archive, error) == 0) {
        return fail("Torch finished without producing mk64.o2r. Check that the ROM is Mario Kart 64 (US).");
    }

    __android_log_print(ANDROID_LOG_INFO, kLogTag, "Wrote %s", archive.c_str());
    return nullptr;
}

} // extern "C"

#endif // __ANDROID__
