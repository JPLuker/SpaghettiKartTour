#pragma once

#include <cstdint>
#include <deque>
#include <libultra/os.h>

// Accessed under the JNI bridge's mutex. The game consumes one sample per
// controller poll, so a fast tap always produces a press and a release.
class TourPad {
  public:
    bool racing = false;

    // Steering past this (of 80) counts as turning into the drift; back under
    // CENTERED for CENTERED_FRAMES polls counts as the kart straightening out.
    static constexpr int TURNING = 24;
    static constexpr int CENTERED = 12;
    static constexpr int CENTERED_FRAMES = 4;
    // A swipe drift that never turns is only a hop; let go after this many polls.
    static constexpr int UNTURNED_FRAMES = 24;

    void update(bool active, int steering, bool drifting, int item) {
        enabled = active;
        steer = steering;
        drift = drifting;
        // Holding the Drift button takes over from a swiped drift.
        if (drifting) latched = false;
        if (!active) {
            itemFrames = 0;
            latched = false;
        } else if (racing && itemFrames == 0 && item >= -1 && item <= 1) {
            itemFrames = 4;
            direction = item;
        }
    }

    // Swipe-down drift: holds the same R input the Drift button does, without
    // a finger on it, until the kart straightens out. Only accepted once the
    // race is running, and dropped on pause, restart and leaving the race.
    void latchDrift() {
        if (!racing || !enabled || !running) return;
        latched = true;
        turned = false;
        latchFrames = centeredFrames = 0;
    }

    // The app went to the background mid-race: drop every held touch input
    // and press START until the game shows its pause menu. The game thread is
    // usually blocked while the app is away, so the pause lands on the very
    // first frame after returning, and the player resumes from the menu.
    void backgroundPause() {
        pauseWanted = racing;
        steer = itemFrames = 0;
        drift = latched = false;
        pending.clear();
        release = false;
        pauseChoice = -1;
    }

    bool pausing() const {
        return pauseWanted;
    }

    bool driftLatched() const {
        return latched;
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
        if (!racing) pauseWanted = false;  // paused (or the race is over)
        int chosen = -1;
        if (release) {
            release = false;
        } else if (pauseWanted) {
            // No R with it: the game ignores START while R is held.
            buttons |= START_BUTTON;
            release = true;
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
        running = started;
        if (!racing || !enabled || pauseWanted) {
            steer = itemFrames = 0;
            drift = latched = false;
            return chosen;
        }
        if (!started) latched = false;  // the grid again after a restart
        if (started) buttons |= A_BUTTON;
        if (steer) x = steer;
        if (latched) holdLatch();
        if (drift || latched) buttons |= R_TRIG;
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
    void holdLatch() {
        int strength = steer < 0 ? -steer : steer;
        ++latchFrames;
        if (strength >= TURNING) {
            turned = true;
            centeredFrames = 0;
        } else if (turned && strength < CENTERED) {
            if (++centeredFrames >= CENTERED_FRAMES) latched = false;
        } else if (!turned && latchFrames > UNTURNED_FRAMES) {
            latched = false;
        }
        if (!latched) {
            latchFrames = centeredFrames = 0;
            turned = false;
        }
    }

    std::deque<uint16_t> pending;
    bool latched = false;
    bool pauseWanted = false;
    bool turned = false;
    bool running = false;
    int latchFrames = 0;
    int centeredFrames = 0;
    bool release = false;
    bool enabled = false;
    bool drift = false;
    int steer = 0;
    int itemFrames = 0;
    int direction = 0;
    int pauseChoice = -1;
};
