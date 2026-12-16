package com.izzy.kart

import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.TextView
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import org.junit.Assert.*
import org.junit.Assume.assumeFalse
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * First-run behaviour that needs no ROM. Both tests write into the app's real
 * game directory, so they skip themselves on a device that already has an
 * imported ROM or a built archive rather than touch the player's data.
 */
@RunWith(AndroidJUnit4::class)
class FirstRunTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Before fun leavePlayerDataAlone() {
        assumeFalse("A ROM or game archive is already here", GameAssets.romFile(context).exists() ||
            GameAssets.gameArchive(context).exists())
    }

    @Test fun firstLaunchUnpacksBundledFilesAndAsksForTheRom() {
        var status = ""
        var ready = false
        ActivityScenario.launch(LauncherActivity::class.java).use { scenario ->
            val deadline = SystemClock.uptimeMillis() + 90_000
            while (!ready && SystemClock.uptimeMillis() < deadline) {
                scenario.onActivity { activity ->
                    val views = descendants(activity.window.decorView)
                    status = views.filterIsInstance<TextView>().joinToString(" | ") { it.text }
                    ready = views.any { it is TextView && it.text.startsWith("Choose a compatible ROM dump") } &&
                        views.any { it is AngledButtonView && it.label == "CHOOSE ROM FILE" && it.isShown } &&
                        views.none { it is AngledButtonView && it.label == "RETRY" && it.isShown } &&
                        // One action: no Settings button during setup.
                        views.none { it is Button && it.text.toString() == "Settings" && it.isShown }
                }
                if (!ready) SystemClock.sleep(250)
            }
        }
        assertTrue("Launcher never offered the ROM picker. Screen: $status", ready)
        val dir = GameAssets.gameDir(context)
        assertTrue(File(dir, "spaghetti.o2r").length() > 0)
        assertTrue(File(dir, "config.yml").isFile)
        assertTrue(File(dir, "yamls/us").list().orEmpty().isNotEmpty())
        assertFalse(GameAssets.isExtracted(context))
    }

    @Test fun failedExtractionLeavesNoUsableArchive() {
        assertNull(GameAssets.stageBundledAssets(context))
        val rom = GameAssets.romFile(context)
        rom.writeBytes(ByteArray(0))
        try {
            val values = mutableListOf<Int>()
            val error = GameAssets.generateGameArchive(context) { values += it }
            assertNotNull("An empty ROM must fail", error)
            assertFalse(GameAssets.isExtracted(context))
            assertFalse(GameAssets.gameArchive(context).exists())
            assertFalse(File(GameAssets.gameDir(context), ".tour-extraction").exists())
            assertTrue("Progress must stay below 100% on failure", values.all { it < 100 })
        } finally {
            rom.delete()
        }
    }

    /**
     * The setup job belongs to the app: one job however often it is asked
     * for, its state survives the screen closing, and a failed extraction
     * ends on a clear Retry. (An empty ROM file makes extraction fail fast.)
     */
    @Test fun setupRunsOnceAndAFailureOffersRetry() {
        assertNull(GameAssets.stageBundledAssets(context))
        // Don't stop for the notification question in a test.
        context.getSharedPreferences("com.izzy.kart.prefs", android.content.Context.MODE_PRIVATE).edit()
            .putBoolean("askedSetupNotifications", true).commit()
        val rom = GameAssets.romFile(context)
        rom.writeBytes(ByteArray(0))
        try {
            val phases = java.util.Collections.synchronizedList(mutableListOf<SetupJob.Phase>())
            var stop: (() -> Unit)? = null
            InstrumentationRegistry.getInstrumentation().runOnMainSync {
                stop = SetupJob.observe { phases += it.phase }
            }
            var screen = ""
            var retry = false
            // Every ask below is for the one run setup is about to make: once
            // it has started (and maybe already failed), they are answered.
            val askedAt = SetupJob.runs
            ActivityScenario.launch(LauncherActivity::class.java).use { scenario ->
                // A ROM is already imported: the screen carries on with it by itself.
                val deadline = SystemClock.uptimeMillis() + 60_000
                while (SetupJob.state.phase != SetupJob.Phase.FAILED && SystemClock.uptimeMillis() < deadline) {
                    // Asking again while it runs never starts a second job.
                    scenario.onActivity { SetupService.start(it, null, askedAt) }
                    SystemClock.sleep(100)
                }
                SystemClock.sleep(300)
                scenario.onActivity { activity ->
                    val views = descendants(activity.window.decorView)
                    screen = views.filterIsInstance<TextView>().joinToString(" | ") { it.text }
                    retry = views.any { it is AngledButtonView && it.label == "RETRY" && it.isShown }
                }
                // Reopened (rotation, recents): the same failure, not a new run.
                scenario.recreate()
                SystemClock.sleep(500)
                assertEquals(SetupJob.Phase.FAILED, SetupJob.state.phase)
            }
            stop?.invoke()
            assertEquals("Setup should have failed on an empty ROM. Screen: $screen",
                SetupJob.Phase.FAILED, SetupJob.state.phase)
            assertTrue("A failure needs a visible Retry. Screen: $screen", retry)
            assertTrue(screen, screen.contains("Setup stopped"))
            assertEquals("exactly one extraction ran: $phases", 1,
                phases.zipWithNext().count { (a, b) -> a != SetupJob.Phase.EXTRACTING && b == SetupJob.Phase.EXTRACTING })
            assertFalse(GameAssets.isExtracted(context))
        } finally {
            rom.delete()
            SetupJob.clearFailure()
        }
    }

    private fun descendants(view: View): List<View> =
        if (view is ViewGroup) listOf(view) + (0 until view.childCount).flatMap { descendants(view.getChildAt(it)) }
        else listOf(view)
}
