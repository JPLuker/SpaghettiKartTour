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
    private val drifts = mutableListOf<Boolean>()
    private val host = object : TourUi.Host {
        override fun goal(kind: Int, value: Int, confirm: Boolean) {}
        override fun choosePause(option: Int) {}
        override fun names(kind: Int) = arrayOf("Luigi Raceway", "Mushroom Cup")
        override fun openSettings() {}
        override fun manualDrift(held: Boolean) { drifts += held }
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

    @Test fun reverseHasAFixedHomeBottomRightThroughoutTheRace() {
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val dp = InstrumentationRegistry.getInstrumentation().targetContext.resources.displayMetrics.density
            for ((w, h) in listOf(1080 to 2400, 2400 to 1080)) {
                val ui = ui(w, h)
                val spec = { v: Int -> View.MeasureSpec.makeMeasureSpec(v, View.MeasureSpec.EXACTLY) }
                fun relayout() { ui.root.measure(spec(w), spec(h)); ui.root.layout(0, 0, w, h) }
                var first: android.graphics.Rect? = null
                // Grid, racing fast, stopped: always shown, always in the same place.
                for (s in listOf(
                    state(TourState.SCREEN to S.RACE, TourState.RACE_STATE to S.RACE_STAGING),
                    state(TourState.SCREEN to S.RACE, TourState.STARTED to 1, TourState.RACE_STATE to S.RACE_IN_PROGRESS,
                        TourState.LAP to 1, TourState.SPEED to 60),
                    state(TourState.SCREEN to S.RACE, TourState.STARTED to 1, TourState.RACE_STATE to S.RACE_IN_PROGRESS,
                        TourState.LAP to 1, TourState.SPEED to 0))) {
                    ui.update(s, true)
                    relayout()
                    assertTrue(ui.reverseShown)
                    val r = ui.reverseBounds()
                    if (first == null) first = r else assertEquals(first, r)
                }
                val r = first!!
                assertTrue("bottom right", r.right >= w - 40 * dp && r.bottom >= h - 100 * dp)
                // Its own hit area, apart from Drift.
                assertFalse(android.graphics.Rect.intersects(r, ui.driftButtonBounds()))
                // Paused: gone, and a held Reverse is let go.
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

    @Test fun driftAndReverseLetGoOnReleaseAndCancel() {
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            for ((w, h) in listOf(1080 to 2400, 2400 to 1080)) {
                val ui = ui(w, h)
                ui.update(state(TourState.SCREEN to S.RACE, TourState.STARTED to 1, TourState.RACE_STATE to S.RACE_IN_PROGRESS,
                    TourState.LAP to 1), true)
                ui.root.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY))
                ui.root.layout(0, 0, w, h)
                fun touch(rect: android.graphics.Rect, vararg actions: Int) {
                    actions.forEach { a ->
                        val e = android.view.MotionEvent.obtain(0, 10, a, rect.exactCenterX(), rect.exactCenterY(), 0)
                        ui.root.dispatchTouchEvent(e)
                        e.recycle()
                    }
                }
                for (end in listOf(android.view.MotionEvent.ACTION_UP, android.view.MotionEvent.ACTION_CANCEL)) {
                    drifts.clear()
                    touch(ui.driftButtonBounds(), android.view.MotionEvent.ACTION_DOWN, end)
                    assertEquals(listOf(true, false), drifts)
                    reverses.clear()
                    touch(ui.reverseBounds(), android.view.MotionEvent.ACTION_DOWN, end)
                    assertEquals(listOf(true, false), reverses)
                }
            }
        }
    }
}
