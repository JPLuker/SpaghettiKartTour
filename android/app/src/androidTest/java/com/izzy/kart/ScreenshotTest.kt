package com.izzy.kart

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Rect
import android.view.View
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.io.FileOutputStream
import com.izzy.kart.TourState.Companion as S

/**
 * Renders SpaghettiKartTour's own screens at a Pixel's portrait and landscape
 * sizes and saves them as PNGs (CI pulls them into the ui-screenshots
 * artifact). There is no ROM on the emulator, so MK64 scenery and faces show
 * their fallbacks; the race HUD is drawn over a plain dark track stand-in.
 */
@RunWith(AndroidJUnit4::class)
class ScreenshotTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val dir = File(context.getExternalFilesDir(null), "screenshots").apply { mkdirs() }
    private val host = object : TourUi.Host {
        override fun goal(kind: Int, value: Int, confirm: Boolean) {}
        override fun choosePause(option: Int) {}
        override fun names(kind: Int) = when (kind) {
            0 -> arrayOf("Mushroom Cup", "Flower Cup", "Star Cup", "Special Cup")
            1 -> arrayOf("Luigi Raceway", "Moo Moo Farm", "Koopa Troopa Beach", "Kalimari Desert")
            else -> arrayOf("Luigi Raceway", "Mushroom Cup")
        }
        override fun openSettings() {}
        override fun manualDrift(held: Boolean) {}
        override fun swipeDrift() {}
        override fun safeArea(top: Int, bottom: Int, left: Int, right: Int, width: Int, height: Int, rowY: Float) {}
        override val driftButton = true
        override val driftSwipe = true
    }
    private val sizes = listOf("portrait" to (1080 to 2400), "landscape" to (2400 to 1080))
    // A Pixel's status bar and cutout, so safe areas show.
    private fun safe(portrait: Boolean) = if (portrait) Rect(0, 132, 0, 63) else Rect(132, 0, 0, 63)

    private fun state(vararg slots: Pair<Int, Int>) =
        TourState(IntArray(TourState.SLOT_COUNT).apply { slots.forEach { (k, v) -> this[k] = v } })

    private fun save(name: String, view: View, w: Int, h: Int, background: Int = Color.BLACK) {
        view.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY))
        view.layout(0, 0, w, h)
        val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(background)
        view.draw(canvas)
        FileOutputStream(File(dir, "$name.png")).use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bitmap.recycle()
    }

    @Test fun captureMenus() {
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val modes = arrayOf(TourState.SCREEN to S.MODE_MENU, TourState.MODE_COUNT to 2,
                TourState.MODE_ID0 to S.GRAND_PRIX, (TourState.MODE_ID0 + 1) to S.TIME_TRIALS)
            for ((label, size) in sizes) {
                val (w, h) = size
                val portrait = h > w
                fun shot(name: String, s: TourState, cups: Array<String> = emptyArray(), tracks: Array<String> = emptyArray(),
                         tapIndex: Int = -1) {
                    val view = ClassicMenuView(context, host)
                    view.show(s, cups, tracks, safe(portrait))
                    save("${name}_$label", view, w, h)
                    if (tapIndex >= 0) {
                        val t = view.hitTargets()[tapIndex]
                        val now = android.os.SystemClock.uptimeMillis()
                        listOf(android.view.MotionEvent.ACTION_DOWN, android.view.MotionEvent.ACTION_UP).forEach { a ->
                            val e = android.view.MotionEvent.obtain(now, now, a, t.centerX(), t.centerY(), 0)
                            view.dispatchTouchEvent(e)
                            e.recycle()
                        }
                        save("${name}_next_$label", view, w, h)
                    }
                }
                shot("01_title", state(TourState.SCREEN to S.TITLE))
                shot("02_game_select", state(*modes), tapIndex = 2)   // and Grand Prix's classes
                shot("03_driver_select", state(TourState.SCREEN to S.DRIVER, TourState.STEP to S.DRIVER_GRID,
                    TourState.GRID_CURSOR to 1))
                shot("04_course_select", state(TourState.SCREEN to S.COURSE_MENU, TourState.MODE to S.GRAND_PRIX,
                    TourState.CUP_COUNT to 4, TourState.CUP to 0), host.names(0), host.names(1))
                shot("05_pause", state(TourState.SCREEN to S.PAUSED, TourState.MODE to S.GRAND_PRIX))
            }
        }
        assertTrue(dir.list().orEmpty().isNotEmpty())
    }

    @Test fun captureRaceHud() {
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            for ((label, size) in sizes) {
                val (w, h) = size
                val ui = TourUi(context, host)
                ui.attach(GestureSurface(context, TourGesture(), { true }, {}, {}))
                save("06_race_intro_$label", ui.root.also {
                    it.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
                        View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY))
                    it.layout(0, 0, w, h)
                    ui.update(state(TourState.SCREEN to S.RACE, TourState.RACE_STATE to S.RACE_SETUP,
                        TourState.MODE to S.GRAND_PRIX, TourState.LAP to 1), true)
                }, w, h, Color.rgb(0x3a, 0x44, 0x52))
                val racing = arrayOf(TourState.SCREEN to S.RACE, TourState.STARTED to 1,
                    TourState.RACE_STATE to S.RACE_IN_PROGRESS, TourState.LAP to 2, TourState.TIME to 8345)
                ui.update(state(*racing, TourState.SPEED to 0), true)
                Thread.sleep(450)
                ui.update(state(*racing, TourState.SPEED to 0), true)
                save("07_race_hud_reverse_$label", ui.root, w, h, Color.rgb(0x3a, 0x44, 0x52))
                ui.update(state(TourState.SCREEN to S.RESULTS, TourState.MODE to S.GRAND_PRIX, TourState.CUP_RACE to 0), false)
                save("08_results_$label", ui.root, w, h, Color.rgb(0x3a, 0x44, 0x52))
            }
        }
    }
}
