#include <libultraship.h>
#include <libultra/gbi.h>
#include "GameCamera.h"
#include "port/interpolation/FrameInterpolation.h"
#include "engine/Matrix.h"
#include "port/Game.h"

extern "C" {
#include "main.h"
#include "code_800029B0.h"
#include "camera.h"
#ifdef __ANDROID__
#include "menus.h"
#include "waypoints.h"
#include "racing/math_util.h"
extern int gTourScenery;
#endif
}

#ifdef __ANDROID__
#include <cmath>
extern "C" float OTRGetAspectRatio();

// Portrait framing for the single-player race camera. libultraship keeps the
// vertical extent fixed and scales x by (4/3)/aspect, so on a tall phone screen
// the stock field of view would show only a narrow sliver of the track. Widen
// the vertical field of view instead so the screen fills with road and sky.
// The exponent keeps a little of the zoom, which leaves the kart large and low
// in the frame the way Tour composes it. Landscape and wider screens are left
// exactly as they were.
static f32 TourFieldOfView(f32 fov) {
    const float aspect = OTRGetAspectRatio();
    if (!(aspect > 0.1f) || aspect >= 4.0f / 3.0f || gPlayerCountSelection1 != 1) {
        return fov;
    }
    const float zoom = powf((4.0f / 3.0f) / aspect, 0.75f);
    const float half = fov * (float) M_PI / 360.0f;
    const float widened = 2.0f * atanf(zoom * tanf(half)) * 180.0f / (float) M_PI;
    return fminf(widened, 115.0f);
}
// Setup's hidden course-art pass uses stationary scenic cameras, never
// frames from a player's race. Each track has its own path anchor and framing.
static bool TourShowcaseCamera(Camera* camera) {
    const auto cup = GetCupIndex();
    const int course = gCourseIndexInCup;
    if (!gTourScenery || gGamestate != RACING || cup >= 4 || course < 0 || course >= 4) return false;
    struct Shot { int permille; float height; float side; int lead; };
    static constexpr Shot shots[4][4] = {
        {{995, 34, 7, 11}, {118, 45, -17, 14}, {165, 50, 20, 14}, {245, 49, -18, 14}},
        {{ 54, 28,  7, 14}, {144, 38,  18, 13}, { 83, 45, -16, 11}, {995, 36, 12, 12}},
        {{990, 48, -11, 15}, {169, 51,  16, 16}, {108, 44,  17, 13}, {996, 40, -8, 12}},
        {{178, 46,  15, 15}, { 50, 56, -18, 14}, {127, 35,  10, 12}, {120, 59, 22, 16}},
    };
    const auto* path = gTrackPaths[0];
    const unsigned count = gPathCountByPathIndex[0];
    if (path == nullptr || count < 32) return false;

    const Shot& shot = shots[cup][course];
    const unsigned index = count * shot.permille / 1000;
    const auto& origin = path[index];
    const auto& ahead = path[(index + shot.lead) % count];
    const float x = ahead.x - origin.x, z = ahead.z - origin.z;
    const float length = std::hypot(x, z);
    if (length < 1.0f) return false;
    const float alongX = x / length, alongZ = z / length;
    camera->pos[0] = origin.x - alongX * 24.0f + alongZ * shot.side;
    camera->pos[1] = origin.y + shot.height;
    camera->pos[2] = origin.z - alongZ * 24.0f - alongX * shot.side;
    camera->lookAt[0] = ahead.x;
    camera->lookAt[1] = ahead.y + 10.0f;
    camera->lookAt[2] = ahead.z;
    camera->up[0] = camera->up[2] = 0.0f;
    camera->up[1] = 1.0f;
    camera->rot[1] = atan2s(camera->lookAt[0] - camera->pos[0], camera->lookAt[2] - camera->pos[2]);
    camera->fieldOfView = 46.0f;
    camera->renderMode = RENDER_FULL_SCENE;
    return true;
}
#else
static f32 TourFieldOfView(f32 fov) {
    return fov;
}
#endif

size_t GameCamera::_count = 0;

GameCamera::GameCamera() {
    _camera = &cameras[_count];
    _camera->cameraId = _count;
    _camera->perspectiveMatrix = &PerspectiveMatrix;
    _camera->lookAtMatrix = &LookAtMatrix;

    _count += 1;
}

GameCamera::GameCamera(FVector pos, s16 rot, u32 mode) {
    _camera = &cameras[_count];
    _camera->cameraId = _count;
    _camera->perspectiveMatrix = &PerspectiveMatrix;
    _camera->lookAtMatrix = &LookAtMatrix;
    switch(gGamestate) {
        case RACING:
            _camera->renderMode = RENDER_TRACK_SECTIONS;
            break;
        case ENDING:
        case CREDITS_SEQUENCE:
            _camera->renderMode = RENDER_FULL_SCENE;
            break;
    }
    ProjMode = ProjectionMode::PERSPECTIVE;
    bActive = true;
    if (gGamestate != CREDITS_SEQUENCE) {
        Vec3f spawn = {pos.x, pos.y, pos.z};
        camera_init(spawn, rot, mode, _camera->cameraId);
    }

    _count += 1;
}

void GameCamera::Tick() {
    if (!bActive) { return; }
    if (nullptr == _camera) {
        bActive = false;
        return;
    }

#ifdef __ANDROID__
    if (TourShowcaseCamera(_camera)) return;
#endif
    func_8001EE98(&gPlayers[_camera->playerId], _camera, _camera->cameraId);
}

void GameCamera::SetActive(bool state) {
    bActive = state;
}

bool GameCamera::IsActive() {
    return bActive;
}

Camera* GameCamera::Get() {
    return _camera;
}

void GameCamera::SetProjectionMode(GameCamera::ProjectionMode mode) {
    ProjMode = mode;
}

Mtx* GameCamera::GetPerspMatrix() {
    return &PerspectiveMatrix;
}

Mtx* GameCamera::GetLookAtMatrix() {
    return &LookAtMatrix;
}

void GameCamera::SetViewProjection() {
    u16 perspNorm;

    // Tag the camera for the interpolation engine
    FrameInterpolation_RecordOpenChild("camera",
                                       (FrameInterpolation_GetCameraEpoch() | ((_camera->cameraId << 8))));

    // Calculate camera perspective (camera movement/location)
    guPerspective(&PerspectiveMatrix, &perspNorm, TourFieldOfView(_camera->fieldOfView), gScreenAspect,
                  CM_GetProps()->NearPersp, CM_GetProps()->FarPersp, 1.0f);
    gSPPerspNormalize(gDisplayListHead++, perspNorm);
    gSPMatrix(gDisplayListHead++, &PerspectiveMatrix,
              G_MTX_NOPUSH | G_MTX_LOAD | G_MTX_PROJECTION);

    // Calculate the camera lookAt (camera rotation)
    guLookAt(&LookAtMatrix, _camera->pos[0], _camera->pos[1], _camera->pos[2], _camera->lookAt[0],
             _camera->lookAt[1], _camera->lookAt[2], _camera->up[0], _camera->up[1], _camera->up[2]);
    gSPMatrix(gDisplayListHead++, &LookAtMatrix,
              G_MTX_NOPUSH | G_MTX_MUL | G_MTX_PROJECTION);

    FrameInterpolation_RecordCloseChild();
}
