package com.izzy.kart

import android.app.AlertDialog
import android.widget.TextView
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class VersionNoticeUiTest {
    @Test fun notesMatchTheBuildAndContinueDismissesTheScreen() {
        var dismissals = 0
        ActivityScenario.launch(LauncherActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                val installed = requireNotNull(VersionNotice.installed(activity))
                assertEquals(BuildConfig.VERSION_CODE.toLong(), installed.code)
                val notice = VersionNotice(1204L, BuildConfig.VERSION_NAME, true).dialog(activity) { dismissals++ }
                notice.show()
                val copy = requireNotNull(notice.findViewById<TextView>(android.R.id.message)).text.toString()
                assertTrue(copy.contains("Build 1204"))
                assertTrue(copy.contains("Signature") && copy.contains("Tour") && copy.contains("Tilt"))
                notice.getButton(AlertDialog.BUTTON_POSITIVE).performClick()
            }
            InstrumentationRegistry.getInstrumentation().waitForIdleSync()
            assertEquals(1, dismissals)
        }
    }

    @Test fun unlistedBuildDoesNotShowAnotherVersionsNotes() {
        ActivityScenario.launch(LauncherActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                val notice = VersionNotice(999999L, "", true).dialog(activity) {}
                notice.show()
                val copy = requireNotNull(notice.findViewById<TextView>(android.R.id.message)).text.toString()
                assertTrue(copy.contains("Build 999999"))
                assertFalse(copy.contains("Signature"))
                notice.dismiss()
            }
        }
    }
}
