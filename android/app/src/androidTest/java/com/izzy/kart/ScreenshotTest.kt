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

    /**
     * The same menus with captured scenes present. There is no ROM here, so the
     * "captures" are synthetic stand-ins drawn below (sky, track, karts ahead,
     * the player's kart low in frame, stamped TEST SCENE), written where
     * SceneStore keeps real captures and removed afterwards. They show the
     * layout and crops: the title's hero crop must leave the low kart out; the
     * Flower Cup preview must be Toad's Turnpike, not Luigi Raceway; Star Cup,
     * with nothing captured, gets the compact placeholder.
     */
    @Test fun captureMenusWithScenes() {
        val store = SceneStore.get(context)
        val scenesDir = File(context.filesDir, "scenes").apply { mkdirs() }
        val written = mutableListOf<File>()
        fun fake(course: String, portrait: Boolean, sky: Int, ground: Int) {
            val (w, h) = if (portrait) 1080 to 2400 else 2400 to 1080
            val f = File(scenesDir, "${store.key(course)}_${if (portrait) "p" else "l"}.webp")
            FileOutputStream(f).use { syntheticScene(w, h, sky, ground, course).compress(Bitmap.CompressFormat.WEBP, 90, it) }
            written += f
        }
        try {
            for (portrait in listOf(true, false)) {
                fake("Luigi Raceway", portrait, Color.rgb(0x8d, 0xc7, 0xe4), Color.rgb(0x3f, 0x9b, 0x3a))
                fake("Toad's Turnpike", portrait, Color.rgb(0x1b, 0x23, 0x4a), Color.rgb(0x2b, 0x3a, 0x2b))
            }
            // Luigi Raceway is the most recent capture: the title shows it.
            written.filter { it.name.startsWith("luigiraceway") }.forEach { it.setLastModified(System.currentTimeMillis() + 5000) }
            val modes = arrayOf(TourState.SCREEN to S.MODE_MENU, TourState.MODE_COUNT to 2,
                TourState.MODE_ID0 to S.GRAND_PRIX, (TourState.MODE_ID0 + 1) to S.TIME_TRIALS)
            val cupTracks = mapOf(
                0 to arrayOf("Luigi Raceway", "Moo Moo Farm", "Koopa Troopa Beach", "Kalimari Desert"),
                1 to arrayOf("Toad's Turnpike", "Frappe Snowland", "Choco Mountain", "Mario Raceway"),
                2 to arrayOf("Wario Stadium", "Sherbet Land", "Royal Raceway", "Bowser's Castle"))
            InstrumentationRegistry.getInstrumentation().runOnMainSync {
                for ((label, size) in sizes) {
                    val (w, h) = size
                    val portrait = h > w
                    fun shot(name: String, s: TourState, tracks: Array<String> = emptyArray()) {
                        val view = ClassicMenuView(context, host)
                        view.show(s, host.names(0), tracks, safe(portrait))
                        save("${name}_$label", view, w, h)
                    }
                    shot("11_title_scene", state(TourState.SCREEN to S.TITLE))
                    shot("12_game_select_scene", state(*modes))
                    shot("13_driver_select_scene", state(TourState.SCREEN to S.DRIVER, TourState.STEP to S.DRIVER_GRID,
                        TourState.GRID_CURSOR to 1))
                    for ((cup, name) in listOf(0 to "14_cup_mushroom_scene", 1 to "15_cup_flower_scene", 2 to "16_cup_star_none")) {
                        shot(name, state(TourState.SCREEN to S.COURSE_MENU, TourState.MODE to S.GRAND_PRIX,
                            TourState.CUP_COUNT to 4, TourState.CUP to cup), cupTracks.getValue(cup))
                    }
                }
            }
        } finally {
            written.forEach { it.delete() }
        }
    }

    /** An original stand-in for a starting-grid capture (no game art). */
    private fun syntheticScene(w: Int, h: Int, sky: Int, ground: Int, course: String): Bitmap {
        val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(b)
        val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
        val horizon = h * 0.42f
        p.shader = android.graphics.LinearGradient(0f, 0f, 0f, horizon, sky, Color.WHITE, android.graphics.Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, w.toFloat(), horizon, p)
        p.shader = null
        p.color = ground
        c.drawRect(0f, horizon, w.toFloat(), h.toFloat(), p)
        // Hills on the horizon.
        p.color = Color.rgb(0x2e, 0x6b, 0x34)
        c.drawOval(-w * 0.2f, horizon - h * 0.06f, w * 0.5f, horizon + h * 0.04f, p)
        c.drawOval(w * 0.45f, horizon - h * 0.08f, w * 1.2f, horizon + h * 0.04f, p)
        // The road narrowing to the horizon, with a start line.
        p.color = Color.rgb(0x5b, 0x5f, 0x66)
        c.drawPath(android.graphics.Path().apply {
            moveTo(w * 0.47f, horizon); lineTo(w * 0.53f, horizon); lineTo(w * 1.1f, h.toFloat()); lineTo(-w * 0.1f, h.toFloat()); close()
        }, p)
        p.color = Color.WHITE
        c.drawRect(w * 0.12f, h * 0.70f, w * 0.88f, h * 0.715f, p)
        // Karts ahead on the grid, small, and the player's kart big and low.
        val kart = { cx: Float, cy: Float, s: Float, color: Int ->
            p.color = color; c.drawRoundRect(cx - s, cy - s * 0.5f, cx + s, cy + s * 0.5f, s * 0.3f, s * 0.3f, p)
            p.color = Color.BLACK; c.drawCircle(cx - s * 0.7f, cy + s * 0.5f, s * 0.25f, p); c.drawCircle(cx + s * 0.7f, cy + s * 0.5f, s * 0.25f, p)
        }
        val unit = minOf(w, h) / 40f
        kart(w * 0.42f, h * 0.52f, unit * 1.2f, Color.rgb(0xd0, 0x30, 0x30))
        kart(w * 0.58f, h * 0.55f, unit * 1.4f, Color.rgb(0x30, 0x90, 0xd0))
        kart(w * 0.38f, h * 0.62f, unit * 2f, Color.rgb(0xe0, 0xc0, 0x20))
        kart(w * 0.64f, h * 0.66f, unit * 2.3f, Color.rgb(0x80, 0x40, 0xa0))
        kart(w * 0.5f, h * 0.9f, unit * 6f, Color.rgb(0xe0, 0x60, 0x20)) // the player's, low in frame
        p.color = 0x99ffffff.toInt()
        p.textSize = unit * 1.6f
        p.textAlign = android.graphics.Paint.Align.CENTER
        c.drawText("TEST SCENE · $course", w / 2f, h * 0.2f, p)
        return b
    }
}
