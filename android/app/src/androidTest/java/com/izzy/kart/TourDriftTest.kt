package com.izzy.kart

import android.graphics.Rect
import android.view.MotionEvent
import android.view.View
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import com.izzy.kart.TourState.Companion as S

/**
 * Tour-style drift through the real views: the road swipe drifts, the Steer
 * control turns on its own finger, neither Drift control shows, and the
 * default (Classic) layout is untouched. Also the Time Trial split badge.
 */
@RunWith(AndroidJUnit4::class)
class TourDriftTest {
    private var steerChanges = 0
    private var swipes = 0
    private var tour = true
    private var tourSteeringLayout = false
    private var tiltLayout = false
    private val driftHolds = mutableListOf<Boolean>()

    private val host = object : TourUi.Host {
        override fun goal(kind: Int, value: Int, confirm: Boolean) {}
        override fun choosePause(option: Int) {}
        override fun names(kind: Int) = arrayOf("Test Raceway", "Test Cup")
        override fun openSettings() {}
        override fun manualDrift(held: Boolean) { driftHolds.add(held) }
        override fun swipeDrift() { swipes++ }
        override fun safeArea(top: Int, bottom: Int, left: Int, right: Int, width: Int, height: Int, rowY: Float) {}
        override val driftButton = true
        override val driftSwipe = true
        override val tourDrift get() = tour
        override val tourSteering get() = tourSteeringLayout
        override val tiltSelected get() = tiltLayout
        override fun steerChanged() { steerChanges++ }
    }

    private fun event(time: Long, action: Int, vararg pointers: Triple<Int, Float, Float>): MotionEvent {
        val props = pointers.map { p -> MotionEvent.PointerProperties().apply { id = p.first; toolType = MotionEvent.TOOL_TYPE_FINGER } }
        val coords = pointers.map { p -> MotionEvent.PointerCoords().apply { x = p.second; y = p.third; pressure = 1f; size = 1f } }
        return MotionEvent.obtain(0, time, action, pointers.size, props.toTypedArray(), coords.toTypedArray(),
            0, 0, 1f, 1f, 0, 0, 0, 0)
    }

    private fun send(root: View, e: MotionEvent) { try { root.dispatchTouchEvent(e) } finally { e.recycle() } }

    private fun race(vararg more: Pair<Int, Int>) = TourState(IntArray(S.SLOT_COUNT).apply {
        this[S.SCREEN] = S.RACE; this[S.STARTED] = 1; this[S.RACE_STATE] = S.RACE_IN_PROGRESS
        more.forEach { (k, v) -> this[k] = v }
    })

