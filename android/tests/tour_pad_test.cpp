#include "../../src/port/android/TourPad.h"
#include <cassert>

int main() {
    TourPad pad;
    uint16_t buttons = START_BUTTON;
    int8_t x = 17, y = 3;
    pad.poll(true, buttons, x, y);
    assert(buttons == START_BUTTON && x == 17 && y == 3);
    pad.update(true, 65, true, -1);
    for (int frame = 0; frame < 5; ++frame) {
        buttons = B_BUTTON;
        x = y = 0;
        pad.poll(true, buttons, x, y);
        assert(buttons == (B_BUTTON | A_BUTTON | R_TRIG | (frame < 3 ? Z_TRIG : 0)));
        assert(y == (frame < 4 ? -80 : 0));
        assert(x == (frame < 4 ? 0 : 65));
    }
    pad.update(true, -80, true, 1);
    buttons = 0;
    x = y = 0;
    pad.poll(false, buttons, x, y);
    assert(!buttons && !x && !y);
    pad.poll(true, buttons, x, y);
    assert(buttons == A_BUTTON && !x && !y);
    pad.update(false, 0, false, 2);
    buttons = 0;
    pad.poll(true, buttons, x, y);
    assert(!buttons);

    pad.poll(false, buttons, x, y);
    pad.menuAction(D_JPAD);
    pad.menuAction(D_JPAD);
    for (int frame = 0; frame < 4; ++frame) {
        buttons = 0;
        pad.poll(false, buttons, x, y);
        assert(buttons == (frame % 2 == 0 ? D_JPAD : 0));
    }
    pad.menuAction(A_BUTTON);
    buttons = 0;
    pad.poll(true, buttons, x, y);
    assert(!buttons);  // No buffered selection leaks into a race.
}
