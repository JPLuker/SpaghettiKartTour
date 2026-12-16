package com.izzy.kart

import android.graphics.Rect
import android.graphics.RectF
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
 * Every tappable control of the classic menus lies inside the safe area, and
 * none overlap, at the device's real density (CI runs a Pixel 7 profile:
 * 1080x2400 at 420 dpi, so landscape is about 411 dp tall). This is what the
 * landscape cup picker failed on a Pixel: Start Cup ran off the bottom.
 * Both rotations' insets: the cutout on the left, then on the right.
 */
@RunWith(AndroidJUnit4::class)
class LandscapeFitTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val host = object : TourUi.Host {
        override fun goal(kind: Int, value: Int, confirm: Boolean) {}
        override fun choosePause(option: Int) {}
        override fun names(kind: Int) = emptyArray<String>()
        override fun openSettings() {}
        override fun manualDrift(held: Boolean) {}
        override fun swipeDrift() {}
        override fun safeArea(top: Int, bottom: Int, left: Int, right: Int, width: Int, height: Int, rowY: Float) {}
        override val driftButton = true
        override val driftSwipe = true
    }
    private val cups = arrayOf("Mushroom Cup", "Flower Cup", "Star Cup", "Special Cup")
    private val tracks = arrayOf("Luigi Raceway", "Moo Moo Farm", "Koopa Troopa Beach", "Kalimari Desert")
    private fun state(vararg slots: Pair<Int, Int>) =
        TourState(IntArray(TourState.SLOT_COUNT).apply { slots.forEach { (k, v) -> this[k] = v } })

    private val screens = listOf(
        "title" to state(TourState.SCREEN to S.TITLE),
        "game select" to state(TourState.SCREEN to S.MODE_MENU, TourState.MODE_COUNT to 2,
            TourState.MODE_ID0 to S.GRAND_PRIX, (TourState.MODE_ID0 + 1) to S.TIME_TRIALS),
        "driver" to state(TourState.SCREEN to S.DRIVER, TourState.STEP to S.DRIVER_GRID, TourState.GRID_CURSOR to 1),
        "cup GP" to state(TourState.SCREEN to S.COURSE_MENU, TourState.MODE to S.GRAND_PRIX,
            TourState.CUP_COUNT to 4, TourState.CUP to 2),
        "course TT" to state(TourState.SCREEN to S.COURSE_MENU, TourState.MODE to S.TIME_TRIALS,
            TourState.CUP_COUNT to 4, TourState.CUP to 0, TourState.COURSE to 3),
        "pause GP" to state(TourState.SCREEN to S.PAUSED, TourState.MODE to S.GRAND_PRIX),
        "pause TT" to state(TourState.SCREEN to S.PAUSED, TourState.MODE to S.TIME_TRIALS),
    )

    private fun check(w: Int, h: Int, safe: Rect, label: String, s: TourState, tapFirst: Int = -1) {
        val view = ClassicMenuView(context, host)
        view.show(s, cups, tracks, safe)
        view.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY))
        view.layout(0, 0, w, h)
        val bitmap = android.graphics.Bitmap.createBitmap(w, h, android.graphics.Bitmap.Config.ARGB_8888)
        view.draw(android.graphics.Canvas(bitmap))
        if (tapFirst >= 0) {
            // Game Select -> Grand Prix's classes (Mirror unlocked: the longest list).
            for (index in listOf(2, tapFirst)) {
                val t = view.hitTargets()[index]
                val now = android.os.SystemClock.uptimeMillis()
                listOf(android.view.MotionEvent.ACTION_DOWN, android.view.MotionEvent.ACTION_UP).forEach { action ->
                    val e = android.view.MotionEvent.obtain(now, now, action, t.centerX(), t.centerY(), 0)
                    view.dispatchTouchEvent(e)
                    e.recycle()
                }
                view.draw(android.graphics.Canvas(bitmap))
            }
        }
        bitmap.recycle()
        val bounds = RectF(safe.left.toFloat(), safe.top.toFloat(), (w - safe.right).toFloat(), (h - safe.bottom).toFloat())
        val targets = view.hitTargets()
        assertTrue("$label: has controls", targets.isNotEmpty())
        targets.forEachIndexed { i, r ->
            assertTrue("$label: control $i $r inside safe area $bounds", bounds.contains(r))
        }
        // The title starts from a tap anywhere: its first target is the whole safe area, by
        // design, under the Settings and Achievements icons (which win where they overlap).
        val first = if (s.screen == S.TITLE) {
            assertEquals("$label: the title's tap-to-start area", bounds, targets[0])
            1
        } else 0
        for (i in first until targets.size) for (j in i + 1 until targets.size) {
            val a = RectF(targets[i]).apply { inset(1f, 1f) }
            assertFalse("$label: controls $i ${targets[i]} and $j ${targets[j]} overlap", RectF.intersects(a, targets[j]))
        }
    }

    @Test fun everyMenuFitsBothOrientationsAtDeviceDensity() {
        val dm = context.resources.displayMetrics
        // The device's own pixels, whichever way it is held: short side x long side.
        val short = minOf(dm.widthPixels, dm.heightPixels).coerceAtLeast(1080)
        val long = maxOf(dm.widthPixels, dm.heightPixels).coerceAtLeast(2400)
        val bar = (24 * dm.density).toInt()       // gesture bar
        val cutout = (50 * dm.density).toInt()    // camera cutout
        val status = (50 * dm.density).toInt()
        val cases = listOf(
            "portrait" to Triple(short, long, Rect(0, status, 0, bar)),
            "landscape (cutout left)" to Triple(long, short, Rect(cutout, 0, 0, bar)),
            "landscape (cutout right)" to Triple(long, short, Rect(0, 0, cutout, bar)),
        )
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            for ((orientation, c) in cases) {
                val (w, h, safe) = c
                for ((name, s) in screens) check(w, h, safe, "$name, $orientation", s)
                check(w, h, safe, "classes with Mirror, $orientation",
                    state(TourState.SCREEN to S.MODE_MENU, TourState.MODE_COUNT to 2, TourState.MODE_ID0 to S.GRAND_PRIX,
                        (TourState.MODE_ID0 + 1) to S.TIME_TRIALS, TourState.EXTRA to 1), tapFirst = 2)
            }
        }
    }
}
