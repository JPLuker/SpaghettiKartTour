package com.izzy.kart

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import com.izzy.kart.SceneryPass.Action

/**
 * Setup's course-art step: courses only ever started from Game Select (the
 * title's own way in goes to character select), each missing course once, a
 * way out of every wait, failures recorded, and always back to the title.
 */
class SceneryPassTest {
    private fun state(screen: Int, scenery: Boolean = false) = TourState(IntArray(TourState.SLOT_COUNT).also {
        it[TourState.SCREEN] = screen
        it[TourState.SCENERY] = if (scenery) 1 else 0
    })

    @Test fun fromTheTitleViaGameSelectEachMissingCourseThenBackToTheTitle() {
        val have = mutableSetOf(2)
        val pass = SceneryPass(listOf(0, 2, 5)) { it in have }
        assertTrue(pass.start(0))
        assertEquals("only the missing courses", 2, pass.total)

        // On the title: A to Game Select, never a course start from there.
        assertEquals(Action.Press(TourState.A), pass.step(state(TourState.TITLE), 0))
        assertEquals("not asked again at once", Action.None, pass.step(state(TourState.TITLE), 100))
        assertEquals(Action.Start(0), pass.step(state(TourState.MODE_MENU), 2000))
        assertEquals(Action.None, pass.step(state(TourState.RACE, scenery = true), 3000))
        assertEquals("waits on the grid for the picture", Action.None, pass.step(state(TourState.RACE, true), 3100))
        have += 0
        assertEquals("captured: quit the run", Action.Quit, pass.step(state(TourState.RACE, true), 3200))
        assertEquals(Action.None, pass.step(state(TourState.MODE_MENU), 3300))
        assertEquals(0.5f, pass.progress, 0.001f)

        assertEquals(Action.Start(5), pass.step(state(TourState.MODE_MENU), 3400))
        assertEquals(Action.None, pass.step(state(TourState.RACE, true), 4000))
        // Never captured: given up on the grid after COURSE_MS, quit, recorded.
        assertEquals(Action.Quit, pass.step(state(TourState.RACE, true), 4000 + SceneryPass.COURSE_MS + 1))
        val t = 4000 + SceneryPass.COURSE_MS + 100
        // Back at Game Select: B to the title, then it's over, on the title.
        assertEquals(Action.None, pass.step(state(TourState.MODE_MENU), t))
        assertEquals(Action.Press(TourState.B), pass.step(state(TourState.MODE_MENU), t + 10))
        assertTrue(pass.active)
        assertEquals(Action.Finished(listOf(5)), pass.step(state(TourState.TITLE), t + 500))
        assertFalse(pass.active)
        assertEquals(Action.None, pass.step(state(TourState.TITLE), t + 600))
    }

    @Test fun neverStartsACourseFromTheTitleOrCharacterSelect() {
        val pass = SceneryPass(listOf(0)) { false }
        pass.start(0)
        var now = 0L
        for (screen in listOf(TourState.TITLE, TourState.DRIVER, TourState.COURSE_MENU, TourState.OTHER)) {
            repeat(5) {
                now += SceneryPass.RETRY_MS + 1
                val a = pass.step(state(screen), now)
                assertFalse("no start on screen $screen", a is Action.Start)
            }
        }
        // Character select / the cup picker: B, back towards Game Select.
        assertEquals(Action.Press(TourState.B), pass.step(state(TourState.DRIVER), now + SceneryPass.RETRY_MS + 1))
    }

    @Test fun nothingToDoWhenEveryCourseHasAScene() {
        val pass = SceneryPass(SceneryPass.DEFAULT_COURSES) { true }
        assertFalse(pass.start(0))
        assertFalse(pass.active)
    }

    @Test fun aCourseThatNeverStartsIsRecordedAndTheWholePassIsBounded() {
        val pass = SceneryPass(listOf(0, 1)) { false }
        pass.start(0)
        assertEquals(Action.Start(0), pass.step(state(TourState.MODE_MENU), 0))
        // The game stays on Game Select: given up after COURSE_MS, on to the next.
        assertEquals(Action.None, pass.step(state(TourState.MODE_MENU), SceneryPass.COURSE_MS + 1))
        assertEquals(Action.Start(1), pass.step(state(TourState.MODE_MENU), SceneryPass.COURSE_MS + 2))
        // Another race that isn't the pass's (no scenery flag) is never quit.
        assertEquals(Action.None, pass.step(state(TourState.RACE), SceneryPass.COURSE_MS + 3000))
        // Whatever happens, the courses end within TOTAL_MS and it heads home.
        assertEquals(Action.None, pass.step(state(TourState.RACE), SceneryPass.TOTAL_MS + 1))
        assertEquals(SceneryPass.Phase.HOME, pass.phase)
        assertEquals(listOf(0, 1), pass.failed)
        // Stuck somewhere it can't press its way out of: over after HOME_MS anyway.
        val a = pass.step(state(TourState.OTHER), SceneryPass.TOTAL_MS + SceneryPass.HOME_MS + 2)
        assertEquals(Action.Finished(listOf(0, 1)), a)
    }

