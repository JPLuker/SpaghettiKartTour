package com.izzy.kart

import android.app.AlertDialog
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.graphics.Rect
import android.widget.TextView
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class AlphaNoticeTest {
    @Test fun eachAlphaRequiresOneAcknowledgementInEitherOrientation() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val id = "test-" + UUID.randomUUID()
        try {
            for ((requested, expected) in listOf(
                ActivityInfo.SCREEN_ORIENTATION_PORTRAIT to Configuration.ORIENTATION_PORTRAIT,
                ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE to Configuration.ORIENTATION_LANDSCAPE)) {
                val version = "$id-$expected"
                ActivityScenario.launch(LauncherActivity::class.java).use { scenario ->
                    scenario.onActivity { it.requestedOrientation = requested }
                    val deadline = android.os.SystemClock.uptimeMillis() + 5000
                    while (context.resources.configuration.orientation != expected && android.os.SystemClock.uptimeMillis() < deadline) {
                        android.os.SystemClock.sleep(50)
                    }
                    instrumentation.waitForIdleSync()
                    lateinit var dialog: AlertDialog
                    scenario.onActivity {
                        assertEquals(expected, it.resources.configuration.orientation)
                        val notice = AlphaNotice(it, version)
                        assertFalse(notice.due(TourState.MODE_MENU, true))
                        assertFalse(notice.due(TourState.TITLE, false))
                        assertTrue(notice.due(TourState.TITLE, true))
                        dialog = notice.dialog(it) {}.apply { show() }
                    }
                    instrumentation.waitForIdleSync()
                    scenario.onActivity {
                        val message = requireNotNull(dialog.findViewById<TextView>(android.R.id.message))
                        val button = dialog.getButton(AlertDialog.BUTTON_POSITIVE)
                        val messageBounds = Rect()
                        val buttonBounds = Rect()
                        assertTrue(message.getGlobalVisibleRect(messageBounds))
                        assertTrue(button.getGlobalVisibleRect(buttonBounds))
                        assertFalse(Rect.intersects(messageBounds, buttonBounds))
                        assertTrue(AlphaNotice(it, version).due(TourState.TITLE, true))
                        button.performClick()
                    }
                }
                ActivityScenario.launch(LauncherActivity::class.java).use { scenario ->
                    scenario.onActivity { assertFalse(AlphaNotice(it, version).due(TourState.TITLE, true)) }
                }
            }
        } finally {
            val prefs = context.getSharedPreferences("public_alpha_notices", 0)
            val edit = prefs.edit()
            prefs.all.keys.filter { it.startsWith("acknowledged.$id-") }.forEach { edit.remove(it) }
            edit.apply()
        }
    }
}
