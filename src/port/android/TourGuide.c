// The Tour-style driving guide: a faint, tapered arrow laid on the road ahead
// of the player's kart. Pure decoration drawn with original geometry; it reads
// the kart and the collision mesh but never writes simulation state.
#ifdef __ANDROID__

#include <libultraship.h>
#include <libultra/gbi.h>
#include <macros.h>
#include <mk64.h>
#include <defines.h>
#include <common_structs.h>
#include "main.h"
#include "code_800029B0.h"
#include "render_player.h"
#include "racing/math_util.h"
#include "racing/collision.h"
#include "engine/Matrix.h"
#include "port/interpolation/FrameInterpolation.h"

// Set from the Android settings (Driving guide). On by default.
int gTourDrivingGuide = 1;

#include "TourGuideMath.h"

#define GUIDE_SECTIONS TOUR_GUIDE_SECTIONS
#define GUIDE_LIFT 2.5f // clear of the road surface between samples

static Vtx sGuideVertices[GUIDE_SECTIONS * 2];

static void set_vertex(Vtx* vtx, f32 x, f32 y, f32 z, u8 alpha) {
    vtx->v.ob[0] = (s16) x;
    vtx->v.ob[1] = (s16) y;
    vtx->v.ob[2] = (s16) z;
    vtx->v.flag = 0;
    vtx->v.tc[0] = 0;
    vtx->v.tc[1] = 0;
    vtx->v.cn[0] = 0xF2;
    vtx->v.cn[1] = 0xF6;
    vtx->v.cn[2] = 0xFF;
    vtx->v.cn[3] = alpha;
}

static int guide_visible(const Player* player, s32 screenId) {
    if (!gTourDrivingGuide || screenId != 0 || gPlayerCountSelection1 != 1) return 0;
    if (gGamestate != RACING || gDemoMode != DEMO_MODE_INACTIVE || gIsGamePaused) return 0;
    if (gRaceState != RACE_STAGING && gRaceState != RACE_IN_PROGRESS) return 0;
    if (!(player->type & PLAYER_HUMAN) || (player->type & PLAYER_CPU)) return 0;
    if ((player->lakituProps & HELD_BY_LAKITU) == HELD_BY_LAKITU) return 0;
    // Hidden while airborne so it never floats in mid-air.
    if (player->collision.surfaceDistance[2] > 50.0f) return 0;
    return 1;
}

void tour_draw_guide(s32 screenId) {
    Player* player = gPlayerOne;
    if (!guide_visible(player, screenId)) return;

    const f32 base = player->unk_074;
    // Forward on the ground for this kart (see func_802B64C4): (-sin a, 0, cos a).
    const f32 forwardX = -sins(player->rotation[1]);
    const f32 forwardZ = coss(player->rotation[1]);

    // Each edge of each section sits on the road under it, so the arrow follows
    // slopes and banking instead of cutting into them. The arrow stops at the
    // first section that would leave the road (a wall, a drop, a bridge above).
    s32 sections = 0;
    f32 previousLeft = base, previousRight = base;
    for (s32 i = 0; i < GUIDE_SECTIONS; i++) {
        TourGuideSection section = tour_guide_section(i, player->pos[0], player->pos[2], forwardX, forwardZ);
        f32 left = spawn_actor_on_surface(section.leftX, previousLeft + TOUR_GUIDE_MAX_STEP, section.leftZ);
        f32 right = spawn_actor_on_surface(section.rightX, previousRight + TOUR_GUIDE_MAX_STEP, section.rightZ);
        if (!tour_guide_ground_ok(left, previousLeft) || !tour_guide_ground_ok(right, previousRight)) {
            break;
        }
        set_vertex(&sGuideVertices[i * 2], -section.half, left - base + GUIDE_LIFT, section.distance, section.alpha);
        set_vertex(&sGuideVertices[i * 2 + 1], section.half, right - base + GUIDE_LIFT, section.distance, section.alpha);
        previousLeft = left;
        previousRight = right;
        sections++;
    }
    if (sections < 2) return;

    Mat4 mtx;
    Vec3f position = { player->pos[0], base, player->pos[2] };
    // Local +Z maps to (sin yaw, 0, cos yaw); yaw = -heading points it forward.
    Vec3s orientation = { 0, -player->rotation[1], 0 };

    FrameInterpolation_RecordOpenChild("tour_guide", 0);
    mtxf_translate_rotate(mtx, position, orientation);
    AddObjectMatrix(mtx, G_MTX_NOPUSH | G_MTX_LOAD | G_MTX_MODELVIEW);

    gDPPipeSync(gDisplayListHead++);
    gSPTexture(gDisplayListHead++, 0xFFFF, 0xFFFF, 0, G_TX_RENDERTILE, G_OFF);
    gSPClearGeometryMode(gDisplayListHead++, G_LIGHTING | G_CULL_BACK | G_FOG | G_TEXTURE_GEN);
    gSPSetGeometryMode(gDisplayListHead++, G_ZBUFFER | G_SHADE | G_SHADING_SMOOTH);
    gDPSetCycleType(gDisplayListHead++, G_CYC_1CYCLE);
    gDPSetCombineMode(gDisplayListHead++, G_CC_SHADE, G_CC_SHADE);
    // Depth-tested so karts, items and hazards stay in front; never writes depth.
    gDPSetRenderMode(gDisplayListHead++, G_RM_ZB_XLU_SURF, G_RM_ZB_XLU_SURF2);
    gSPVertex(gDisplayListHead++, sGuideVertices, sections * 2, 0);
    for (s32 i = 0; i < sections - 1; i++) {
        s32 v = i * 2;
        gSP2Triangles(gDisplayListHead++, v, v + 1, v + 3, 0, v, v + 3, v + 2, 0);
    }
    gDPPipeSync(gDisplayListHead++);
    gSPSetGeometryMode(gDisplayListHead++, G_ZBUFFER | G_SHADE | G_CULL_BACK | G_LIGHTING | G_SHADING_SMOOTH);
    gDPSetRenderMode(gDisplayListHead++, G_RM_AA_ZB_OPA_SURF, G_RM_AA_ZB_OPA_SURF2);
    FrameInterpolation_RecordCloseChild();
}

#endif // __ANDROID__
