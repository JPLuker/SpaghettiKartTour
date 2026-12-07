package com.izzy.kart

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Rect
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import com.izzy.kart.TourState.Companion as S

/** Touch menus pick targets directly, and the pause screen is a single layer. */
@RunWith(AndroidJUnit4::class)
class ClassicMenuTest {
    private val goals = mutableListOf<Triple<Int, Int, Boolean>>()
    private val pauses = mutableListOf<Int>()
    private val host = object : TourUi.Host {
        override fun goal(kind: Int, value: Int, confirm: Boolean) { goals += Triple(kind, value, confirm) }
        override fun choosePause(option: Int) { pauses += option }
        override fun names(kind: Int) = if (kind == 0) arrayOf("Mushroom Cup", "Flower Cup") else arrayOf("Luigi Raceway")
        override fun openSettings() {}
        override fun manualDrift(held: Boolean) {}
        override fun swipeDrift() {}
        override fun safeArea(top: Int, bottom: Int, left: Int, right: Int, width: Int, height: Int, rowY: Float) {}
        override val driftButton = true
        override val driftSwipe = true
    }

    private fun state(vararg slots: Pair<Int, Int>) = TourState(IntArray(TourState.SLOT_COUNT).apply { slots.forEach { (k, v) -> this[k] = v } })

