#!/usr/bin/env python3
"""Exercise the native kart visibility gate and camera triangle."""
from pathlib import Path
import subprocess
from tempfile import TemporaryDirectory
from extract_c_function import extract

source = str(Path(__file__).resolve().parents[2] / "src/render_player.c")
fixture = r"""
#include <assert.h>
#include <math.h>
#include <stdint.h>
#define UNUSED __attribute__((unused))
typedef int8_t s8;
typedef int16_t s16;
typedef int32_t s32;
typedef uint16_t u16;
typedef float f32;
enum { false, true, GRAND_PRIX=0, TIME_TRIALS=1, VERSUS=2, RACING=4 };
enum { SCREEN_MODE_1P, SCREEN_MODE_2P_SPLITSCREEN_HORIZONTAL, SCREEN_MODE_2P_SPLITSCREEN_VERTICAL, SCREEN_MODE_3P_4P_SPLITSCREEN };
enum { PLAYER_CPU=0x1000, PLAYER_HUMAN=0x4000, UNK_002_UNKNOWN_0x2=2, SIDE_OF_KART=8 };
typedef struct { unsigned type, unk_002; float pos[3]; } Player;
typedef struct { int rot[3]; float pos[3]; } Camera;
static int gGamestate UNUSED=RACING, gModeSelection=GRAND_PRIX, gActiveScreenMode=SCREEN_MODE_1P;
static int gDemoMode, D_80164A28, D_8015F894;
static int D_80165578=1200, D_8016557A=-10, D_80165580=250, D_80165582;
static int CVarGetInteger(const char *key UNUSED, int def) { return def; }
static int get_player_index_for_player(Player *p UNUSED) { return 0; }
static float sins(int a) { return sinf(a * (6.28318530718f / 65536.0f)); }
static float coss(int a) { return cosf(a * (6.28318530718f / 65536.0f)); }
"""
main = r"""
static unsigned flags(unsigned type, float x, float z) {
    Camera camera = {0};
    Player player = { .type=type, .pos={x,0,z} };
    func_8001F9E4(&player, &camera, 0);
    return player.unk_002;
}
int main(void) {
    assert(flags(PLAYER_CPU, 0, 500) & UNK_002_UNKNOWN_0x2);
#ifdef __ANDROID__
    assert(flags(PLAYER_CPU, 0, 900) == UNK_002_UNKNOWN_0x2);
    gModeSelection = VERSUS;
    assert(flags(PLAYER_CPU, 0, 900) == UNK_002_UNKNOWN_0x2);
    gModeSelection = GRAND_PRIX;
#else
    assert(!flags(PLAYER_CPU, 0, 900));
#endif
    assert(!flags(PLAYER_HUMAN, 0, 900));
    assert(!flags(PLAYER_HUMAN|PLAYER_CPU, 0, 900));
    assert(!flags(PLAYER_CPU, 0, 1300));
    assert(!flags(PLAYER_CPU, 1000, 500));
    assert(!flags(PLAYER_CPU, 0, -80));
    gModeSelection = TIME_TRIALS;
    assert(!flags(PLAYER_CPU, 0, 900));
    gModeSelection = GRAND_PRIX;
    gActiveScreenMode = SCREEN_MODE_2P_SPLITSCREEN_HORIZONTAL;
    assert(!flags(PLAYER_CPU, 0, 900));
    return 0;
}
"""
with TemporaryDirectory() as tmp:
    probe = Path(tmp) / "visibility.c"
    probe.write_text(fixture + "\n".join(extract(source, name) for name in (
        "check_player_camera_collision", "func_8001F980", "func_8001F9E4")) + main, encoding="utf-8")
    for platform in ([], ["-D__ANDROID__"]):
        exe = Path(tmp) / "visibility"
        subprocess.run(["cc", "-std=c11", "-Wall", "-Wextra", "-Werror", *platform, str(probe), "-o", str(exe), "-lm"], check=True)
        subprocess.run([str(exe)], check=True)
print("Native kart visibility regression passed on desktop and Android configurations")
