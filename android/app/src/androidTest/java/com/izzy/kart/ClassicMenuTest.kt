package com.izzy.kart

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Rect
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import com.izzy.kart.TourState.Companion as S

/** Touch menus pick targets directly, and the pause screen is a single layer. */
@RunWith(AndroidJUnit4::class)
class ClassicMenuTest {
    private val goals = mutableListOf<Triple<Int, Int, Boolean>>()
    private val pauses = mutableListOf<Int>()
    private val host = object : TourUi.Host {
        override fun goal(kind: Int, value: Int, confirm: Boolean) { goals += Triple(kind, value, confirm) }
        override fun choosePause(option: Int) { pauses += option }
        override fun names(kind: Int) = if (kind == 0) arrayOf("Mushroom Cup", "Flower Cup") else arrayOf("Luigi Raceway")
        override fun openSettings() {}
        override fun manualDrift(held: Boolean) {}
        override fun swipeDrift() {}
        override fun safeArea(top: Int, bottom: Int, left: Int, right: Int, width: Int, height: Int, rowY: Float) {}
        override val driftButton = true
        override val driftSwipe = true
    }

    private fun state(vararg slots: Pair<Int, Int>) = TourState(IntArray(TourState.SLOT_COUNT).apply { slots.forEach { (k, v) -> this[k] = v } })

