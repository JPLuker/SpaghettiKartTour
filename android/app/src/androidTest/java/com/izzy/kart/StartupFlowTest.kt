package com.izzy.kart

import android.app.Instrumentation
import android.app.NotificationManager
import android.content.Context
import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeFalse
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * Setup is one flow (Joseph's 1104 report: a separate "Preparing course art"
 * screen followed Preparing). Checked at the app's real entry point,
 * LauncherActivity, with the game screen it opens caught by an
 * ActivityMonitor (the game itself can't run without game data here):
 *
 * - an install updated from 1104 (game extracted, 1104's course-art bookkeeping
 *   and a half-made still cache on disk) goes straight to the game: no setup
 *   job, no art step, no notification;
 * - setup followed to its end goes Checking ROM / Preparing / Ready, then the
 *   game, and never shows or posts anything about course art.
 *
 * Disposable emulator only (the instrumented suite's own rule). Like
 * FirstRunTest it skips itself where a ROM or a built game is already present,
 * and removes only what it made.
 */
@RunWith(AndroidJUnit4::class)
class StartupFlowTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val prefs get() = context.getSharedPreferences("com.izzy.kart.prefs", Context.MODE_PRIVATE)
    private val made = mutableListOf<File>()
    private val madeDirs = mutableListOf<File>()
    private var monitor: Instrumentation.ActivityMonitor? = null

    @Before fun leavePlayerDataAlone() {
        assumeFalse("A ROM or game archive is already here", GameAssets.romFile(context).exists() ||
            GameAssets.gameArchive(context).exists())
        assumeFalse("setup is running", SetupJob.busy)
        prefs.edit().putBoolean(LauncherActivity.ASKED_NOTIFICATIONS, true).commit()
        // The game screen is caught, not opened: it needs real game data.
        monitor = instrumentation.addMonitor(MainActivity::class.java.name, null, true)
    }

    @After fun tidy() {
        monitor?.let { instrumentation.removeMonitor(it) }
        made.forEach { it.delete() }
        madeDirs.reversed().forEach { it.delete() }
        prefs.edit().remove("courseStillAttempts").remove("courseStillFailed")
            .remove("scenicCourseArtAttempts").remove("scenicCourseArtFailed").commit()
        if (SetupJob.state.phase != SetupJob.Phase.IDLE && !SetupJob.busy) SetupJob.update(SetupJob.State(SetupJob.Phase.IDLE))
        SetupJob.clearFailure()
    }

    private fun write(file: File, bytes: ByteArray) {
        var dir = file.parentFile
        val dirs = mutableListOf<File>()
        while (dir != null && !dir.exists()) { dirs += dir; dir = dir.parentFile }
        dirs.reversed().forEach { it.mkdir(); madeDirs += it }
        file.writeBytes(bytes)
        made += file
    }

    private fun texts(scenario: ActivityScenario<LauncherActivity>): String {
        var all = ""
        runCatching {
            scenario.onActivity { a ->
                fun walk(v: View): List<View> = listOf(v) + ((v as? ViewGroup)?.let { g -> (0 until g.childCount).flatMap { walk(g.getChildAt(it)) } } ?: emptyList())
                all = walk(a.window.decorView).filterIsInstance<TextView>().joinToString(" | ") { it.text }
            }
        }
        return all
    }

    private fun ourNotifications() =
        context.getSystemService(NotificationManager::class.java).activeNotifications.filter { it.packageName == context.packageName }

    @Test fun anInstallUpdatedFrom1104OpensTheGameDirectly() {
        // What 1104 left: the game extracted, course art still "needed" by its
        // bookkeeping, one still taken, and its attempt counters.
        write(GameAssets.gameArchive(context), ByteArray(1024) { 7 })
        write(File(File(context.filesDir, "scenes4"), "bowserscastle_l.webp"), ByteArray(2048) { 3 })
        prefs.edit().putInt("courseStillAttempts", 1).putString("courseStillFailed", "Rainbow Road")
            .putInt("scenicCourseArtAttempts", 1).commit()
        val phases = java.util.Collections.synchronizedList(mutableListOf<SetupJob.Phase>())
        var stop: (() -> Unit)? = null
        instrumentation.runOnMainSync { stop = SetupJob.observe { phases += it.phase } }
        val shadeBefore = ourNotifications().map { it.key }.toSet()
        val seen = StringBuilder()
        ActivityScenario.launch(LauncherActivity::class.java).use { scenario ->
            val deadline = SystemClock.uptimeMillis() + 30_000
            while (monitor!!.hits == 0 && SystemClock.uptimeMillis() < deadline) {
                seen.append(texts(scenario)).append('\n')
                SystemClock.sleep(100)
            }
        }
        stop?.invoke()
        assertEquals("the game opened once", 1, monitor!!.hits)
        assertTrue("no setup job ran: $phases", phases.all { it == SetupJob.Phase.IDLE })
        assertFalse("setup is idle", SetupJob.busy)
        assertFalse("nothing about course art: $seen", seen.contains("course art", ignoreCase = true))
        SystemClock.sleep(500)
        val posted = ourNotifications().filter { it.key !in shadeBefore }
        assertTrue("nothing new in the shade: $posted", posted.isEmpty())
        assertTrue("nothing about course art in the shade", ourNotifications().none {
            val n = it.notification.extras
            "${n.getCharSequence("android.title")} ${n.getCharSequence("android.text")}".contains("course", ignoreCase = true)
        })
        // 1104's files and bookkeeping are left as they were.
        assertTrue(File(File(context.filesDir, "scenes4"), "bowserscastle_l.webp").isFile)
        assertEquals(1, prefs.getInt("courseStillAttempts", -1))
    }

    @Test fun setupGoesFromPreparingToReadyToTheGameWithNoArtStep() {
        assertEquals("Checking ROM, Preparing, Ready", listOf("Checking ROM", "Preparing", "Ready"), SetupScreenView.STEPS)
        assertTrue("no course-art phase", SetupJob.Phase.values().none { it.name.contains("ART") })
        // Setup under way when the app is opened (it carries on in the background):
        // the screen follows it to the end, then opens the game.
        assertTrue(SetupJob.claim(SetupJob.Phase.EXTRACTING))
        SetupJob.update(SetupJob.State(SetupJob.Phase.EXTRACTING, 40))
        val seen = StringBuilder()
        ActivityScenario.launch(LauncherActivity::class.java).use { scenario ->
            var deadline = SystemClock.uptimeMillis() + 30_000
            while (!texts(scenario).contains("Preparing your game") && SystemClock.uptimeMillis() < deadline) SystemClock.sleep(100)
            seen.append(texts(scenario)).append('\n')
            assertTrue("following extraction: $seen", seen.contains("Preparing your game"))
            // Extraction done: the job's own end (SetupService.run).
            write(GameAssets.gameArchive(context), ByteArray(1024) { 7 })
            SetupJob.update(SetupJob.State(SetupJob.Phase.READY, 100))
            deadline = SystemClock.uptimeMillis() + 15_000
            while (monitor!!.hits == 0 && SystemClock.uptimeMillis() < deadline) {
                seen.append(texts(scenario)).append('\n')
                SystemClock.sleep(50)
            }
        }
        assertEquals("ready, then the game", 1, monitor!!.hits)
        assertTrue("Ready was shown: $seen", seen.contains("Ready to race."))
        assertFalse("nothing about course art: $seen", seen.contains("course art", ignoreCase = true))
        assertFalse(seen.contains("course pictures", ignoreCase = true))
        SetupJob.update(SetupJob.State(SetupJob.Phase.IDLE))
    }

    /** Setup's notification, in every phase, says nothing about course art (there is none to say). */
    @Test fun setupNotificationsNeverMentionCourseArt() {
        for (phase in SetupJob.Phase.values()) {
            val n = SetupService.notification(context, SetupJob.State(phase, 50, message = null))
            val words = "${n.extras.getCharSequence("android.title")} ${n.extras.getCharSequence("android.text")}"
            assertFalse("$phase: $words", words.contains("course art", ignoreCase = true) ||
                words.contains("course pictures", ignoreCase = true))
        }
    }

    private fun android.app.Dialog.node(tag: String): View = window!!.decorView.findViewWithTag<View>(tag)
        ?: error("Onboarding view not found: $tag")

    private fun android.app.Dialog.heading() = (node("onboarding-heading") as TextView).text.toString()

    @Test fun onboardingSavesModernDifficultyAndStartsPracticeDrive() {
        ActivityScenario.launch(LauncherActivity::class.java).use { scenario ->
            val chosen = mutableListOf<Pair<TutorialOffer.Choice, Boolean>>()
            var closed = 0
            scenario.onActivity { activity ->
                val dialog = TutorialOffer.dialog(activity, TutorialOffer.Choice(0, 1),
                    selected = { choice, start -> chosen.add(choice to start) }, closed = { closed++ })
                dialog.show()
                assertEquals("WELCOME", dialog.heading())
                assertEquals(ViewGroup.LayoutParams.MATCH_PARENT, dialog.window!!.attributes.width)
                assertEquals(ViewGroup.LayoutParams.MATCH_PARENT, dialog.window!!.attributes.height)
                dialog.node("welcome-continue").performClick()
                assertEquals("RACE STYLE", dialog.heading())
                assertEquals(View.VISIBLE, dialog.node("cpu-difficulty").visibility)
                assertTrue(dialog.node("cpu-difficulty-1").isSelected)
                dialog.node("cpu-difficulty-2").performClick()
                assertTrue(dialog.node("cpu-difficulty-2").isSelected)
                assertTrue("Only submission applies settings", chosen.isEmpty())
                dialog.node("rules-continue").performClick()
                assertEquals("CONTROLS", dialog.heading())
                assertTrue(dialog.node("control-style-2").isSelected)
                assertTrue(dialog.node("control-focus-2").isSelected)
                assertTrue(dialog.node("control-demo").contentDescription.contains("Swipe the road to steer"))
                dialog.node("control-focus-1").performClick()
                assertTrue(dialog.node("control-demo").contentDescription.contains("Swipe the road to drift"))
                dialog.node("control-style-2").performClick()
                assertTrue("Tapping Tour Inspired keeps selected Drifting", dialog.node("control-focus-1").isSelected)
                dialog.node("controls-continue").performClick()
                assertEquals("PRACTICE DRIVE", dialog.heading())
                dialog.node("practice-start").performClick()
            }
            instrumentation.waitForIdleSync()
            assertEquals(listOf(TutorialOffer.Choice(0, 2, 1) to true), chosen)
            assertEquals(mapOf("gTourCpuRules" to 0, "gTourCpuLevel" to 2), chosen.single().first.settings())
            assertEquals(1, closed)
        }
    }

    @Suppress("DEPRECATION")
    @Test fun onboardingHidesDifficultyForClassicAndCanSkipPractice() {
        ActivityScenario.launch(LauncherActivity::class.java).use { scenario ->
            val chosen = mutableListOf<Pair<TutorialOffer.Choice, Boolean>>()
            scenario.onActivity { activity ->
                val dialog = TutorialOffer.dialog(activity, TutorialOffer.Choice(0, 2),
                    selected = { choice, start -> chosen.add(choice to start) })
                dialog.show()
                dialog.node("welcome-continue").performClick()
                dialog.node("race-style-1").performClick()
                assertTrue(dialog.node("race-style-1").isSelected)
                assertEquals(View.GONE, dialog.node("cpu-difficulty").visibility)
                dialog.node("rules-continue").performClick()
                dialog.onBackPressed()
                assertEquals("RACE STYLE", dialog.heading())
                assertTrue("Back keeps the race style", dialog.node("race-style-1").isSelected)
                dialog.node("race-style-0").performClick()
                assertEquals(View.VISIBLE, dialog.node("cpu-difficulty").visibility)
                assertTrue("Modern choice is preserved", dialog.node("cpu-difficulty-2").isSelected)
                dialog.node("race-style-1").performClick()
                dialog.node("rules-continue").performClick()
                dialog.node("control-style-3").performClick()
                assertTrue(dialog.node("control-style-3").isSelected)
                assertEquals(View.GONE, dialog.node("control-tour-options").visibility)
                assertTrue(dialog.node("control-demo").contentDescription.contains("Tilt your phone to steer"))
                dialog.node("controls-continue").performClick()
                dialog.node("practice-skip").performClick()
            }
            instrumentation.waitForIdleSync()
            assertEquals(listOf(TutorialOffer.Choice(1, 2, 3) to false), chosen)
            assertEquals("Classic doesn't overwrite Modern difficulty", mapOf("gTourCpuRules" to 1),
                chosen.single().first.settings())
        }
    }

    @Suppress("DEPRECATION")
    @Test fun backingOutOfWelcomeDoesNotSaveUnsubmittedChoices() {
        ActivityScenario.launch(LauncherActivity::class.java).use { scenario ->
            var confirmed = false
            var declined = false
            scenario.onActivity { activity ->
                val dialog = TutorialOffer.dialog(activity, TutorialOffer.Choice(1, 2),
                    selected = { _, _ -> confirmed = true }, declined = { declined = true })
                dialog.show()
                dialog.node("welcome-continue").performClick()
                dialog.node("race-style-0").performClick()
                dialog.node("onboarding-back").performClick()
                assertEquals("WELCOME", dialog.heading())
                assertFalse(declined)
                dialog.onBackPressed()
                assertFalse(dialog.isShowing)
            }
            instrumentation.waitForIdleSync()
            assertFalse(confirmed)
            assertTrue(declined)
        }
    }

    @Test fun onboardingUsesLargeButtonsAndRendersInBothOrientations() {
        ActivityScenario.launch(LauncherActivity::class.java).use { scenario ->
            val dir = File(context.getExternalFilesDir(null), "screenshots").apply { mkdirs() }
            val density = context.resources.displayMetrics.density
            fun dp(value: Int) = (value * density).toInt()
            scenario.onActivity { activity ->
                for ((wDp, hDp) in listOf(360 to 740, 740 to 360)) {
                    val label = if (wDp < hDp) "portrait" else "landscape"
                    val dialog = TutorialOffer.dialog(activity, TutorialOffer.Choice(0, 1), selected = { _, _ -> })
                    dialog.show()
                    val screen = dialog.node("onboarding-root")
                    fun capture(stage: String, action: String) {
                        val w = dp(wDp)
                        val h = dp(hDp)
                        screen.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
                            View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY))
                        screen.layout(0, 0, w, h)
                        val cta = dialog.node(action)
                        assertTrue("$label $stage: CTA is at least 48dp", cta.height >= dp(48) && cta.width >= dp(48))
                        // These synthetic viewports are measured and drawn before the Dialog
                        // decor is attached to a window. Use actual layout coordinates relative
                        // to the screen, not getLocationOnScreen's unattached zero fallback.
                        fun bounds(view: View): android.graphics.Rect =
                            android.graphics.Rect(0, 0, view.width, view.height).also {
                                (screen as android.view.ViewGroup).offsetDescendantRectToMyCoords(view, it)
                            }
                        val button = bounds(cta)
                        assertTrue("$label $stage: CTA fits vertically",
                            button.top >= 0 && button.bottom <= h)
                        if (stage == "welcome") {
                            val logo = bounds(dialog.node("onboarding-wordmark"))
                            assertTrue("$label: centered logo fits above the CTA (logo=$logo, cta=$button, screen=${w}x$h)",
                                logo.width() > dp(200) && logo.centerY() in (h / 4)..(h * 2 / 3) &&
                                    logo.left >= 0 && logo.right <= w && logo.bottom < button.top)
                        }
                        if (stage == "rules") {
                            val viewport = bounds(dialog.node("onboarding-scroll"))
                            for (tag in listOf("race-style-0", "race-style-1", "cpu-difficulty-0",
                                "cpu-difficulty-1", "cpu-difficulty-2")) {
                                val tile = bounds(dialog.node(tag))
                                assertTrue("$label: $tag is fully visible without scrolling (tile=$tile, viewport=$viewport)",
                                    tile.height() >= dp(48) && tile.top >= viewport.top && tile.bottom <= viewport.bottom)
                            }
                        }
                        val image = android.graphics.Bitmap.createBitmap(w, h, android.graphics.Bitmap.Config.ARGB_8888)
                        try {
                            screen.draw(android.graphics.Canvas(image))
                            File(dir, "onboarding_${stage}_${label}.png").outputStream().use {
                                assertTrue(image.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it))
                            }
                        } finally {
                            image.recycle()
                        }
                    }
                    try {
                        capture("welcome", "welcome-continue")
                        dialog.node("welcome-continue").performClick()
                        capture("rules", "rules-continue")
                        dialog.node("rules-continue").performClick()
                        capture("controls", "controls-continue")
                        dialog.node("controls-continue").performClick()
                        capture("practice", "practice-start")
                    } finally {
                        dialog.dismiss()
                    }
                }
            }
        }
    }
}
