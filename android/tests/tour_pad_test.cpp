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
        auto r = [&](int steer) {
            swipe.update(true, steer, false, 2);
            return (sample(swipe, true, true) & R_TRIG) != 0;
        };
        assert(!r(0));
        swipe.latchDrift();
        assert(r(0) && r(10));                     // the hop, before turning in
        for (int frame = 0; frame < 60; ++frame) assert(r(frame % 2 ? 70 : 45)); // drifting
        assert(r(30));                             // easing off is not straight yet
        for (int frame = 0; frame < TourPad::CENTERED_FRAMES - 1; ++frame) assert(r(4));
        assert(!r(4));                             // straightened out: released
        assert(!swipe.driftLatched() && !r(70));   // and it stays released

        // A swipe that never turns is only a hop.
        swipe.latchDrift();
        int held = 0;
        while (r(0) && held < 100) ++held;
        assert(held == TourPad::UNTURNED_FRAMES);

        // Holding the button takes over; letting go releases R.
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
}
