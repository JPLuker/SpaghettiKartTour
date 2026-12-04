package com.izzy.kart

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import com.izzy.kart.SceneryPass.Action

/** The first-run course-art pass: each missing course once, a way out of every wait, and Skip. */
class SceneryPassTest {
    private fun state(screen: Int, scenery: Boolean = false) = TourState(IntArray(TourState.SLOT_COUNT).also {
        it[TourState.SCREEN] = screen
        it[TourState.SCENERY] = if (scenery) 1 else 0
    })

    @Test fun capturesEachMissingCourseOnceThenFinishes() {
        val have = mutableSetOf(2)
        val pass = SceneryPass(listOf(0, 2, 5)) { it in have }
        assertTrue(pass.start(0))
        assertEquals("only the missing courses", 2, pass.total)

        assertEquals(Action.Start(0), pass.step(state(TourState.TITLE), 0))
        assertEquals("not asked again at once", Action.None, pass.step(state(TourState.TITLE), 100))
        assertEquals(Action.None, pass.step(state(TourState.RACE, scenery = true), 2000))
        assertEquals("waits on the grid for the picture", Action.None, pass.step(state(TourState.RACE, true), 2100))
        have += 0
        assertEquals("captured: quit the run", Action.Quit, pass.step(state(TourState.RACE, true), 2200))
        assertEquals(Action.None, pass.step(state(TourState.MODE_MENU), 2300))
        assertEquals(0.5f, pass.progress, 0.001f)

        assertEquals(Action.Start(5), pass.step(state(TourState.MODE_MENU), 2400))
        assertEquals(Action.None, pass.step(state(TourState.RACE, true), 3000))
        // Never captured: given up on the grid after COURSE_MS, and quit.
        assertEquals(Action.Quit, pass.step(state(TourState.RACE, true), 3000 + SceneryPass.COURSE_MS + 1))
        assertEquals(Action.Finished, pass.step(state(TourState.MODE_MENU), 3000 + SceneryPass.COURSE_MS + 100))
        assertFalse(pass.active)
        assertEquals(Action.None, pass.step(state(TourState.MODE_MENU), 3000 + SceneryPass.COURSE_MS + 200))
    }

    @Test fun nothingToDoWhenEveryCourseHasAScene() {
        val pass = SceneryPass(SceneryPass.DEFAULT_COURSES) { true }
        assertFalse(pass.start(0))
        assertFalse(pass.active)
    }

    @Test fun skipLeavesTheRunAndStops() {
        val pass = SceneryPass(listOf(0, 1)) { false }
        pass.start(0)
        pass.step(state(TourState.TITLE), 0)
        pass.step(state(TourState.RACE, true), 1000)
        pass.skip()
        assertEquals(Action.Quit, pass.step(state(TourState.RACE, true), 3000))
        assertEquals(Action.None, pass.step(state(TourState.RACE, true), 3100))
        assertEquals(Action.Finished, pass.step(state(TourState.MODE_MENU), 3500))
        assertFalse(pass.active)
    }

    @Test fun aCourseThatNeverStartsIsSkippedAndTheWholePassIsBounded() {
        val pass = SceneryPass(listOf(0, 1)) { false }
        pass.start(0)
        assertEquals(Action.Start(0), pass.step(state(TourState.TITLE), 0))
        // The game stays on the title: given up after COURSE_MS, on to the next.
        assertEquals(Action.None, pass.step(state(TourState.TITLE), SceneryPass.COURSE_MS + 1))
        assertEquals(Action.Start(1), pass.step(state(TourState.TITLE), SceneryPass.COURSE_MS + 2))
        // Another race that isn't the pass's (no scenery flag) is never quit.
        assertEquals(Action.None, pass.step(state(TourState.RACE), SceneryPass.COURSE_MS + 3000))
        // Whatever happens, it ends within TOTAL_MS.
        assertEquals(Action.Finished, pass.step(state(TourState.TITLE), SceneryPass.TOTAL_MS + 1))
    }
}
