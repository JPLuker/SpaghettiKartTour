package com.izzy.kart

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.MotionEvent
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
    private val reverseRequests = mutableListOf<Boolean>()
    private val drifts = mutableListOf<Boolean>()
    private val host = object : TourUi.Host {
        override fun goal(kind: Int, value: Int, confirm: Boolean) {}
        override fun choosePause(option: Int) {}
        override fun names(kind: Int) = arrayOf("Luigi Raceway", "Mushroom Cup")
        override fun openSettings() {}
        override fun manualDrift(held: Boolean) { drifts += held }
        override fun swipeDrift() {}
        override fun pedal(held: Boolean, wantsReverse: Boolean) {
            reverses += held
            reverseRequests += wantsReverse
        }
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
                    assertEquals("BRAKE", ui.reverseCaption)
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

    @Test fun theSecondQuickTapRequestsReverseButPauseAndSlowTapsDoNot() {
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val ui = ui(1080, 2400)
            val racing = state(TourState.SCREEN to S.RACE, TourState.STARTED to 1,
                TourState.RACE_STATE to S.RACE_IN_PROGRESS, TourState.SPEED to 0)
            ui.update(racing, true)
            ui.root.measure(View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(2400, View.MeasureSpec.EXACTLY))
            ui.root.layout(0, 0, 1080, 2400)
            val r = ui.reverseBounds()
            fun event(downAt: Long, time: Long, action: Int) {
                val e = MotionEvent.obtain(downAt, time, action, r.exactCenterX(), r.exactCenterY(), 0)
                ui.root.dispatchTouchEvent(e)
                e.recycle()
            }
            fun tap(at: Long) {
                event(at, at, MotionEvent.ACTION_DOWN)
                event(at, at + 50, MotionEvent.ACTION_UP)
            }
            reverseRequests.clear()
            event(100, 100, MotionEvent.ACTION_DOWN)
            assertTrue(reverses.last()) // first press starts the pedal immediately
            assertEquals(listOf(false), reverseRequests)
            event(100, 150, MotionEvent.ACTION_UP)
            assertEquals(listOf(false, false), reverseRequests)
            event(220, 220, MotionEvent.ACTION_DOWN)
            assertTrue(reverseRequests.last())
            assertEquals("BRAKE", ui.reverseCaption)
            ui.update(state(TourState.SCREEN to S.RACE, TourState.STARTED to 1,
                TourState.RACE_STATE to S.RACE_IN_PROGRESS, TourState.BACKING_UP to 1), true)
            assertEquals("REVERSE", ui.reverseCaption)
            event(220, 250, MotionEvent.ACTION_UP)
            assertFalse(reverseRequests.last())
            tap(500); tap(1000)
            assertEquals(1, reverseRequests.count { it })
            ui.releaseHeld()
            tap(1100)
            assertEquals(1, reverseRequests.count { it })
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
            val children = (0 until ui.root.childCount).map { ui.root.getChildAt(it) }
            val view = (children + children.filterIsInstance<android.widget.FrameLayout>()
                .flatMap { g -> (0 until g.childCount).map { g.getChildAt(it) } })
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

    /**
     * Pixel report: steer with one finger, hold Drift with another, lift only
     * the Drift finger: the drift must end then, not when the last finger
     * lifts, and the steering finger must keep steering. Both press orders,
     * both lift orders, both orientations, through the real view dispatch.
     */
    @Test fun driftEndsWithItsOwnFingerWhileSteeringContinues() {
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            for ((w, h) in listOf(1080 to 2400, 2400 to 1080)) {
                for (driftFirst in listOf(false, true)) {
                    for (driftLiftsFirst in listOf(true, false)) {
                        val context = InstrumentationRegistry.getInstrumentation().targetContext
                        val gesture = TourGesture()
                        val ui = TourUi(context, host)
                        ui.attach(GestureSurface(context, gesture, { true }, {}, {}))
                        ui.update(state(TourState.SCREEN to S.RACE, TourState.STARTED to 1,
                            TourState.RACE_STATE to S.RACE_IN_PROGRESS, TourState.LAP to 1), true)
                        ui.root.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
                            View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY))
                        ui.root.layout(0, 0, w, h)
                        val drift = ui.driftButtonBounds()
                        val dx = drift.exactCenterX()
                        val dy = drift.exactCenterY()
                        val sx = w * 0.25f
                        val sy = h * 0.6f
                        val DRIFT = 0
                        val STEER = 1
                        val down = mutableMapOf<Int, Pair<Float, Float>>()
                        var time = 0L
                        fun send(action: Int, index: Int) {
                            val ids = down.keys.sorted()
                            val props = ids.map { id -> MotionEvent.PointerProperties().apply { this.id = id; toolType = MotionEvent.TOOL_TYPE_FINGER } }
                            val coords = ids.map { id -> MotionEvent.PointerCoords().apply { x = down[id]!!.first; y = down[id]!!.second; pressure = 1f; size = 1f } }
                            val masked = if (ids.size > 1 && action != MotionEvent.ACTION_MOVE)
                                (if (action == MotionEvent.ACTION_DOWN) MotionEvent.ACTION_POINTER_DOWN else MotionEvent.ACTION_POINTER_UP) or
                                    (index shl MotionEvent.ACTION_POINTER_INDEX_SHIFT)
                            else action
                            val e = MotionEvent.obtain(0, time, masked, ids.size, props.toTypedArray(), coords.toTypedArray(),
                                0, 0, 1f, 1f, 0, 0, android.view.InputDevice.SOURCE_TOUCHSCREEN, 0)
                            ui.root.dispatchTouchEvent(e)
                            e.recycle()
                            time += 16
                        }
                        fun press(id: Int, x: Float, y: Float) {
                            down[id] = x to y
                            send(MotionEvent.ACTION_DOWN, down.keys.sorted().indexOf(id))
                        }
                        fun lift(id: Int) {
                            send(MotionEvent.ACTION_UP, down.keys.sorted().indexOf(id))
                            down.remove(id)
                        }
                        fun steerTo(x: Float) { down[STEER] = x to sy; send(MotionEvent.ACTION_MOVE, 0) }

                        drifts.clear()
                        if (driftFirst) { press(DRIFT, dx, dy); press(STEER, sx, sy) } else { press(STEER, sx, sy); press(DRIFT, dx, dy) }
                        val case = "${w}x$h driftFirst=$driftFirst driftLiftsFirst=$driftLiftsFirst"
                        assertTrue("$case: steering finger reaches the steering surface", gesture.isSteering(STEER))
                        assertEquals(case, listOf(true), drifts)
                        if (driftLiftsFirst) {
                            lift(DRIFT)
                            assertEquals("$case: drift ends on its own finger", listOf(true, false), drifts)
                            steerTo(sx - w * 0.15f)
                            assertTrue("$case: still steering after Drift lifts", gesture.steer != 0)
                            assertEquals("$case: steering alone never holds drift", listOf(true, false), drifts)
                            lift(STEER)
                        } else {
                            lift(STEER)
                            assertEquals("$case: lifting the steering finger leaves Drift held", listOf(true), drifts)
                            lift(DRIFT)
                            assertEquals(case, listOf(true, false), drifts)
                        }
                    }
                }
            }
        }
    }
}
