package com.izzy.kart

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Rect
import android.view.View
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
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
        override fun minimapPlaced(left: Float, top: Float) { minimapSpot = left to top }
        override val driftButton = true
        override val driftSwipe = true
        override var tourDrift = false
    }
    /** Where the game would draw its minimap (top-left, fractions), for the stand-in. */
    private var minimapSpot: Pair<Float, Float>? = null
    private val sizes = listOf("portrait" to (1080 to 2400), "landscape" to (2400 to 1080))
    // A Pixel's status bar and cutout, so safe areas show.
    private fun safe(portrait: Boolean) = if (portrait) Rect(0, 132, 0, 63) else Rect(132, 0, 0, 63)

    private fun state(vararg slots: Pair<Int, Int>) =
        TourState(IntArray(TourState.SLOT_COUNT).apply { slots.forEach { (k, v) -> this[k] = v } })

    private fun save(name: String, view: View, w: Int, h: Int, background: Int = Color.BLACK, verifySceneVisible: Boolean = false) {
        view.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY))
        view.layout(0, 0, w, h)
        val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(background)
        view.draw(canvas)
        if (verifySceneVisible) {
            for (y in listOf(2, h - 3)) {
                val pixel = bitmap.getPixel(w / 2, y)
                assertEquals("The finish overlay must leave the native scene visible", background, pixel)
            }
        }
        FileOutputStream(File(dir, "$name.png")).use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bitmap.recycle()
    }

    @Test fun captureWhatsNewOverlay() {
        androidx.test.core.app.ActivityScenario.launch(LauncherActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                val notice = VersionNotice(BuildConfig.VERSION_CODE.toLong(), BuildConfig.VERSION_NAME, true)
                    .dialog(activity) {}
                notice.show()
                val overlay = requireNotNull(notice.window!!.decorView.findViewWithTag<View>("update-overlay"))
                val menu = ClassicMenuView(activity, host)
                for ((shape, size) in sizes) {
                    val (w, h) = size
                    menu.show(state(TourState.SCREEN to S.MODE_MENU), emptyArray(), emptyArray(), safe(h > w))
                    for (view in listOf(menu, overlay)) {
                        view.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
                            View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY))
                        view.layout(0, 0, w, h)
                    }
                    val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                    val canvas = Canvas(bitmap)
                    menu.draw(canvas)
                    val menuPixel = bitmap.getPixel(w / 2, h - 8)
                    overlay.draw(canvas)
                    val behind = bitmap.getPixel(w / 2, h - 8)
                    assertTrue("the game is dimmed, not replaced", behind != menuPixel && behind != Color.BLACK)
                    FileOutputStream(File(dir, "whats_new_$shape.png")).use {
                        bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
                    }
                    bitmap.recycle()
                }
                notice.dismiss()
            }
        }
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
                shot("02_game_select", state(*modes), tapIndex = 2)   // and the separate Single Player screen
                shot("03_driver_select", state(TourState.SCREEN to S.DRIVER, TourState.STEP to S.DRIVER_GRID,
                    TourState.GRID_CURSOR to 1))
                shot("04_course_select", state(TourState.SCREEN to S.COURSE_MENU, TourState.MODE to S.GRAND_PRIX,
                    TourState.CUP_COUNT to 4, TourState.CUP to 0), host.names(0), host.names(1))
                shot("05_pause", state(TourState.SCREEN to S.PAUSED, TourState.MODE to S.GRAND_PRIX))
            }
        }
        assertTrue(dir.list().orEmpty().isNotEmpty())
    }

    /** A real window rendering an ordered engine-state fixture. The runner records its surface. */
    @Test fun finishMotionPortrait() = finishMotion(android.content.pm.ActivityInfo.SCREEN_ORIENTATION_PORTRAIT)

    @Test fun finishMotionLandscape() = finishMotion(android.content.pm.ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE)

    private fun finishMotion(orientation: Int) {
        androidx.test.core.app.ActivityScenario.launch(LauncherActivity::class.java).use { scenario ->
            scenario.onActivity { it.requestedOrientation = orientation }
            val expected = if (orientation == android.content.pm.ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE)
                android.content.res.Configuration.ORIENTATION_LANDSCAPE
            else android.content.res.Configuration.ORIENTATION_PORTRAIT
            val deadline = android.os.SystemClock.elapsedRealtime() + 5000L
            var settled = false
            do {
                scenario.onActivity { settled = it.resources.configuration.orientation == expected }
                if (!settled) android.os.SystemClock.sleep(100)
            } while (!settled && android.os.SystemClock.elapsedRealtime() < deadline)
            check(settled) { "Fixture orientation did not settle" }
            lateinit var ui: TourUi
            scenario.onActivity { activity ->
                ui = TourUi(activity, host)
                ui.attach(GestureSurface(activity, TourGesture(), { true }, {}, {}))
                activity.setContentView(ui.root)
                ui.update(state(TourState.SCREEN to S.RACE, TourState.STARTED to 1,
                    TourState.MODE to S.GRAND_PRIX, TourState.RACE_STATE to S.RACE_IN_PROGRESS,
                    TourState.LAP to 3, TourState.PLACE to 2), true)
            }
            val recording = InstrumentationRegistry.getArguments().getString("recordFinishMotion") == "true"
            if (recording) android.util.Log.i("KartFinishMotion", "Ready to record")
            android.os.SystemClock.sleep(if (recording) 2500L else 500L)
            for (phase in listOf(S.RESULTS_FINISHING, S.RESULTS_COUNTING, S.RESULTS_READY, S.RESULTS_ADVANCING)) {
                scenario.onActivity {
                    val rows = standings(2).map { (slot, value) ->
                        val total = (slot - TourState.STANDINGS) % TourState.STANDING_FIELDS == 3
                        slot to if (total && phase < S.RESULTS_READY) 0 else value
                    }.toTypedArray()
                    ui.update(state(TourState.SCREEN to S.RESULTS, TourState.MODE to S.GRAND_PRIX,
                        TourState.CUP_RACE to 1, TourState.RESULTS_PHASE to phase,
                        TourState.PLACE to 2, *rows), false)
                }
                android.os.SystemClock.sleep(650)
            }
            if (recording) android.os.SystemClock.sleep(5000L)
        }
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
                val racing = arrayOf(TourState.SCREEN to S.RACE, TourState.STARTED to 1, TourState.MODE to S.GRAND_PRIX,
                    TourState.RACE_STATE to S.RACE_IN_PROGRESS, TourState.LAP to 2, TourState.TIME to 8345,
                    TourState.PLACE to 2)
                ui.update(state(*racing, TourState.SPEED to 0), true)
                Thread.sleep(450)
                ui.update(state(*racing, TourState.SPEED to 0), true)
                save("07_race_hud_reverse_$label", ui.root, w, h, Color.rgb(0x3a, 0x44, 0x52))
                // Countdown: REV from the first light, no timing hint; the item box
                // (the game draws its item window inside it: a stand-in here).
                ui.update(state(TourState.SCREEN to S.RACE, TourState.RACE_STATE to S.RACE_STAGING,
                    TourState.MODE to S.GRAND_PRIX, TourState.LIGHTS to 1, TourState.LAP to 1), true)
                saveWithItem("06b_countdown_rev_$label", ui, w, h)
                ui.update(state(*racing, TourState.SPEED to 40, TourState.HELD_ITEM to S.ITEM_GREEN_SHELL,
                    TourState.USABLE_ITEM to S.ITEM_GREEN_SHELL), true)
                saveWithItem("07b_race_hud_item_box_$label", ui, w, h)
                // Triple shells out and orbiting: the box stays, with the count.
                ui.update(state(*racing, TourState.SPEED to 40, TourState.USABLE_ITEM to S.ITEM_TRIPLE_RED_SHELL,
                    TourState.ITEM_COUNT to 2), true)
                saveWithItem("07c_race_hud_triple_shells_$label", ui, w, h)

                // Grand Prix results, the app's own layout: counting (no button),
                // ready (Next Race), moving on (no button), and a lost race
                // (Retry / Quit Cup).
                fun results(phase: Int, place: Int, vararg more: Pair<Int, Int>) =
                    state(TourState.SCREEN to S.RESULTS, TourState.MODE to S.GRAND_PRIX, TourState.CUP_RACE to 1,
                        TourState.RESULTS_PHASE to phase, TourState.PLACE to place, *standings(place), *more)
                ui.update(results(S.RESULTS_FINISHING, 2), false)
                save("07b_final_placement_$label", ui.root, w, h, Color.MAGENTA, verifySceneVisible = true)
                ui.update(results(S.RESULTS_COUNTING, 2), false)
                save("08_results_counting_$label", ui.root, w, h, Color.rgb(0x3a, 0x44, 0x52))
                ui.update(results(S.RESULTS_READY, 2), false)
                save("08b_results_ready_$label", ui.root, w, h, Color.rgb(0x3a, 0x44, 0x52))
                ui.update(results(S.RESULTS_ADVANCING, 2), false)
                save("08c_results_moving_on_$label", ui.root, w, h, Color.rgb(0x3a, 0x44, 0x52))
                ui.update(state(TourState.SCREEN to S.RACE, TourState.MODE to S.GRAND_PRIX), true)
                ui.update(results(S.RESULTS_LOST, 6,
                    TourState.RESULT_OPTIONS to ((1 shl S.RESULT_RETRY) or (1 shl S.RESULT_QUIT))), false)
                save("08d_results_lost_$label", ui.root, w, h, Color.rgb(0x3a, 0x44, 0x52))

                // Practice Drive on its way in (from Game Select or the tutorial offer): the
                // loading cover over the game's course screen, then the race's own banner.
                ui.update(state(TourState.SCREEN to S.COURSE_MENU, TourState.MODE to S.TIME_TRIALS,
                    TourState.PRACTICE_LOADING to 1), false)
                save("17_practice_loading_$label", ui.root, w, h)
                ui.update(state(TourState.SCREEN to S.RACE, TourState.MODE to S.TIME_TRIALS, TourState.PRACTICE to 1,
                    TourState.RACE_STATE to S.RACE_SETUP), false)
                save("17b_practice_banner_$label", ui.root, w, h, Color.rgb(0x3a, 0x44, 0x52))
                val redLight = state(TourState.SCREEN to S.RACE, TourState.PRACTICE to 1,
                    TourState.RACE_STATE to S.RACE_STAGING, TourState.LIGHTS to 1)
                ui.update(redLight, true)
                ui.coach(redLight, 0)
                save("17c_tutorial_controls_$label", ui.root, w, h, Color.rgb(0x3a, 0x44, 0x52))
                ui.coach(state(TourState.SCREEN to S.MODE_MENU), 0)
                // Practice Drive's lessons, as driven by the real coach: the opening panel (no
                // item control, even with the game reporting Time Trials' mushroom), then the
                // item lesson with the green shell's item box.
                val practicing = arrayOf(TourState.SCREEN to S.RACE, TourState.MODE to S.TIME_TRIALS, TourState.PRACTICE to 1,
                    TourState.RACE_STATE to S.RACE_IN_PROGRESS)
                val mushroom = arrayOf(TourState.HELD_ITEM to S.ITEM_TRIPLE_MUSHROOM, TourState.USABLE_ITEM to S.ITEM_TRIPLE_MUSHROOM)
                fun lesson(vararg extra: Pair<Int, Int>, steer: Int = 0) {
                    ui.update(state(*practicing, *extra), true)
                    ui.coach(state(*practicing, *extra), steer)
                }
                lesson(*mushroom)
                assertTrue("opening panel", ui.coachStep == PracticeCoach.Step.READY && !ui.itemBoxShown)
                save("18_practice_opening_$label", ui.root, w, h, Color.rgb(0x3a, 0x44, 0x52))
                lesson(*mushroom, TourState.STARTED to 1)
                lesson(*mushroom, TourState.STARTED to 1, steer = -80)
                lesson(*mushroom, TourState.STARTED to 1, steer = 80)
                repeat(8) { lesson(*mushroom, TourState.STARTED to 1, TourState.DRIFTING to 1) }
                lesson(TourState.STARTED to 1, TourState.HELD_ITEM to S.ITEM_GREEN_SHELL, TourState.USABLE_ITEM to S.ITEM_GREEN_SHELL)
                lesson(TourState.STARTED to 1, TourState.HELD_ITEM to S.ITEM_GREEN_SHELL, TourState.USABLE_ITEM to S.ITEM_GREEN_SHELL)
                assertTrue("item lesson", ui.coachStep == PracticeCoach.Step.FORWARD && ui.itemBoxShown)
                save("18b_practice_item_lesson_$label", ui.root, w, h, Color.rgb(0x3a, 0x44, 0x52))
                ui.update(state(TourState.SCREEN to S.MODE_MENU), false)
                ui.coach(state(TourState.SCREEN to S.MODE_MENU), 0)
            }
        }
    }

    /**
     * This alpha's additions: Tour-style drift (Steer control, Practice
     * Drive's steer and drift lessons), a Time Trial split, and Quick Race's
     * Race Again / Change Track results, in both orientations.
     */
    @Test fun captureTourDriftSplitsAndQuickRace() {
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val prefs = context.getSharedPreferences("com.izzy.kart.splits", android.content.Context.MODE_PRIVATE)
            val track = Color.rgb(0x3a, 0x44, 0x52)
            try {
                for ((label, size) in sizes) {
                    val (w, h) = size
                    host.tourDrift = true
                    val ui = TourUi(context, host)
                    ui.attach(GestureSurface(context, TourGesture().apply { tourDrift = true }, { true }, {}, {}))
                    ui.root.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
                        View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY))
                    ui.root.layout(0, 0, w, h)
                    val racing = arrayOf(TourState.SCREEN to S.RACE, TourState.STARTED to 1, TourState.MODE to S.GRAND_PRIX,
                        TourState.RACE_STATE to S.RACE_IN_PROGRESS, TourState.LAP to 2, TourState.TIME to 8345,
                        TourState.PLACE to 3, TourState.USABLE_ITEM to S.ITEM_GREEN_SHELL)
                    ui.update(state(*racing), true)
                    assertTrue(ui.steerPadShown && !ui.driftButtonShown)
                    saveWithItem("19_tour_drift_race_$label", ui, w, h)

                    val practicing = arrayOf(TourState.SCREEN to S.RACE, TourState.MODE to S.TIME_TRIALS,
                        TourState.PRACTICE to 1, TourState.RACE_STATE to S.RACE_IN_PROGRESS, TourState.STARTED to 1)
                    fun lesson(steer: Int = 0, vararg extra: Pair<Int, Int>) {
                        ui.update(state(*practicing, *extra), true)
                        ui.coach(state(*practicing, *extra), steer)
                    }
                    lesson()
                    assertEquals(PracticeCoach.Step.STEER, ui.coachStep)
                    save("19b_tour_drift_lesson_steer_$label", ui.root, w, h, track)
                    lesson(-80); lesson(80)
                    assertEquals(PracticeCoach.Step.DRIFT, ui.coachStep)
                    save("19c_tour_drift_lesson_drift_$label", ui.root, w, h, track)
                    ui.update(state(TourState.SCREEN to S.MODE_MENU), false)
                    ui.coach(state(TourState.SCREEN to S.MODE_MENU), 0)
                    host.tourDrift = false

                    // Time Trials: a lap ahead of the best run, then one behind.
                    prefs.edit().clear().putString(SplitBook.key("Luigi Raceway", 0), "3000,6000,9000").commit()
                    fun tt(vararg splits: Int) = state(TourState.SCREEN to S.RACE, TourState.STARTED to 1,
                        TourState.MODE to S.TIME_TRIALS, TourState.RACE_STATE to S.RACE_IN_PROGRESS,
                        TourState.LAP to splits.size + 1, TourState.TIME to splits.last() + 120,
                        TourState.SPLIT1 to splits.getOrElse(0) { -1 }, TourState.SPLIT2 to splits.getOrElse(1) { -1 },
                        TourState.SPLIT3 to splits.getOrElse(2) { -1 })
                    ui.update(state(TourState.SCREEN to S.RACE, TourState.MODE to S.TIME_TRIALS,
                        TourState.RACE_STATE to S.RACE_STAGING), true)
                    ui.update(state(TourState.SCREEN to S.RACE, TourState.MODE to S.TIME_TRIALS,
                        TourState.RACE_STATE to S.RACE_IN_PROGRESS, TourState.STARTED to 1), true)
                    ui.update(tt(2958), true)
                    assertEquals("LAP 1  -0.42 AHEAD", ui.splitText)
                    save("20_tt_split_ahead_$label", ui.root, w, h, track)
                    ui.update(tt(2958, 6105), true)
                    assertEquals("LAP 2  +1.05 BEHIND", ui.splitText)
                    save("20b_tt_split_behind_$label", ui.root, w, h, track)
                    ui.update(state(TourState.SCREEN to S.MODE_MENU), false)

                    // Quick Race results: Race Again and Change Track.
                    ui.update(state(TourState.SCREEN to S.RACE, TourState.MODE to S.GRAND_PRIX, TourState.QUICK_RACE to 1), true)
                    ui.update(state(TourState.SCREEN to S.RESULTS, TourState.MODE to S.GRAND_PRIX, TourState.QUICK_RACE to 1,
                        TourState.RESULTS_PHASE to S.RESULTS_READY, TourState.PLACE to 2, *standings(2)), false)
                    save("21_quick_race_results_$label", ui.root, w, h, track)
                    ui.update(state(TourState.SCREEN to S.MODE_MENU), false)
                }
            } finally {
                host.tourDrift = false
                prefs.edit().clear().commit()
            }
        }
    }

    /**
     * ROM setup while it prepares the game: the real setup screen, put in its
     * Preparing state at 42% (no ROM is used or written), in portrait and then
     * landscape. Skipped on a device that already has game data.
     */
    /** The real Settings screen, opened over the launcher: each section, top and bottom, portrait and landscape. */
    @Test fun captureSettings() {
        androidx.test.core.app.ActivityScenario.launch(LauncherActivity::class.java).use { scenario ->
            var screen: SettingsScreen? = null
            scenario.onActivity { activity -> screen = SettingsScreen(activity, TourSettings(activity)).also { it.show() } }
            for ((label, orientation) in listOf("portrait" to android.content.pm.ActivityInfo.SCREEN_ORIENTATION_PORTRAIT,
                    "landscape" to android.content.pm.ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE)) {
                scenario.onActivity { it.requestedOrientation = orientation }
                android.os.SystemClock.sleep(2500)
                GameSettings.sections.forEachIndexed { index, section ->
                    val name = "19_settings_${index}_${section.title.lowercase().replace(Regex("[^a-z0-9]+"), "_")}"
                    scenario.onActivity { screen!!.showSection(index) }
                    android.os.SystemClock.sleep(500)
                    scenario.onActivity { grab(screen!!.root!!.rootView, "${name}_$label") }
                    // The end of a long section too, scrolled the way a finger would.
                    var scrolled = false
                    scenario.onActivity {
                        val list = screen!!.root!!.let { r -> findScroll(r) }
                        if (list != null && list.canScrollVertically(1)) {
                            list.fullScroll(View.FOCUS_DOWN)
                            scrolled = true
                        }
                    }
                    if (scrolled) {
                        android.os.SystemClock.sleep(500)
                        scenario.onActivity { grab(screen!!.root!!.rootView, "${name}_end_$label") }
                    }
                }
            }
        }
        assertTrue(dir.list().orEmpty().any { it.startsWith("19_settings_") })
    }

    @Test fun capturePublicAlphaNotice() {
        androidx.test.core.app.ActivityScenario.launch(LauncherActivity::class.java).use { scenario ->
            for ((label, orientation) in listOf("portrait" to android.content.pm.ActivityInfo.SCREEN_ORIENTATION_PORTRAIT,
                    "landscape" to android.content.pm.ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE)) {
                scenario.onActivity { it.requestedOrientation = orientation }
                android.os.SystemClock.sleep(2500)
                lateinit var notice: android.app.AlertDialog
                scenario.onActivity { notice = AlphaNotice(it, "screenshot").dialog(it) {}.apply { show() } }
                InstrumentationRegistry.getInstrumentation().waitForIdleSync()
                scenario.onActivity {
                    grab(notice.window!!.decorView, "20_public_alpha_notice_$label")
                    notice.dismiss()
                }
            }
        }
    }

    private fun findScroll(v: View): android.widget.ScrollView? = when (v) {
        is android.widget.ScrollView -> v
        is android.view.ViewGroup -> (0 until v.childCount).firstNotNullOfOrNull { findScroll(v.getChildAt(it)) }
        else -> null
    }

    /** Saves what a window shows, as drawn on the device (not re-laid out). */
    private fun grab(window: View, name: String) {
        val bitmap = Bitmap.createBitmap(window.width, window.height, Bitmap.Config.ARGB_8888)
        window.draw(Canvas(bitmap))
        FileOutputStream(File(dir, "$name.png")).use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bitmap.recycle()
    }

    @Test fun captureSetupScreen() {
        org.junit.Assume.assumeFalse("A ROM or game archive is already here",
            GameAssets.romFile(context).exists() || GameAssets.gameArchive(context).exists())
        androidx.test.core.app.ActivityScenario.launch(LauncherActivity::class.java).use { scenario ->
            // Wait for the screen to settle on the ROM picker (bundled files staged).
            val deadline = android.os.SystemClock.uptimeMillis() + 90_000
            var ready = false
            while (!ready && android.os.SystemClock.uptimeMillis() < deadline) {
                scenario.onActivity { activity ->
                    fun shown(v: View): Boolean = when (v) {
                        is AngledButtonView -> v.label == "CHOOSE ROM FILE" && v.isShown
                        is android.view.ViewGroup -> (0 until v.childCount).any { shown(v.getChildAt(it)) }
                        else -> false
                    }
                    ready = shown(activity.window.decorView)
                }
                if (!ready) android.os.SystemClock.sleep(250)
            }
            try {
                SetupJob.update(SetupJob.State(SetupJob.Phase.EXTRACTING, 42))
                // The screen follows the job from onResume (as when coming back
                // to a running setup): pause and resume it so it shows this state.
                scenario.moveToState(androidx.lifecycle.Lifecycle.State.STARTED)
                scenario.moveToState(androidx.lifecycle.Lifecycle.State.RESUMED)
                for ((label, orientation) in listOf("portrait" to android.content.pm.ActivityInfo.SCREEN_ORIENTATION_PORTRAIT,
                        "landscape" to android.content.pm.ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE)) {
                    scenario.onActivity { it.requestedOrientation = orientation }
                    android.os.SystemClock.sleep(2000)
                    scenario.onActivity { activity ->
                        val decor = activity.window.decorView
                        val bitmap = Bitmap.createBitmap(decor.width, decor.height, Bitmap.Config.ARGB_8888)
                        decor.draw(Canvas(bitmap))
                        FileOutputStream(File(dir, "16_setup_preparing_$label.png")).use {
                            bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
                        }
                        bitmap.recycle()
                    }
                }
                // The job state is the test's own: put it back and check the
                // screen really showed the Preparing state.
                var shown = ""
                scenario.onActivity { activity ->
                    fun texts(v: View): List<String> = when (v) {
                        is android.widget.TextView -> listOf(v.text.toString())
                        is android.view.ViewGroup -> (0 until v.childCount).flatMap { texts(v.getChildAt(it)) }
                        else -> emptyList()
                    }
                    shown = texts(activity.window.decorView).joinToString(" | ")
                }
                assertTrue("setup screen shows Preparing: $shown", "Preparing your game" in shown && "42%" in shown)
                assertTrue("no course-art step: $shown", "course art" !in shown.lowercase())
                assertTrue("no Skip anywhere in setup: $shown", "SKIP" !in shown.uppercase())
            } finally {
                SetupJob.update(SetupJob.State(SetupJob.Phase.IDLE))
                scenario.onActivity { it.requestedOrientation = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED }
            }
        }
    }

    /** A race standings snapshot with the player (Mario) finishing [place], as the engine reports it. */
    private fun standings(place: Int): Array<Pair<Int, Int>> {
        val order = (1..7).toMutableList().apply { add((place - 1).coerceIn(0, 7), 0) } // characters by finish
        val cup = intArrayOf(15, 12, 9, 6, 6, 4, 1, 0)
        val points = intArrayOf(9, 6, 3, 1)
        return order.flatMapIndexed { rank, character ->
            val base = TourState.STANDINGS + rank * TourState.STANDING_FIELDS
            val scored = rank < 4 && place <= 4
            listOf(base to character, (base + 1) to ((if (character == 0) 1 else 0) or (if (scored) 2 else 0)),
                (base + 2) to (if (scored) points[rank] else 0), (base + 3) to cup[rank])
        }.toTypedArray()
    }

    /** The overlay with a stand-in for the game's item window where the game draws it (no ROM here). */
    private fun saveWithItem(name: String, ui: TourUi, w: Int, h: Int) {
        ui.root.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY))
        ui.root.layout(0, 0, w, h)
        val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(Color.rgb(0x3a, 0x44, 0x52))
        val box = ui.itemBoxBounds()
        if (ui.itemBoxShown && box.width() > 0) {
            val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
            // The stock window is 40x32, fitted and centred in the box.
            val scale = minOf(box.width() / 40f, box.height() / 32f)
            val iw = 40 * scale
            val ih = 32 * scale
            val r = android.graphics.RectF(box.exactCenterX() - iw / 2, box.exactCenterY() - ih / 2,
                box.exactCenterX() + iw / 2, box.exactCenterY() + ih / 2)
            paint.color = 0xcc1d2a6b.toInt()
            canvas.drawRect(r, paint)
            paint.style = android.graphics.Paint.Style.STROKE
            paint.strokeWidth = scale * 2
            paint.color = Color.WHITE
            canvas.drawRect(r, paint)
            paint.style = android.graphics.Paint.Style.FILL
            paint.color = Color.rgb(0x2e, 0xb8, 0x4a)
            canvas.drawCircle(r.centerX(), r.centerY(), ih * 0.28f, paint)
            paint.color = Color.WHITE
            paint.textSize = scale * 4.5f
            paint.textAlign = android.graphics.Paint.Align.CENTER
            canvas.drawText("game's item window", r.centerX(), r.bottom - scale * 2.5f, paint)
        }
        // The game's minimap, a stand-in at the spot the overlay reserves for it
        // (about 64 canvas units: a third of the 4:3 canvas's height).
        minimapSpot?.let { (fx, fy) ->
            val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
            val unit = if (h > w) w / 320f else h / 240f
            val r = android.graphics.RectF(fx * w, fy * h, fx * w + 64 * unit, fy * h + 64 * unit)
            paint.color = 0x55ffffff
            canvas.drawRoundRect(r, 12f, 12f, paint)
            paint.color = Color.WHITE
            paint.textSize = 10 * unit
            paint.textAlign = android.graphics.Paint.Align.CENTER
            canvas.drawText("minimap", r.centerX(), r.centerY(), paint)
        }
        ui.root.draw(canvas)
        FileOutputStream(File(dir, "$name.png")).use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bitmap.recycle()
    }

    @Test fun originalCoursePreviewFillsTheFrameWhenAvailable() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val box = android.graphics.RectF(0f, 0f, 320f, 180f)
            val preview = Bitmap.createBitmap(128, 78, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.GREEN) }
            val framed = Bitmap.createBitmap(320, 180, Bitmap.Config.ARGB_8888)
            val fallback = Bitmap.createBitmap(320, 180, Bitmap.Config.ARGB_8888)
            val kit = UiKit.get(context)
            CourseCards.draw(android.graphics.Canvas(framed), kit, box, "moo moo farm", preview = preview)
            CourseCards.draw(android.graphics.Canvas(fallback), kit, box, "moo moo farm")
            assertEquals(Color.GREEN, framed.getPixel(160, 12))
            assertTrue(fallback.getPixel(160, 12) != Color.GREEN)
        }
    }

    /**
     * The menus with the art they ship with, and the title with a picture the
     * player chose. There is no ROM or capture here: the "chosen picture" is a
     * synthetic 640x480 race scene drawn below (sky above, road below, karts,
     * stamped TEST SCENE), handed to the title as TitleArt would, the size and
     * layout of the still Joseph will choose on his phone (which is never in
     * the APK or the source). A fixture bitmap exercises the course photo
     * path, while other shots preserve the fallback; the cup symbols are original fixture tiles (no game art) with uneven
     * transparent padding, to show each is centred in both orientations.
     */
    @Test fun captureMenusWithTheirArt() {
        val modes = arrayOf(TourState.SCREEN to S.MODE_MENU, TourState.MODE_COUNT to 2,
            TourState.MODE_ID0 to S.GRAND_PRIX, (TourState.MODE_ID0 + 1) to S.TIME_TRIALS)
        val cupTracks = mapOf(
            0 to arrayOf("Luigi Raceway", "Moo Moo Farm", "Koopa Troopa Beach", "Kalimari Desert"),
            1 to arrayOf("Toad's Turnpike", "Frappe Snowland", "Choco Mountain", "Mario Raceway"),
            3 to arrayOf("D.K.'s Jungle Parkway", "Yoshi Valley", "Banshee Boardwalk", "Rainbow Road"))
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            for ((label, size) in sizes) {
                val (w, h) = size
                val portrait = h > w
                fun shot(name: String, s: TourState, tracks: Array<String> = emptyArray(), picture: Bitmap? = null) {
                    val fixture = if (name == "14_cup_mushroom_cards") syntheticScene(128, 78,
                        Color.rgb(0x35, 0x85, 0xc6), Color.rgb(0x6d, 0x89, 0x3f), "test preview") else null
                    val view = ClassicMenuView(context, host, titleOverride = picture?.let { chosenPicture -> { chosenPicture } },
                        tileOverride = { fixtureCupTiles[it] },
                        coursePreviewOverride = { key -> if (key == "gTextureCoursePreviewLuigiRaceway") fixture else null })
                    view.show(s, arrayOf("Mushroom Cup", "Flower Cup", "Star Cup", "Special Cup"), tracks, safe(portrait))
                    save("${name}_$label", view, w, h)
                }
                shot("11_title_cover_default", state(TourState.SCREEN to S.TITLE))
                shot("12_game_select", state(*modes))
                for ((cup, name) in listOf(0 to "14_cup_mushroom_cards", 1 to "15_cup_flower_cards", 3 to "16_cup_special_cards")) {
                    shot(name, state(TourState.SCREEN to S.COURSE_MENU, TourState.MODE to S.GRAND_PRIX,
                        TourState.CUP_COUNT to 4, TourState.CUP to cup), cupTracks.getValue(cup))
                }
                shot("16b_course_tt_card", state(TourState.SCREEN to S.COURSE_MENU, TourState.MODE to S.TIME_TRIALS,
                    TourState.CUP_COUNT to 4, TourState.CUP to 3, TourState.COURSE to 1), cupTracks.getValue(3))
            }
        }
    }

    /**
     * Stand-ins for the game's 65x40 cup tiles: a plain gold disc on a
     * coloured base, each pushed to a different corner of the crop box the
     * menus take, so off-centre drawing would show.
     */
    private val fixtureCupTiles: Map<String, Bitmap> by lazy {
        val offsets = mapOf(
            "gTextureMenuMushroomCup" to (24 to 5), "gTextureMenuFlowerCup" to (30 to 8),
            "gTextureMenuStarCup" to (26 to 4), "gTextureMenuSpecialCup" to (23 to 9))
        val bases = listOf(Color.rgb(0xd8, 0x30, 0x30), Color.rgb(0xe0, 0x80, 0x20), Color.rgb(0xe8, 0xc0, 0x20),
            Color.rgb(0x40, 0x70, 0xe0))
        offsets.entries.mapIndexed { i, (name, at) ->
            val b = Bitmap.createBitmap(65, 40, Bitmap.Config.ARGB_8888)
            val c = Canvas(b)
            val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
            val (x, y) = at
            p.color = Color.rgb(0xf5, 0xc8, 0x30)
            c.drawOval(x.toFloat(), y.toFloat(), x + 11f, y + 9f, p)
            p.color = bases[i]
            c.drawRect(x + 3f, y + 9f, x + 8f, y + 11f, p)
            name to b
        }.toMap()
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
