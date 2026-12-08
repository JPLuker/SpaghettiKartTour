package com.izzy.kart

import android.view.MotionEvent
import android.view.View
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import com.izzy.kart.TourState.Companion as S

/**
 * Each touch belongs to one control: swipes that start in the drift area
 * beside the button only drift, a downward flick on the road does nothing
 * (items are on the item box only, ItemBoxTest), and steering (however
 * sharp) never drifts or throws.
 */
@RunWith(AndroidJUnit4::class)
class DriftZoneTest {
    private var swipes = 0
    private val items = mutableListOf<Int>()

    private val host = object : TourUi.Host {
        override fun goal(kind: Int, value: Int, confirm: Boolean) {}
        override fun choosePause(option: Int) {}
        override fun names(kind: Int) = emptyArray<String>()
        override fun openSettings() {}
        override fun manualDrift(held: Boolean) {}
        override fun swipeDrift() { swipes++ }
        override fun safeArea(top: Int, bottom: Int, left: Int, right: Int, width: Int, height: Int, rowY: Float) {}
        override var driftButton = true
        override var driftSwipe = true
    }

    private fun event(time: Long, action: Int, vararg pointers: Triple<Int, Float, Float>): MotionEvent {
        val props = pointers.map { p -> MotionEvent.PointerProperties().apply { id = p.first; toolType = MotionEvent.TOOL_TYPE_FINGER } }
        val coords = pointers.map { p -> MotionEvent.PointerCoords().apply { x = p.second; y = p.third; pressure = 1f; size = 1f } }
        return MotionEvent.obtain(0, time, action, pointers.size, props.toTypedArray(), coords.toTypedArray(),
            0, 0, 1f, 1f, 0, 0, 0, 0)
    }

    private fun send(root: View, e: MotionEvent) { try { root.dispatchTouchEvent(e) } finally { e.recycle() } }

