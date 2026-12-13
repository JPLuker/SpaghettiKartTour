#include "../../src/port/android/TourPad.h"
#include <cassert>

// poll(inRace, started, ...): inRace spans grid, countdown and the race;
// started becomes true only once the engine reaches GO.
static uint16_t sample(TourPad& pad, bool inRace, bool started, uint16_t buttons = 0) {
    int8_t x = 0, y = 0;
    pad.poll(inRace, started, false, buttons, x, y);
    return buttons;
}

int main() {
    TourPad pad;
    uint16_t buttons = START_BUTTON;
    int8_t x = 17, y = 3;
    pad.poll(true, true, false, buttons, x, y);
    assert(!buttons && !x && !y);  // Touch-only: a controller's input never reaches the game.
    pad.update(true, 65, true, -1);
    for (int frame = 0; frame < 5; ++frame) {
        buttons = B_BUTTON;
        x = y = 0;
        pad.poll(true, true, false, buttons, x, y);
        assert(buttons == (A_BUTTON | R_TRIG | (frame < 3 ? Z_TRIG : 0)));  // the gamepad B is dropped
        assert(y == (frame < 4 ? -80 : 0));
        assert(x == (frame < 4 ? 0 : 65));
    }
    pad.update(true, -80, true, 1);
    buttons = 0;
    x = y = 0;
    pad.poll(false, false, false, buttons, x, y);
    assert(!buttons && !x && !y);
    pad.poll(true, true, false, buttons, x, y);
    assert(buttons == A_BUTTON && !x && !y);
    pad.update(false, 0, false, 2);
    buttons = 0;
    pad.poll(true, true, false, buttons, x, y);
    assert(!buttons);

    pad.poll(false, false, false, buttons, x, y);
    pad.menuAction(D_JPAD);
    pad.menuAction(D_JPAD);
    for (int frame = 0; frame < 4; ++frame) {
        buttons = 0;
        pad.poll(false, false, false, buttons, x, y);
        assert(buttons == (frame % 2 == 0 ? D_JPAD : 0));
    }
    pad.menuAction(A_BUTTON);
    buttons = 0;
    pad.poll(true, false, false, buttons, x, y);
    assert(!buttons);  // No buffered selection leaks into a race.

    // Countdown: no synthetic accelerator on the grid, steering still live.
    TourPad grid;
    grid.update(true, -40, false, 2);
    for (int frame = 0; frame < 180; ++frame) {
        buttons = 0;
        x = y = 0;
        grid.poll(true, false, false, buttons, x, y);
        assert(!(buttons & A_BUTTON));
        assert(x == -40);
    }
    // GO: accelerates on the very first started frame without a tap.
    assert(sample(grid, true, true) & A_BUTTON);
    // A gamepad holding A through the countdown is ignored too.
    assert(!(sample(grid, true, false, A_BUTTON) & A_BUTTON));
    // Pause and resume: nothing while paused, accelerating again after.
    assert(!(sample(grid, false, false) & A_BUTTON));
    grid.update(true, 0, false, 2);
    assert(sample(grid, true, true) & A_BUTTON);
    // Restart drops back to the grid: no A until the next GO.
    assert(!(sample(grid, true, false) & A_BUTTON));
    // Post-race menus: nothing synthetic, even if Tour stays enabled.
    assert(!sample(grid, false, false));
    grid.update(true, 0, false, 2);
    assert(!sample(grid, false, false));

    // Pause sheet: the choice waits for the game to report the menu ready,
    // then goes out as a single A press with a release after it.
    TourPad paused;
    paused.choosePause(2);
    int8_t px = 0, py = 0;
    buttons = 0;
    assert(paused.poll(false, false, false, buttons, px, py) == -1 && !buttons);
    buttons = 0;
    assert(paused.poll(false, false, true, buttons, px, py) == 2 && buttons == A_BUTTON);
    assert(paused.pressing());
    buttons = 0;
    assert(paused.poll(false, false, true, buttons, px, py) == -1 && !buttons);
    assert(!paused.pressing());
    // Clearing input drops an unapplied choice.
    paused.choosePause(1);
    paused.menuAction(0);
    buttons = 0;
    assert(paused.poll(false, false, true, buttons, px, py) == -1 && !buttons);

    // Drift separation: steering alone, at any strength or for any length of
    // time, never presses R (hop/drift). Only the Drift button's flag does.
    TourPad steerOnly;
    for (int strength : { 10, -10, 40, -40, 80, -80 }) {
        steerOnly.update(true, strength, false, 2);
        for (int frame = 0; frame < 120; ++frame) {
            buttons = 0;
            int8_t sx = 0, sy = 0;
            steerOnly.poll(true, true, false, buttons, sx, sy);
            assert(!(buttons & R_TRIG));
            assert(sx == strength);
        }
    }
    steerOnly.update(true, 80, true, 2);
    assert(sample(steerOnly, true, true) & R_TRIG);  // deliberate Drift button
    steerOnly.update(true, 80, false, 2);
    assert(!(sample(steerOnly, true, true) & R_TRIG)); // released
    // A controller's R is discarded, with touch on or off.
    steerOnly.update(false, 0, false, 2);
    assert(sample(steerOnly, true, true, R_TRIG) == 0);

    // Gamepad racing input of every kind is dropped while touch keeps working.
    TourPad mixed;
    mixed.update(true, -55, false, 2);
    sample(mixed, true, true);        // already steering when the drift starts
    mixed.update(true, -55, true, 0);
    const uint16_t everything = A_BUTTON | B_BUTTON | Z_TRIG | R_TRIG | L_TRIG | START_BUTTON |
                                U_JPAD | D_JPAD | L_JPAD | R_JPAD | U_CBUTTONS | D_CBUTTONS | L_CBUTTONS | R_CBUTTONS;
    for (int frame = 0; frame < 6; ++frame) {
        buttons = everything;
        int8_t mx = 80, my = -80;
        mixed.poll(true, true, false, buttons, mx, my);
        // Only touch's own accelerator, drift and item presses remain.
        assert(!(buttons & (B_BUTTON | L_TRIG | START_BUTTON | U_JPAD | D_JPAD | L_JPAD | R_JPAD |
                            U_CBUTTONS | D_CBUTTONS | L_CBUTTONS | R_CBUTTONS)));
        assert(buttons & A_BUTTON);
        assert(buttons & R_TRIG);
        assert(mx == -55 || (frame < 4 && mx == 0));
    }
    // Menus: a gamepad's presses are dropped, touch menu presses still go out.
    TourPad menus;
    buttons = A_BUTTON | D_JPAD;
    int8_t qx = 0, qy = 0;
    menus.poll(false, false, false, buttons, qx, qy);
    assert(!buttons);
    menus.menuAction(D_JPAD);
    buttons = A_BUTTON;
    menus.poll(false, false, false, buttons, qx, qy);
    assert(buttons == D_JPAD);

    // Swipe-down drift: the same R input as the button, held without a finger
    // until the kart straightens out.
    {
        TourPad swipe;
        int8_t lastX = 0;
        auto r = [&](int steer) {
            swipe.update(true, steer, false, 2);
            buttons = 0;
            int8_t sx = 0, sy = 0;
            swipe.poll(true, true, false, buttons, sx, sy);
            lastX = sx;
            return (buttons & R_TRIG) != 0;
        };
        assert(!r(0));
        // Swiped while already turning: hops at once, so MK64 starts a drift.
        r(50);
        swipe.latchDrift();
        assert(r(50));
        for (int frame = 0; frame < 60; ++frame) assert(r(frame % 2 ? 70 : 45)); // drifting, wiggling
        assert(r(30));                             // easing off is not straight yet
        // A brief pass through the middle (tight line to wide) keeps the drift.
        for (int frame = 0; frame < TourPad::CENTERED_FRAMES - 2; ++frame) assert(r(0));
        assert(r(-30) && r(-40));                  // widening the line: still drifting
        for (int frame = 0; frame < TourPad::CENTERED_FRAMES - 1; ++frame) assert(r(4));
        assert(!r(4));                             // straightened out: released
        assert(!swipe.driftLatched() && !r(70));   // and it stays released

        // Swiped while straight: armed, no hop until the player turns, then hops.
        r(0);
        swipe.latchDrift();
        assert(swipe.driftArmed());
        for (int frame = 0; frame < 5; ++frame) assert(!r(5));
        assert(r(40));                             // turning: the hop goes out with the stick turned
        assert(!swipe.driftArmed() && swipe.driftLatched());
        for (int frame = 0; frame < 20; ++frame) r(60);
        for (int frame = 0; frame <= TourPad::CENTERED_FRAMES; ++frame) r(0);
        assert(!swipe.driftLatched());

        // Swiped and never turned: a short plain hop for feedback, then nothing.
        swipe.latchDrift();
        int held = 0, polls = 0;
        while (polls < 60) { if (r(0)) ++held; ++polls; }
        assert(held == TourPad::HOP_FRAMES && !swipe.driftLatched());

        // Holding the button takes over; letting go releases R.
        r(60);
        swipe.latchDrift();
        assert(r(60));
        swipe.update(true, 60, true, 2);
        assert(sample(swipe, true, true) & R_TRIG);
        assert(!swipe.driftLatched());
        assert(!r(60));

        // Cleared on pause, restart (back to the grid) and leaving the race.
        swipe.latchDrift();
        assert(r(60));
        assert(!sample(swipe, false, false));       // paused
        assert(!r(60));
        swipe.latchDrift();
        assert(r(60));
        swipe.update(true, 60, false, 2);
        assert(!(sample(swipe, true, false) & R_TRIG)); // restart: grid
        swipe.update(true, 60, false, 2);
        assert(!(sample(swipe, true, true) & R_TRIG));
        swipe.latchDrift();
        swipe.update(false, 0, false, 2);            // touch off: race over
        assert(!swipe.driftLatched());

        // Not accepted on the grid, while paused, or with touch off.
        TourPad grid2;
        grid2.update(true, 0, false, 2);
        sample(grid2, true, false);
        grid2.latchDrift();
        assert(!grid2.driftLatched());
        sample(grid2, false, false);
        grid2.latchDrift();
        assert(!grid2.driftLatched());

        // A backward item throw while steering and drifting: the item's press
        // and stick go out, R stays held, and the drift survives the throw.
        TourPad both;
        both.update(true, 70, false, 2);
        sample(both, true, true);
        both.latchDrift();
        both.update(true, 70, false, -1);
        for (int frame = 0; frame < 5; ++frame) {
            buttons = 0;
            int8_t bx = 0, by = 0;
            both.update(true, 70, false, 2);
            both.poll(true, true, false, buttons, bx, by);
            assert(buttons & R_TRIG);
            assert((buttons & Z_TRIG) == (frame < 3 ? Z_TRIG : 0));
            assert(by == (frame < 4 ? -80 : 0));
        }
        assert(both.driftLatched());

        // Sharp steering alone still never presses R.
        TourPad sharp;
        for (int frame = 0; frame < 120; ++frame) {
            sharp.update(true, frame % 2 ? 80 : -80, false, 2);
            assert(!(sample(sharp, true, true) & R_TRIG));
        }
        // ...and ordinary steering is passed straight through, unsmoothed.
        TourPad direct;
        for (int target : { 0, 80, -80, 10, -60 }) {
            direct.update(true, target, false, 2);
            int8_t dx = 0, dy = 0;
            buttons = 0;
            direct.poll(true, true, false, buttons, dx, dy);
            assert(dx == target);
        }
    }

    // Drift feel: while R is held the stick never jumps more than MAX_STEP a
    // poll, it still reaches the full range both ways (tighten and widen), and
    // letting go eases back into ordinary steering over BLEND_FRAMES.
    {
        TourPad feel;
        auto out = [&](int steer, bool held) {
            feel.update(true, steer, held, 2);
            buttons = 0;
            int8_t fx = 0, fy = 0;
            feel.poll(true, true, false, buttons, fx, fy);
            return (int) fx;
        };
        out(40, false);
        int prev = out(40, true);
        assert(prev == 40);                        // no jump on entry
        int x = prev;
        for (int frame = 0; frame < 6; ++frame) {  // thumb jumps to full lock
            x = out(80, true);
            assert(x - prev <= TourPad::MAX_STEP && x >= prev);
            prev = x;
        }
        assert(x == 80);                           // tightest line reachable
        for (int frame = 0; frame < 8; ++frame) prev = out(-80, true);
        assert(prev == -80);                       // widest line reachable
        // Release with the thumb back at 20: eased, not snapped.
        int first = out(20, false);
        assert(first == -80 + TourPad::MAX_STEP);
        for (int frame = 0; frame < TourPad::BLEND_FRAMES; ++frame) prev = out(20, false);
        assert(prev == 20);
        assert(out(-70, false) == -70);            // ordinary steering again: direct
    }

    // Double-tap hold to reverse: B with the stick pulled back, steering live, no
    // accelerator, no R, and never before GO.
    {
        TourPad back;
        back.update(true, -50, false, 2, true, false, true);
        int8_t bx = 0, by = 0;
        buttons = 0;
        back.poll(true, false, false, buttons, bx, by);
        assert(!(buttons & (A_BUTTON | B_BUTTON)));  // grid: nothing
        for (int frame = 0; frame < 10; ++frame) {
            back.update(true, -50, false, 2, true, false, true);
            buttons = 0;
            back.poll(true, true, false, buttons, bx, by);
            assert(buttons == B_BUTTON && bx == -50 && by == -80);
        }
        back.latchDrift();
        assert(!back.driftLatched());               // no drifting while reversing
        back.update(true, 30, false, 2, false);     // release: accelerating again
        buttons = 0;
        back.poll(true, true, false, buttons, bx, by);
        assert(buttons == A_BUTTON && bx == 30 && by == 0);
        // Cleared by pause, restart and backgrounding.
        back.update(true, 0, false, 2, true, false, true);
        sample(back, false, false);
        buttons = 0;
        back.poll(true, true, false, buttons, bx, by);
        assert(!(buttons & B_BUTTON));
        back.update(true, 0, false, 2, true, false, true);
        back.backgroundPause();
        buttons = 0;
        back.poll(true, true, false, buttons, bx, by);
        assert(!(buttons & B_BUTTON));
    }

    // Moving hold applies real B braking, never auto-reverses at zero, and
    // holds horizontal steering. Only a double-tap hold selects reverse.
    {
        TourPad pedal;
        int8_t bx = 0, by = 0;
        pedal.poll(true, true, false, buttons, bx, by, 60);
        pedal.update(true, 28, false, -1, true);
        for (int speed : { 60, 24, 5, 4, 1, 0, 0 }) {
            pedal.poll(true, true, false, buttons, bx, by, speed);
            assert(buttons == B_BUTTON && bx == 28 && by == 0);
        }
        pedal.update(true, 28, false, 2, false);
        pedal.poll(true, true, false, buttons, bx, by, 0);
        assert(buttons == (A_BUTTON | Z_TRIG) && by == -80); // deferred throw
        pedal.update(true, 28, false, 2, true);
        pedal.poll(true, true, false, buttons, bx, by, 0);
        assert(buttons == B_BUTTON && by == 0); // single hold at rest cannot reverse
        pedal.update(true, 28, false, 2);
        pedal.update(true, 28, false, 2, true, false, true);
        for (int speed : { 0, 1, 6, 15 }) {
            pedal.poll(true, true, false, buttons, bx, by, speed);
            assert(buttons == B_BUTTON && bx == 28 && by == -80);
        }
    }

    // Going to the background mid-race: held inputs drop and START goes out,
    // without R (the game ignores START while R is held), until the game is
    // paused. Then nothing more: the player resumes from the pause menu.
    {
        TourPad away;
        away.update(true, 70, true, 2);
        sample(away, true, true);
        away.latchDrift();
        away.backgroundPause();
        assert(away.pausing());
        away.update(true, 70, true, 2);  // a stale touch update arriving late is ignored
        int8_t ax = 0, ay = 0;
        buttons = 0;
        away.poll(true, true, false, buttons, ax, ay);
        assert(buttons == START_BUTTON && !ax && !ay);
        buttons = 0;
        away.poll(true, true, false, buttons, ax, ay);
        assert(buttons == 0);              // release frame
        buttons = 0;
        away.poll(true, true, false, buttons, ax, ay);
        assert(buttons == START_BUTTON);   // still racing (e.g. countdown): press again
        buttons = 0;
        away.poll(false, false, true, buttons, ax, ay); // the game paused
        assert(!away.pausing());
        for (int frame = 0; frame < 10; ++frame) {
            buttons = 0;
            away.poll(false, false, true, buttons, ax, ay);
            assert(buttons == 0);          // waits for Resume
        }
        assert(!away.driftLatched());
        // Resume: back to the race with nothing held.
        away.choosePause(0);
        buttons = 0;
        assert(away.poll(false, false, true, buttons, ax, ay) == 0 && buttons == A_BUTTON);
        away.update(true, 0, false, 2);
        buttons = 0;
        away.poll(false, false, true, buttons, ax, ay);
        assert(sample(away, true, true) == A_BUTTON);

        // Backgrounded while already paused, or outside a race: no START.
        TourPad still;
        sample(still, false, false);
        still.backgroundPause();
        assert(!still.pausing());
        assert(sample(still, false, false) == 0);
    }

    // Drift button release (Pixel report: the kart kept drifting after lifting
    // the Drift button). R must drop on the very next poll after release,
    // with both drift methods enabled, and no latch may survive or be created.
    {
        auto rOut = [&](TourPad& pad, int steer, bool held) {
            pad.update(true, steer, held, 2);
            buttons = 0;
            int8_t rx = 0, ry = 0;
            pad.poll(true, true, false, buttons, rx, ry);
            return (buttons & R_TRIG) != 0;
        };
        // Button only.
        TourPad button;
        rOut(button, 60, false);
        for (int frame = 0; frame < 30; ++frame) assert(rOut(button, frame % 3 ? 70 : 40, true));
        assert(!rOut(button, 70, false));          // released: R off immediately, still turning
        for (int frame = 0; frame < 30; ++frame) assert(!rOut(button, 70, false));

        // Both enabled: a swipe that was latched before the button is pressed
        // ends with the button's release, not when the kart straightens.
        TourPad both;
        rOut(both, 60, false);
        both.latchDrift();
        assert(rOut(both, 60, false) && both.driftLatched());
        assert(rOut(both, 60, true));               // button pressed: it takes over
        assert(!both.driftLatched());
        assert(!rOut(both, 60, false));             // released mid-corner: off now
        assert(!both.driftLatched());

        // A swipe that lands while the button is held is ignored.
        rOut(both, 60, true);
        both.latchDrift();
        assert(!both.driftLatched());
        assert(!rOut(both, 60, false));

        // Pause, restart and backgrounding while the button is held: R drops.
        rOut(both, 60, true);
        buttons = 0;
        int8_t px = 0, py = 0;
        both.poll(false, false, false, buttons, px, py);  // paused
        assert(!(buttons & R_TRIG));
        both.update(true, 60, true, 2);
        both.backgroundPause();
        buttons = 0;
        both.poll(true, true, false, buttons, px, py);
        assert(!(buttons & R_TRIG));

        // The trace records what went out.
        TourPad traced;
        rOut(traced, 50, false);
        rOut(traced, 50, true);
        assert(traced.last.buttonDrift && (traced.last.buttons & R_TRIG) && traced.last.x == 50);
        rOut(traced, 50, false);
        assert(!traced.last.buttonDrift && !(traced.last.buttons & R_TRIG));
    }

    // Two fingers, as RaceHudTest.driftEndsWithItsOwnFingerWhileSteeringContinues
    // drives the views: steering moves throughout; the Drift finger presses
    // mid-corner and lifts while the steering finger is still down and moving.
    // From the first poll after the lift: no R, and the stick follows steering
    // every frame (the steering finger was not lost with the Drift finger).
    {
        TourPad pad;
        auto out = [&](int steer, bool held, int8_t& x) {
            pad.update(true, steer, held, 2);
            buttons = 0;
            int8_t y = 0;
            x = 0;
            pad.poll(true, true, false, buttons, x, y);
            return (buttons & R_TRIG) != 0;
        };
        int8_t x = 0;
        for (int f = 0; f < 20; ++f) assert(!out(20 + f * 2, false, x));  // steering in, no drift
        int lastX = 0;
        for (int f = 0; f < 45; ++f) {                                     // drifting while steering changes
            assert(out(60 + (f % 9) * 3, true, x));
            lastX = x;
        }
        assert(lastX != 0);
        for (int f = 0; f < 60; ++f) {                                     // Drift lifted, still steering
            int steer = 70 - f;                                            // easing out of the corner
            assert(!out(steer, false, x));
            if (steer > 10) assert(x > 0);                                 // stick still follows the finger
        }
        for (int f = 0; f < 30; ++f) {                                     // and the other way
            assert(!out(-50, false, x));
            assert(x < 0);
        }
    }

    {
        // Braking starts on the first press even if down/up occurs between polls.
        TourPad quick;
        assert(sample(quick, true, true) == 0);
        quick.update(true, 42, false, 2, true);
        quick.update(true, 42, false, 2);
        for (int f = 0; f < 4; ++f) {
            quick.poll(true, true, false, buttons, x, y, 0);
            assert(buttons == B_BUTTON && y == 0 && x == 42 && quick.last.reverse);
        }
        assert(sample(quick, true, true) == A_BUTTON);
        // A released second tap never backs up. Only the held second tap can.
        quick.update(true, 42, false, 2, true, false, true);
        quick.update(true, 42, false, 2);
        quick.poll(true, true, false, buttons, x, y, 0);
        assert(buttons == B_BUTTON && y == 0);
        quick.update(true, 42, false, 2, true, false, true);
        for (int speed : { 60, 20, 5 }) {
            quick.poll(true, true, false, buttons, x, y, speed);
            assert(buttons == B_BUTTON && y == 0 && x == 42);
        }
        for (int speed : { 4, 0, 6, 15 }) {
            quick.poll(true, true, false, buttons, x, y, speed);
            assert(buttons == B_BUTTON && y == -80 && x == 42);
        }
        quick.update(true, 42, false, 2);
        assert(sample(quick, true, true) == A_BUTTON);
        quick.update(true, 42, false, 2, true, false, true);
        quick.update(false, 0, false, 2);
        quick.update(true, 0, false, 2);
        assert(sample(quick, true, true) == A_BUTTON);
        quick.update(true, 0, false, 2, true, false, true);
        assert(sample(quick, true, false) == 0);
        assert(sample(quick, true, true) == A_BUTTON);
    }

    {
        // Rocket start: Rev is the accelerator during the countdown only.
        TourPad rev;
        rev.update(true, 0, false, 2);
        assert(sample(rev, true, false) == 0);                       // countdown, Rev up: no throttle
        rev.update(true, 0, false, 2, false, true);
        assert(sample(rev, true, false) == A_BUTTON);                // countdown, Rev held: A
        assert(sample(rev, true, false) == A_BUTTON);                // and held as long as the finger is
        rev.update(true, 0, false, 2, false, false);
        assert(sample(rev, true, false) == 0);                       // let go: off again
        rev.update(true, 0, false, 2, false, true);
        assert(sample(rev, false, false) == 0);                      // paused before GO: nothing
        assert(sample(rev, true, true) == A_BUTTON);                 // from GO the accelerator is automatic
        rev.update(true, 0, false, 2, true, true);
        assert(sample(rev, true, true) == B_BUTTON);                 // Rev never adds A to Reverse after GO
        rev.update(false, 0, false, 2, false, true);
        assert(sample(rev, true, false) == 0);                       // touch off (menus): never
        rev.update(true, 0, false, 2, false, true);
        rev.backgroundPause();
        assert(sample(rev, true, false) == START_BUTTON);            // backgrounded: pause, no rev
    }
}
