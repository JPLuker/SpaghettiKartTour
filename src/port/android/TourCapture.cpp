// SpaghettiKartTour (Android only): course pictures read from the game's own
// finished frames, for the menus and the title (SceneStore.kt).
//
// The picture is read on the game thread just before libultraship swaps the
// frame (SDL_GL_SwapWindow is wrapped at link time, see CMakeLists.txt), so it
// works whatever the frame is shown on: the screen, or the off-screen surface
// the game draws to while setup prepares course art in the background or
// with the phone locked (SDLActivity "detached" mode). Nothing on the screen
// (the app's own views, the setup screen over the game) is ever in it.
#ifdef __ANDROID__

#include <EGL/egl.h>
#include <GLES3/gl3.h>
#include <jni.h>

#include <atomic>
#include <cstdint>
#include <mutex>
#include <vector>

struct SDL_Window;

extern "C" {
extern int gTourHideHudFrames; // TourMenu.c
void __real_SDL_GL_SwapWindow(SDL_Window* window);
void __wrap_SDL_GL_SwapWindow(SDL_Window* window);
}

namespace {
std::atomic<int> swaps{ 0 };
std::mutex captureMutex;
// Swaps still to wait before reading: the HUD must be off on the frame read.
int captureIn = -1;
std::vector<uint8_t> captured;
int capturedWidth = 0;
int capturedHeight = 0;
bool capturedReady = false;

void read_frame() {
    EGLDisplay display = eglGetCurrentDisplay();
    EGLSurface surface = eglGetCurrentSurface(EGL_DRAW);
    if (display == EGL_NO_DISPLAY || surface == EGL_NO_SURFACE)
        return;
    EGLint width = 0, height = 0;
    eglQuerySurface(display, surface, EGL_WIDTH, &width);
    eglQuerySurface(display, surface, EGL_HEIGHT, &height);
    if (width <= 0 || height <= 0 || width > 8192 || height > 8192)
        return;
    GLint previous = 0;
    glGetIntegerv(GL_READ_FRAMEBUFFER_BINDING, &previous);
    glBindFramebuffer(GL_READ_FRAMEBUFFER, 0);
    GLint alignment = 4;
    glGetIntegerv(GL_PACK_ALIGNMENT, &alignment);
    glPixelStorei(GL_PACK_ALIGNMENT, 4);
    std::vector<uint8_t> pixels((size_t) width * (size_t) height * 4);
    glReadPixels(0, 0, width, height, GL_RGBA, GL_UNSIGNED_BYTE, pixels.data());
    const bool ok = glGetError() == GL_NO_ERROR;
    glPixelStorei(GL_PACK_ALIGNMENT, alignment);
    glBindFramebuffer(GL_READ_FRAMEBUFFER, (GLuint) previous);
    if (!ok)
        return;
    captured.swap(pixels);
    capturedWidth = width;
    capturedHeight = height;
    capturedReady = true;
}
} // namespace

extern "C" void __wrap_SDL_GL_SwapWindow(SDL_Window* window) {
    {
        std::lock_guard lock(captureMutex);
        if (captureIn >= 0) {
            if (captureIn == 0) {
                // Only while the game still keeps its HUD off; otherwise this
                // ask is dropped and the app asks again on the next grid.
                if (gTourHideHudFrames > 0)
                    read_frame();
                captureIn = -1;
            } else {
                captureIn--;
            }
        }
    }
    swaps.fetch_add(1, std::memory_order_relaxed);
    __real_SDL_GL_SwapWindow(window);
}

// Frames swapped so far: the app tells a running game from one that waits.
extern "C" JNIEXPORT jint JNICALL Java_com_izzy_kart_MainActivity_frameCount(JNIEnv*, jobject) {
    return swaps.load(std::memory_order_relaxed);
}

// Hides the HUD for [hideFrames] game frames and reads the frame [afterSwaps]
// swaps from now (MainActivity.captureScene).
extern "C" JNIEXPORT void JNICALL Java_com_izzy_kart_MainActivity_requestFrame(JNIEnv*, jobject, jint hideFrames,
                                                                               jint afterSwaps) {
    std::lock_guard lock(captureMutex);
    gTourHideHudFrames = hideFrames;
    captureIn = afterSwaps < 0 ? 0 : afterSwaps;
    capturedReady = false;
    captured.clear();
}

// The frame read since the last ask, as RGBA rows bottom-up (GL order), or
// null while there is none. [size] receives width and height.
extern "C" JNIEXPORT jbyteArray JNICALL Java_com_izzy_kart_MainActivity_takeFrame(JNIEnv* env, jobject,
                                                                                  jintArray size) {
    std::lock_guard lock(captureMutex);
    if (!capturedReady || captured.empty())
        return nullptr;
    jbyteArray result = env->NewByteArray((jsize) captured.size());
    if (result == nullptr)
        return nullptr;
    env->SetByteArrayRegion(result, 0, (jsize) captured.size(), (const jbyte*) captured.data());
    jint dims[2] = { capturedWidth, capturedHeight };
    if (size != nullptr && env->GetArrayLength(size) >= 2)
        env->SetIntArrayRegion(size, 0, 2, dims);
    captured.clear();
    captured.shrink_to_fit();
    capturedReady = false;
    return result;
}

#endif