    @Test fun driftAreaAndRoadGesturesClaimSeparateGestures() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        instrumentation.runOnMainSync {
            val context = instrumentation.targetContext
            val dp = context.resources.displayMetrics.density
            for ((width, height) in listOf(1080 to 2400, 2400 to 1080)) {
                swipes = 0
                items.clear()
                val gesture = TourGesture()
                val ui = TourUi(context, host)
                ui.attach(GestureSurface(context, gesture, { true }, { if (it != TourGesture.NONE) items += it }, {}))
                ui.root.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY))
                ui.root.layout(0, 0, width, height)
                ui.update(TourState(IntArray(TourState.SLOT_COUNT).apply { this[TourState.SCREEN] = S.RACE }), true)
                ui.root.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY))
                ui.root.layout(0, 0, width, height)
                val zone = ui.driftZoneBounds()
                assertTrue("drift area laid out at ${width}x$height", zone.width() > 0 && zone.height() > 0)
                val zx = zone.exactCenterX()
                val zy = zone.top + 6 * dp
                val down = 50 * dp

                // 1. A downward swipe in the drift area drifts, and throws nothing.
                send(ui.root, event(0, MotionEvent.ACTION_DOWN, Triple(0, zx, zy)))
                send(ui.root, event(16, MotionEvent.ACTION_MOVE, Triple(0, zx, zy + down)))
                send(ui.root, event(32, MotionEvent.ACTION_UP, Triple(0, zx, zy + down)))
                assertEquals(1, swipes)
                assertEquals(emptyList<Int>(), items)

                // 2. A downward flick on the road neither throws nor drifts.
                val ox = width * 0.3f
                val oy = height * 0.4f
                send(ui.root, event(100, MotionEvent.ACTION_DOWN, Triple(0, ox, oy)))
                send(ui.root, event(116, MotionEvent.ACTION_UP, Triple(0, ox, oy + down * 2)))
                assertEquals(emptyList<Int>(), items)
                assertEquals(1, swipes)

                // 3. Steering hard with one finger while a second flicks down
                //    on the road: steering holds, nothing thrown, no drift.
                val sx = width * 0.5f
                val sy = height * 0.5f
                send(ui.root, event(200, MotionEvent.ACTION_DOWN, Triple(0, sx, sy)))
                send(ui.root, event(216, MotionEvent.ACTION_MOVE, Triple(0, sx + width * 0.4f, sy)))
                send(ui.root, event(232, MotionEvent.ACTION_POINTER_DOWN or (1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT),
                    Triple(0, sx + width * 0.4f, sy), Triple(1, ox, oy)))
                send(ui.root, event(248, MotionEvent.ACTION_POINTER_UP or (1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT),
                    Triple(0, sx + width * 0.4f, sy), Triple(1, ox, oy + down * 2)))
                assertEquals(emptyList<Int>(), items)
                assertTrue(gesture.steer > 0)
                send(ui.root, event(264, MotionEvent.ACTION_UP, Triple(0, sx - width * 0.4f, sy)))
                assertEquals(1, swipes)

                // 4. Steering with one finger and swiping down in the drift area
                //    with another: a drift, no item, steering untouched.
                items.clear()
                send(ui.root, event(300, MotionEvent.ACTION_DOWN, Triple(0, sx, sy)))
                send(ui.root, event(316, MotionEvent.ACTION_MOVE, Triple(0, sx - width * 0.4f, sy)))
                send(ui.root, event(332, MotionEvent.ACTION_POINTER_DOWN or (1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT),
                    Triple(0, sx - width * 0.4f, sy), Triple(1, zx, zy)))
                send(ui.root, event(348, MotionEvent.ACTION_MOVE,
                    Triple(0, sx - width * 0.4f, sy), Triple(1, zx, zy + down)))
                send(ui.root, event(364, MotionEvent.ACTION_POINTER_UP or (1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT),
                    Triple(0, sx - width * 0.4f, sy), Triple(1, zx, zy + down)))
                assertEquals(2, swipes)
                assertTrue(gesture.steer < 0)
                send(ui.root, event(380, MotionEvent.ACTION_UP, Triple(0, sx - width * 0.4f, sy)))
                assertEquals(emptyList<Int>(), items)

                // 5. A sharp horizontal drag that ends inside the drift area is
                //    still steering: it started on the road, so no drift.
                send(ui.root, event(400, MotionEvent.ACTION_DOWN, Triple(0, width * 0.2f, zy)))
                send(ui.root, event(416, MotionEvent.ACTION_MOVE, Triple(0, zx, zy + down)))
                send(ui.root, event(432, MotionEvent.ACTION_UP, Triple(0, zx, zy + down)))
                assertEquals(2, swipes)
            }
        }
    }

    @Test fun allFourDriftSettingCombinations() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        instrumentation.runOnMainSync {
            val context = instrumentation.targetContext
            val dp = context.resources.displayMetrics.density
            for ((button, swipe) in listOf(true to true, true to false, false to true, false to false)) {
                host.driftButton = button
                host.driftSwipe = swipe
                swipes = 0
                items.clear()
                val ui = TourUi(context, host)
                ui.attach(GestureSurface(context, TourGesture(), { true }, { if (it != TourGesture.NONE) items += it }, {}))
                val spec = { v: Int -> View.MeasureSpec.makeMeasureSpec(v, View.MeasureSpec.EXACTLY) }
                ui.update(TourState(IntArray(TourState.SLOT_COUNT).apply { this[TourState.SCREEN] = S.RACE }), true)
                ui.root.measure(spec(1080), spec(2400))
                ui.root.layout(0, 0, 1080, 2400)
                val zone = ui.driftZoneBounds()
                assertEquals("swipe area shown for $button/$swipe", swipe, zone.width() > 0)
                // Its own place, clear of Drift and Reverse, whatever is switched on.
                val reverse = ui.reverseBounds()
                val drift = ui.driftButtonBounds()
                if (swipe) {
                    assertTrue("swipe area overlaps Reverse ($button/$swipe)", !android.graphics.Rect.intersects(zone, reverse))
                    // With the button off it is hidden and has no place to compare.
                    if (button) assertTrue("swipe area too close to Drift: $zone vs $drift", zone.right + 16 * dp <= drift.left)
                    val x = zone.exactCenterX()
                    val y = zone.top + 6 * dp
                    send(ui.root, event(0, MotionEvent.ACTION_DOWN, Triple(0, x, y)))
                    send(ui.root, event(16, MotionEvent.ACTION_MOVE, Triple(0, x, y + 50 * dp)))
                    send(ui.root, event(32, MotionEvent.ACTION_UP, Triple(0, x, y + 50 * dp)))
                    assertEquals(1, swipes)
                    assertEquals(emptyList<Int>(), items)
                }
            }
        }
    }
}
