package com.izzy.kart

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import com.izzy.kart.TourState.Companion as S

/** The race HUD row, Reverse, and the hidden swipe-drift area. */
@RunWith(AndroidJUnit4::class)
class RaceHudTest {
    private val reverses = mutableListOf<Boolean>()
    private val host = object : TourUi.Host {
        override fun goal(kind: Int, value: Int, confirm: Boolean) {}
        override fun choosePause(option: Int) {}
        override fun names(kind: Int) = arrayOf("Luigi Raceway", "Mushroom Cup")
        override fun openSettings() {}
        override fun manualDrift(held: Boolean) {}
        override fun swipeDrift() {}
        override fun reverse(held: Boolean) { reverses += held }
        override fun safeArea(top: Int, bottom: Int, left: Int, right: Int, width: Int, height: Int, rowY: Float) {}
        override val driftButton = true
        override val driftSwipe = true
    }

    private fun state(vararg slots: Pair<Int, Int>) =
        TourState(IntArray(TourState.SLOT_COUNT).apply { slots.forEach { (k, v) -> this[k] = v } })

    private fun ui(width: Int, height: Int): TourUi {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val ui = TourUi(context, host)
        ui.attach(GestureSurface(context, TourGesture(), { true }, {}, {}))
        ui.root.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY))
        ui.root.layout(0, 0, width, height)
        return ui
    }

    private fun drawsAnything(view: View, width: Int, height: Int): Boolean {
        if (view.width <= 0 || view.height <= 0) return false
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bitmap))
        val pixels = IntArray(view.width * view.height)
        bitmap.getPixels(pixels, 0, view.width, 0, 0, view.width, view.height)
        bitmap.recycle()
        return pixels.any { it != 0 }
    }

    @Test fun reverseShowsWhenStoppedAndStaysWhileHeld() {
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            for ((w, h) in listOf(1080 to 2400, 2400 to 1080)) {
                val ui = ui(w, h)
                val racing = arrayOf(TourState.SCREEN to S.RACE, TourState.STARTED to 1,
                    TourState.RACE_STATE to S.RACE_IN_PROGRESS, TourState.LAP to 1)
                // Before GO: never, even stopped.
                ui.update(state(TourState.SCREEN to S.RACE, TourState.RACE_STATE to S.RACE_STAGING), true)
                Thread.sleep(450)
                ui.update(state(TourState.SCREEN to S.RACE, TourState.RACE_STATE to S.RACE_STAGING), true)
                assertFalse(ui.reverseShown)
                // Driving at speed: hidden.
                ui.update(state(*racing, TourState.SPEED to 60), true)
                assertFalse(ui.reverseShown)
                // Stuck against a wall: appears after a moment.
                ui.update(state(*racing, TourState.SPEED to 0), true)
                Thread.sleep(450)
                ui.update(state(*racing, TourState.SPEED to 0), true)
                assertTrue(ui.reverseShown)
                // Pausing lets go of a held Reverse.
                reverses.clear()
                ui.update(state(TourState.SCREEN to S.PAUSED), false)
                assertFalse(ui.reverseShown)
            }
        }
    }

    @Test fun swipeDriftAreaDrawsNothingInARace() {
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val ui = ui(1080, 2400)
            ui.update(state(TourState.SCREEN to S.RACE, TourState.STARTED to 1, TourState.RACE_STATE to S.RACE_IN_PROGRESS,
                TourState.LAP to 1, TourState.SPEED to 60), true)
            ui.root.measure(View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(2400, View.MeasureSpec.EXACTLY))
            ui.root.layout(0, 0, 1080, 2400)
            val zone = ui.driftZoneBounds()
            assertTrue(zone.width() > 0)               // there, and takes touches...
            val view = (0 until ui.root.childCount).map { ui.root.getChildAt(it) }
                .filterIsInstance<android.widget.FrameLayout>()
                .flatMap { g -> (0 until g.childCount).map { g.getChildAt(it) } }
                .filterIsInstance<DriftZone>().single()
            assertFalse(drawsAnything(view, 1080, 2400)) // ...but invisible
            view.reveal = true                          // Practice Drive shows it
            assertTrue(drawsAnything(view, 1080, 2400))
        }
    }
}
