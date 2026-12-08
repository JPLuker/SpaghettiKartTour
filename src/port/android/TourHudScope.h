#pragma once

// SpaghettiKartTour (Android): tag HUD groups and on-screen text so the
// libultraship portrait patch lays them out (fitted to the screen's width,
// TOP/BOTTOM groups moved together to the safe edges). Everything untagged
// (sky, backgrounds, fills, the 3D scene) keeps the stock coordinate space.
// No-ops on every other platform.

#ifdef __ANDROID__
#define TOUR_HUD_CENTER 0
#define TOUR_HUD_TOP 1
#define TOUR_HUD_BOTTOM 2
void tour_hud_begin(int anchor);
void tour_hud_end(void);
// Anchor for a group whose original position is y (0-240 canvas).
#define TOUR_HUD_FOR_Y(y) ((y) < 120 ? TOUR_HUD_TOP : TOUR_HUD_BOTTOM)
#define TOUR_HUD_BEGIN(anchor) tour_hud_begin(anchor)
#define TOUR_HUD_END() tour_hud_end()
#else
#define TOUR_HUD_BEGIN(anchor)
#define TOUR_HUD_END()
#endif
