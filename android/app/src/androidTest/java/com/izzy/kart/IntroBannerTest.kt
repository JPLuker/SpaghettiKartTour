package com.izzy.kart

import android.view.View
import android.view.ViewGroup
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import com.izzy.kart.TourState.Companion as S

/**
 * Grand Prix keeps the game's own course intro (letterbox, cup and course
 * name over the grid and drive-in), so the app's compact banner stays out of
 * its way there. Time Trials and Practice, which have no stock intro, keep it.
 */
@RunWith(AndroidJUnit4::class)
class IntroBannerTest {
    private val host = object : TourUi.Host {
        override fun goal(kind: Int, value: Int, confirm: Boolean) {}
        override fun choosePause(option: Int) {}
        override fun names(kind: Int) = if (kind == 2) arrayOf("luigi raceway", "Mushroom Cup") else emptyArray()
        override fun openSettings() {}
        override fun manualDrift(held: Boolean) {}
        override fun swipeDrift() {}
        override fun safeArea(top: Int, bottom: Int, left: Int, right: Int, width: Int, height: Int, rowY: Float) {}
        override val driftButton = true
        override val driftSwipe = true
    }

    private fun state(vararg slots: Pair<Int, Int>) =
        TourState(IntArray(TourState.SLOT_COUNT).apply { slots.forEach { (k, v) -> this[k] = v } })

    private fun banner(view: View): IntroBannerView? = when (view) {
        is IntroBannerView -> view
        is ViewGroup -> (0 until view.childCount).firstNotNullOfOrNull { banner(view.getChildAt(it)) }
        else -> null
    }

    private fun shownAtRaceStart(vararg mode: Pair<Int, Int>): Boolean {
        var shown = false
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val context = InstrumentationRegistry.getInstrumentation().targetContext
            val ui = TourUi(context, host)
            ui.attach(GestureSurface(context, TourGesture(), { true }, {}, {}))
            ui.root.measure(View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(2400, View.MeasureSpec.EXACTLY))
            ui.root.layout(0, 0, 1080, 2400)
            ui.update(state(TourState.SCREEN to S.RACE, TourState.RACE_STATE to S.RACE_SETUP, *mode), true)
            shown = banner(ui.root)!!.visibility == View.VISIBLE
        }
        return shown
    }

    @Test fun grandPrixLeavesTheStockIntroUncovered() {
        assertEquals("no second banner over the Grand Prix course intro", false,
            shownAtRaceStart(TourState.MODE to S.GRAND_PRIX))
        assertTrue("Time Trials keeps the banner", shownAtRaceStart(TourState.MODE to S.TIME_TRIALS))
        assertTrue("Practice Drive keeps the banner",
            shownAtRaceStart(TourState.MODE to S.TIME_TRIALS, TourState.PRACTICE to 1))
    }
}
