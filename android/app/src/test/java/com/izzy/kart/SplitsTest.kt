package com.izzy.kart

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import com.izzy.kart.TourState.Companion as S

class SplitsTest {
    private val saved = mutableMapOf<String, String>()
    private val store = object : SplitBook.Store {
        override fun get(key: String) = saved[key]
        override fun put(key: String, value: String) { saved[key] = value }
    }
    private val book = SplitBook(store)
    private var course = "Luigi Raceway"
    private val tracker = SplitTracker(book) { course }

    private fun tt(raceState: Int, vararg splits: Int, screen: Int = S.RACE, rules: Int = 0, practice: Boolean = false,
                   mode: Int = S.TIME_TRIALS) = TourState(IntArray(S.SLOT_COUNT).also {
        it[S.SCREEN] = screen; it[S.MODE] = mode; it[S.RACE_STATE] = raceState; it[S.RULES] = rules
        it[S.PRACTICE] = if (practice) 1 else 0
        for (i in 0 until 3) it[S.SPLIT1 + i] = splits.getOrElse(i) { -1 }
    })

    /** One whole run through the tracker: grid, three laps, results. */
    private fun run(vararg splits: Int, rules: Int = 0): List<String?> {
        val seen = mutableListOf<String?>()
        tracker.update(tt(S.RACE_SETUP, rules = rules))
        tracker.update(tt(S.RACE_STAGING, rules = rules))
        tracker.update(tt(S.RACE_IN_PROGRESS, rules = rules))
        for (lap in 1..3) {
            tracker.update(tt(S.RACE_IN_PROGRESS, *splits.copyOf(lap), rules = rules))
            seen += tracker.latest?.text
        }
        tracker.update(tt(5, *splits, screen = S.RESULTS, rules = rules))
        tracker.update(tt(0, screen = S.MODE_MENU))
        return seen
    }

    @Test fun describeSaysAheadOrBehindInWords() {
        assertEquals("-0.42 AHEAD", SplitBook.describe(-42))
        assertEquals("+1.05 BEHIND", SplitBook.describe(105))
        assertEquals("+62.00 BEHIND", SplitBook.describe(6200))
        assertEquals("0.00 EVEN", SplitBook.describe(0))
    }

    @Test fun firstRunHasNothingToCompareThenItIsTheBaseline() {
        assertEquals(listOf(null, null, null), run(3000, 6100, 9000))
        assertArrayEquals(intArrayOf(3000, 6100, 9000), book.best(SplitBook.key(course, 0)))
        // Cumulative game-clock differences at each line.
        assertEquals(listOf("LAP 1  -0.50 AHEAD", "LAP 2  +0.20 BEHIND", "LAP 3  -1.00 AHEAD"),
            run(2950, 6120, 8900))
        assertArrayEquals(intArrayOf(2950, 6120, 8900), book.best(SplitBook.key(course, 0)))
    }

    @Test fun theBaselineStaysFixedWhileARaceBeatsIt() {
        run(3000, 6000, 9000)
        // Even after lap 3 sets a new best, this race's deltas were all against the old one.
        assertEquals(listOf("LAP 1  -1.00 AHEAD", "LAP 2  -2.00 AHEAD", "LAP 3  -3.00 AHEAD"), run(2900, 5800, 8700))
        // The next race compares with the new best.
        assertEquals(listOf("LAP 1  +1.00 BEHIND", "LAP 2  +2.00 BEHIND", "LAP 3  +3.00 BEHIND"), run(3000, 6000, 9000))
        assertArrayEquals(intArrayOf(2900, 5800, 8700), book.best(SplitBook.key(course, 0)))
    }

    @Test fun slowerRunsAndEqualTimesNeverReplaceTheBest() {
        run(3000, 6000, 9000)
        run(2000, 5000, 9100) // faster laps 1-2, slower overall
        run(2500, 5500, 9000) // equal overall
        assertArrayEquals(intArrayOf(3000, 6000, 9000), book.best(SplitBook.key(course, 0)))
    }

