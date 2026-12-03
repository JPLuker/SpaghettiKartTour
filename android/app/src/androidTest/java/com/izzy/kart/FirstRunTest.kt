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
                        views.any { it is Button && it.text.toString() == "Choose ROM" && it.isEnabled } &&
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

    private fun descendants(view: View): List<View> =
        if (view is ViewGroup) listOf(view) + (0 until view.childCount).flatMap { descendants(view.getChildAt(it)) }
        else listOf(view)
}
