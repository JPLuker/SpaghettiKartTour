#pragma once

#include <cstdint>
#include <deque>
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

    void menuAction(uint16_t button) {
        if (!button) {
            pending.clear();
            release = false;
        } else if (pending.size() < 8) {
            pending.push_back(button);
        }
    }

    void poll(bool inRace, uint16_t& buttons, int8_t& x, int8_t& y) {
        if (racing != inRace) menuAction(0);
        racing = inRace;
        if (release) {
            release = false;
        } else if (!pending.empty()) {
            buttons |= pending.front();
            pending.pop_front();
            release = true;
        }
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
    std::deque<uint16_t> pending;
    bool release = false;
    bool enabled = false;
    bool drift = false;
    int steer = 0;
    int itemFrames = 0;
    int direction = 0;
};
