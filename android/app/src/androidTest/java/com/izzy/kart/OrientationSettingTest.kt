package com.izzy.kart

import android.content.Context
import android.content.pm.ActivityInfo
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeFalse
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** The saved choice is restored afterwards, so this is safe on a player's device. */
@RunWith(AndroidJUnit4::class)
class OrientationSettingTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val prefs = context.getSharedPreferences("com.izzy.kart.prefs", Context.MODE_PRIVATE)
    private var saved: Int? = null

    @Before fun remember() {
        // With a built archive the launcher hands straight off to the game.
        assumeFalse(GameAssets.isExtracted(context))
        saved = if (prefs.contains(KEY)) prefs.getInt(KEY, 0) else null
    }

    @After fun restore() {
        prefs.edit().apply { saved?.let { putInt(KEY, it) } ?: remove(KEY) }.commit()
    }

    private fun launcherOrientation(): Pair<Int, Int> {
        var result = 0 to 0
        ActivityScenario.launch(LauncherActivity::class.java).use { scenario ->
            scenario.onActivity { result = it.requestedOrientation to TourSettings(it).orientation }
        }
        return result
    }

    @Test fun freshInstallFollowsTheDevice() {
        prefs.edit().remove(KEY).commit()
        assertEquals(ActivityInfo.SCREEN_ORIENTATION_FULL_USER to TourSettings.FOLLOW_DEVICE, launcherOrientation())
    }

    @Test fun savedChoicesStillWin() {
        prefs.edit().putInt(KEY, 1).commit()
        assertEquals(ActivityInfo.SCREEN_ORIENTATION_USER_PORTRAIT to 1, launcherOrientation())
        prefs.edit().putInt(KEY, 0).commit()
        assertEquals(ActivityInfo.SCREEN_ORIENTATION_USER_LANDSCAPE to 0, launcherOrientation())
    }

    private companion object {
        const val KEY = "orientation"
    }
}
