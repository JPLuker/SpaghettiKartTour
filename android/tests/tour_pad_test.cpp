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
}
