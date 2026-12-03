// Android touch input and on-device Torch asset extraction.
#ifdef __ANDROID__

#include <jni.h>
#include <android/log.h>

#include <cstdint>
#include <exception>
#include <filesystem>
#include <fstream>
#include <iterator>
#include <mutex>
#include "TourPad.h"
#include <string>
#include <vector>

#include "Companion.h"
#include "ship/Context.h"
#include "ship/window/Window.h"
#include "ship/window/gui/Gui.h"

namespace {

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
bool portMenuVisible = false;

} // namespace

extern "C" {

void android_tour_poll(int racing, uint16_t* buttons, int8_t* x, int8_t* y) {
    std::lock_guard lock(tourMutex);
    // Query engine-owned widgets on the game thread. The UI reads only the snapshot.
    auto menu = Ship::Context::GetRawInstance()->GetWindow()->GetGui()->GetMenu();
    portMenuVisible = menu && menu->IsVisible();
    if (portMenuVisible) tourPad.menuAction(0);
    tourPad.poll(racing && !portMenuVisible, *buttons, *x, *y);
}

JNIEXPORT jboolean JNICALL Java_com_izzy_kart_MainActivity_isTourRace(JNIEnv*, jobject) {
    std::lock_guard lock(tourMutex);
    return tourPad.racing;
}

JNIEXPORT void JNICALL Java_com_izzy_kart_MainActivity_updateTour(JNIEnv*, jobject, jboolean enabled,
                                                                  jint steer, jboolean drift, jint item) {
    std::lock_guard lock(tourMutex);
    tourPad.update(enabled, steer, drift, item);
}

JNIEXPORT void JNICALL Java_com_izzy_kart_MainActivity_menuAction(JNIEnv*, jobject, jint button) {
    std::lock_guard lock(tourMutex);
    tourPad.menuAction(button);
}

JNIEXPORT jboolean JNICALL Java_com_izzy_kart_MainActivity_isMenuOpen(JNIEnv*, jobject) {
    std::lock_guard lock(tourMutex);
    return portMenuVisible;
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