    @Test fun abandonedRetriedAndPracticeRunsStoreNothing() {
        // Quit after two laps.
        tracker.update(tt(S.RACE_STAGING))
        tracker.update(tt(S.RACE_IN_PROGRESS, 1000))
        tracker.update(tt(S.RACE_IN_PROGRESS, 1000, 2000))
        tracker.update(tt(0, screen = S.MODE_MENU))
        // Retry after one lap: the grid again, then a full run.
        tracker.update(tt(S.RACE_STAGING))
        tracker.update(tt(S.RACE_IN_PROGRESS, 1000))
        tracker.update(tt(S.RACE_STAGING))
        assertTrue(saved.isEmpty())
        // Practice Drive is a Time Trials race that never counts.
        tracker.update(tt(S.RACE_STAGING, practice = true))
        tracker.update(tt(S.RACE_IN_PROGRESS, 1000, 2000, 3000, practice = true))
        assertTrue(saved.isEmpty())
        // Grand Prix and Quick Race laps are never Time Trial splits.
        tracker.update(tt(S.RACE_STAGING, mode = S.GRAND_PRIX))
        tracker.update(tt(S.RACE_IN_PROGRESS, 1000, 2000, 3000, mode = S.GRAND_PRIX))
        assertTrue(saved.isEmpty())
    }

    @Test fun aRaceJoinedHalfWayIsNeverStored() {
        tracker.update(tt(S.RACE_IN_PROGRESS, 1000, 2000))
        tracker.update(tt(S.RACE_IN_PROGRESS, 1000, 2000, 3000))
        assertTrue(saved.isEmpty())
    }

    @Test fun otherRulesAndOtherCoursesDontCompare() {
        run(3000, 6000, 9000)
        // Classic rules (or a custom class, no walls...): its own book, no delta.
        assertEquals(listOf(null, null, null), run(2000, 4000, 6000, rules = 1))
        assertArrayEquals(intArrayOf(3000, 6000, 9000), book.best(SplitBook.key(course, 0)))
        course = "Koopa Troopa Beach"
        assertEquals(listOf(null, null, null), run(2000, 4000, 6000))
    }

    @Test fun rulesChangedMidRaceStopTheComparisonAndStoreNothing() {
        run(3000, 6000, 9000)
        tracker.update(tt(S.RACE_STAGING))
        tracker.update(tt(S.RACE_IN_PROGRESS, 2900))
        assertEquals("LAP 1  -1.00 AHEAD", tracker.latest?.text)
        tracker.update(tt(S.RACE_IN_PROGRESS, 2900, 5000, rules = 4))
        assertNull(tracker.latest)
        tracker.update(tt(S.RACE_IN_PROGRESS, 2900, 5000, 6000, rules = 4))
        assertArrayEquals(intArrayOf(3000, 6000, 9000), book.best(SplitBook.key(course, 0)))
        assertNull(book.best(SplitBook.key(course, 4)))
    }

    @Test fun malformedOrImpossibleSplitsAreIgnored() {
        saved[SplitBook.key(course, 0)] = "garbage"
        assertNull(book.best(SplitBook.key(course, 0)))
        saved[SplitBook.key(course, 0)] = "3000,2000,9000"
        assertNull(book.best(SplitBook.key(course, 0)))
        assertFalse(book.offer("k", intArrayOf(0, 1, 2)))
        assertFalse(book.offer("k", intArrayOf(1, 2, SplitBook.MAX_TIME + 1)))
        assertFalse(book.offer("k", intArrayOf(1, 2)))
        // A bad stored entry is replaced by a good run.
        assertEquals(listOf(null, null, null), run(3000, 6000, 9000))
        assertArrayEquals(intArrayOf(3000, 6000, 9000), book.best(SplitBook.key(course, 0)))
    }

    @Test fun pauseKeepsTheRunGoing() {
        run(3000, 6000, 9000)
        tracker.update(tt(S.RACE_STAGING))
        tracker.update(tt(S.RACE_IN_PROGRESS, 2900))
        tracker.update(tt(S.RACE_IN_PROGRESS, 2900, screen = S.PAUSED))
        tracker.update(tt(S.RACE_IN_PROGRESS, 2900, 5900))
        assertEquals("LAP 2  -1.00 AHEAD", tracker.latest?.text)
        assertTrue(tracker.latest!!.ahead)
    }
}
