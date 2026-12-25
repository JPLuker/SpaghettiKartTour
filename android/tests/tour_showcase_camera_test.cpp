// Compile the camera used by the Android art pass with a synthetic course path.
#include <cassert>
#include <cmath>

static constexpr int RACING = 1;
static constexpr int RENDER_FULL_SCENE = 2;
struct Camera {
    float pos[3]{}, lookAt[3]{}, up[3]{}, fieldOfView{};
    int rot[3]{}, renderMode{};
};
struct Waypoint { float x, y, z; };
static unsigned cup;
static int gTourScenery, gGamestate = RACING, gCourseIndexInCup;
static unsigned count = 128;
static Waypoint path[128];
static Waypoint* gTrackPaths[] = {path};
static unsigned gPathCountByPathIndex[] = {count};
static unsigned GetCupIndex() { return cup; }
static int atan2s(float x, float z) { return int(std::atan2(x, z) * 1000); }

#include "showcase_engine.inc"

int main() {
    for (unsigned i = 0; i < count; ++i) {
        const double angle = i * 6.283185307 / count;
        path[i] = {float(150 * std::cos(angle)), 0, float(150 * std::sin(angle))};
    }
    Camera camera;
    assert(!TourShowcaseCamera(&camera));
    assert(camera.fieldOfView == 0);
    gTourScenery = 1;
    for (cup = 0; cup < 4; ++cup) {
        for (gCourseIndexInCup = 0; gCourseIndexInCup < 4; ++gCourseIndexInCup) {
            assert(TourShowcaseCamera(&camera));
            assert(camera.renderMode == RENDER_FULL_SCENE && camera.fieldOfView == 46);
            assert(std::isfinite(camera.pos[0]) && camera.pos[1] > camera.lookAt[1]);
            assert(camera.up[1] == 1);
        }
    }
    assert(!TourShowcaseCamera(&camera));
    cup = 0;
    gCourseIndexInCup = 0;
    gTrackPaths[0] = nullptr;
    assert(!TourShowcaseCamera(&camera));
}
