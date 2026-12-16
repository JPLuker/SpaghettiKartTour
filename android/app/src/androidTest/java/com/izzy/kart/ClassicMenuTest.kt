package com.izzy.kart

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Rect
import android.graphics.RectF
import android.os.SystemClock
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

/** Touch menus pick targets directly, and the pause screen is a single layer. */
@RunWith(AndroidJUnit4::class)
class ClassicMenuTest {
    private val goals = mutableListOf<Triple<Int, Int, Boolean>>()
    private var tutorialChoice: Int? = null
    private val pauses = mutableListOf<Int>()
    private val opened = mutableListOf<String>()
    private val host = object : TourUi.Host {
        override fun goal(kind: Int, value: Int, confirm: Boolean) { goals += Triple(kind, value, confirm) }
        override fun choosePause(option: Int) { pauses += option }
        override fun names(kind: Int) = if (kind == 0) arrayOf("Mushroom Cup", "Flower Cup") else arrayOf("Luigi Raceway")
        override fun openSettings() { opened += "settings" }
        override fun openSocial() { opened += "social" }
        override fun openAchievements() { opened += "achievements" }
        override fun manualDrift(held: Boolean) {}
        override fun swipeDrift() {}
        override fun safeArea(top: Int, bottom: Int, left: Int, right: Int, width: Int, height: Int, rowY: Float) {}
        override val tutorialControlChoice get() = tutorialChoice
        override fun chooseTutorialControls(style: Int) { tutorialChoice = style }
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

    @Test fun firstLaunchTitleStartsOnATapAndThenHoldsGameSelectForOnboarding() {
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val context = InstrumentationRegistry.getInstrumentation().targetContext
            val ui = TourUi(context, host)
            ui.attach(GestureSurface(context, TourGesture(), { false }, {}, {}))
            val menu = (0 until ui.root.childCount).map(ui.root::getChildAt)
                .filterIsInstance<ClassicMenuView>().single()
            for ((width, height) in listOf(1080 to 2400, 2400 to 1080)) {
                goals.clear()
                val prompts = StartupPrompts(object : StartupPrompts.Store {
                    override fun getBoolean(key: String) = false
                    override fun putBoolean(key: String, value: Boolean) {}
                    override fun getLong(key: String) = 0L
                    override fun putLong(key: String, value: Long) {}
                })
                fun show(screen: Int) {
                    ui.update(state(TourState.SCREEN to screen), false,
                        holdStartup = prompts.holdOnboardingCover(screen))
                    layout(menu, width, height)
                }
                show(S.INTRO)
                assertTrue(menu.hitTargets().isEmpty())
                show(S.TITLE)
                assertTrue(menu.hitTargets().isNotEmpty())
                assertFalse(prompts.tutorialDue(StartupPrompts.Moment(S.TITLE, true)))
                tap(menu, width / 2f, height / 2f)
                assertEquals(listOf(Triple(S.GOAL_PRESS, S.A, false)), goals)
                prompts.onMenuPress(S.TITLE, goals.single().second)
                show(S.MODE_MENU)
                assertTrue(menu.hitTargets().isEmpty())
                assertTrue(prompts.tutorialDue(StartupPrompts.Moment(S.MODE_MENU, true)))
            }
        }
    }

