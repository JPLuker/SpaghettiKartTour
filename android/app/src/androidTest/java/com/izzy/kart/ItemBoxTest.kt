package com.izzy.kart

import android.graphics.Rect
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

/**
 * The item box as a touch control, through the real overlay's touch dispatch
 * in portrait and landscape: its place (right safe edge, clear of Drift,
 * Reverse, the swipe-drift area and the top row, and bigger than before), a
 * gesture starting in it acting once, a steering drag never firing it, one
 * finger steering while a second uses it without either being taken over,
 * triple shells kept usable until the last is gone, and no box when there is
 * nothing to use.
 */
@RunWith(AndroidJUnit4::class)
class ItemBoxTest {
    private val used = mutableListOf<Int>()
    private val surfaceItems = mutableListOf<Int>()
    private val drifts = mutableListOf<Boolean>()
    private var placed: FloatArray? = null

    private val host = object : TourUi.Host {
        override fun goal(kind: Int, value: Int, confirm: Boolean) {}
        override fun choosePause(option: Int) {}
        override fun names(kind: Int) = emptyArray<String>()
        override fun openSettings() {}
        override fun manualDrift(held: Boolean) { drifts += held }
        override fun swipeDrift() {}
        override fun useItem(direction: Int) { used += direction }
        override fun itemBoxPlaced(left: Float, top: Float, right: Float, bottom: Float) {
            placed = floatArrayOf(left, top, right, bottom)
        }
        override fun safeArea(top: Int, bottom: Int, left: Int, right: Int, width: Int, height: Int, rowY: Float) {}
        override val driftButton = true
        override val driftSwipe = true
    }

    private fun event(time: Long, action: Int, vararg pointers: Triple<Int, Float, Float>): MotionEvent {
        val props = pointers.map { p -> MotionEvent.PointerProperties().apply { id = p.first; toolType = MotionEvent.TOOL_TYPE_FINGER } }
        val coords = pointers.map { p -> MotionEvent.PointerCoords().apply { x = p.second; y = p.third; pressure = 1f; size = 1f } }
        return MotionEvent.obtain(0, time, action, pointers.size, props.toTypedArray(), coords.toTypedArray(),
            0, 0, 1f, 1f, 0, 0, 0, 0)
    }

    private fun send(root: View, e: MotionEvent) { try { root.dispatchTouchEvent(e) } finally { e.recycle() } }
    private fun pointer(action: Int, index: Int) = action or (index shl MotionEvent.ACTION_POINTER_INDEX_SHIFT)

    /** held: the held item; usable/count: what the box offers (orbiting shells etc.); rolling: the roulette. */
    private fun racing(held: Int, usable: Int = held, count: Int = 0, rolling: Boolean = false) =
        TourState(IntArray(TourState.SLOT_COUNT).apply {
            this[TourState.SCREEN] = S.RACE
            this[TourState.RACE_STATE] = S.RACE_IN_PROGRESS
            this[TourState.STARTED] = 1
            this[TourState.HELD_ITEM] = held
            this[TourState.USABLE_ITEM] = usable
            this[TourState.ITEM_COUNT] = count
            this[TourState.ITEM_ROLLING] = if (rolling) 1 else 0
        })

