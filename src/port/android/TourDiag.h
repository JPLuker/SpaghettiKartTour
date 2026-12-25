#pragma once
// Opt-in race diagnostics (TourDiag.c). android_tour_diag() is a no-op unless
// the player turned diagnostics on.
#include <stddef.h>
#include <stdint.h>
#ifdef __cplusplus
extern "C" {
#endif
extern int gTourDiagEnabled;
void android_tour_diag(const char* fmt, ...);
void android_tour_diag_frame(int practice, uint16_t buttons);
size_t android_tour_diag_copy(char* out, size_t size);
#ifdef __cplusplus
}
#endif