    @Test fun loadingUsesTheMovingFlagAndRespectsReducedMotion() {
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val context = InstrumentationRegistry.getInstrumentation().targetContext
            var time = 0L
            var motion = true
            val view = ClassicMenuView(context, host, now = { time }, titleMotionEnabled = { motion })
            view.loading = true
            view.show(state(TourState.SCREEN to S.INTRO), emptyArray(), emptyArray(), Rect())
            fun frame(at: Long): IntArray {
                time = at
                view.layout(0, 0, 540, 1200)
                val bitmap = Bitmap.createBitmap(540, 1200, Bitmap.Config.ARGB_8888)
                view.draw(Canvas(bitmap))
                val colors = IntArray(540 * 180)
                bitmap.getPixels(colors, 0, 540, 0, 0, 540, 180)
                bitmap.recycle()
                return colors
            }
            assertFalse(frame(0L).contentEquals(frame(3000L)))
            assertTrue(view.hitTargets().isEmpty())
            motion = false
            assertTrue(frame(0L).contentEquals(frame(3000L)))
        }
    }

    @Test fun podiumBackRoutesToNativeCeremonyExit() {
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val context = InstrumentationRegistry.getInstrumentation().targetContext
            val ui = TourUi(context, host)
            ui.attach(GestureSurface(context, TourGesture(), { false }, {}, {}))
            ui.update(state(TourState.SCREEN to S.PODIUM), false)
            ui.back()
            assertEquals(listOf(Triple(S.GOAL_EXIT_PODIUM, 0, false)), goals)
            goals.clear()
            ui.update(state(TourState.SCREEN to S.OTHER), false)
            ui.back()
            assertEquals(listOf(Triple(S.GOAL_PRESS, S.B, false)), goals)
        }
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
            // Back, gear, Single Player, Tutorial, Achievements and Social. Multiplayer is display only.
            assertEquals(6, view.hitTargets().size)
            val single = view.hitTargets()[2]
            val practice = view.hitTargets()[3]
            val achievements = view.hitTargets()[4]
            val locked = checkNotNull(view.shownLockedMultiplayer)
            assertTrue(single.bottom < locked.top)
            assertTrue(locked.bottom < practice.top && practice.bottom < achievements.top)
            tap(view, locked.centerX(), locked.centerY())
            assertTrue("Multiplayer is not interactive", goals.isEmpty())
            tap(view, practice.centerX(), practice.centerY())
            assertEquals(listOf(Triple(S.GOAL_PRACTICE, 0, false)), goals)
            goals.clear()
            tap(view, single.centerX(), single.centerY())
            layout(view, 1080, 2400)
            assertEquals(listOf("GRAND PRIX", "TIME TRIALS", "QUICK RACE"), view.drawnButtons.map { it.label })
            val timeTrials = view.hitTargets()[3]
            tap(view, timeTrials.centerX(), timeTrials.centerY())
            assertEquals(emptyList<Triple<Int, Int, Boolean>>(), goals) // shows Begin / Records first
            layout(view, 1080, 2400)
            assertEquals(5, view.hitTargets().size)                     // Back, Settings, Begin, Records, Social
            val back = view.hitTargets().first()
            tap(view, back.centerX(), back.centerY())
            layout(view, 1080, 2400)
            assertEquals("GRAND PRIX", view.drawnButtons.first().label)
            assertTrue(view.gameSelectBack()) // Android Back takes the same path to the root.
            layout(view, 1080, 2400)
            assertEquals("SINGLE PLAYER", view.drawnButtons.first().label)
            assertFalse(view.gameSelectBack())
            val entry = view.hitTargets()[2]
            tap(view, entry.centerX(), entry.centerY())
            layout(view, 1080, 2400)
            val tt = view.hitTargets()[3]
            tap(view, tt.centerX(), tt.centerY())
            layout(view, 1080, 2400)
            val begin = view.hitTargets()[2]
            tap(view, begin.centerX(), begin.centerY())
            // One direct action: Time Trials, Begin -> straight to driver select.
            assertEquals(listOf(Triple(S.GOAL_START, S.TIME_TRIALS * 16 + 0, false)), goals)
            // Until the game moves on, the class page stays (no flash of the mode list).
            layout(view, 1080, 2400)
            assertEquals(5, view.hitTargets().size)
            view.show(state(TourState.SCREEN to S.DRIVER), emptyArray(), emptyArray(), Rect())

            goals.clear()
            view.show(state(TourState.SCREEN to S.MODE_MENU, TourState.STEP to S.MAIN_PLAYERS,
                TourState.MODE_COUNT to 2, TourState.MODE_ID0 to S.GRAND_PRIX, (TourState.MODE_ID0 + 1) to S.TIME_TRIALS),
                emptyArray(), emptyArray(), Rect())
            layout(view, 2400, 1080)
            val singleWide = view.hitTargets()[2]
            tap(view, singleWide.centerX(), singleWide.centerY())
            layout(view, 2400, 1080)
            val gp = view.hitTargets()[2]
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

    @Test fun socialIsBesideSettingsAndAchievementsStillOpensFromGameSelect() {
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val context = InstrumentationRegistry.getInstrumentation().targetContext
            for ((width, height) in listOf(1080 to 2400, 2400 to 1080)) {
                goals.clear()
                opened.clear()
                val view = ClassicMenuView(context, host)
                view.show(state(TourState.SCREEN to S.MODE_MENU), emptyArray(), emptyArray(), Rect())
                layout(view, width, height)
                val targets = view.hitTargets()
                val gear = targets[1]
                val social = targets.last()
                assertEquals(gear.centerY(), social.centerY())
                assertTrue("Social is to the left of the gear", social.right < gear.left)
                tap(view, social.centerX(), social.centerY())
                val trophy = targets[4]
                tap(view, trophy.centerX(), trophy.centerY())
                val single = targets[2]
                tap(view, single.centerX(), single.centerY())
                layout(view, width, height)
                val submenu = view.hitTargets().last()
                assertEquals(social, submenu)
                tap(view, submenu.centerX(), submenu.centerY())
                assertEquals(listOf("social", "achievements", "social"), opened)
                assertTrue("the links don't start a race", goals.isEmpty())
            }
        }
    }

    @Test fun quickRaceSelectsClassAndOneCourseWhileMultiplayerStaysComingSoon() {
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val context = InstrumentationRegistry.getInstrumentation().targetContext
            for ((width, height) in listOf(1080 to 2400, 2400 to 1080)) {
                goals.clear()
                val view = ClassicMenuView(context, host)
                val menu = state(TourState.SCREEN to S.MODE_MENU, TourState.STEP to S.MAIN_PLAYERS,
                    TourState.MODE_COUNT to 2, TourState.MODE_ID0 to S.GRAND_PRIX,
                    (TourState.MODE_ID0 + 1) to S.TIME_TRIALS)
                view.show(menu, emptyArray(), emptyArray(), Rect())
                layout(view, width, height)
                val labels = view.drawnButtons.map { it.label }
                val styles = view.drawnButtons.associate { it.label to it.style }
                assertEquals(UiKit.Style.PRIMARY, styles["SINGLE PLAYER"])
                assertEquals(UiKit.Style.GLASS, styles["TUTORIAL"])
                assertEquals(UiKit.Style.DISABLED, styles["MULTIPLAYER"])
                assertEquals(listOf("MULTIPLAYER"), view.comingSoonTags)
                assertEquals(listOf("SINGLE PLAYER", "MULTIPLAYER", "TUTORIAL", "ACHIEVEMENTS"), labels)
                assertEquals(6, view.hitTargets().size)
                view.hitTargets().forEach {
                    assertTrue("on screen: $it", it.left >= 0 && it.top >= 0 && it.right <= width && it.bottom <= height)
                }
                val locked = checkNotNull(view.shownLockedMultiplayer)
                assertTrue("Multiplayer never overlaps a live control", view.hitTargets().none { RectF.intersects(it, locked) })
                tap(view, locked.centerX(), locked.centerY())
                assertTrue(goals.isEmpty())
                val single = view.hitTargets()[2]
                tap(view, single.centerX(), single.centerY())
                layout(view, width, height)
                assertEquals(listOf("GRAND PRIX", "TIME TRIALS", "QUICK RACE"), view.drawnButtons.map { it.label })
                assertEquals(UiKit.Style.GLASS, view.drawnButtons.last().style)
                val quick = view.hitTargets()[4]
                tap(view, quick.centerX(), quick.centerY())
                layout(view, width, height)
                assertTrue("150cc offered", view.drawnButtons.any { it.label == "150CC" })
                val cc150 = view.hitTargets()[4]
                tap(view, cc150.centerX(), cc150.centerY())
                assertEquals(listOf(Triple(S.GOAL_QUICK_RACE, 2, false)), goals)

                goals.clear()
                val cups = arrayOf("Mushroom Cup")
                val courses = arrayOf("Luigi Raceway", "Moo Moo Farm", "Koopa Troopa Beach", "Kalimari Desert")
                fun showCourse(index: Int) {
                    view.show(state(TourState.SCREEN to S.COURSE_MENU, TourState.STEP to S.COURSE_LIST,
                        TourState.MODE to S.GRAND_PRIX, TourState.QUICK_RACE to 1, TourState.CUP_COUNT to 1,
                        TourState.COURSE_COUNT to courses.size, TourState.COURSE to index), cups, courses, Rect())
                    layout(view, width, height)
                }
                showCourse(0)
                val desert = view.hitTargets().dropLast(1).last()
                tap(view, desert.centerX(), desert.centerY())
                assertEquals(listOf(Triple(S.GOAL_COURSE, 3, false)), goals)
                showCourse(3)
                val start = view.hitTargets().last()
                assertTrue(view.drawnButtons.any { it.label == "START" })
                tap(view, start.centerX(), start.centerY())
                assertEquals(listOf(Triple(S.GOAL_COURSE, 3, false), Triple(S.GOAL_COURSE_START, 3, false)), goals)
            }
        }
    }

    /** Step 2 menus: GO names only the driver (no weight class); Start Cup has no second line. */
    @Test fun redLightOffersTutorialControlsButOrdinaryRacesDoNot() {
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val context = InstrumentationRegistry.getInstrumentation().targetContext
            val ui = TourUi(context, host)
            ui.attach(GestureSurface(context, TourGesture(), { false }, {}, {}))
            val picker = ui.root.findViewWithTag<TutorialControlsView>("tutorial-controls")
            fun show(isTutorial: Boolean, lights: Int) = ui.update(state(
                TourState.SCREEN to S.RACE, TourState.RACE_STATE to S.RACE_STAGING,
                TourState.PRACTICE to if (isTutorial) 1 else 0, TourState.LIGHTS to lights), true)
            for (choice in 0..3) {
                tutorialChoice = null
                show(false, 1)
                assertFalse(ui.tutorialPickerShowing)
                show(true, 0)
                assertFalse(ui.tutorialPickerShowing)
                show(true, 1)
                assertTrue(ui.tutorialPickerShowing)
                assertFalse("REV and the picker must not overlap", ui.revShown)
                if (choice == 0) {
                    goals.clear()
                    picker.findViewWithTag<View>("exit-tutorial").performClick()
                    assertEquals(listOf(Triple(S.GOAL_QUIT, 0, false)), goals)
                    goals.clear()
                }
                picker.findViewWithTag<View>(choice).performClick()
                assertEquals(choice, tutorialChoice)
                show(true, 1)
                assertFalse(ui.tutorialPickerShowing)
            }
            tutorialChoice = null
        }
    }

    @Test fun driverAndCupButtonsCarryNoWeightOrSubtitle() {
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val context = InstrumentationRegistry.getInstrumentation().targetContext
            for ((width, height) in listOf(1080 to 2400, 2400 to 1080)) {
                val view = ClassicMenuView(context, host)
                for (driver in 1..8) {
                    view.show(state(TourState.SCREEN to S.DRIVER, TourState.STEP to S.DRIVER_GRID,
                        TourState.GRID_CURSOR to driver), emptyArray(), emptyArray(), Rect())
                    layout(view, width, height)
                    val go = view.drawnButtons.single { it.label == "GO" }
                    assertEquals("GO has no subtitle", null, go.subtitle)
                    val words = view.drawnButtons.joinToString(" ") { "${it.label} ${it.subtitle}" }.lowercase()
                    assertTrue("no weight class: $words", listOf("weight", "light", "medium", "middle", "heavy").none { it in words })
                }
                view.show(state(TourState.SCREEN to S.COURSE_MENU, TourState.STEP to S.COURSE_CUP, TourState.MODE to S.GRAND_PRIX,
                    TourState.CUP_COUNT to 4), arrayOf("Mushroom Cup", "Flower Cup", "Star Cup", "Special Cup"),
                    arrayOf("Luigi Raceway", "Moo Moo Farm", "Koopa Troopa Beach", "Kalimari Desert"), Rect())
                layout(view, width, height)
                val start = view.drawnButtons.single { it.label == "START CUP" }
                assertEquals("Start Cup has no subtitle", null, start.subtitle)
            }
        }
    }

    /**
     * The cup previews are the app's own course cards (CourseCards): the
     * cup's four courses in race order, one every 2-3 s, with nothing to wait
     * for, fetch or capture, from the first launch (no cache at all here).
     */
    @Test fun grandPrixPreviewRotatesTheCupsCourseCards() {
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val context = InstrumentationRegistry.getInstrumentation().targetContext
            val cups = arrayOf("Mushroom Cup", "Flower Cup")
            val flower = arrayOf("Toad's Turnpike", "Frappe Snowland", "Choco Mountain", "Mario Raceway")
            val mushroom = arrayOf("Luigi Raceway", "Moo Moo Farm", "Koopa Troopa Beach", "Kalimari Desert")
            assertTrue(MenuPictures.HOLD_MS in 2000L..3000L)
            for ((w, h) in listOf(540 to 1200, 1200 to 540)) {
                var time = 1000L
                val view = ClassicMenuView(context, host, now = { time })
                fun show(cup: Int, names: Array<String>) {
                    view.show(state(TourState.SCREEN to S.COURSE_MENU,
                        TourState.MODE to S.GRAND_PRIX, TourState.CUP_COUNT to 2,
                        TourState.CUP to cup, TourState.COURSE_COUNT to 4), cups, names, Rect())
                    layout(view, w, h)
                }
                (mushroom.toList() + mushroom.first()).forEach { course ->
                    show(0, mushroom)
                    assertEquals(course, view.shownPreview)
                    time += MenuPictures.HOLD_MS
                }
                show(1, flower)
                assertEquals("every course has its card", flower.toList(), view.shownCupSlides)
                assertEquals(flower.first(), view.shownPreview)
                time += MenuPictures.HOLD_MS
                show(1, flower)
                assertEquals("Frappe Snowland", view.shownPreview)
            }
        }
    }

    /** Every cup course's card names its cup and race; mod courses get the brand colour. */
    @Test fun courseCardsKnowEveryCupCourse() {
        assertEquals(16, CourseNames.cupCourses.size)
        CourseNames.cupCourses.forEachIndexed { i, course ->
            assertEquals(course, i / 4 to i % 4, CourseCards.place(course))
        }
        assertEquals(0 to 0, CourseCards.place("Luigi Raceway"))
        assertEquals(3 to 1, CourseCards.place("Yoshi Valley"))
        assertEquals(-1 to -1, CourseCards.place("Some Mod Track"))
        assertEquals(Brand.BLUE, CourseCards.cupColor(-1))
        assertEquals(4, (0..3).map(CourseCards::cupColor).toSet().size)
    }

    /** A synthetic 640x480 race scene (sky above, road below, karts): original, drawn here. */
    private val scene: Bitmap by lazy {
        Bitmap.createBitmap(640, 480, Bitmap.Config.ARGB_8888).apply {
            val c = Canvas(this)
            val p = android.graphics.Paint()
            p.color = android.graphics.Color.rgb(0x1d, 0x3f, 0xb8); c.drawRect(0f, 0f, 640f, 230f, p)
            p.color = android.graphics.Color.rgb(0x6a, 0x6a, 0x70); c.drawRect(0f, 230f, 640f, 480f, p)
            p.color = android.graphics.Color.RED; c.drawRect(470f, 330f, 600f, 420f, p)    // foreground right
            p.color = android.graphics.Color.YELLOW; c.drawRect(40f, 320f, 150f, 400f, p)  // left
        }
    }

    /**
     * Joseph's title: one cover, art edge to edge, the logo and an understated
     * TAP TO START grouped low (on the left in landscape); a tap anywhere but
     * the Settings and Social shortcuts goes to Game Select.
     */
    @Test fun titleIsOneCoverThatStartsFromAnywhere() {
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val context = InstrumentationRegistry.getInstrumentation().targetContext
            for (picture in listOf<Bitmap?>(null, scene)) for ((width, height) in listOf(1080 to 2400, 2400 to 1080)) {
                goals.clear(); opened.clear()
                val view = ClassicMenuView(context, host, titleOverride = { picture })
                view.show(state(TourState.SCREEN to S.TITLE), emptyArray(), emptyArray(), Rect())
                layout(view, width, height)
                assertEquals(picture != null, view.shownTitlePicture)
                assertTrue("no PLAY box or picture card: ${view.drawnButtons}", view.drawnButtons.isEmpty())
                val targets = view.hitTargets()
                assertEquals("the screen, Settings, and Social", 3, targets.size)
                assertEquals(RectF(0f, 0f, width.toFloat(), height.toFloat()), targets[0])
                val group = view.shownTitleGroup!!
                assertTrue("grouped low: $group", group.top > height * 0.45f && group.bottom <= height.toFloat())
                if (width > height) assertTrue("on the left in landscape: $group", group.right < width * 0.5f)
                // Tap to start, anywhere (top left, middle, low right).
                for ((x, y) in listOf(width * 0.05f to height * 0.05f, width * 0.5f to height * 0.5f, width * 0.9f to height * 0.9f)) {
                    tap(view, x, y)
                }
                assertEquals(List(3) { Triple(S.GOAL_PRESS, S.A, false) }, goals)
                goals.clear()
                tap(view, targets[1].centerX(), targets[1].centerY())
                tap(view, targets[2].centerX(), targets[2].centerY())
                assertEquals("icons don't start", emptyList<Triple<Int, Int, Boolean>>(), goals)
                assertEquals(listOf("settings", "social"), opened)
            }
        }
    }

    @Test fun marioRacewayCloudReadsStockI4NibblesFromItsIa8Container() {
        val data = ByteArray(80 + 4096)
        java.nio.ByteBuffer.wrap(data).order(java.nio.ByteOrder.LITTLE_ENDIAN).apply {
            putInt(64, 8); putInt(68, 32); putInt(72, 128); putInt(76, 4096)
        }
        data[80 + 3 * 1024 + 5 * 32 + 10] = 0xf8.toByte()
        assertNull(MenuArt.decodeRacewayCloud(data, 0))
        assertNull(MenuArt.decodeRacewayCloud(data.copyOf(100), 3))
        val cloud = checkNotNull(MenuArt.decodeRacewayCloud(data, 3))
        assertEquals(4, cloud.width)
        assertEquals(3, cloud.height)
        assertEquals(255, android.graphics.Color.alpha(cloud.getPixel(1, 1)))
        assertEquals(136, android.graphics.Color.alpha(cloud.getPixel(2, 1)))
        cloud.recycle()
    }

    @Test fun shippedTitleUsesOneWayCloudsAndLowerStartPrompt() {
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val context = InstrumentationRegistry.getInstrumentation().targetContext
            for ((w, h) in listOf(540 to 1200, 1200 to 540)) {
                var time = 100L
                val view = ClassicMenuView(context, host, now = { time }, titleMotionEnabled = { true })
                view.show(state(TourState.SCREEN to S.TITLE), emptyArray(), emptyArray(), Rect())
                layout(view, w, h)
                val start = checkNotNull(view.shownSkyOffsets)
                assertTrue(!view.shownTitlePicture)
                val prompt = checkNotNull(view.shownStartPrompt)
                assertTrue(prompt.centerY() in h * .74f..h * .82f)
                assertTrue(kotlin.math.abs(prompt.centerX() - w * .5f) < 2f)
                assertTrue(checkNotNull(view.shownTitleGroup).top < h * .37f)
                time += 1_000L
                layout(view, w, h)
                val moved = checkNotNull(view.shownSkyOffsets)
                assertTrue("both layers move right", moved.first > start.first && moved.second > start.second)
                time += 1_000L
                layout(view, w, h)
                val later = checkNotNull(view.shownSkyOffsets)
                assertTrue(later.first > moved.first && later.second > moved.second)
                time += 10_000L
                layout(view, w, h)
                assertEquals("same phase after a complete loop", start, view.shownSkyOffsets)
                val reduced = ClassicMenuView(context, host, now = { time }, titleMotionEnabled = { false })
                reduced.show(state(TourState.SCREEN to S.TITLE), emptyArray(), emptyArray(), Rect())
                layout(reduced, w, h)
                time += 2_500L
                layout(reduced, w, h)
                assertEquals("reduced motion keeps the title still", start, reduced.shownSkyOffsets)
            }
        }
    }

    /** The chosen picture: edge to edge in landscape; in portrait the whole width (no racer cut), colours extended. */
    @Test fun titlePictureIsCroppedForEachOrientation() {
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val context = InstrumentationRegistry.getInstrumentation().targetContext
            val view = ClassicMenuView(context, host, titleOverride = { scene })
            view.show(state(TourState.SCREEN to S.TITLE), emptyArray(), emptyArray(), Rect())
            layout(view, 2400, 1080)
            val wide = view.shownCoverPlan!!
            assertEquals(listOf(0f, 0f, 2400f, 1080f), wide.dst.toList())
            assertTrue("the road and racers stay", wide.src[3] >= 400)
            val bitmap = Bitmap.createBitmap(1080, 2400, Bitmap.Config.ARGB_8888)
            view.measure(View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(2400, View.MeasureSpec.EXACTLY))
            view.layout(0, 0, 1080, 2400)
            view.draw(Canvas(bitmap))
            val tall = view.shownCoverPlan!!
            assertEquals(listOf(0, 0, 640, 480), tall.src.toList())
            assertEquals(0f, tall.dst[0]); assertEquals(1080f, tall.dst[2])
            // Above the picture: its sky, carried up (not the brand navy, not stretched art).
            val above = bitmap.getPixel(540, (tall.dst[1] / 2).toInt())
            assertTrue("sky blue above: ${Integer.toHexString(above)}",
                android.graphics.Color.blue(above) > android.graphics.Color.red(above) + 40)
            bitmap.recycle()
        }
    }

    @Test fun alphaVersionSitsInsideTheBottomRightSafeArea() {
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val context = InstrumentationRegistry.getInstrumentation().targetContext
            val shouldShow = BuildConfig.PUBLIC_ALPHA || BuildConfig.TESTER_FEED_URL.isNotBlank()
            for ((w, h) in listOf(1080 to 2400, 2400 to 1080)) {
                val view = ClassicMenuView(context, host, titleOverride = { null })
                val insets = Rect(100, 80, 120, 90)
                view.show(state(TourState.SCREEN to S.TITLE), emptyArray(), emptyArray(), insets)
                layout(view, w, h)
                if (!shouldShow) {
                    assertNull(view.shownAlphaBadge)
                } else {
                    assertEquals("ALPHA · ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})", view.alphaVersionLabel)
                    val badge = checkNotNull(view.shownAlphaBadge)
                    assertTrue(badge.left > w / 2)
                    assertTrue(badge.right < w - insets.right)
                    assertTrue(badge.bottom < h - insets.bottom && badge.top > (h - insets.bottom) * .9f)
                    assertTrue(!RectF.intersects(badge, checkNotNull(view.shownTitleGroup)))
                    assertTrue(view.contentDescription.toString().contains(view.alphaVersionLabel!!))
                }
            }
        }
    }

    /** TalkBack: the title is one "tap to start" button with Settings and Social as its actions. */
    @Test fun titleIsAccessible() {
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val context = InstrumentationRegistry.getInstrumentation().targetContext
            goals.clear()
            val view = ClassicMenuView(context, host, titleOverride = { null })
            view.show(state(TourState.SCREEN to S.TITLE), emptyArray(), emptyArray(), Rect())
            layout(view, 1080, 2400)
            assertTrue(view.contentDescription.toString().contains("Tap to start"))
            assertTrue(view.performAccessibilityAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK, null))
            assertEquals(listOf(Triple(S.GOAL_PRESS, S.A, false)), goals)
            val info = android.view.accessibility.AccessibilityNodeInfo.obtain()
            view.onInitializeAccessibilityNodeInfo(info)
            val labels = info.actionList.mapNotNull { it.label?.toString() }
            assertTrue("Settings and Social actions: $labels", "Settings" in labels && "Social" in labels)
            assertFalse("no title-screen trophy action", "Achievements" in labels)
            view.show(state(TourState.SCREEN to S.MODE_MENU), emptyArray(), emptyArray(), Rect())
            assertEquals(null, view.contentDescription)
        }
    }

    /**
     * Joseph's 1104 tutorial note: the course picker flashed before Practice
     * Drive. Practice Drive on its way in (from Game Select or the tutorial
     * offer, the same game action) shows only the loading cover, whatever
     * screen the game passes through, and takes no taps.
     */
    @Test fun practiceDriveLoadsUnderTheLoadingCover() {
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val context = InstrumentationRegistry.getInstrumentation().targetContext
            for ((w, h) in listOf(1080 to 2400, 2400 to 1080)) {
                val view = ClassicMenuView(context, host)
                for (screen in listOf(S.MODE_MENU, S.DRIVER, S.COURSE_MENU, S.OTHER)) {
                    goals.clear()
                    view.show(state(TourState.SCREEN to screen, TourState.MODE to S.TIME_TRIALS, TourState.CUP_COUNT to 4,
                        TourState.PRACTICE_LOADING to 1), arrayOf("Mushroom Cup"), arrayOf("Luigi Raceway"), Rect())
                    layout(view, w, h)
                    assertTrue("screen $screen", view.shownLoadingCover)
                    assertTrue("no course picker or anything to tap", view.hitTargets().isEmpty())
                    assertNull(view.shownPreview)
                    tap(view, w / 2f, h / 2f)
                    assertTrue(goals.isEmpty())
                }
                view.show(state(TourState.SCREEN to S.COURSE_MENU, TourState.MODE to S.GRAND_PRIX, TourState.CUP_COUNT to 1,
                    TourState.COURSE_COUNT to 1), arrayOf("Mushroom Cup"), arrayOf("Luigi Raceway"), Rect())
                layout(view, w, h)
                assertFalse("an ordinary course screen is untouched", view.shownLoadingCover)
                assertEquals("Luigi Raceway", view.shownPreview)
            }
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
                val view = ClassicMenuView(context, host, tileOverride = { tiles[it] })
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

    /**
     * The whole way into Practice Drive through the app's real UI layer
     * (TourUi): Game Select, the Practice Drive tap, the game's pass through
     * its course screen and the fade (as TourMenu.c reports them), then the
     * race. The course picker is never on screen, nothing else is either, and
     * the race opens with Practice Drive's own banner.
     */
    @Test fun practiceDriveTransitionNeverShowsTheCoursePicker() {
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val context = InstrumentationRegistry.getInstrumentation().targetContext
            for ((w, h) in listOf(1080 to 2400, 2400 to 1080)) {
                goals.clear()
                val ui = TourUi(context, host)
                ui.attach(GestureSurface(context, TourGesture(), { false }, {}, {}))
                ui.root.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY))
                ui.root.layout(0, 0, w, h)
                fun visible() = (0 until ui.root.childCount).map { ui.root.getChildAt(it) }.filter { it.visibility == View.VISIBLE }
                fun menus() = visible().filterIsInstance<ClassicMenuView>().singleOrNull()
                ui.update(state(TourState.SCREEN to S.MODE_MENU, TourState.MODE_COUNT to 2, TourState.MODE_ID0 to S.GRAND_PRIX,
                    (TourState.MODE_ID0 + 1) to S.TIME_TRIALS), driving = false)
                val select = menus()!!
                layout(select, w, h)
                val practice = select.hitTargets()[3]  // Tutorial: after Back, gear, and Single Player
                tap(select, practice.centerX(), practice.centerY())
                assertEquals(listOf(Triple(S.GOAL_PRACTICE, 0, false)), goals)
                // The game, once asked: its course screen, then the fade, with Practice Drive pending.
                for (screen in listOf(S.MODE_MENU, S.COURSE_MENU, S.OTHER)) {
                    ui.update(state(TourState.SCREEN to screen, TourState.MODE to S.TIME_TRIALS, TourState.CUP_COUNT to 4,
                        TourState.PRACTICE_LOADING to 1), driving = false)
                    val shown = visible()
                    assertEquals("screen $screen, ${w}x$h: only the loading cover ($shown)", 1, shown.size)
                    val cover = shown.single() as ClassicMenuView
                    layout(cover, w, h)
                    assertTrue(cover.shownLoadingCover)
                    assertTrue("no course picker", cover.hitTargets().isEmpty() && cover.shownPreview == null)
                }
                // The race: menus gone, Practice Drive's banner up, no item box yet.
                ui.update(state(TourState.SCREEN to S.RACE, TourState.MODE to S.TIME_TRIALS, TourState.PRACTICE to 1,
                    TourState.RACE_STATE to S.RACE_SETUP), driving = false)
                assertTrue("menus gone in the race", menus() == null)
                // Driving the lessons with nothing held (the game holds Time Trials' mushrooms back,
                // tour_practice_items_test.c): no item box until the item lesson gives the shell.
                val racing = arrayOf(TourState.SCREEN to S.RACE, TourState.MODE to S.TIME_TRIALS, TourState.PRACTICE to 1,
                    TourState.RACE_STATE to S.RACE_IN_PROGRESS, TourState.STARTED to 1)
                // 1105 playtest: the mushroom showed on the very first panel. Even if the game
                // reported one, the item control stays hidden through every lesson before items.
                val mushroom = arrayOf(TourState.HELD_ITEM to S.ITEM_TRIPLE_MUSHROOM, TourState.USABLE_ITEM to S.ITEM_TRIPLE_MUSHROOM)
                fun frame(vararg extra: Pair<Int, Int>, steer: Int = 0, started: Boolean = true) {
                    val slots = if (started) racing else racing.filter { it.first != TourState.STARTED }.toTypedArray()
                    ui.update(state(*slots, *extra), driving = true)
                    ui.coach(state(*slots, *extra), steer)
                }
                frame(*mushroom, started = false)                    // "Your kart goes on its own at GO"
                assertEquals(PracticeCoach.Step.READY, ui.coachStep)
                assertFalse("no item box on the opening panel", ui.itemBoxShown)
                tutorialChoice = null
                frame(*mushroom, TourState.RACE_STATE to S.RACE_STAGING, TourState.LIGHTS to 1, started = false)
                assertTrue(ui.tutorialPickerShowing)
                ui.root.findViewWithTag<TutorialControlsView>("tutorial-controls")
                    .findViewWithTag<View>(TourSettings.DRIFT_CLASSIC).performClick()
                frame(*mushroom, TourState.RACE_STATE to S.RACE_STAGING, TourState.LIGHTS to 1, started = false)
                assertFalse(ui.tutorialPickerShowing)
                assertEquals("REV lesson starts after choosing controls", PracticeCoach.Step.REV, ui.coachStep)
                assertTrue("REV control is visible during its lesson", ui.revShown)
                assertFalse("no item box during the boost lesson", ui.itemBoxShown)
                frame(*mushroom)                                     // GO: steering lesson
                assertEquals(PracticeCoach.Step.STEER, ui.coachStep)
                frame(*mushroom, steer = -80); frame(*mushroom, steer = 80)
                assertEquals(PracticeCoach.Step.DRIFT, ui.coachStep)
                assertFalse("no item box while steering", ui.itemBoxShown)
                repeat(8) { frame(*mushroom, TourState.DRIFTING to 1) }
                assertEquals("the item lesson begins", PracticeCoach.Step.FORWARD, ui.coachStep)
                assertTrue("the lesson asks the game for its green shell",
                    goals.contains(Triple(S.GOAL_PRACTICE_ITEM, S.ITEM_GREEN_SHELL, false)))
                frame(TourState.HELD_ITEM to S.ITEM_GREEN_SHELL, TourState.USABLE_ITEM to S.ITEM_GREEN_SHELL)
                assertTrue("the lesson's green shell shows in the item box", ui.itemBoxShown)
                ui.itemGesture(1)
                frame()
                assertEquals(PracticeCoach.Step.BACK, ui.coachStep)
                frame(TourState.HELD_ITEM to S.ITEM_GREEN_SHELL, TourState.USABLE_ITEM to S.ITEM_GREEN_SHELL)
                ui.itemGesture(-1)
                frame()
                assertEquals(PracticeCoach.Step.BRAKE, ui.coachStep)
                ui.root.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY))
                ui.root.layout(0, 0, w, h)
                val r = ui.reverseBounds()
                fun press(at: Long, action: Int, delta: Long = 0) {
                    val event = MotionEvent.obtain(at, at + delta, action,
                        r.exactCenterX(), r.exactCenterY(), 0)
                    ui.root.dispatchTouchEvent(event)
                    event.recycle()
                }
                press(100, MotionEvent.ACTION_DOWN)
                press(100, MotionEvent.ACTION_UP, 50)
                frame()
                assertEquals("first press teaches braking", PracticeCoach.Step.REVERSE, ui.coachStep)
                press(220, MotionEvent.ACTION_DOWN)
                frame(TourState.SPEED to 25)
                assertEquals("waits for actual reverse", PracticeCoach.Step.REVERSE, ui.coachStep)
                frame(TourState.SPEED to 0, TourState.BACKING_UP to 1)
                assertEquals(PracticeCoach.Step.DONE, ui.coachStep)
                press(220, MotionEvent.ACTION_UP, 400)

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
}