    private fun tap(view: View, x: Float, y: Float) {
        val now = SystemClock.uptimeMillis()
        listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP).forEach { action ->
            val e = MotionEvent.obtain(now, now, action, x, y, 0)
            view.dispatchTouchEvent(e)
            e.recycle()
        }
    }

    private fun layout(view: ClassicMenuView, width: Int, height: Int) {
        view.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY))
        view.layout(0, 0, width, height)
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bitmap))
        bitmap.recycle()
    }

    @Test fun tappingANonAdjacentDriverSelectsOnlyThatDriverOnce() {
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val context = InstrumentationRegistry.getInstrumentation().targetContext
            for ((width, height) in listOf(1080 to 2400, 2400 to 1080)) {
                goals.clear()
                val view = ClassicMenuView(context, host)
                view.show(state(TourState.SCREEN to S.DRIVER, TourState.STEP to S.DRIVER_GRID,
                    TourState.GRID_CURSOR to 1), emptyArray(), emptyArray(), Rect())
                layout(view, width, height)
                // Draw order: Back, Settings, then the eight drivers (slot 1..8), then OK.
                val wario = view.hitTargets()[2 + 6]
                tap(view, wario.centerX(), wario.centerY())
                assertEquals(listOf(Triple(S.GOAL_DRIVER, 7, false)), goals)
            }
        }
    }

    @Test fun tappingAModeOrCupChoosesItDirectly() {
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val context = InstrumentationRegistry.getInstrumentation().targetContext
            val view = ClassicMenuView(context, host)
            view.show(state(TourState.SCREEN to S.MODE_MENU, TourState.STEP to S.MAIN_PLAYERS,
                TourState.MODE_COUNT to 2, TourState.MODE_ID0 to S.GRAND_PRIX, (TourState.MODE_ID0 + 1) to S.TIME_TRIALS),
                emptyArray(), emptyArray(), Rect())
            layout(view, 1080, 2400)
            // No legacy L Option / R Data entries: Back, the two modes, Practice Drive, then
            // Achievements and Settings in their own labelled row under it.
            assertEquals(6, view.hitTargets().size)
            val practice = view.hitTargets()[3]
            assertTrue("Practice Drive sits under Time Trials", practice.top > view.hitTargets()[2].top)
            val achievements = view.hitTargets()[4]
            val settings = view.hitTargets()[5]
            assertTrue("Achievements and Settings sit under Practice Drive",
                achievements.top > practice.bottom && settings.top > practice.bottom)
            assertEquals("one row", achievements.top, settings.top, 1f)
            assertTrue(achievements.right < settings.left)
            tap(view, practice.centerX(), practice.centerY())
            assertEquals(listOf(Triple(S.GOAL_PRACTICE, 0, false)), goals)
            goals.clear()
            layout(view, 1080, 2400)
            val timeTrials = view.hitTargets()[2] // Back, Grand Prix, Time Trials
            tap(view, timeTrials.centerX(), timeTrials.centerY())
            assertEquals(emptyList<Triple<Int, Int, Boolean>>(), goals) // shows Begin / Records first
            layout(view, 1080, 2400)
            assertEquals(4, view.hitTargets().size)                     // Back, Settings, Begin, Records
            val begin = view.hitTargets()[2]
            tap(view, begin.centerX(), begin.centerY())
            // One direct action: Time Trials, Begin -> straight to driver select.
            assertEquals(listOf(Triple(S.GOAL_START, S.TIME_TRIALS * 16 + 0, false)), goals)
            // Until the game moves on, the class page stays (no flash of the mode list).
            layout(view, 1080, 2400)
            assertEquals(4, view.hitTargets().size)
            view.show(state(TourState.SCREEN to S.DRIVER), emptyArray(), emptyArray(), Rect())

            goals.clear()
            view.show(state(TourState.SCREEN to S.MODE_MENU, TourState.STEP to S.MAIN_PLAYERS,
                TourState.MODE_COUNT to 2, TourState.MODE_ID0 to S.GRAND_PRIX, (TourState.MODE_ID0 + 1) to S.TIME_TRIALS),
                emptyArray(), emptyArray(), Rect())
            layout(view, 2400, 1080)
            val gp = view.hitTargets()[1]
            assertTrue("landscape controls sit on the left", gp.centerX() < 2400 / 2)
            tap(view, gp.centerX(), gp.centerY())
            layout(view, 2400, 1080)
            val cc150 = view.hitTargets()[2 + 2]                        // 50cc, 100cc, 150cc
            tap(view, cc150.centerX(), cc150.centerY())
            assertEquals(listOf(Triple(S.GOAL_START, S.GRAND_PRIX * 16 + 2, false)), goals)

            goals.clear()
            view.show(state(TourState.SCREEN to S.COURSE_MENU, TourState.STEP to S.COURSE_CUP, TourState.MODE to S.GRAND_PRIX,
                TourState.CUP_COUNT to 2), arrayOf("Mushroom Cup", "Flower Cup"), arrayOf("Luigi Raceway"), Rect())
            layout(view, 1080, 2400)
            val flower = view.hitTargets()[3] // Back, Settings, Mushroom, Flower, Start
            tap(view, flower.centerX(), flower.centerY())
            assertEquals(listOf(Triple(S.GOAL_CUP, 1, false)), goals)
            goals.clear()
            val start = view.hitTargets().last()
            tap(view, start.centerX(), start.centerY())
            assertEquals(listOf(Triple(S.GOAL_COURSE_START, 0 * 16 + 0, false)), goals)
        }
    }

    /**
     * 1103 brief: Quick Race and Multiplayer appear in Game Select as clearly
     * labelled Coming Soon placeholders, with one Multiplayer entry (Local and
     * Online belong in its future submenu). Nothing about them can be started.
     */
    @Test fun gameSelectShowsComingSoonQuickRaceAndOneMultiplayer() {
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val context = InstrumentationRegistry.getInstrumentation().targetContext
            for ((width, height) in listOf(1080 to 2400, 2400 to 1080)) {
                goals.clear()
                val view = ClassicMenuView(context, host)
                view.show(state(TourState.SCREEN to S.MODE_MENU, TourState.STEP to S.MAIN_PLAYERS,
                    TourState.MODE_COUNT to 2, TourState.MODE_ID0 to S.GRAND_PRIX, (TourState.MODE_ID0 + 1) to S.TIME_TRIALS),
                    emptyArray(), emptyArray(), Rect())
                layout(view, width, height)
                val labels = view.drawnButtons.map { it.first }
                assertEquals(listOf("QUICK RACE", "MULTIPLAYER"), view.comingSoonTags)
                assertEquals("one Multiplayer entry", 1, labels.count { it == "MULTIPLAYER" })
                assertTrue("no top-level Local or Online: $labels",
                    labels.none { it.contains("LOCAL") || it.contains("ONLINE") })
                // Playable modes still first, placeholders after them.
                assertEquals(listOf("GRAND PRIX", "TIME TRIALS", "PRACTICE DRIVE", "QUICK RACE", "MULTIPLAYER",
                    "ACHIEVEMENTS", "SETTINGS"), labels)
                // Back, Grand Prix, Time Trials, Practice Drive, Achievements, Settings: placeholders take no taps.
                assertEquals(6, view.hitTargets().size)
                view.hitTargets().forEach {
                    assertTrue("on screen: $it", it.left >= 0 && it.top >= 0 && it.right <= width && it.bottom <= height)
                }
                // Tapping where they are drawn does nothing.
                val practice = view.hitTargets()[3]
                val settingsRow = view.hitTargets()[4]
                val between = (practice.bottom + settingsRow.top) / 2
                tap(view, width * 0.3f, between)
                tap(view, width * 0.2f, between)
                assertEquals(emptyList<Triple<Int, Int, Boolean>>(), goals)
            }
        }
    }

    /** Step 2 menus: GO names only the driver (no weight class); Start Cup has no second line. */
    @Test fun driverAndCupButtonsCarryNoWeightOrSubtitle() {
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val context = InstrumentationRegistry.getInstrumentation().targetContext
            for ((width, height) in listOf(1080 to 2400, 2400 to 1080)) {
                val view = ClassicMenuView(context, host)
                for (driver in 1..8) {
                    view.show(state(TourState.SCREEN to S.DRIVER, TourState.STEP to S.DRIVER_GRID,
                        TourState.GRID_CURSOR to driver), emptyArray(), emptyArray(), Rect())
                    layout(view, width, height)
                    val go = view.drawnButtons.single { it.first == "GO" }
                    assertEquals("GO has no subtitle", null, go.second)
                    val words = view.drawnButtons.joinToString(" ") { "${it.first} ${it.second}" }.lowercase()
                    assertTrue("no weight class: $words", listOf("weight", "light", "medium", "middle", "heavy").none { it in words })
                }
                view.show(state(TourState.SCREEN to S.COURSE_MENU, TourState.STEP to S.COURSE_CUP, TourState.MODE to S.GRAND_PRIX,
                    TourState.CUP_COUNT to 4), arrayOf("Mushroom Cup", "Flower Cup", "Star Cup", "Special Cup"),
                    arrayOf("Luigi Raceway", "Moo Moo Farm", "Koopa Troopa Beach", "Kalimari Desert"), Rect())
                layout(view, width, height)
                val start = view.drawnButtons.single { it.first == "START CUP" }
                assertEquals("Start Cup has no subtitle", null, start.second)
            }
        }
    }

    /** A wide fixture still, as setup's course-art pass leaves one (no game data needed). */
    private val still: Bitmap by lazy {
        Bitmap.createBitmap(2400, 1080, Bitmap.Config.ARGB_8888).apply { eraseColor(android.graphics.Color.rgb(40, 120, 60)) }
    }

    /**
     * 1103 playtest: previews rotated too slowly, and courses without a real
     * picture were shown as the game's tiny preview, enlarged. Now the cup's
     * courses that have a framed still rotate in race order every 2-3 s, the
     * rest are skipped, and a cup with none shows the cup card.
     */
    @Test fun grandPrixPreviewRotatesTheCupsStillsInRaceOrder() {
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val context = InstrumentationRegistry.getInstrumentation().targetContext
            val cups = arrayOf("Mushroom Cup", "Flower Cup", "Star Cup")
            val flower = arrayOf("Toad's Turnpike", "Frappe Snowland", "Choco Mountain", "Mario Raceway")
            val mushroom = arrayOf("Luigi Raceway", "Moo Moo Farm", "Koopa Troopa Beach", "Kalimari Desert")
            val star = arrayOf("Wario Stadium", "Sherbet Land", "Royal Raceway", "Bowser's Castle")
            val have = (mushroom.toList() + flower.toList() - "Frappe Snowland").toSet()
            assertTrue(MenuPictures.HOLD_MS in 2000L..3000L)
            for ((w, h) in listOf(540 to 1200, 1200 to 540)) {
                var time = 1000L
                val view = ClassicMenuView(context, host, stillOverride = { if (it in have) still else null }) { time }
                fun show(cup: Int, names: Array<String>) {
                    view.show(state(TourState.SCREEN to S.COURSE_MENU,
                        TourState.MODE to S.GRAND_PRIX, TourState.CUP_COUNT to 3,
                        TourState.CUP to cup, TourState.COURSE_COUNT to 4), cups, names, Rect())
                    layout(view, w, h)
                }
                (mushroom.toList() + mushroom.first()).forEach { course ->
                    show(0, mushroom)
                    assertEquals(course, view.shownCourse)
                    assertEquals(course, view.shownPreview)
                    time += MenuPictures.HOLD_MS
                }
                show(1, flower)
                assertEquals("no still for Frappe Snowland: skipped", listOf("Toad's Turnpike", "Choco Mountain", "Mario Raceway"),
                    view.shownCupSlides)
                assertEquals(flower.first(), view.shownCourse)
                time += MenuPictures.HOLD_MS
                show(1, flower)
                assertEquals("Choco Mountain", view.shownCourse)
                show(2, star)
                assertNull("no stills: the cup card, never a stand-in picture", view.shownPreview)
                assertTrue(view.shownCupSlides.isEmpty())
            }
        }
    }

    /** Without any captured still (CI has no game data), the picker shows cup cards, not ROM thumbnails. */
    @Test fun withoutStillsTheCupPickerShowsTheCupCard() {
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val context = InstrumentationRegistry.getInstrumentation().targetContext
            val view = ClassicMenuView(context, host, stillOverride = { null })
            view.show(state(TourState.SCREEN to S.COURSE_MENU, TourState.MODE to S.GRAND_PRIX, TourState.CUP_COUNT to 1,
                TourState.CUP to 0, TourState.COURSE_COUNT to 4), arrayOf("Mushroom Cup"),
                arrayOf("Luigi Raceway", "Moo Moo Farm", "Koopa Troopa Beach", "Kalimari Desert"), Rect())
            layout(view, 1080, 2400)
            assertNull(view.shownPreview)
        }
    }

    @Test fun titleRotatesItsStillsAndHasNoCardWithoutThem() {
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val context = InstrumentationRegistry.getInstrumentation().targetContext
            // The title cycles the cup courses by their keys (CourseNames.cupCourses), in cup order.
            val have = listOf("luigi raceway", "choco mountain", "bowser's castle")
            for ((w, h) in listOf(1080 to 2400, 2400 to 1080)) {
                var time = 5000L
                val view = ClassicMenuView(context, host, stillOverride = { if (it in have) still else null }) { time }
                view.show(state(TourState.SCREEN to S.TITLE), emptyArray(), emptyArray(), Rect())
                layout(view, w, h)
                assertEquals("cup order", have, view.shownTitleSlides)
                val seen = mutableListOf<String?>()
                repeat(4) {
                    layout(view, w, h)
                    seen += view.shownTitleCourse
                    time += MenuPictures.HOLD_MS
                }
                assertEquals(have + have.first(), seen)
                val bare = ClassicMenuView(context, host, stillOverride = { null })
                bare.show(state(TourState.SCREEN to S.TITLE), emptyArray(), emptyArray(), Rect())
                layout(bare, w, h)
                assertTrue(bare.shownTitleSlides.isEmpty())
                assertNull(bare.shownTitleCourse)
                assertEquals("still only Play, Settings, Achievements", 3, bare.hitTargets().size)
            }
        }
    }

    /**
     * A full-screen capture is kept about a card's size (SceneStore.MAX_WIDTH),
     * same shape, upright: sharp in the card without holding a full screen per course.
     */
    @Test fun stillsAreStoredAboutACardsSize() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val store = SceneStore.get(context)
        val course = "Zz Stored Size Test Course"
        val (w, h) = 2400 to 1080
        val rgba = ByteArray(w * h * 4)
        for (y in 0 until h) for (x in 0 until w) {
            val i = (y * w + x) * 4
            // GL rows run bottom-up: the first rows are the bottom (green), the last the top (blue).
            val top = y >= h / 2
            rgba[i] = (if (top) 40 else 30).toByte(); rgba[i + 1] = (if (top) 90 else 170).toByte()
            rgba[i + 2] = (if (top) 220 else 60).toByte(); rgba[i + 3] = 0xff.toByte()
        }
        val done = java.util.concurrent.CountDownLatch(1)
        var ok = false
        store.save(rgba, w, h, course) { ok = it; done.countDown() }
        assertTrue(done.await(15, java.util.concurrent.TimeUnit.SECONDS))
        val file = java.io.File(java.io.File(context.filesDir, SceneStore.DIR), "${store.key(course)}_l.webp")
        try {
            assertTrue(ok)
            val still = store.scene(course, portrait = false)!!
            assertEquals(SceneStore.MAX_WIDTH, still.width)
            assertEquals((h * SceneStore.MAX_WIDTH / w).toDouble(), still.height.toDouble(), 1.0)
            val sky = still.getPixel(still.width / 2, 10)
            assertTrue("upright: sky on top", android.graphics.Color.blue(sky) > android.graphics.Color.green(sky))
        } finally {
            file.delete()
        }
    }

    /**
     * 1103 playtest: the cup symbols sat off centre. The game's tiles carry
     * uneven transparent padding; each cup's visible art is now centred in
     * its box, in both orientations, at one shared scale.
     */
    @Test fun cupSymbolsAreCentredByTheirVisibleArt() {
        // Fixture tiles (65x40, like the game's) with the art pushed to different corners of the crop box.
        val placements = mapOf(
            "gTextureMenuMushroomCup" to intArrayOf(24, 5, 33, 17),
            "gTextureMenuFlowerCup" to intArrayOf(30, 8, 41, 20),
            "gTextureMenuStarCup" to intArrayOf(26, 4, 38, 14),
            "gTextureMenuSpecialCup" to intArrayOf(23, 9, 35, 20),
        )
        val tiles = placements.mapValues { (_, a) ->
            Bitmap.createBitmap(65, 40, Bitmap.Config.ARGB_8888).apply {
                for (y in a[1] until a[3]) for (x in a[0] until a[2]) setPixel(x, y, android.graphics.Color.rgb(250, 200, 40))
            }
        }
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val context = InstrumentationRegistry.getInstrumentation().targetContext
            for ((w, h) in listOf(1080 to 2400, 2400 to 1080)) {
                val view = ClassicMenuView(context, host, stillOverride = { null }, tileOverride = { tiles[it] })
                view.show(state(TourState.SCREEN to S.COURSE_MENU, TourState.MODE to S.GRAND_PRIX, TourState.CUP_COUNT to 4,
                    TourState.CUP to 0, TourState.COURSE_COUNT to 4),
                    arrayOf("Mushroom Cup", "Flower Cup", "Star Cup", "Special Cup"),
                    arrayOf("Luigi Raceway", "Moo Moo Farm", "Koopa Troopa Beach", "Kalimari Desert"), Rect())
                layout(view, w, h)
                assertEquals(setOf(0, 1, 2, 3), view.shownCupArt.keys)
                for (kind in 0..3) {
                    val art = view.shownCupArt.getValue(kind)
                    val box = view.shownCupBox.getValue(kind)
                    assertEquals("cup $kind across (${w}x$h)", box.centerX(), art.centerX(), 0.5f)
                    assertEquals("cup $kind down (${w}x$h)", box.centerY(), art.centerY(), 0.5f)
                }
            }
        }
    }

    @Test fun driverGoStartsTheCourseScreenDirectly() {
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val context = InstrumentationRegistry.getInstrumentation().targetContext
            for ((width, height) in listOf(1080 to 2400, 2400 to 1080)) {
                goals.clear()
                val view = ClassicMenuView(context, host)
                view.show(state(TourState.SCREEN to S.DRIVER, TourState.STEP to S.DRIVER_GRID,
                    TourState.GRID_CURSOR to 5), emptyArray(), emptyArray(), Rect())
                layout(view, width, height)
                val go = view.hitTargets().last()
                tap(view, go.centerX(), go.centerY())
                assertEquals(listOf(Triple(S.GOAL_DRIVER_START, 5, false)), goals)
            }
        }
    }

    @Test fun pauseIsOneLayerWithDirectOptions() {
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val context = InstrumentationRegistry.getInstrumentation().targetContext
            val ui = TourUi(context, host)
            ui.attach(GestureSurface(context, TourGesture(), { false }, {}, {}))
            ui.root.measure(View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(2400, View.MeasureSpec.EXACTLY))
            ui.root.layout(0, 0, 1080, 2400)
            ui.update(state(TourState.SCREEN to S.PAUSED, TourState.MODE to S.GRAND_PRIX), driving = false)
            // Only the game-art pause screen is showing: no sheet, no race controls, no steering layer.
            val shown = (0 until ui.root.childCount).map { ui.root.getChildAt(it) }.filter { it.visibility == View.VISIBLE }
            assertEquals(1, shown.size)
            val pause = shown.single() as ClassicMenuView
            layout(pause, 1080, 2400)
            // Grand Prix: CONTINUE GAME, QUIT, SETTINGS.
            assertEquals(3, pause.hitTargets().size)
            val resume = pause.hitTargets()[0]
            tap(pause, resume.centerX(), resume.centerY())
            assertEquals(listOf(0), pauses)
        }
    }

    @Test fun titleStartsOnlyFromPlay() {
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val context = InstrumentationRegistry.getInstrumentation().targetContext
            for ((width, height) in listOf(1080 to 2400, 2400 to 1080)) {
                goals.clear()
                val view = ClassicMenuView(context, host)
                view.show(state(TourState.SCREEN to S.TITLE), emptyArray(), emptyArray(), Rect())
                layout(view, width, height)
                // Play, Settings and Achievements, nothing that covers the screen.
                val targets = view.hitTargets()
                assertEquals(3, targets.size)
                targets.forEach { assert(it.width() < width * 0.7f && it.height() < height * 0.5f) }
                tap(view, width * 0.5f, height * 0.04f)
                assertEquals(emptyList<Triple<Int, Int, Boolean>>(), goals)
                val play = targets[0]
                tap(view, play.centerX(), play.centerY())
                assertEquals(listOf(Triple(S.GOAL_PRESS, S.A, false)), goals)
            }
        }
    }
}