    private fun layout(ui: TourUi, width: Int, height: Int) {
        ui.root.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY))
        ui.root.layout(0, 0, width, height)
    }

    @Test fun itemBoxPlaceGesturesAndTwoFingers() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        instrumentation.runOnMainSync {
            val context = instrumentation.targetContext
            val dp = context.resources.displayMetrics.density
            for ((width, height) in listOf(1080 to 2400, 2400 to 1080)) {
                val where = "${width}x$height"
                used.clear(); surfaceItems.clear(); drifts.clear(); placed = null
                val gesture = TourGesture()
                val ui = TourUi(context, host)
                ui.attach(GestureSurface(context, gesture, { true }, { if (it != TourGesture.NONE) surfaceItems += it }, {}))
                layout(ui, width, height)
                ui.update(racing(S.ITEM_GREEN_SHELL), true)
                layout(ui, width, height)

                // Place: right safe edge, above Drift, clear of every other control.
                val box = ui.itemBoxBounds()
                assertTrue("item box shown ($where)", ui.itemBoxShown && box.width() > 0)
                assertTrue("visibly larger than the old 1.5x window (~103 dp wide in landscape) ($where)",
                    box.width() >= 120 * dp && box.height() >= 95 * dp)
                assertTrue("at the right edge ($where)", width - box.right <= 16 * dp)
                for ((name, other) in listOf("Drift" to ui.driftButtonBounds(), "Reverse" to ui.reverseBounds(),
                        "swipe-drift area" to ui.driftZoneBounds())) {
                    assertFalse("item box overlaps $name ($where): $box vs $other", Rect.intersects(box, other))
                }
                assertTrue("above Drift ($where)", box.bottom <= ui.driftButtonBounds().top)
                assertTrue("below the top row ($where)", box.top >= 52 * dp + 10 * dp)
                // The game draws its item window exactly there.
                val p = placed!!
                assertEquals(box.left / width.toFloat(), p[0], 0.01f)
                assertEquals(box.top / height.toFloat(), p[1], 0.01f)
                assertEquals(box.right / width.toFloat(), p[2], 0.01f)
                assertEquals(box.bottom / height.toFloat(), p[3], 0.01f)

                val cx = box.exactCenterX()
                val cy = box.exactCenterY()
                val swipe = box.height() * 0.5f

                // Tap: use, once.
                send(ui.root, event(0, MotionEvent.ACTION_DOWN, Triple(0, cx, cy)))
                send(ui.root, event(80, MotionEvent.ACTION_UP, Triple(0, cx, cy)))
                assertEquals(listOf(0), used)
                // Swipe up and down: thrown forward and behind, once each, never also a tap.
                send(ui.root, event(200, MotionEvent.ACTION_DOWN, Triple(0, cx, cy)))
                send(ui.root, event(216, MotionEvent.ACTION_MOVE, Triple(0, cx, cy - swipe / 2)))
                send(ui.root, event(232, MotionEvent.ACTION_MOVE, Triple(0, cx, cy - swipe)))
                send(ui.root, event(248, MotionEvent.ACTION_UP, Triple(0, cx, cy - swipe)))
                send(ui.root, event(400, MotionEvent.ACTION_DOWN, Triple(0, cx, cy)))
                send(ui.root, event(416, MotionEvent.ACTION_MOVE, Triple(0, cx, cy + swipe)))
                send(ui.root, event(432, MotionEvent.ACTION_UP, Triple(0, cx, cy + swipe)))
                assertEquals(listOf(0, 1, -1), used)

                // A steering drag that slides over the box never fires it.
                used.clear()
                val sx = width * 0.3f
                val sy = cy
                send(ui.root, event(600, MotionEvent.ACTION_DOWN, Triple(0, sx, sy)))
                send(ui.root, event(616, MotionEvent.ACTION_MOVE, Triple(0, cx, cy)))
                send(ui.root, event(632, MotionEvent.ACTION_MOVE, Triple(0, cx, cy - swipe)))
                assertTrue("still steering over the box ($where)", gesture.steer > 0)
                send(ui.root, event(648, MotionEvent.ACTION_UP, Triple(0, cx, cy - swipe)))
                assertEquals(emptyList<Int>(), used)

                // One finger steers; a second taps and then swipes on the box. The
                // steering finger keeps steering throughout, and keeps steering after.
                val left = width * 0.25f
                val y0 = height * 0.6f
                send(ui.root, event(800, MotionEvent.ACTION_DOWN, Triple(0, left, y0)))
                send(ui.root, event(816, MotionEvent.ACTION_MOVE, Triple(0, left - width * 0.2f, y0)))
                val steer = gesture.steer
                assertTrue(steer < 0)
                val steering = Triple(0, left - width * 0.2f, y0)
                send(ui.root, event(832, pointer(MotionEvent.ACTION_POINTER_DOWN, 1), steering, Triple(1, cx, cy)))
                send(ui.root, event(900, pointer(MotionEvent.ACTION_POINTER_UP, 1), steering, Triple(1, cx, cy)))
                assertEquals(listOf(0), used)
                assertEquals("the item finger doesn't move the steering ($where)", steer, gesture.steer)
                send(ui.root, event(950, pointer(MotionEvent.ACTION_POINTER_DOWN, 1), steering, Triple(1, cx, cy)))
                send(ui.root, event(966, MotionEvent.ACTION_MOVE, steering, Triple(1, cx, cy + swipe)))
                send(ui.root, event(982, pointer(MotionEvent.ACTION_POINTER_UP, 1), steering, Triple(1, cx, cy + swipe)))
                assertEquals(listOf(0, -1), used)
                assertEquals(steer, gesture.steer)
                send(ui.root, event(1000, MotionEvent.ACTION_MOVE, Triple(0, left + width * 0.2f, y0)))
                assertTrue("the first finger still steers after the item ($where)", gesture.steer > 0)
                send(ui.root, event(1016, MotionEvent.ACTION_UP, Triple(0, left + width * 0.2f, y0)))
                assertEquals(0, gesture.steer)

                // Drift held with one finger while a second uses the item: Drift
                // stays held until its own finger lifts.
                used.clear(); drifts.clear()
                val drift = ui.driftButtonBounds()
                val dx = drift.exactCenterX()
                val dy = drift.exactCenterY()
                send(ui.root, event(1100, MotionEvent.ACTION_DOWN, Triple(0, dx, dy)))
                send(ui.root, event(1116, pointer(MotionEvent.ACTION_POINTER_DOWN, 1), Triple(0, dx, dy), Triple(1, cx, cy)))
                send(ui.root, event(1180, pointer(MotionEvent.ACTION_POINTER_UP, 1), Triple(0, dx, dy), Triple(1, cx, cy)))
                assertEquals(listOf(0), used)
                assertEquals("Drift still held ($where)", listOf(true), drifts)
                send(ui.root, event(1200, MotionEvent.ACTION_UP, Triple(0, dx, dy)))
                assertEquals(listOf(true, false), drifts)

                // Triple shells: once put out, the held item is cleared but the
                // shells orbit; the box stays, with the count, and each tap (or
                // swipe) fires one, through all three, then it goes.
                used.clear()
                ui.update(racing(S.ITEM_TRIPLE_RED_SHELL, count = 3), true)
                assertTrue(ui.itemBoxShown)
                for (left in 3 downTo 1) {
                    ui.update(racing(0, S.ITEM_TRIPLE_RED_SHELL, left), true)
                    assertTrue("box stays while $left shell(s) orbit ($where)", ui.itemBoxShown)
                    assertEquals(left, ui.itemCount)
                    send(ui.root, event(1250L + (4 - left) * 40, MotionEvent.ACTION_DOWN, Triple(0, cx, cy)))
                    send(ui.root, event(1270L + (4 - left) * 40, MotionEvent.ACTION_UP, Triple(0, cx, cy)))
                }
                assertEquals("one use per tap, three taps ($where)", listOf(0, 0, 0), used)
                ui.update(racing(0, 0), true)
                assertFalse("gone with the last shell ($where)", ui.itemBoxShown)
                // The roulette: shown (the game spins it there), but not usable yet.
                used.clear()
                ui.update(racing(0, 0, rolling = true), true)
                assertTrue("shown while the roulette spins ($where)", ui.itemBoxShown)
                send(ui.root, event(1420, MotionEvent.ACTION_DOWN, Triple(0, cx, cy)))
                send(ui.root, event(1425, MotionEvent.ACTION_UP, Triple(0, cx, cy)))
                assertEquals(emptyList<Int>(), used)

                // Nothing to use: no box at all, so a drag from there steers.
                used.clear()
                ui.update(racing(0), true)
                assertFalse("no empty frame when nothing is usable ($where)", ui.itemBoxShown)
                send(ui.root, event(1500, MotionEvent.ACTION_DOWN, Triple(0, cx, cy)))
                send(ui.root, event(1516, MotionEvent.ACTION_MOVE, Triple(0, cx - width * 0.2f, cy)))
                assertTrue("an empty box lets the drag steer ($where)", gesture.steer < 0)
                send(ui.root, event(1532, MotionEvent.ACTION_UP, Triple(0, cx - width * 0.2f, cy)))
                assertEquals(emptyList<Int>(), used)

                // The steering surface itself never reports an item.
                assertEquals(emptyList<Int>(), surfaceItems)
            }
        }
    }
}
