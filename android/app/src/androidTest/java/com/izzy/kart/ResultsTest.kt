package com.izzy.kart

import android.view.View
import android.view.ViewGroup
import android.widget.Button
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import com.izzy.kart.TourState.Companion as S

/** Results always offer a way on, and Back is never dead. */
@RunWith(AndroidJUnit4::class)
class ResultsTest {
    private val goals = mutableListOf<Pair<Int, Int>>()
    private val host = object : TourUi.Host {
        override fun goal(kind: Int, value: Int, confirm: Boolean) { goals += kind to value }
        override fun choosePause(option: Int) {}
        override fun names(kind: Int) = emptyArray<String>()
        override fun openSettings() {}
        override fun manualDrift(held: Boolean) {}
        override fun swipeDrift() {}
        override fun safeArea(top: Int, bottom: Int, left: Int, right: Int, width: Int, height: Int, rowY: Float) {}
        override val driftButton = true
        override val driftSwipe = true
    }

    private fun state(vararg slots: Pair<Int, Int>) =
        TourState(IntArray(TourState.SLOT_COUNT).apply { slots.forEach { (k, v) -> this[k] = v } })

    // Labels of the buttons whose whole chain up to the root is visible.
    private class Shown(val text: String, val view: View) { fun performClick() = view.performClick() }
    private fun buttons(view: View): List<Shown> = when {
        view.visibility != View.VISIBLE -> emptyList()
        view is AngledButtonView -> listOf(Shown(view.label, view))
        view is Button -> listOf(Shown(view.text.toString(), view))
        view is ViewGroup -> (0 until view.childCount).flatMap { buttons(view.getChildAt(it)) }
        else -> emptyList()
    }

    private fun ui(): TourUi {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val ui = TourUi(context, host)
        ui.attach(GestureSurface(context, TourGesture(), { false }, {}, {}))
        ui.root.measure(View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(2400, View.MeasureSpec.EXACTLY))
        ui.root.layout(0, 0, 1080, 2400)
        return ui
    }

    @Test fun grandPrixResultsOfferNextRaceThenContinue() {
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val ui = ui()
            ui.update(state(TourState.SCREEN to S.RESULTS, TourState.MODE to S.GRAND_PRIX, TourState.CUP_RACE to 1), false)
            val next = buttons(ui.root).single { it.text == "NEXT RACE" }
            // A tap sends the request at once and says so on the button itself.
            repeat(4) { next.performClick() }
            assertEquals(listOf(S.GOAL_NEXT_RACE to 0), goals)
            ui.update(state(TourState.SCREEN to S.RESULTS, TourState.MODE to S.GRAND_PRIX, TourState.CUP_RACE to 1), false)
            assertTrue(buttons(ui.root).any { it.text == "LOADING…" })
            // Back would end the cup here, so it says so (and asks first, see back()).
            assertTrue(buttons(ui.root).any { it.text == "Quit Cup" })
            assertTrue(buttons(ui.root).none { it.text == "Back" })
            // While the results stay up the request is repeated (never more than
            // every 500 ms), so one lost in the bridge can't strand the tap. The
            // game advances once however often it's asked (tour_next_race_engine_test).
            Thread.sleep(TourUi.NEXT_RESEND_MS + 50)
            ui.update(state(TourState.SCREEN to S.RESULTS, TourState.MODE to S.GRAND_PRIX, TourState.CUP_RACE to 1), false)
            ui.update(state(TourState.SCREEN to S.RESULTS, TourState.MODE to S.GRAND_PRIX, TourState.CUP_RACE to 1), false)
            assertEquals(listOf(S.GOAL_NEXT_RACE to 0, S.GOAL_NEXT_RACE to 0), goals)

            // The next race: nothing more is sent, and its results start fresh.
            goals.clear()
            ui.update(state(TourState.SCREEN to S.RACE, TourState.MODE to S.GRAND_PRIX, TourState.CUP_RACE to 2), false)
            Thread.sleep(TourUi.NEXT_RESEND_MS + 50)
            ui.update(state(TourState.SCREEN to S.RACE, TourState.MODE to S.GRAND_PRIX, TourState.CUP_RACE to 2), false)
            assertEquals(emptyList<Pair<Int, Int>>(), goals)
            ui.update(state(TourState.SCREEN to S.RESULTS, TourState.MODE to S.GRAND_PRIX, TourState.CUP_RACE to 2), false)
            assertEquals(emptyList<Pair<Int, Int>>(), goals)
            repeat(2) { buttons(ui.root).single { it.text == "NEXT RACE" }.performClick() }
            assertEquals(listOf(S.GOAL_NEXT_RACE to 0), goals)

            ui.update(state(TourState.SCREEN to S.RACE, TourState.MODE to S.GRAND_PRIX, TourState.CUP_RACE to 3), false)
            ui.update(state(TourState.SCREEN to S.RESULTS, TourState.MODE to S.GRAND_PRIX, TourState.CUP_RACE to 3), false)
            assertTrue(buttons(ui.root).any { it.text == "CONTINUE" })
        }
    }

    @Test fun startupHoldsTheBrandedScreenThenBackWorksAsUsual() {
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val ui = ui()
            // Before the game reports a screen (empty snapshot = OTHER): no lone
            // Back on black, only the intro screen, which takes no taps yet.
            ui.update(TourState(IntArray(0)), false)
            assertTrue(buttons(ui.root).isEmpty())
            ui.update(state(TourState.SCREEN to S.INTRO), false)
            assertTrue(buttons(ui.root).isEmpty())
            // Once the title has been reached, a stock screen gets its normal Back.
            ui.update(state(TourState.SCREEN to S.TITLE), false)
            ui.update(state(TourState.SCREEN to S.OTHER), false)
            assertTrue(buttons(ui.root).any { it.text == "Back" })
            // Time Trials results keep plain Back (their own Quit is in the menu).
            ui.update(state(TourState.SCREEN to S.RESULTS, TourState.MODE to S.TIME_TRIALS), false)
            assertTrue(buttons(ui.root).any { it.text == "Back" })
        }
    }

    @Test fun timeTrialsEndMenuIsDirectTapsAndBackQuits() {
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val ui = ui()
            // Retry, Change course, Change driver, Quit, Save ghost (no replay).
            val mask = 0b101111
            ui.update(state(TourState.SCREEN to S.RESULTS, TourState.MODE to S.TIME_TRIALS,
                TourState.RESULT_OPTIONS to mask, TourState.RESULT_CURSOR to 0), false)
            val labels = buttons(ui.root).map { it.text }
            assertTrue(labels.toString(), labels.containsAll(listOf("RETRY", "CHANGE COURSE", "CHANGE DRIVER", "QUIT", "SAVE GHOST")))
            assertTrue("REPLAY" !in labels && "NEXT RACE" !in labels)
            buttons(ui.root).single { it.text == "CHANGE DRIVER" }.performClick()
            assertEquals(listOf(S.GOAL_RESULT_OPTION to 2), goals)
            goals.clear()
            ui.back()
            assertEquals(listOf(S.GOAL_RESULT_OPTION to S.RESULT_QUIT), goals)
        }
    }
}
