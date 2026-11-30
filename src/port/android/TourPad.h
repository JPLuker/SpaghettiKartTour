#pragma once

#include <cstdint>
#include <libultra/os.h>

// Accessed under the JNI bridge's mutex. The game consumes one sample per
// controller poll, so a fast tap always produces a press and a release.
class TourPad {
  public:
    bool racing = false;

    void update(bool active, int steering, bool drifting, int item) {
        enabled = active;
        steer = steering;
        drift = drifting;
        if (!active) {
            itemFrames = 0;
        } else if (racing && itemFrames == 0 && item >= -1 && item <= 1) {
            itemFrames = 4;
            direction = item;
        }
    }

    void poll(bool inRace, uint16_t& buttons, int8_t& x, int8_t& y) {
        racing = inRace;
        if (!racing || !enabled) {
            steer = itemFrames = 0;
            drift = false;
            return;
        }
        buttons |= A_BUTTON;
        if (steer) x = steer;
        if (drift) buttons |= R_TRIG;
        if (itemFrames > 0) {
            if (itemFrames > 1) buttons |= Z_TRIG;
            // Banana and shell actors check the stick on the release frame.
            if (direction) {
                x = 0;
                y = direction * 80;
            }
            --itemFrames;
        }
    }

  private:
    bool enabled = false;
    bool drift = false;
    int steer = 0;
    int itemFrames = 0;
    int direction = 0;
};