    private fun layout(ui: TourUi, width: Int, height: Int) {
        ui.root.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY))
        ui.root.layout(0, 0, width, height)
    }

    @Test fun tourDriftLayoutAndGesturesInBothOrientations() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        instrumentation.runOnMainSync {
            val context = instrumentation.targetContext
            for ((width, height) in listOf(1080 to 2400, 2400 to 1080)) {
                tour = true
                steerChanges = 0
                swipes = 0
                val gesture = TourGesture().apply { tourDrift = true }
                val ui = TourUi(context, host)
                ui.attach(GestureSurface(context, gesture, { true }, {}, {}))
                layout(ui, width, height)
                ui.update(race(), true)
                layout(ui, width, height)
                val where = "${width}x$height"

                // Steer is a large, centered target, clear of the right column; no Drift controls.
                assertTrue(where, ui.steerPadShown)
                assertFalse(where, ui.driftButtonShown)
                assertFalse(where, ui.driftZoneShown)
                val pad = ui.steerPadBounds()
                assertTrue("$where pad $pad", pad.left >= 0 && pad.right <= width && pad.bottom <= height)
                assertTrue("$where pad too far into the corner: $pad", pad.exactCenterX() >= width * 0.38f)
                assertTrue("$where pad too short: $pad", pad.height() >= 64 * context.resources.displayMetrics.density)
                for (other in listOf(ui.reverseBounds(), ui.itemBoxBounds())) {
                    assertFalse("$where pad $pad overlaps $other", Rect.intersects(pad, other))
                }

                // The Steer control turns on its own finger, and never drifts.
                val px = pad.exactCenterX()
                val py = pad.exactCenterY()
                val reach = minOf(width, height) * 0.25f
                send(ui.root, event(0, MotionEvent.ACTION_DOWN, Triple(0, px, py)))
                send(ui.root, event(16, MotionEvent.ACTION_MOVE, Triple(0, px - reach, py)))
                assertEquals(where, -80, gesture.steer)
                assertFalse(gesture.drifting)
                assertTrue(steerChanges >= 2)

                // A second finger swipes right on the road: a right drift while it holds.
                val rx = width * 0.5f
                val ry = height * 0.4f
                send(ui.root, event(32, MotionEvent.ACTION_POINTER_DOWN or (1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT),
                    Triple(0, px - reach, py), Triple(1, rx, ry)))
                send(ui.root, event(48, MotionEvent.ACTION_MOVE, Triple(0, px - reach, py), Triple(1, rx + reach * 0.4f, ry)))
                assertTrue(where, gesture.drifting)
                assertTrue(where, gesture.steer > 0)
                // Lifting the drift finger ends the drift; steering is the Steer control's again.
                send(ui.root, event(64, MotionEvent.ACTION_POINTER_UP or (1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT),
                    Triple(0, px - reach, py), Triple(1, rx + reach * 0.4f, ry)))
                assertFalse(where, gesture.drifting)
                assertEquals(where, -80, gesture.steer)
                send(ui.root, event(80, MotionEvent.ACTION_UP, Triple(0, px - reach, py)))
                assertEquals(where, 0, gesture.steer)

                // A vertical flick on the road does nothing.
                send(ui.root, event(100, MotionEvent.ACTION_DOWN, Triple(0, rx, ry)))
                send(ui.root, event(116, MotionEvent.ACTION_MOVE, Triple(0, rx + 10, ry - reach)))
                send(ui.root, event(132, MotionEvent.ACTION_UP, Triple(0, rx + 10, ry - reach)))
                assertFalse(gesture.drifting)
                assertEquals(0, swipes)

                // Holding the pad, then the race pauses: everything lets go.
                send(ui.root, event(200, MotionEvent.ACTION_DOWN, Triple(0, px, py)))
                send(ui.root, event(216, MotionEvent.ACTION_MOVE, Triple(0, px + reach, py)))
                assertEquals(80, gesture.steer)
                ui.releaseHeld()
                assertEquals(0, gesture.steer)

                // Classic (the default): Drift controls back, no Steer control.
                tour = false
                ui.update(race(), true)
                assertFalse(where, ui.steerPadShown)
                assertTrue(where, ui.driftButtonShown)
                assertTrue(where, ui.driftZoneShown)
                // Not racing: no Steer control either way.
                tour = true
                ui.update(TourState(IntArray(S.SLOT_COUNT).apply { this[S.SCREEN] = S.MODE_MENU }), false)
                assertFalse(where, ui.steerPadShown)
            }
        }
    }

    @Test fun tourSteeringUsesTheRoadAndSwipeableDriftPadInBothOrientations() {
        val inst = InstrumentationRegistry.getInstrumentation()
        inst.runOnMainSync {
            for ((w, h) in listOf(1080 to 2400, 2400 to 1080)) {
                tour = false
                tourSteeringLayout = true
                val gesture = TourGesture().apply { tourSteering = true }
                val ui = TourUi(inst.targetContext, host)
                ui.attach(GestureSurface(inst.targetContext, gesture, { true }, {}, {}))
                layout(ui, w, h)
                ui.update(race(), true)
                layout(ui, w, h)
                assertTrue(ui.steerPadShown)
                assertFalse(ui.driftButtonShown)
                assertFalse(ui.driftZoneShown)
                val pad = ui.steerPadBounds()
                val x = w * 0.5f
                val y = h * 0.4f
                val distance = minOf(w, h) * 0.10f
                send(ui.root, event(0, MotionEvent.ACTION_DOWN, Triple(0, x, y)))
                send(ui.root, event(16, MotionEvent.ACTION_MOVE, Triple(0, x + distance, y)))
                assertTrue(gesture.steer > 0)
                assertFalse(gesture.drifting)
                send(ui.root, event(32, MotionEvent.ACTION_UP, Triple(0, x + distance, y)))
                val px = pad.exactCenterX()
                val py = pad.exactCenterY()
                send(ui.root, event(48, MotionEvent.ACTION_DOWN, Triple(0, px, py)))
                assertFalse(gesture.drifting)
                send(ui.root, event(64, MotionEvent.ACTION_MOVE, Triple(0, px - distance, py)))
                assertTrue(gesture.drifting)
                assertTrue(gesture.steer < 0)
                send(ui.root, event(80, MotionEvent.ACTION_UP, Triple(0, px - distance, py)))
                assertFalse(gesture.drifting)
                assertEquals(0, gesture.steer)
            }
        }
    }

    @Test fun tourBadgeLeavesTheWideSwipeSpaceVisuallyClear() {
        val inst = InstrumentationRegistry.getInstrumentation()
        inst.runOnMainSync {
            val pad = SteerPadView(inst.targetContext, TourGesture()) {}
            val density = inst.targetContext.resources.displayMetrics.density
            val width = (208 * density).toInt()
            val height = (72 * density).toInt()
            pad.layout(0, 0, width, height)
            for (drift in listOf(false, true)) {
                pad.driftMode = drift
                val bitmap = android.graphics.Bitmap.createBitmap(width, height, android.graphics.Bitmap.Config.ARGB_8888)
                pad.draw(android.graphics.Canvas(bitmap))
                assertEquals(0, android.graphics.Color.alpha(bitmap.getPixel(width / 4, height / 2)))
                assertEquals(0, android.graphics.Color.alpha(bitmap.getPixel(3 * width / 4, height / 2)))
                assertTrue(android.graphics.Color.alpha(bitmap.getPixel(width / 2, height / 2)) > 0)
                assertEquals(if (drift) "Drift" else "Steer", pad.contentDescription)
                bitmap.recycle()
            }
        }
    }

    @Test fun driftBrakeAndReverseUseTheSameRoundPlateWithoutChangingTargets() {
        val inst = InstrumentationRegistry.getInstrumentation()
        inst.runOnMainSync {
            val kit = UiKit.get(inst.targetContext)
            val w = kit.dp(120f).toInt()
            val h = kit.dp(56f).toInt()
            val offset = kit.dp(17f).toInt()
            val badge = RaceControlBadge(inst.targetContext)
            fun plate(glyph: RaceControlBadge.Glyph, label: String, pressed: Boolean): Int {
                val bitmap = android.graphics.Bitmap.createBitmap(w, h, android.graphics.Bitmap.Config.ARGB_8888)
                badge.draw(android.graphics.Canvas(bitmap), w, h, glyph, label, pressed)
                assertEquals(0, android.graphics.Color.alpha(bitmap.getPixel(w / 5, h / 2)))
                val side = bitmap.getPixel(w / 2 + offset, h / 2)
                bitmap.recycle()
                return side
            }
            for (pressed in listOf(false, true)) {
                val drift = plate(RaceControlBadge.Glyph.DRIFT, "DRIFT", pressed)
                assertTrue(android.graphics.Color.alpha(drift) > 0)
                assertEquals(drift, plate(RaceControlBadge.Glyph.BRAKE, "BRAKE", pressed))
                assertEquals(drift, plate(RaceControlBadge.Glyph.REVERSE, "REVERSE", pressed))
            }
        }
    }

    @Test fun tiltLayoutKeepsAHoldDriftButtonAndAllowsTouchSteeringWithoutASensor() {
        val inst = InstrumentationRegistry.getInstrumentation()
        inst.runOnMainSync {
            tour = false
            tiltLayout = true
            val gesture = TourGesture()
            val ui = TourUi(inst.targetContext, host)
            ui.attach(GestureSurface(inst.targetContext, gesture, { true }, {}, {}))
            layout(ui, 1080, 2400)
            ui.update(race(), true)
            layout(ui, 1080, 2400)
            assertTrue(ui.driftButtonShown)
            assertFalse(ui.driftZoneShown)
            assertFalse(ui.steerPadShown)
            send(ui.root, event(0, MotionEvent.ACTION_DOWN, Triple(0, 420f, 900f)))
            send(ui.root, event(16, MotionEvent.ACTION_MOVE, Triple(0, 560f, 900f)))
            assertTrue(gesture.steer > 0)
            send(ui.root, event(32, MotionEvent.ACTION_UP, Triple(0, 560f, 900f)))
            val drift = ui.driftButtonBounds()
            val p = Triple(0, drift.exactCenterX(), drift.exactCenterY())
            send(ui.root, event(48, MotionEvent.ACTION_DOWN, p))
            send(ui.root, event(64, MotionEvent.ACTION_UP, p))
            assertEquals(listOf(true, false), driftHolds.takeLast(2))
        }
    }

    @Test fun timeTrialSplitBadgeComparesWithTheBestRunInWords() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        instrumentation.runOnMainSync {
            val context = instrumentation.targetContext
            val prefs = context.getSharedPreferences("com.izzy.kart.splits", android.content.Context.MODE_PRIVATE)
            prefs.edit().clear().commit()
            val ui = TourUi(context, host)
            ui.attach(GestureSurface(context, TourGesture(), { true }, {}, {}))
            layout(ui, 1080, 2400)
            fun tt(raceState: Int, vararg splits: Int, screen: Int = S.RACE) = race(S.MODE to S.TIME_TRIALS,
                S.RACE_STATE to raceState, S.SCREEN to screen,
                S.SPLIT1 to splits.getOrElse(0) { -1 }, S.SPLIT2 to splits.getOrElse(1) { -1 },
                S.SPLIT3 to splits.getOrElse(2) { -1 })
            // First run: nothing to compare with, so no badge at any lap.
            ui.update(tt(S.RACE_STAGING), true)
            for (lap in 1..3) {
                ui.update(tt(S.RACE_IN_PROGRESS, *intArrayOf(3000, 6000, 9000).copyOf(lap)), true)
                assertNull(ui.splitText)
            }
            ui.update(tt(5, 3000, 6000, 9000, screen = S.RESULTS), false)
            // Retry: compared with that run.
            ui.update(tt(S.RACE_STAGING), true)
            ui.update(tt(S.RACE_IN_PROGRESS, 2958), true)
            assertEquals("LAP 1  -0.42 AHEAD", ui.splitText)
            ui.update(tt(S.RACE_IN_PROGRESS, 2958, 6105), true)
            assertEquals("LAP 2  +1.05 BEHIND", ui.splitText)
            // The last lap's delta shows on the results too.
            ui.update(tt(5, 2958, 6105, 8900, screen = S.RESULTS), false)
            assertEquals("LAP 3  -1.00 AHEAD", ui.splitText)
            // Grand Prix never shows one.
            ui.update(race(S.MODE to S.GRAND_PRIX, S.SPLIT1 to 2000), true)
            assertNull(ui.splitText)
            prefs.edit().clear().commit()
        }
    }
}