    private fun tap(view: View, x: Float, y: Float) {
        val now = SystemClock.uptimeMillis()
        listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP).forEach { action ->
            val e = MotionEvent.obtain(now, now, action, x, y, 0)
            view.dispatchTouchEvent(e)
            e.recycle()
        }
    }

    private fun layout(view: ClassicMenuView, width: Int, height: Int) {
        view.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY))
        view.layout(0, 0, width, height)
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bitmap))
        bitmap.recycle()
    }

    @Test fun tappingANonAdjacentDriverSelectsOnlyThatDriverOnce() {
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val context = InstrumentationRegistry.getInstrumentation().targetContext
            for ((width, height) in listOf(1080 to 2400, 2400 to 1080)) {
                goals.clear()
                val view = ClassicMenuView(context, host)
                view.show(state(TourState.SCREEN to S.DRIVER, TourState.STEP to S.DRIVER_GRID,
                    TourState.GRID_CURSOR to 1), emptyArray(), emptyArray(), Rect())
                layout(view, width, height)
                // Draw order: Back, Settings, then the eight drivers (slot 1..8), then OK.
                val wario = view.hitTargets()[2 + 6]
                tap(view, wario.centerX(), wario.centerY())
                assertEquals(listOf(Triple(S.GOAL_DRIVER, 7, false)), goals)
            }
        }
    }

    @Test fun tappingAModeOrCupChoosesItDirectly() {
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val context = InstrumentationRegistry.getInstrumentation().targetContext
            val view = ClassicMenuView(context, host)
            view.show(state(TourState.SCREEN to S.MODE_MENU, TourState.STEP to S.MAIN_PLAYERS,
                TourState.MODE_COUNT to 2, TourState.MODE_ID0 to S.GRAND_PRIX, (TourState.MODE_ID0 + 1) to S.TIME_TRIALS),
                emptyArray(), emptyArray(), Rect())
            layout(view, 1080, 2400)
            // No legacy L Option / R Data entries: Back, the two modes, Practice Drive, then
            // Achievements and Settings in their own labelled row under it.
            assertEquals(6, view.hitTargets().size)
            val practice = view.hitTargets()[3]
            assertTrue("Practice Drive sits under Time Trials", practice.top > view.hitTargets()[2].top)
            val achievements = view.hitTargets()[4]
            val settings = view.hitTargets()[5]
            assertTrue("Achievements and Settings sit under Practice Drive",
                achievements.top > practice.bottom && settings.top > practice.bottom)
            assertEquals("one row", achievements.top, settings.top, 1f)
            assertTrue(achievements.right < settings.left)
            tap(view, practice.centerX(), practice.centerY())
            assertEquals(listOf(Triple(S.GOAL_PRACTICE, 0, false)), goals)
            goals.clear()
            layout(view, 1080, 2400)
            val timeTrials = view.hitTargets()[2] // Back, Grand Prix, Time Trials
            tap(view, timeTrials.centerX(), timeTrials.centerY())
            assertEquals(emptyList<Triple<Int, Int, Boolean>>(), goals) // shows Begin / Records first
            layout(view, 1080, 2400)
            assertEquals(4, view.hitTargets().size)                     // Back, Settings, Begin, Records
            val begin = view.hitTargets()[2]
            tap(view, begin.centerX(), begin.centerY())
            // One direct action: Time Trials, Begin -> straight to driver select.
            assertEquals(listOf(Triple(S.GOAL_START, S.TIME_TRIALS * 16 + 0, false)), goals)
            // Until the game moves on, the class page stays (no flash of the mode list).
            layout(view, 1080, 2400)
            assertEquals(4, view.hitTargets().size)
            view.show(state(TourState.SCREEN to S.DRIVER), emptyArray(), emptyArray(), Rect())

            goals.clear()
            view.show(state(TourState.SCREEN to S.MODE_MENU, TourState.STEP to S.MAIN_PLAYERS,
                TourState.MODE_COUNT to 2, TourState.MODE_ID0 to S.GRAND_PRIX, (TourState.MODE_ID0 + 1) to S.TIME_TRIALS),
                emptyArray(), emptyArray(), Rect())
            layout(view, 2400, 1080)
            val gp = view.hitTargets()[1]
            assertTrue("landscape controls sit on the left", gp.centerX() < 2400 / 2)
            tap(view, gp.centerX(), gp.centerY())
            layout(view, 2400, 1080)
            val cc150 = view.hitTargets()[2 + 2]                        // 50cc, 100cc, 150cc
            tap(view, cc150.centerX(), cc150.centerY())
            assertEquals(listOf(Triple(S.GOAL_START, S.GRAND_PRIX * 16 + 2, false)), goals)

            goals.clear()
            view.show(state(TourState.SCREEN to S.COURSE_MENU, TourState.STEP to S.COURSE_CUP, TourState.MODE to S.GRAND_PRIX,
                TourState.CUP_COUNT to 2), arrayOf("Mushroom Cup", "Flower Cup"), arrayOf("Luigi Raceway"), Rect())
            layout(view, 1080, 2400)
            val flower = view.hitTargets()[3] // Back, Settings, Mushroom, Flower, Start
            tap(view, flower.centerX(), flower.centerY())
            assertEquals(listOf(Triple(S.GOAL_CUP, 1, false)), goals)
            goals.clear()
            val start = view.hitTargets().last()
            tap(view, start.centerX(), start.centerY())
            assertEquals(listOf(Triple(S.GOAL_COURSE_START, 0 * 16 + 0, false)), goals)
        }
    }

    /** Step 2 menus: GO names only the driver (no weight class); Start Cup has no second line. */
    @Test fun driverAndCupButtonsCarryNoWeightOrSubtitle() {
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val context = InstrumentationRegistry.getInstrumentation().targetContext
            for ((width, height) in listOf(1080 to 2400, 2400 to 1080)) {
                val view = ClassicMenuView(context, host)
                for (driver in 1..8) {
                    view.show(state(TourState.SCREEN to S.DRIVER, TourState.STEP to S.DRIVER_GRID,
                        TourState.GRID_CURSOR to driver), emptyArray(), emptyArray(), Rect())
                    layout(view, width, height)
                    val go = view.drawnButtons.single { it.first == "GO" }
                    assertEquals("GO has no subtitle", null, go.second)
                    val words = view.drawnButtons.joinToString(" ") { "${it.first} ${it.second}" }.lowercase()
                    assertTrue("no weight class: $words", listOf("weight", "light", "medium", "middle", "heavy").none { it in words })
                }
                view.show(state(TourState.SCREEN to S.COURSE_MENU, TourState.STEP to S.COURSE_CUP, TourState.MODE to S.GRAND_PRIX,
                    TourState.CUP_COUNT to 4), arrayOf("Mushroom Cup", "Flower Cup", "Star Cup", "Special Cup"),
                    arrayOf("Luigi Raceway", "Moo Moo Farm", "Koopa Troopa Beach", "Kalimari Desert"), Rect())
                layout(view, width, height)
                val start = view.drawnButtons.single { it.first == "START CUP" }
                assertEquals("Start Cup has no subtitle", null, start.second)
            }
        }
    }

    @Test fun grandPrixPreviewCyclesThroughTheSelectedCupInRaceOrder() {
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val context = InstrumentationRegistry.getInstrumentation().targetContext
            val cups = arrayOf("Mushroom Cup", "Flower Cup")
            val flower = arrayOf("Toad's Turnpike", "Frappe Snowland", "Choco Mountain", "Mario Raceway")
            val mushroom = arrayOf("Luigi Raceway", "Moo Moo Farm", "Koopa Troopa Beach", "Kalimari Desert")
            for ((w, h) in listOf(540 to 1200, 1200 to 540)) {
                var time = 1000L
                val view = ClassicMenuView(context, host) { time }
                fun show(cup: Int, names: Array<String>) {
                    view.show(state(TourState.SCREEN to S.COURSE_MENU,
                        TourState.MODE to S.GRAND_PRIX, TourState.CUP_COUNT to 2,
                        TourState.CUP to cup, TourState.COURSE_COUNT to 4), cups, names, Rect())
                    layout(view, w, h)
                }
                (mushroom.toList() + mushroom.first()).forEach { course ->
                    show(0, mushroom)
                    assertEquals(course, view.shownCourse)
                    time += CourseBackdrop.HOLD_MS
                }
                show(1, flower)
                assertEquals(flower.first(), view.shownCourse)
                time += CourseBackdrop.HOLD_MS
                show(1, flower)
                assertEquals(flower[1], view.shownCourse)
            }
        }
    }

    @Test fun driverGoStartsTheCourseScreenDirectly() {
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val context = InstrumentationRegistry.getInstrumentation().targetContext
            for ((width, height) in listOf(1080 to 2400, 2400 to 1080)) {
                goals.clear()
                val view = ClassicMenuView(context, host)
                view.show(state(TourState.SCREEN to S.DRIVER, TourState.STEP to S.DRIVER_GRID,
                    TourState.GRID_CURSOR to 5), emptyArray(), emptyArray(), Rect())
                layout(view, width, height)
                val go = view.hitTargets().last()
                tap(view, go.centerX(), go.centerY())
                assertEquals(listOf(Triple(S.GOAL_DRIVER_START, 5, false)), goals)
            }
        }
    }

    @Test fun pauseIsOneLayerWithDirectOptions() {
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val context = InstrumentationRegistry.getInstrumentation().targetContext
            val ui = TourUi(context, host)
            ui.attach(GestureSurface(context, TourGesture(), { false }, {}, {}))
            ui.root.measure(View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(2400, View.MeasureSpec.EXACTLY))
            ui.root.layout(0, 0, 1080, 2400)
            ui.update(state(TourState.SCREEN to S.PAUSED, TourState.MODE to S.GRAND_PRIX), driving = false)
            // Only the game-art pause screen is showing: no sheet, no race controls, no steering layer.
            val shown = (0 until ui.root.childCount).map { ui.root.getChildAt(it) }.filter { it.visibility == View.VISIBLE }
            assertEquals(1, shown.size)
            val pause = shown.single() as ClassicMenuView
            layout(pause, 1080, 2400)
            // Grand Prix: CONTINUE GAME, QUIT, SETTINGS.
            assertEquals(3, pause.hitTargets().size)
            val resume = pause.hitTargets()[0]
            tap(pause, resume.centerX(), resume.centerY())
            assertEquals(listOf(0), pauses)
        }
    }

    @Test fun titleStartsOnlyFromPlay() {
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val context = InstrumentationRegistry.getInstrumentation().targetContext
            for ((width, height) in listOf(1080 to 2400, 2400 to 1080)) {
                goals.clear()
                val view = ClassicMenuView(context, host)
                view.show(state(TourState.SCREEN to S.TITLE), emptyArray(), emptyArray(), Rect())
                layout(view, width, height)
                // Play, Settings and Achievements, nothing that covers the screen.
                val targets = view.hitTargets()
                assertEquals(3, targets.size)
                targets.forEach { assert(it.width() < width * 0.7f && it.height() < height * 0.5f) }
                tap(view, width * 0.5f, height * 0.04f)
                assertEquals(emptyList<Triple<Int, Int, Boolean>>(), goals)
                val play = targets[0]
                tap(view, play.centerX(), play.centerY())
                assertEquals(listOf(Triple(S.GOAL_PRESS, S.A, false)), goals)
            }
        }
    }
}
