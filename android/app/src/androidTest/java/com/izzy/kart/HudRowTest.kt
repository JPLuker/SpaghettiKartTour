package com.izzy.kart

import android.view.View
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import com.izzy.kart.TourState.Companion as S

/**
 * The race HUD: Pause and LAP on the left, the place at the top centre, TIME
 * on the right, never overlapping, from a narrow phone to a wide landscape;
 * the minimap reserved at the left under the row; the right edge left to
 * Item, Drift and Reverse.
 */
@RunWith(AndroidJUnit4::class)
class HudRowTest {
    private var minimap: Pair<Float, Float>? = null
    private val host = object : TourUi.Host {
        override fun goal(kind: Int, value: Int, confirm: Boolean) {}
        override fun choosePause(option: Int) {}
        override fun names(kind: Int) = emptyArray<String>()
        override fun openSettings() {}
        override fun manualDrift(held: Boolean) {}
        override fun swipeDrift() {}
        override fun minimapPlaced(left: Float, top: Float) { minimap = left to top }
        override fun safeArea(top: Int, bottom: Int, left: Int, right: Int, width: Int, height: Int, rowY: Float) {}
        override val driftButton = true
        override val driftSwipe = true
    }

    private fun racing(place: Int) = TourState(IntArray(TourState.SLOT_COUNT).apply {
        this[TourState.SCREEN] = S.RACE
        this[TourState.MODE] = S.GRAND_PRIX
        this[TourState.RACE_STATE] = S.RACE_IN_PROGRESS
        this[TourState.STARTED] = 1
        this[TourState.LAP] = 2
        this[TourState.TIME] = 59999
        this[TourState.PLACE] = place
        // A banana held, so the item box is up and laid out like the other controls.
        this[TourState.USABLE_ITEM] = TourState.ITEM_BANANA
        this[TourState.ITEM_COUNT] = 1
    })

    @Test fun rowFitsAndMinimapIsLeft() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        instrumentation.runOnMainSync {
            val context = instrumentation.targetContext
            val dp = context.resources.displayMetrics.density
            // From a narrow 320 dp phone to wide landscape.
            for ((wDp, hDp) in listOf(320 to 640, 360 to 800, 411 to 914, 914 to 411, 640 to 320)) {
                val width = (wDp * dp).toInt()
                val height = (hDp * dp).toInt()
                val where = "${wDp}x$hDp dp"
                minimap = null
                val ui = TourUi(context, host)
                ui.attach(GestureSurface(context, TourGesture(), { true }, {}, {}))
                ui.root.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY))
                ui.root.layout(0, 0, width, height)
                ui.update(racing(2), true)
                // As in the app: laid out again once the race shows the HUD and
                // the item box (a hidden view has no size).
                ui.root.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY))
                ui.root.layout(0, 0, width, height)
                val (lap, place, time) = ui.hudRow()
                assertTrue("place shown ($where)", !place.isEmpty)
                assertTrue("LAP before the place ($where): $lap $place", lap.right <= place.left)
                assertTrue("the place before TIME ($where): $place $time", place.right <= time.left)
                assertTrue("TIME inside the screen ($where)", time.right <= width)
                assertTrue("the place near the centre ($where): $place in $width", kotlin.math.abs(place.centerX() - width / 2f) < width * 0.12f)
                assertTrue("LAP and TIME on one baseline ($where)", lap.top == time.top && place.top == lap.top)
                // The minimap's spot: left edge, under the row, left half.
                val (mx, my) = minimap!!
                assertTrue("minimap at the left ($where): $mx", mx * width < 24 * dp)
                assertTrue("minimap under the row ($where)", my * height >= lap.bottom)
                // The item box is at the right edge, clear of the minimap's spot.
                assertTrue("item box shown with a banana ($where)", ui.itemBoxShown)
                val box = ui.itemBoxBounds()
                assertTrue("item box at the right ($where)", box.left > width / 2)
                // Not in a Grand Prix: no place.
                ui.update(TourState(IntArray(TourState.SLOT_COUNT).apply {
                    this[TourState.SCREEN] = S.RACE; this[TourState.MODE] = S.TIME_TRIALS
                    this[TourState.LAP] = 1; this[TourState.STARTED] = 1
                }), true)
                assertTrue("no place in Time Trials ($where)", ui.hudRow().second.isEmpty)
            }
            assertEquals("2nd", ordinal(2))
            assertEquals("1st", ordinal(1))
            assertEquals("3rd", ordinal(3))
            assertEquals("8th", ordinal(8))
        }
    }

}
