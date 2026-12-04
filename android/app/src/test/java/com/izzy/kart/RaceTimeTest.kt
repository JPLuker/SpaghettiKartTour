package com.izzy.kart

import org.junit.Assert.assertEquals
import org.junit.Test

class RaceTimeTest {
    @Test fun formatsLikeTheGame() {
        assertEquals("0'00\"00", raceTime(0))
        assertEquals("1'23\"45", raceTime(8345))
        assertEquals("9'59\"99", raceTime(59999))
        assertEquals("99'59\"99", raceTime(10_000_000)) // the game's own cap
        assertEquals("0'00\"00", raceTime(-5))
    }
}
