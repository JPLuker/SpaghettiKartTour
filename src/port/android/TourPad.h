#pragma once

#include <cstdint>
#include <deque>
#include <libultra/os.h>

// Accessed under the JNI bridge's mutex. The game consumes one sample per
// controller poll, so a fast tap always produces a press and a release.
class TourPad {
  public:
    bool racing = false;

    // Swipe drift. MK64 only drifts if the stick is turned when the kart hops,
    // so a swipe made while (nearly) straight arms the drift and hops the
    // moment steering passes ENGAGE, within ARM_FRAMES; otherwise it gives a
    // plain hop. Once drifting, steering past TURNING counts as turning in,
    // and staying under CENTERED for CENTERED_FRAMES polls (about 0.4 s) is
    // the kart straightening out. A brief pass through centre (switching from
    // a tight line to a wide one) doesn't end the drift.
    static constexpr int ENGAGE = 24;
    static constexpr int ARM_FRAMES = 15;
    static constexpr int HOP_FRAMES = 3;
    static constexpr int TURNING = 24;
    static constexpr int CENTERED = 12;
    static constexpr int CENTERED_FRAMES = 12;
    // A drift that never turns in lets go after this many polls.
    static constexpr int UNTURNED_FRAMES = 24;
    // While R is held, and for BLEND_FRAMES after it lets go, the stick moves
    // at most MAX_STEP per poll: a jumpy thumb can't jerk the drift's line,
    // and leaving a drift eases back into ordinary steering instead of
    // snapping. Ordinary steering is passed through untouched.
    static constexpr int MAX_STEP = 40;
    static constexpr int BLEND_FRAMES = 6;
    // Rounded speedometer units. One unit below the stock reverse threshold
    // avoids choosing reverse on a frame where the engine will still refuse it.
    static constexpr int REVERSE_MAX_START_SPEED = 4;

    void update(bool active, int steering, bool drifting, int item, bool pedalHeld = false, bool revving = false, bool wantsReverse = false) {
        enabled = active;
        rev = revving;
        steer = steering;
        // The Drift button owns R while it's held, and letting go of it ends
        // the drift there and then: it never leaves (or starts) a swipe latch.
        if (drifting || drift) {
            latched = false;
            armed = false;
        }
        drift = drifting;
        // Preserve even a brief first press until the engine can poll it.
        if (active && racing && running && pedalHeld && !pedal) brakePulse = 4;
        pedal = pedalHeld;
        reverseRequested = pedalHeld && wantsReverse;
        if (!reverseRequested) reversing = false;
        if (!active) {
            clearPedal();
            itemFrames = 0;
            latched = false;
            rev = false;
        } else if (racing && itemFrames == 0 && item >= -1 && item <= 1) {
            itemFrames = 4;
            direction = item;
        }
    }

    // Swipe-down drift: holds the same R input the Drift button does, without
    // a finger on it, until the kart straightens out. Only accepted once the
    // race is running, and dropped on pause, restart and leaving the race.
    void latchDrift() {
        // Never while the Drift button is held or Reverse is: one owner of R at a time.
        if (!racing || !enabled || !running || pedal || brakePulse > 0 || drift) return;
        latched = true;
        turned = false;
        latchFrames = centeredFrames = 0;
        armed = true;
        hopFrames = 0;
    }

    // The app went to the background mid-race: drop every held touch input
    // and press START until the game shows its pause menu. The game thread is
    // usually blocked while the app is away, so the pause lands on the very
    // first frame after returning, and the player resumes from the menu.
    void backgroundPause() {
        pauseWanted = racing;
        steer = itemFrames = 0;
        drift = latched = rev = false;
        clearPedal();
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

    // Armed: swiped, waiting for steering before the hop.
    bool driftArmed() const {
        return latched && armed;
    }

    // What the last poll sent, for the optional input trace.
    struct Trace {
        uint16_t buttons;
        int8_t x, y;
        bool buttonDrift, latched, armed, reverse, started;
    };
    Trace last{};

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
    int poll(bool inRace, bool started, bool pauseReady, uint16_t& buttons, int8_t& x, int8_t& y, int speed = 0) {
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
            clearPedal();
            outX = 0;
            heldR = false;
            blendFrames = 0;
            return chosen;
        }
        if (!started) {
            latched = false;  // the grid again after a restart
            clearPedal();
        }
        // Rocket start: during the countdown only, the Rev button is the
        // accelerator, so the game's own start rules apply (A pressed just at
        // the second light boosts, revving too early spins out). From GO on
        // the accelerator is automatic and Rev means nothing.
        if (!started && rev) buttons |= A_BUTTON;
        bool rNow = false;
        const bool brakeOrReverse = (pedal || brakePulse > 0) && started;
        if (brakePulse > 0) --brakePulse;
        if (brakeOrReverse) {
            // A single hold never reverses. A deliberate double-tap hold brakes
            // until nearly stopped, then keeps the reverse stick engaged.
            if (reverseRequested && speed <= REVERSE_MAX_START_SPEED) reversing = true;
            buttons |= B_BUTTON;
            if (reversing) y = -80;
            latched = false;
        } else {
            if (started) buttons |= A_BUTTON;
            if (latched) rNow = holdLatch();
            rNow = rNow || drift;
        }
        if (rNow) buttons |= R_TRIG;
        // Smooth the stick only while drifting and just after.
        if (heldR && !rNow) blendFrames = BLEND_FRAMES;
        heldR = rNow;
        if (rNow || blendFrames > 0) {
            int delta = steer - outX;
            if (delta > MAX_STEP) delta = MAX_STEP;
            if (delta < -MAX_STEP) delta = -MAX_STEP;
            outX += delta;
            if (!rNow) --blendFrames;
        } else {
            outX = steer;
        }
        if (outX) x = outX;
        last = { buttons, x, y, drift, latched, armed, brakeOrReverse, started };
        // A directional throw and brake/reverse both use the vertical stick.
        // Defer the throw rather than let it alter or cancel braking.
        if (itemFrames > 0 && (!brakeOrReverse || !direction)) {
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
    void clearPedal() {
        brakePulse = 0;
        pedal = reverseRequested = reversing = false;
    }

    // One poll of a swiped drift. Returns whether R is down this poll.
    bool holdLatch() {
        int strength = steer < 0 ? -steer : steer;
        ++latchFrames;
        if (armed) {
            if (strength >= ENGAGE) {
                armed = false;  // turned: hop now, so the kart drifts
                latchFrames = 0;
            } else if (latchFrames > ARM_FRAMES) {
                // Never turned: a plain hop for feedback, then let go.
                if (hopFrames < HOP_FRAMES) {
                    ++hopFrames;
                    return true;
                }
                latched = false;
                armed = false;
                return false;
            } else {
                return false;
            }
        }
        if (strength >= TURNING) {
            turned = true;
            centeredFrames = 0;
        } else if (turned && strength < CENTERED) {
            if (++centeredFrames >= CENTERED_FRAMES) latched = false;
        } else if (!turned && latchFrames > UNTURNED_FRAMES) {
            latched = false;
        } else if (strength >= CENTERED) {
            centeredFrames = 0;
        }
        if (!latched) {
            latchFrames = centeredFrames = 0;
            turned = false;
        }
        return latched;
    }

    std::deque<uint16_t> pending;
    bool latched = false;
    bool armed = false;
    bool pedal = false;
    bool reverseRequested = false;
    bool reversing = false;
    int brakePulse = 0;
    bool rev = false;
    bool heldR = false;
    int hopFrames = 0;
    int outX = 0;
    int blendFrames = 0;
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
