package com.izzy.kart

import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import com.izzy.kart.TourState.Companion as S

/** Rocket start: Rev is there for the countdown only, and lets go at GO. */
@RunWith(AndroidJUnit4::class)
class RevButtonTest {
    private val revs = mutableListOf<Boolean>()
    private val host = object : TourUi.Host {
        override fun goal(kind: Int, value: Int, confirm: Boolean) {}
        override fun choosePause(option: Int) {}
        override fun names(kind: Int) = emptyArray<String>()
        override fun openSettings() {}
        override fun manualDrift(held: Boolean) {}
        override fun swipeDrift() {}
        override fun rev(held: Boolean) { revs += held }
        override fun safeArea(top: Int, bottom: Int, left: Int, right: Int, width: Int, height: Int, rowY: Float) {}
        override val driftButton = true
        override val driftSwipe = true
    }

    private fun state(vararg slots: Pair<Int, Int>) =
        TourState(IntArray(TourState.SLOT_COUNT).apply { slots.forEach { (k, v) -> this[k] = v } })

    private fun rev(view: View): AngledButtonView? = when {
        view.visibility != View.VISIBLE -> null
        view is AngledButtonView && view.label == "REV" -> view
        view is ViewGroup -> (0 until view.childCount).firstNotNullOfOrNull { rev(view.getChildAt(it)) }
        else -> null
    }

    private fun touch(view: View, action: Int) {
        val event = MotionEvent.obtain(0, 0, action, view.width / 2f, view.height / 2f, 0)
        view.dispatchTouchEvent(event)
        event.recycle()
    }

    @Test fun revShowsDuringTheCountdownAndLetsGoAtGo() {
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val context = InstrumentationRegistry.getInstrumentation().targetContext
            val ui = TourUi(context, host)
            ui.attach(GestureSurface(context, TourGesture(), { true }, {}, {}))
            ui.root.measure(View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(2400, View.MeasureSpec.EXACTLY))
            ui.root.layout(0, 0, 1080, 2400)

            val countdown = state(TourState.SCREEN to S.RACE, TourState.RACE_STATE to S.RACE_STAGING)
            ui.update(countdown, true)
            val button = rev(ui.root)
            assertNotNull("Rev is offered during the countdown", button)
            button!!.layout(0, 0, 400, 150)
            touch(button, MotionEvent.ACTION_DOWN)
            assertEquals(listOf(true), revs)

            // GO: the accelerator is automatic, Rev goes and lets go of itself.
            ui.update(state(TourState.SCREEN to S.RACE, TourState.RACE_STATE to S.RACE_IN_PROGRESS,
                TourState.STARTED to 1), true)
            assertNull("no Rev once the race is running", rev(ui.root))
            assertEquals(listOf(true, false), revs)

            // Paused before GO, or not driving: no Rev.
            ui.update(state(TourState.SCREEN to S.PAUSED, TourState.RACE_STATE to S.RACE_STAGING), false)
            assertNull(rev(ui.root))
        }
    }
}
