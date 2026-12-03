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

    // A press for menus: delivered for one frame, then released for one.
    void menuAction(uint16_t button) {
        if (!button) {
            pending.clear();
            release = false;
            pauseChoice = -1;
        } else if (pending.size() < 8) {
            pending.push_back(button);
        }
    }

    // True while a queued press, or the release after it, is still to come.
    bool pressing() const {
        return release || !pending.empty();
    }

    // Picks an entry of the stock pause menu (0 = its first entry). Applied
    // with an A press on a frame the game reports the menu as ready.
    void choosePause(int option) {
        pauseChoice = option;
    }

    // inRace covers the grid and countdown too, so steering and the Drift
    // button stay live there. started turns true only once the engine itself
    // has let the race begin at GO (start_race), and gates the synthetic
    // accelerator: holding A through the countdown trips MK64's false start.
    //
    // Returns the pause option the caller must select on this frame, or -1.
    //
    // Android is touch-only: whatever a gamepad or keyboard put in the pad is
    // discarded here, so only touch (and the touch menus' presses) reach the game.
    int poll(bool inRace, bool started, bool pauseReady, uint16_t& buttons, int8_t& x, int8_t& y) {
        buttons = 0;
        x = 0;
        y = 0;
        if (racing != inRace) menuAction(0);
        racing = inRace;
        int chosen = -1;
        if (release) {
            release = false;
        } else if (pauseReady && pauseChoice >= 0) {
            buttons |= A_BUTTON;
            release = true;
            chosen = pauseChoice;
            pauseChoice = -1;
        } else if (!pending.empty()) {
            buttons |= pending.front();
            pending.pop_front();
            release = true;
        }
        if (!racing || !enabled) {
            steer = itemFrames = 0;
            drift = false;
            return chosen;
        }
        if (started) buttons |= A_BUTTON;
        if (steer) x = steer;
        if (drift) buttons |= R_TRIG;
        if (itemFrames > 0) {
            if (itemFrames > 1) buttons |= Z_TRIG;
            // Banana and shell actors check the stick on the press and release frames.
            if (direction) {
                x = 0;
                y = direction * 80;
            }
            --itemFrames;
        }
        return chosen;
    }

  private:
    std::deque<uint16_t> pending;
    bool release = false;
    bool enabled = false;
    bool drift = false;
    int steer = 0;
    int itemFrames = 0;
    int direction = 0;
    int pauseChoice = -1;
};