    @Test fun leavesItsOwnRunOnTheWayHome() {
        val pass = SceneryPass(listOf(0)) { false }
        pass.start(0)
        pass.step(state(TourState.MODE_MENU), 0)
        pass.step(state(TourState.RACE, true), 1000)
        // Out of time while on its own grid: quit it, then home.
        pass.step(state(TourState.RACE, true), SceneryPass.TOTAL_MS + 1)
        assertEquals(Action.Quit, pass.step(state(TourState.RACE, true), SceneryPass.TOTAL_MS + 2))
        assertEquals(Action.Finished(listOf(0)), pass.step(state(TourState.TITLE), SceneryPass.TOTAL_MS + 3000))
    }

    /** Skip for now, mid-run on its own grid: quit, back out of the menus, finish with the rest missing. */
    @Test fun skippingLeavesItsRunAndGoesHome() {
        val captured = mutableSetOf<Int>()
        val pass = SceneryPass(listOf(0, 1, 2)) { it in captured }
        pass.start(0)
        assertEquals(Action.Start(0), pass.step(state(TourState.MODE_MENU), 0))
        pass.step(state(TourState.RACE, true), 1000)
        captured += 0
        pass.step(state(TourState.RACE, true), 1200) // course 0 done: leaving its grid
        pass.step(state(TourState.MODE_MENU), 1400)  // left; course 1 next
        assertEquals(Action.Start(1), pass.step(state(TourState.MODE_MENU), 1500 + SceneryPass.RETRY_MS))
        pass.step(state(TourState.RACE, true), 4000)
        pass.abandon(4100)
        assertTrue("still walking home", pass.active)
        assertEquals(Action.Quit, pass.step(state(TourState.RACE, true), 4200))
        assertEquals(Action.Press(TourState.B), pass.step(state(TourState.COURSE_MENU), 4200 + SceneryPass.RETRY_MS + 1))
        assertEquals(Action.Finished(listOf(1, 2)), pass.step(state(TourState.TITLE), 9000))
        assertFalse(pass.active)
    }

    @Test fun skippingBeforeAnyRunFinishesOnTheTitle() {
        val pass = SceneryPass(listOf(3, 4)) { false }
        pass.start(0)
        pass.abandon(10)
        assertEquals(Action.Finished(listOf(3, 4)), pass.step(state(TourState.TITLE), 20))
    }
}

class ArtPolicyTest {
    @Test fun anUpdateNeverHoldsThePlayerFromTheMenus() {
        assertFalse(ArtPolicy.waitedTooLong(ArtPolicy.WAIT_MS))
        assertTrue("waiting for the menus is bounded", ArtPolicy.waitedTooLong(ArtPolicy.WAIT_MS + 1))
        assertTrue("an update's stills can be skipped", ArtPolicy.skippable(withSetup = false))
        assertFalse("first setup keeps its own flow", ArtPolicy.skippable(withSetup = true))
        assertFalse("an update goes straight on to the menus", ArtPolicy.askAfterFailure(withSetup = false))
        assertTrue("first setup asks Retry / Continue", ArtPolicy.askAfterFailure(withSetup = true))
        // The whole pass is bounded too (SceneryPass.TOTAL_MS + HOME_MS after the wait).
        assertTrue(ArtPolicy.WAIT_MS + SceneryPass.TOTAL_MS + SceneryPass.HOME_MS <= 4 * 60 * 1000L)
    }

    @Test fun anUpdatesArtLeavesNoNotification() {
        assertTrue("art on its own, app away", ArtPolicy.removeNotification(ready = true, hostVisible = false, artOnly = true))
        assertTrue(ArtPolicy.removeNotification(ready = true, hostVisible = true, artOnly = true))
        assertTrue("first setup, game in front", ArtPolicy.removeNotification(ready = true, hostVisible = true, artOnly = false))
        assertFalse("first setup finished with the app away: it says so", ArtPolicy.removeNotification(true, false, false))
        assertFalse("failed extraction keeps its notice", ArtPolicy.removeNotification(ready = false, hostVisible = true, artOnly = false))
    }
}
