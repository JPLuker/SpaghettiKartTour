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

    private fun gp(phase: Int, cupRace: Int = 1, vararg more: Pair<Int, Int>) = state(TourState.SCREEN to S.RESULTS,
        TourState.MODE to S.GRAND_PRIX, TourState.CUP_RACE to cupRace, TourState.RESULTS_PHASE to phase, *more)

    private fun resultsView(view: View): ResultsView? = when (view) {
        is ResultsView -> view
        is ViewGroup -> (0 until view.childCount).firstNotNullOfOrNull { resultsView(view.getChildAt(it)) }
        else -> null
    }

    @Test fun quickRaceOffersRaceAgainChangeTrackAndBackWithoutCupStandings() {
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val ui = ui()
            fun quick(phase: Int) = gp(phase, 3, TourState.QUICK_RACE to 1, TourState.PLACE to 7)
            // While the game still ranks the field: neither choice yet.
            ui.update(quick(S.RESULTS_FINISHING), false)
            assertTrue(buttons(ui.root).none { it.text in listOf("RACE AGAIN", "CHANGE TRACK") })
            ui.update(quick(S.RESULTS_READY), false)
            val shown = buttons(ui.root)
            val results = resultsView(ui.root)!!
            assertEquals("You finished 7th", results.placementTitle)
            assertTrue(results.cupOrder().isEmpty())
            assertTrue(shown.none { it.text in listOf("Quit Cup", "NEXT RACE", "CONTINUE", "RETRY") })
            // Side by side, inside the screen, not overlapping.
            val again = shown.single { it.text == "RACE AGAIN" }
            val change = shown.single { it.text == "CHANGE TRACK" }
            ui.root.measure(View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(2400, View.MeasureSpec.EXACTLY))
            ui.root.layout(0, 0, 1080, 2400)
            assertTrue(change.view.right <= again.view.left)
            assertTrue(change.view.left >= 0 && again.view.right <= 1080)
            // One tap on either sends one goal; both buttons go at once.
            repeat(3) { again.performClick() }
            change.performClick()
            assertEquals(listOf(S.GOAL_QUICK_RETRY to 0), goals)
            assertTrue(buttons(ui.root).none { it.text in listOf("RACE AGAIN", "CHANGE TRACK") })
            shown.single { it.text == "Back" }.performClick()
            assertEquals(listOf(S.GOAL_QUICK_RETRY to 0, S.GOAL_QUIT to 0), goals)
        }
    }

    @Test fun quickRaceChangeTrackOnce() {
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val ui = ui()
            ui.update(gp(S.RESULTS_READY, 0, TourState.QUICK_RACE to 1, TourState.PLACE to 1), false)
            val change = buttons(ui.root).single { it.text == "CHANGE TRACK" }
            val again = buttons(ui.root).single { it.text == "RACE AGAIN" }
            repeat(3) { change.performClick() }
            again.performClick()
            assertEquals(listOf(S.GOAL_QUICK_COURSE to 0), goals)
            // The game is leaving: nothing offered while it goes.
            ui.update(gp(S.RESULTS_ADVANCING, 0, TourState.QUICK_RACE to 1), false)
            assertTrue(buttons(ui.root).none { it.text in listOf("RACE AGAIN", "CHANGE TRACK") })
            // A Grand Prix cup never offers Change Track.
            goals.clear()
            ui.update(state(TourState.SCREEN to S.RACE, TourState.MODE to S.GRAND_PRIX), false)
            ui.update(gp(S.RESULTS_READY, 1), false)
            assertTrue(buttons(ui.root).none { it.text == "CHANGE TRACK" })
        }
    }

    @Test fun nextRaceOnlyWhenOneTapMovesOn() {
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val ui = ui()
            fun labels() = buttons(ui.root).map { it.text }
            // Placement takes over immediately. The race HUD and the advance
            // action stay hidden while the game prepares the standings.
            ui.update(gp(S.RESULTS_FINISHING, 1, TourState.PLACE to 2), false)
            val hud = (0 until ui.root.childCount).map(ui.root::getChildAt).filterIsInstance<RaceHudView>().single()
            val results = resultsView(ui.root)!!
            assertEquals(View.GONE, hud.visibility)
            assertEquals(View.VISIBLE, results.visibility)
            assertEquals("You finished 2nd", results.placementTitle)
            assertTrue(results.cupOrder().isEmpty())
            assertTrue(labels().toString(), "NEXT RACE" !in labels() && "CONTINUE" !in labels())
            assertEquals(emptyList<Pair<Int, Int>>(), goals)
            // The points count: the results, still no button, nothing sent.
            ui.update(gp(S.RESULTS_COUNTING), false)
            assertEquals(View.VISIBLE, resultsView(ui.root)!!.visibility)
            assertTrue(labels().toString(), "NEXT RACE" !in labels() && "LOADING…" !in labels())
            // Back would end the cup here, so it says so (and asks first, see back()).
            assertTrue(labels().contains("Quit Cup") && !labels().contains("Back"))
            assertEquals(emptyList<Pair<Int, Int>>(), goals)

            // Ready: NEXT RACE, lit, one line. One tap sends one request and the
            // button goes at once, so a second tap can't land.
            ui.update(gp(S.RESULTS_READY), false)
            val next = buttons(ui.root).single { it.text == "NEXT RACE" }
            assertEquals(null, (next.view as AngledButtonView).sub)
            assertEquals(UiKit.Style.PRIMARY, (next.view as AngledButtonView).style)
            repeat(3) { next.performClick() }
            assertEquals(listOf(S.GOAL_NEXT_RACE to 0), goals)
            assertTrue(labels().toString(), "NEXT RACE" !in labels())
            // The game is moving on: no button, no LOADING, nothing more sent.
            ui.update(gp(S.RESULTS_ADVANCING), false)
            Thread.sleep(TourUi.NEXT_REOFFER_MS + 50)
            ui.update(gp(S.RESULTS_ADVANCING), false)
            assertTrue(labels().toString(), "NEXT RACE" !in labels() && "LOADING…" !in labels())
            assertEquals(listOf(S.GOAL_NEXT_RACE to 0), goals)

            // The next race and its results start fresh: nothing sent on its own.
            goals.clear()
            ui.update(state(TourState.SCREEN to S.RACE, TourState.MODE to S.GRAND_PRIX, TourState.CUP_RACE to 2), false)
            ui.update(gp(S.RESULTS_COUNTING, 2), false)
            ui.update(gp(S.RESULTS_READY, 2), false)
            assertEquals(emptyList<Pair<Int, Int>>(), goals)
            buttons(ui.root).single { it.text == "NEXT RACE" }.performClick()
            assertEquals(listOf(S.GOAL_NEXT_RACE to 0), goals)
            // Only if the game were still waiting on the same results well after
            // the tap (it never got there) is the button offered again; nothing
            // is ever sent without a tap.
            ui.update(gp(S.RESULTS_READY, 2), false)
            assertTrue("NEXT RACE" !in labels())
            Thread.sleep(TourUi.NEXT_REOFFER_MS + 50)
            ui.update(gp(S.RESULTS_READY, 2), false)
            assertTrue("NEXT RACE" in labels())
            assertEquals(listOf(S.GOAL_NEXT_RACE to 0), goals)

            // The cup's last race: CONTINUE, again only when ready.
            ui.update(state(TourState.SCREEN to S.RACE, TourState.MODE to S.GRAND_PRIX, TourState.CUP_RACE to 3), false)
            ui.update(gp(S.RESULTS_COUNTING, 3), false)
            assertTrue("CONTINUE" !in labels())
            ui.update(gp(S.RESULTS_READY, 3), false)
            assertTrue(labels().toString(), "CONTINUE" in labels())
        }
    }

    @Test fun lostGrandPrixRaceOffersRetryAndQuitCup() {
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val ui = ui()
            val retryAndQuit = (1 shl S.RESULT_RETRY) or (1 shl S.RESULT_QUIT)
            ui.update(gp(S.RESULTS_LOST, 1, TourState.RESULT_OPTIONS to retryAndQuit, TourState.PLACE to 6), false)
            val labels = buttons(ui.root).map { it.text }
            assertTrue(labels.toString(), labels.containsAll(listOf("RETRY", "QUIT CUP")))
            assertTrue("no Next Race, no second quit: $labels", "NEXT RACE" !in labels && "Quit Cup" !in labels)
            assertEquals(View.VISIBLE, resultsView(ui.root)!!.visibility)
            buttons(ui.root).single { it.text == "RETRY" }.performClick()
            assertEquals(listOf(S.GOAL_RESULT_OPTION to S.RESULT_RETRY), goals)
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
